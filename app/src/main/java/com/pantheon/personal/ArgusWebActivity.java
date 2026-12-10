package com.pantheon.personal;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.*;
import android.widget.*;

public final class ArgusWebActivity extends Activity {
    private static final String LOGIN="https://x.com/i/flow/login";
    private static final String HOME="https://x.com/home";
    private static boolean profileConfigured=false;
    private WebView web;
    private TextView status;
    private boolean failed=false, clearing=false;
    private int base=0xff102c60;
    private static final int WHITE=0xfff7f8ff;
    private int dp(float n){return PantheonHeader.dp(this,n);}
    private void info(String s){if(status!=null)status.setText(s);}
    private Button button(String s,Runnable action){Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setOnClickListener(v->action.run());return b;}

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(getIntent().getBooleanExtra("dawn",false))base=0xff343054;
        getWindow().setStatusBarColor(base);getWindow().setNavigationBarColor(base);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(base);setContentView(root);
        root.addView(PantheonHeader.create(this,"ARGUS · ログイン試験",WHITE,this::finish,null,null),new LinearLayout.LayoutParams(-1,dp(48)));
        status=new TextView(this);status.setTextColor(WHITE);status.setTextSize(13);status.setPadding(dp(12),dp(8),dp(12),dp(8));root.addView(status);
        if(Build.VERSION.SDK_INT<28){info("セッション隔離に対応するAndroid 9以上が必要です。試験を停止しました。");return;}
        try{
            if(!profileConfigured){WebView.setDataDirectorySuffix("argus");profileConfigured=true;}
            WebView.setWebContentsDebuggingEnabled(false);
            web=new WebView(this);
        }catch(RuntimeException e){info("専用WebViewの初期化に失敗しました。試験を停止しました。");return;}
        LinearLayout row=new LinearLayout(this);root.addView(row);
        row.addView(button("ログイン",()->load(LOGIN)),new LinearLayout.LayoutParams(0,dp(48),1));
        row.addView(button("ホーム確認",()->load(HOME)),new LinearLayout.LayoutParams(0,dp(48),1));
        row.addView(button("消去",this::confirmClear),new LinearLayout.LayoutParams(0,dp(48),1));
        root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        WebSettings s=web.getSettings();
        s.setJavaScriptEnabled(true); // Required for X's own login page; no app-injected JavaScript.
        s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSupportMultipleWindows(false);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){
                if(!r.isForMainFrame())return false;
                boolean blocked=!ArgusWebPolicy.allowed(r.getUrl().toString());
                if(blocked){failed=true;info("外部サイトへの遷移を停止しました。外部認証はこの試験の対象外です。");}
                return blocked;
            }
            @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){
                if(clearing){v.stopLoading();return;}
                if(!ArgusWebPolicy.allowed(url)){failed=true;v.stopLoading();info("許可されていない遷移を停止しました。");return;}
                failed=false;info("Xのページを読み込み中…");
            }
            @Override public void onPageFinished(WebView v,String url){if(!failed&&!clearing&&ArgusWebPolicy.allowed(url)){CookieManager.getInstance().flush();showRoute(url);}}
            @Override public void doUpdateVisitedHistory(WebView v,String url,boolean reload){if(!failed&&!clearing&&ArgusWebPolicy.allowed(url))showRoute(url);}
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame()){failed=true;info("通信エラー："+e.getErrorCode());}}
            @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse e){if(r.isForMainFrame()){failed=true;info("HTTP "+e.getStatusCode()+"：試験停止。制限時は再試行しないでください。");}}
            @Override public void onReceivedSslError(WebView v,SslErrorHandler h,android.net.http.SslError e){h.cancel();failed=true;info("TLS証明書エラー：接続を停止しました。");}
        });
        load(HOME);
    }
    private void showRoute(String url){
        if(ArgusWebPolicy.isHome(url))info("ホームURLに到達。X自身の画面にログイン済みのタイムラインが表示されるか目視確認してください。URLだけでは認証成功と判定しません。");
        else if(ArgusWebPolicy.isLogin(url))info("Xのログイン画面です。入力はXのページ内でのみ行います。");
        else info("Xのページを表示中。認証結果は未確定です。");
    }
    private void load(String url){if(web!=null&&!clearing&&ArgusWebPolicy.allowed(url)){failed=false;web.loadUrl(url);}}
    private void confirmClear(){
        if(web==null||clearing)return;
        new AlertDialog.Builder(this).setTitle("ARGUS専用セッションを消去")
            .setMessage("端末内のARGUS専用Cookie・Webデータを削除します。他のモジュールの履歴は変更しません。X側の全セッション失効は行いません。")
            .setNegativeButton("取消",null).setPositiveButton("消去",(d,w)->{
                clearing=true;web.stopLoading();info("消去中…");
                CookieManager.getInstance().removeAllCookies(done->{
                    if(isFinishing()||isDestroyed()||web==null)return;
                    CookieManager.getInstance().flush();WebStorage.getInstance().deleteAllData();web.clearCache(true);web.clearHistory();clearing=false;load(LOGIN);
                });
            }).show();
    }
    @Override protected void onDestroy(){if(web!=null){web.stopLoading();web.destroy();web=null;}super.onDestroy();}
}
