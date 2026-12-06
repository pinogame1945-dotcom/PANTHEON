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
    private final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final StringBuilder matrix=new StringBuilder();
    private final Map<String,Integer> missingNames=new TreeMap<>();
    private final Map<String,Integer> pageErrors=new TreeMap<>();
    private final String[] testRoutes={"/","/auth/login/","/favorite-studio/"};
    private String inventory="未取得";
    private boolean runningSuite;
    private int suiteStep, pageStarts, pageFinishes, pageProgress;
    private Button suiteButton, modeButton;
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
            inventory=inventory(info);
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
                    pageStarts++;
                    if(!local(Uri.parse(url)))v.stopLoading();
                }
                @Override public void onPageFinished(WebView v,String url){pageFinishes++;}
                @Override public void onReceivedHttpError(WebView v,WebResourceRequest req,WebResourceResponse resp){
                    increment(pageErrors,(req.isForMainFrame()?"main":"asset")+" HTTP "+resp.getStatusCode());
                }
                @Override public void onReceivedSslError(WebView v,SslErrorHandler h,android.net.http.SslError e){h.cancel();}
                @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){
                    increment(pageErrors,(r.isForMainFrame()?"main":"asset")+" WebView "+e.getErrorCode());
                    if(r.isForMainFrame())status.setText("描画失敗・ネットワークは無効");
                }
            });
            web.setWebChromeClient(new WebChromeClient(){
                @Override public void onProgressChanged(WebView v,int progress){pageProgress=progress;}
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
                                if(m.contains("cannot read properties of undefined"))detail+=" / undefined";
                                else if(m.contains("cannot read properties of null"))detail+=" / null";
                                else if(m.contains("is not a function"))detail+=" / not a function";
                                else if(m.contains("is not defined"))detail+=" / not defined";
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
            diagnostics.setOnClickListener(v->showReport());
            suiteButton=new Button(this);
            suiteButton.setText("一括診断（6条件）");
            suiteButton.setOnClickListener(v->{if(runningSuite)stopSuite();else startSuite();});
            root.addView(suiteButton,new LinearLayout.LayoutParams(-1,dp(44)));
            root.addView(diagnostics,new LinearLayout.LayoutParams(-1,dp(44)));
            Button mode=new Button(this);modeButton=mode;
            mode.setText("静的HTML表示に切替");
            mode.setOnClickListener(v->{
                if(runningSuite)stopSuite();
                String url=web.getUrl();
                staticMode=!staticMode;
                web.stopLoading();
                web.getSettings().setJavaScriptEnabled(!staticMode);
                mode.setText(staticMode?"JavaScript表示に切替":"静的HTML表示に切替");
                resetCounters();
                web.loadUrl(url!=null&&local(Uri.parse(url))?url:ORIGIN+"/");
            });
            root.addView(mode,new LinearLayout.LayoutParams(-1,dp(44)));
            LinearLayout routes=new LinearLayout(this);
            for(String[] pair:new String[][]{{"ホーム","/"},{"ログイン","/auth/login/"},{"店舗","/favorite-studio/"}}){
                Button b=new Button(this);b.setText(pair[0]);
                String path=pair[1];b.setOnClickListener(v->{if(runningSuite)stopSuite();resetCounters();web.loadUrl(ORIGIN+path);});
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
            if(e==null||e.isDirectory()||e.getSize()<0||e.getSize()>16L*1024*1024){localMisses.incrementAndGet();increment(missingKinds,assetKind(name));
                if(name.matches("[A-Za-z0-9_./-]{1,160}")&&name.contains(".")){
                    synchronized(missingNames){if(missingNames.size()<24||missingNames.containsKey(name))increment(missingNames,name);}
                }
                return denied();}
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
    private String inventory(ApplicationInfo info){
        StringBuilder b=new StringBuilder();
        try{
            android.content.pm.PackageInfo pi=getPackageManager().getPackageInfo(info.packageName,0);
            b.append("FIT PLACE version: ").append(pi.versionName).append(" / ").append(pi.getLongVersionCode()).append("\n");
            android.content.pm.PackageInfo w=WebView.getCurrentWebViewPackage();
            b.append("Android API: ").append(Build.VERSION.SDK_INT).append(" / WebView: ").append(w==null?"不明":w.versionName).append("\n");
            b.append("split APK: ").append(info.splitSourceDirs==null?0:info.splitSourceDirs.length).append("\n");
            int html=0,js=0,css=0,total=0;long bytes=0;
            ArrayList<String> builds=new ArrayList<>();
            Enumeration<? extends ZipEntry> entries=apk.entries();
            while(entries.hasMoreElements()){
                ZipEntry e=entries.nextElement();String n=e.getName();
                if(!n.startsWith(PREFIX)||e.isDirectory())continue;
                total++;bytes+=Math.max(0,e.getSize());
                if(n.endsWith(".html"))html++;
                else if(n.endsWith(".js")||n.endsWith(".mjs"))js++;
                else if(n.endsWith(".css"))css++;
                if(n.matches("assets/public/_nuxt/builds/meta/[A-Fa-f0-9-]{1,80}\\.json")&&builds.size()<10)
                    builds.add(n.substring(n.lastIndexOf('/')+1));
            }
            Collections.sort(builds);
            b.append("Web資産: ").append(total).append(" / ").append(bytes).append(" bytes; HTML ").append(html).append(" JS ").append(js).append(" CSS ").append(css).append("\n");
            b.append("Nuxt build meta: ").append(builds).append("\n");
            for(String route:testRoutes)b.append(route).append(": ").append(apk.getEntry(PREFIX+route.substring(1)+"index.html")!=null?"存在":"なし").append("\n");
        }catch(Exception e){b.append("資産調査: ").append(e.getClass().getSimpleName()).append("\n");}
        return b.toString();
    }
    private void resetCounters(){
        localHits.set(0);localMisses.set(0);blockedRequests.set(0);
        consoleErrors=0;fontWarnings=0;pageStarts=0;pageFinishes=0;pageProgress=0;lastErrorType="なし";
        for(Map<String,Integer> map:Arrays.asList(errorKinds,missingKinds,jsLocations,missingNames,pageErrors))
            synchronized(map){map.clear();}
    }
    private String snapshot(){
        return "モード: "+(staticMode?"静的HTML":"JavaScript")+"\n"
            +"読込成功: "+localHits.get()+" / 未発見: "+localMisses.get()+" / 遮断: "+blockedRequests.get()+"\n"
            +"ページ開始: "+pageStarts+" / 完了: "+pageFinishes+" / 進捗: "+pageProgress+"% / contentHeight: "+(web==null?0:web.getContentHeight())+"\n"
            +"非フォントエラー: "+(consoleErrors-fontWarnings)+" / フォント: "+fontWarnings+"\n"
            +"JS分類:\n"+summary(errorKinds)+"\nJS詳細:\n"+summary(jsLocations)
            +"\n未発見種類:\n"+summary(missingKinds)+"\n未発見ローカル資産:\n"+summary(missingNames)
            +"\nWebView/HTTPエラー:\n"+summary(pageErrors)+"\n";
    }
    private void showReport(){
        String report="GATE オフライン診断 v0.35.5\n"+inventory+"\n現在の表示\n"+snapshot()
            +"\n一括診断（各条件5秒観測・遅延イベント混入の可能性あり）\n"+(matrix.length()==0?"未実行":matrix.toString())
            +"\n外部通信禁止・認証未実装・生のコンソールログや外部URLは収集しません。";
        new android.app.AlertDialog.Builder(this).setTitle("GATE 診断レポート").setMessage(report)
            .setNeutralButton("コピー",(d,w)->{
                android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("GATE診断",report));
                Toast.makeText(this,"診断レポートをコピー",Toast.LENGTH_SHORT).show();
            }).setPositiveButton("閉じる",null).show();
    }
    private void startSuite(){
        matrix.setLength(0);suiteStep=0;runningSuite=true;suiteButton.setText("一括診断を中止");runStep();
    }
    private void runStep(){
        if(!runningSuite||web==null)return;
        if(suiteStep>=testRoutes.length*2){stopSuite();showReport();return;}
        web.stopLoading();
        resetCounters();
        staticMode=suiteStep>=testRoutes.length;
        if(modeButton!=null)modeButton.setText(staticMode?"JavaScript表示に切替":"静的HTML表示に切替");
        web.getSettings().setJavaScriptEnabled(!staticMode);
        final String route=testRoutes[suiteStep%testRoutes.length];
        status.setText("一括診断 "+(suiteStep+1)+"/6 · "+(staticMode?"静的HTML":"JavaScript")+" · "+route);
        web.loadUrl(ORIGIN+route);
        handler.postDelayed(()->{
            if(!runningSuite||web==null)return;
            matrix.append("=== ").append(route).append(" ===\n").append(snapshot()).append("\n");
            suiteStep++;runStep();
        },5000);
    }
    private void stopSuite(){
        runningSuite=false;handler.removeCallbacksAndMessages(null);
        if(suiteButton!=null)suiteButton.setText("一括診断（6条件）");
        status.setText("オフライン描画専用・ログイン情報を入力しないでください");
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
    @Override protected void onPause(){if(runningSuite)stopSuite();super.onPause();}
    @Override protected void onDestroy(){
        handler.removeCallbacksAndMessages(null);runningSuite=false;
        if(web!=null){
            web.stopLoading();
            if(web.getParent() instanceof android.view.ViewGroup)((android.view.ViewGroup)web.getParent()).removeView(web);
            web.destroy();web=null;
        }
        if(apk!=null)try{apk.close();}catch(IOException ignored){}
        super.onDestroy();
    }
}
