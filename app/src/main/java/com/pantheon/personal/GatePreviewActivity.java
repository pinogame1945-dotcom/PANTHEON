package com.pantheon.personal;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Offline rendering test of user-installed web assets. No authentication or network. */
public final class GatePreviewActivity extends Activity {
    private static final String ORIGIN = "https://gate-preview.invalid";
    private static final String PREFIX = "assets/public/";
    private static final String CSP = "default-src 'self'; script-src 'self' 'unsafe-inline'; "
            + "style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; "
            + "font-src 'self' data:; connect-src 'self'; form-action 'none'; "
            + "frame-src 'none'; object-src 'none'; worker-src 'none'; base-uri 'none'";
    private static boolean suffixSet;
    private WebView web;
    private ZipFile apk;
    private TextView status;
    private final java.util.concurrent.atomic.AtomicInteger localHits = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger localMisses = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger blockedRequests = new java.util.concurrent.atomic.AtomicInteger();
    private int consoleErrors;
    private int fontWarnings;
    private boolean staticMode;
    private final Map<String,Integer> jsLocations=new TreeMap<>();
    private final Map<String,Integer> errorKinds=new TreeMap<>();
    private final Map<String,Integer> missingKinds=new TreeMap<>();
    private String lastErrorType = "なし";
    private int dp(float v) { return PantheonHeader.dp(this,v); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        int color=0xff102c60;
        getWindow().setStatusBarColor(color);
        getWindow().setNavigationBarColor(color);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(color);
        root.addView(PantheonHeader.create(this,"GATE · UI実験",0xfff7f8ff,this::finish,null,null),
                new LinearLayout.LayoutParams(-1,dp(56)));
        LinearLayout tabs=new LinearLayout(this);
        Button member=new Button(this);member.setText("入退館");member.setOnClickListener(v->finish());
        Button preview=new Button(this);preview.setText("公式UI実験");preview.setEnabled(false);
        tabs.addView(member,new LinearLayout.LayoutParams(0,dp(48),1));
        tabs.addView(preview,new LinearLayout.LayoutParams(0,dp(48),1));
        root.addView(tabs);
        status=new TextView(this);status.setTextColor(0xffd2d9ec);status.setPadding(dp(12),dp(8),dp(12),dp(8));
        status.setText("オフライン描画専用・ログイン情報を入力しないでください");
        root.addView(status);
        setContentView(root);
        if(Build.VERSION.SDK_INT<28){status.setText("この実験にはAndroid 9以上が必要です");return;}
        try {
            if(!suffixSet){WebView.setDataDirectorySuffix("gate_preview");suffixSet=true;}
            ApplicationInfo info=getPackageManager().getApplicationInfo("jp.fitplace.app",0);
            apk=new ZipFile(info.sourceDir);
            if(apk.getEntry(PREFIX+"index.html")==null)throw new IOException("missing web assets");
            ServiceWorkerController.getInstance().getServiceWorkerWebSettings().setBlockNetworkLoads(true);
            web=new WebView(this);web.setSaveEnabled(false);
            WebSettings s=web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(false);
            s.setAllowFileAccess(false);s.setAllowContentAccess(false);
            s.setBlockNetworkLoads(true);
            s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            s.setSupportMultipleWindows(false);
            s.setJavaScriptCanOpenWindowsAutomatically(false);
            s.setGeolocationEnabled(false);
            CookieManager.getInstance().setAcceptCookie(false);
            CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
            web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){
                    return !local(r.getUrl());
                }
                @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                    if(!"GET".equals(r.getMethod())||!local(r.getUrl())){blockedRequests.incrementAndGet();return denied();}
                    return asset(r.getUrl());
                }
                @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){
                    if(!local(Uri.parse(url)))v.stopLoading();
                }
                @Override public void onReceivedSslError(WebView v,SslErrorHandler h,android.net.http.SslError e){h.cancel();}
                @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){
                    if(r.isForMainFrame())status.setText("描画失敗・ネットワークは無効");
                }
            });
            web.setWebChromeClient(new WebChromeClient(){
                @Override public boolean onConsoleMessage(ConsoleMessage message){
                    if(message.messageLevel()==ConsoleMessage.MessageLevel.ERROR){
                        consoleErrors++;
                        String m=message.message().toLowerCase(Locale.ROOT);
                        if(m.contains("failed to fetch"))lastErrorType="Fetch失敗";
                        else if(m.contains("content security policy"))lastErrorType="CSP制限";
                        else if(m.contains("not implemented")||m.contains("capacitor"))lastErrorType="ネイティブ機能依存";
                        else if(m.contains("storage"))lastErrorType="Storage";
                        else lastErrorType="その他JavaScriptエラー";
                        String kind=lastErrorType;
                        if(m.contains("content security policy")){
                            for(String directive:new String[]{"connect-src","script-src","style-src","img-src","font-src","worker-src","frame-src","form-action","default-src"}){
                                if(m.contains("\""+directive)||m.contains("'"+directive)||m.contains(directive+" ")) {kind="CSP "+directive;break;}
                            }
                        }
                        if("CSP font-src".equals(kind)){
                            fontWarnings++;
                        }else{
                            increment(errorKinds,kind);
                            if(!kind.startsWith("CSP")){
                                String detail=errorDetail(m);
                                Uri source=Uri.parse(message.sourceId()==null?"":message.sourceId());
                                String name=source.getLastPathSegment();
                                if(local(source)&&name!=null&&name.matches("[A-Za-z0-9_-]{1,80}\\.(js|mjs)"))
                                    detail+=" @ "+name+":"+Math.max(0,message.lineNumber());
                                synchronized(jsLocations){
                                    if(jsLocations.containsKey(detail)||jsLocations.size()<12)increment(jsLocations,detail);
                                }
                            }
                        }
                    }
                    return true;
                }
            });
            Button diagnostics=new Button(this);
            diagnostics.setText("描画診断");
            diagnostics.setOnClickListener(v->new android.app.AlertDialog.Builder(this)
                .setTitle("GATE オフライン診断")
                .setMessage("ローカル読込成功: "+localHits.get()+"\nローカル未発見: "+localMisses.get()
                    +"\n遮断リクエスト: "+blockedRequests.get()+"\n非フォントエラー: "+(consoleErrors-fontWarnings)+"\nフォント制限: "+fontWarnings
                    +"\n直近分類: "+lastErrorType+"\n\nJS分類（累積）:\n"+summary(errorKinds)+"\nJS詳細（分類・ローカル位置のみ）:\n"+summary(jsLocations)+"\n未発見の種類:\n"+summary(missingKinds)+"\n外部通信は禁止のままです。")
                .setPositiveButton("閉じる",null).show());
            root.addView(diagnostics,new LinearLayout.LayoutParams(-1,dp(44)));
            Button mode=new Button(this);
            mode.setText("静的HTML表示に切替");
            mode.setOnClickListener(v->{
                String url=web.getUrl();
                staticMode=!staticMode;
                web.stopLoading();
                web.getSettings().setJavaScriptEnabled(!staticMode);
                mode.setText(staticMode?"JavaScript表示に切替":"静的HTML表示に切替");
                localHits.set(0);localMisses.set(0);blockedRequests.set(0);
                consoleErrors=0;fontWarnings=0;lastErrorType="なし";
                synchronized(errorKinds){errorKinds.clear();}
                synchronized(missingKinds){missingKinds.clear();}
                synchronized(jsLocations){jsLocations.clear();}
                web.loadUrl(url!=null&&local(Uri.parse(url))?url:ORIGIN+"/");
            });
            root.addView(mode,new LinearLayout.LayoutParams(-1,dp(44)));
            LinearLayout routes=new LinearLayout(this);
            for(String[] pair:new String[][]{{"ホーム","/"},{"ログイン","/auth/login/"},{"店舗","/favorite-studio/"}}){
                Button b=new Button(this);b.setText(pair[0]);
                String path=pair[1];b.setOnClickListener(v->web.loadUrl(ORIGIN+path));
                routes.addView(b,new LinearLayout.LayoutParams(0,dp(48),1));
            }
            root.addView(routes);
            root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
            web.loadUrl(ORIGIN+"/");
        } catch(Exception e){
            status.setText("公式アプリのWeb資産を読み込めません。インストール状態または構造を確認してください。");
        }
    }

    static boolean local(Uri u){
        return u!=null&&"https".equals(u.getScheme())&&"gate-preview.invalid".equals(u.getHost())
                &&u.getPort()==-1&&u.getUserInfo()==null;
    }
    private WebResourceResponse asset(Uri u){
        String path=u.getPath();
        if(path==null||!path.startsWith("/")||path.contains("..")||path.contains("\\")||path.indexOf('\0')>=0)return denied();
        String name=path.substring(1);
        if(name.isEmpty()||name.endsWith("/"))name+="index.html";
        try {
            ZipEntry e=apk.getEntry(PREFIX+name);
            if(e==null&&!name.contains("."))e=apk.getEntry(PREFIX+name+"/index.html");
            if(e==null||e.isDirectory()||e.getSize()<0||e.getSize()>16L*1024*1024){localMisses.incrementAndGet();increment(missingKinds,assetKind(name));return denied();}
            localHits.incrementAndGet();
            String mime=mime(e.getName());
            Map<String,String> headers=new HashMap<>();
            headers.put("Content-Security-Policy",CSP);
            headers.put("X-Content-Type-Options","nosniff");
            headers.put("Cache-Control","no-store");
            return new WebResourceResponse(mime,mime.startsWith("text/")||mime.contains("javascript")||mime.contains("json")?"UTF-8":null,
                    200,"OK",headers,apk.getInputStream(e));
        }catch(Exception e){return denied();}
    }
    private static void increment(Map<String,Integer> map,String key){
        synchronized(map){map.put(key,map.getOrDefault(key,0)+1);}
    }
    private static String summary(Map<String,Integer> map){
        synchronized(map){
            if(map.isEmpty())return "なし";
            StringBuilder b=new StringBuilder();
            for(Map.Entry<String,Integer> e:map.entrySet())b.append(e.getKey()).append(": ").append(e.getValue()).append("\n");
            return b.toString();
        }
    }
    private static String errorDetail(String m){
        if(m.contains("failed to fetch")||m.contains("networkerror"))return "Fetch/NetworkError";
        if(m.contains("securityerror")||m.contains("access is denied"))return "SecurityError";
        if(m.contains("localstorage")||m.contains("sessionstorage")||m.contains("indexeddb"))return "Storage";
        if(m.contains("not implemented")||m.contains("capacitor"))return "Native plugin dependency";
        if(m.contains("referenceerror"))return "ReferenceError";
        if(m.contains("typeerror"))return "TypeError";
        if(m.contains("syntaxerror"))return "SyntaxError";
        if(m.contains("rangeerror"))return "RangeError";
        if(m.contains("unhandled")||m.contains("promise"))return "Promise rejection";
        return "Other JS error";
    }
    private static String assetKind(String name){
        if(name.startsWith("_nuxt/builds/meta/"))return "Nuxt build meta";
        if(name.equals("_nuxt/builds/latest.json"))return "Nuxt latest";
        if(name.endsWith(".json"))return "JSON";
        if(name.endsWith(".html"))return "HTML";
        if(name.endsWith(".js")||name.endsWith(".mjs"))return "JavaScript";
        if(name.endsWith(".css"))return "CSS";
        if(name.endsWith(".woff")||name.endsWith(".woff2")||name.endsWith(".ttf"))return "Font";
        if(name.endsWith(".png")||name.endsWith(".jpg")||name.endsWith(".svg")||name.endsWith(".webp"))return "Image";
        return "Other";
    }
    private static String mime(String name){
        String n=name.toLowerCase(Locale.ROOT);
        if(n.endsWith(".html"))return "text/html";
        if(n.endsWith(".js")||n.endsWith(".mjs"))return "application/javascript";
        if(n.endsWith(".css"))return "text/css";
        if(n.endsWith(".json"))return "application/json";
        if(n.endsWith(".svg"))return "image/svg+xml";
        if(n.endsWith(".png"))return "image/png";
        if(n.endsWith(".jpg")||n.endsWith(".jpeg"))return "image/jpeg";
        if(n.endsWith(".webp"))return "image/webp";
        if(n.endsWith(".gif"))return "image/gif";
        if(n.endsWith(".woff2"))return "font/woff2";
        if(n.endsWith(".woff"))return "font/woff";
        if(n.endsWith(".ttf"))return "font/ttf";
        return "application/octet-stream";
    }
    private static WebResourceResponse denied(){
        return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",
                Collections.singletonMap("Cache-Control","no-store"),new ByteArrayInputStream(new byte[0]));
    }
    @Override protected void onDestroy(){
        if(web!=null){
            web.stopLoading();
            if(web.getParent() instanceof android.view.ViewGroup)((android.view.ViewGroup)web.getParent()).removeView(web);
            web.destroy();web=null;
        }
        if(apk!=null)try{apk.close();}catch(IOException ignored){}
        super.onDestroy();
    }
}
