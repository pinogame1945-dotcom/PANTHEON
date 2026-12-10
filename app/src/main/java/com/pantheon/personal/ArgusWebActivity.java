package com.pantheon.personal;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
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
    private String lastDiagnostic;
    private boolean failed=false, clearing=false, testing=false;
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
        LinearLayout trial=new LinearLayout(this);root.addView(trial);
        trial.addView(button("API 1件取得試験",this::testPost),new LinearLayout.LayoutParams(0,dp(48),1));
        trial.addView(button("診断結果",this::showDiagnostic),new LinearLayout.LayoutParams(0,dp(48),1));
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
    private void testPost(){
        if(web==null||clearing||testing||failed)return;
        EditText input=new EditText(this);input.setSingleLine(true);input.setHint("投稿URL または 投稿ID");
        new AlertDialog.Builder(this).setTitle("X API · 1件取得試験")
            .setMessage("現在のログインセッションを使い、指定した投稿1件のみ読み取りを試します。拒否された場合は停止します。")
            .setView(input).setNegativeButton("取消",null).setPositiveButton("実行",(d,w)->{
                String id=ArgusClient.id(input.getText().toString());
                if(id.isEmpty()){info("投稿IDが不正です");return;}
                String cookies=ArgusClient.session();testing=true;info("1件取得試験を実行中…");
                new Thread(()->{ArgusClient client=new ArgusClient();ArgusClient.Result result=client.fetchOne(id,cookies);String report=client.diagnostic(result);runOnUiThread(()->{
                    if(isFinishing()||isDestroyed())return;testing=false;
                    String summary=(result.http==0?"HTTP未取得":"HTTP "+result.http)+" · "+result.message;
                    info(summary);lastDiagnostic=report;
                    if(result.post==null)showDiagnostic();
                    if(result.post!=null){
                        ScrollView scroll=new ScrollView(this);TextView text=new TextView(this);text.setPadding(dp(16),dp(12),dp(16),dp(12));text.setTextIsSelectable(true);text.setText(result.post.toString());scroll.addView(text);
                        new AlertDialog.Builder(this).setTitle(summary).setView(scroll).setPositiveButton("閉じる",null).show();
                    }
                });},"argus-one-post").start();
            }).show();
    }
    private void showDiagnostic(){
        if(testing){info("試験実行中です");return;}
        Intent i=new Intent(this,ArgusDiagnosticActivity.class);
        i.putExtra("report",lastDiagnostic==null?"まだ診断結果がありません。API試験を実行してください。":lastDiagnostic);
        i.putExtra("dawn",getIntent().getBooleanExtra("dawn",false));startActivity(i);
    }
    private void confirmClear(){
        if(web==null||clearing||testing)return;
        new AlertDialog.Builder(this).setTitle("ARGUS専用セッションを消去")
            .setMessage("端末内のARGUS専用Cookie・Webデータを削除します。他のモジュールの履歴は変更しません。X側の全セッション失効は行いません。")
            .setNegativeButton("取消",null).setPositiveButton("消去",(d,w)->{
                clearing=true;lastDiagnostic=null;web.stopLoading();info("消去中…");
                CookieManager.getInstance().removeAllCookies(done->{
                    if(isFinishing()||isDestroyed()||web==null)return;
                    CookieManager.getInstance().flush();WebStorage.getInstance().deleteAllData();web.clearCache(true);web.clearHistory();clearing=false;load(LOGIN);
                });
            }).show();
    }
    @Override protected void onDestroy(){if(web!=null){web.stopLoading();web.destroy();web=null;}super.onDestroy();}
}
