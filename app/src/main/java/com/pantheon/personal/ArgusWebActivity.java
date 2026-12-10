package com.pantheon.personal;
import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.util.*;

public final class ArgusWebActivity extends Activity {
    private WebView web;
    private EditText query;
    private TextView status;
    private Button capture;
    private ArgusStore archive;
    private boolean busy=false;
    private int epoch=0;
    private static boolean profileConfigured=false;
    private static final int WHITE=0xfff7f8ff;
    private int base=0xff102c60;
    private int dp(float v){return PantheonHeader.dp(this,v);}
    private void info(String s){status.setText(s);}
    private TextView text(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextColor(WHITE);t.setTextSize(size);return t;}
    private Button button(String s,Runnable run){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->run.run());return b;}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        if(!profileConfigured){if(Build.VERSION.SDK_INT>=28)WebView.setDataDirectorySuffix("argus");profileConfigured=true;}
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(getIntent().getBooleanExtra("dawn",false))base=0xff343054;
        getWindow().setStatusBarColor(base);getWindow().setNavigationBarColor(base);
        archive=new ArgusStore(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(base);setContentView(root);
        root.addView(PantheonHeader.create(this,"ARGUS · 投稿取得",WHITE,this::finish,"⋮",v->menu()),new LinearLayout.LayoutParams(-1,dp(48)));
        LinearLayout controls=new LinearLayout(this);controls.setOrientation(LinearLayout.VERTICAL);controls.setPadding(dp(10),0,dp(10),dp(4));root.addView(controls);
        query=new EditText(this);query.setSingleLine(true);query.setTextColor(WHITE);query.setHintTextColor(0xffcbd6e8);query.setHint("@アカウント または キーワード");controls.addView(query,new LinearLayout.LayoutParams(-1,dp(48)));
        LinearLayout row=new LinearLayout(this);controls.addView(row);
        row.addView(button("ログイン",()->load("https://x.com/i/flow/login")),new LinearLayout.LayoutParams(0,dp(48),1));
        row.addView(button("検索",()->search(false)),new LinearLayout.LayoutParams(0,dp(48),1));
        row.addView(button("アカウント",()->search(true)),new LinearLayout.LayoutParams(0,dp(48),1));
        status=text("Xの画面を読み込み中。ログインはXのページで行います。",12);controls.addView(status);
        web=new WebView(this);root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        capture=button("表示中の投稿を取得",this::extract);capture.setEnabled(false);root.addView(capture,new LinearLayout.LayoutParams(-1,dp(52)));
        WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSupportMultipleWindows(false);
        CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){if(!r.isForMainFrame())return false;boolean reject=!ArgusWebPolicy.allowed(r.getUrl().toString());if(reject)info("外部サイトへの移動を停止しました");return reject;}
            @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){epoch++;busy=false;capture.setEnabled(false);if(!ArgusWebPolicy.allowed(url)){v.stopLoading();info("許可されていないURL");}else info("読み込み中…");}
            @Override public void onPageFinished(WebView v,String url){if(!ArgusWebPolicy.allowed(url))return;CookieManager.getInstance().flush();capture.setEnabled(ArgusWebPolicy.canRead(url));info(ArgusWebPolicy.canRead(url)?"検索・投稿一覧を表示中。取得ボタンで確認できます。":"Xの画面でログインするか、上の検索を実行してください。");}
            @Override public void doUpdateVisitedHistory(WebView v,String url,boolean reload){epoch++;busy=false;capture.setEnabled(ArgusWebPolicy.canRead(url));}
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame()){epoch++;busy=false;capture.setEnabled(false);info("通信エラー："+e.getErrorCode());}}
            @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse e){if(r.isForMainFrame())info("HTTP "+e.getStatusCode()+" · 制限時は再試行せず停止してください");}
            @Override public void onReceivedSslError(WebView v,SslErrorHandler h,android.net.http.SslError e){h.cancel();info("TLS証明書エラー：接続停止");}
        });
        web.setWebChromeClient(new WebChromeClient());
        if(state==null||web.restoreState(state)==null)load("https://x.com/home");
    }
    private void search(boolean account){
        String q=query.getText().toString().trim();
        if(q.isEmpty()){info("検索語を入力してください");return;}
        if(account){q=q.replaceFirst("^@","");if(!q.matches("[A-Za-z0-9_]{1,15}")){info("アカウント名が不正です");return;}load("https://x.com/"+q);}
        else load("https://x.com/search?q="+Uri.encode(q)+"&f=live");
        ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(query.getWindowToken(),0);query.clearFocus();
    }
    private void load(String url){if(ArgusWebPolicy.allowed(url)){epoch++;busy=false;capture.setEnabled(false);web.loadUrl(url);}}
    // Only user-visible, loaded timeline cards. No private endpoints, cookie extraction or background traversal.
    private static final String JS="""
        (() => {
          const result = [];
          const seen = new Set();
          for (const card of document.querySelectorAll('article[data-testid="tweet"]')) {
            const rect = card.getBoundingClientRect();
            if (rect.bottom <= 0 || rect.top >= innerHeight || rect.width <= 0) continue;
            const stamp = card.querySelector('time');
            const link = stamp && stamp.closest('a[href*="/status/"]');
            if (!link) continue;
            const m = new URL(link.href, location.origin).pathname.match(/^[/]([A-Za-z0-9_]{1,15})[/]status[/]([0-9]+)[/]?$/);
            if (!m || seen.has(m[2])) continue;
            if (card.querySelector('[data-testid="icon-lock"]')) continue;
            const body = card.querySelector('[data-testid="tweetText"]');
            seen.add(m[2]);
            result.push({id:m[2],author:m[1],url:'https://x.com/'+m[1]+'/status/'+m[2],
              text:body ? body.innerText.slice(0,16000) : '',
              posted:stamp.getAttribute('datetime') || '',
              reply:card.querySelector('[data-testid="reply"]')?.getAttribute('aria-label') || '',
              repost:card.querySelector('[data-testid="retweet"],[data-testid="unretweet"]')?.getAttribute('aria-label') || '',
              like:card.querySelector('[data-testid="like"],[data-testid="unlike"]')?.getAttribute('aria-label') || ''});
            if (result.length >= 20) break;
          }
          return JSON.stringify(result);
        })()
        """;
    private void extract(){
        if(busy||!ArgusWebPolicy.canRead(web.getUrl())){info("検索結果・アカウント画面を開いてください");return;}
        busy=true;capture.setEnabled(false);int request=++epoch;String page=web.getUrl();info("表示中の投稿を読み取り中…");
        web.evaluateJavascript(JS,raw->{
            if(isFinishing()||isDestroyed()||request!=epoch)return;
            busy=false;capture.setEnabled(ArgusWebPolicy.canRead(web.getUrl()));
            if(!page.equals(web.getUrl())){info("ページが変わりました。再度実行してください");return;}
            try {
                Object decoded=new JSONTokener(raw).nextValue();
                if(!(decoded instanceof String))throw new JSONException("invalid result");
                JSONArray rows=new JSONArray((String)decoded);
                if(rows.length()==0){info("0件：表示された投稿がない、ログイン待ち、または画面仕様変更");return;}
                info("取得成功："+rows.length()+"件（表示中のみ）");preview(rows);
            }catch(Exception e){info("投稿の解析に失敗しました");}
        });
    }
    private String format(JSONObject o){
        return o.optString("url")+"\n@"+o.optString("author")+"\n"+o.optString("posted")+"\n"+o.optString("text")+"\n"+o.optString("reply")+"  "+o.optString("repost")+"  "+o.optString("like");
    }
    private void preview(JSONArray rows){
        StringBuilder b=new StringBuilder();for(int i=0;i<rows.length();i++){JSONObject o=rows.optJSONObject(i);if(o!=null)b.append(format(o)).append("\n\n────────\n\n");}
        ScrollView scroll=new ScrollView(this);TextView t=new TextView(this);t.setPadding(dp(16),dp(12),dp(16),dp(12));t.setText(b.toString());t.setTextIsSelectable(true);scroll.addView(t);
        new AlertDialog.Builder(this).setTitle("取得結果 · "+rows.length()+"件").setView(scroll)
            .setMessage("表示中の投稿です。公開投稿であることを確認し、必要な場合のみ保存してください。")
            .setNegativeButton("閉じる",null).setPositiveButton("保存",(d,w)->{
                int n=0;for(int i=0;i<rows.length();i++){JSONObject o=rows.optJSONObject(i);if(o!=null&&archive.save("web",format(o),System.currentTimeMillis()))n++;}
                info("取得："+rows.length()+"件 / 新規保存："+n+"件");
            }).show();
    }
    private void menu(){
        new AlertDialog.Builder(this).setTitle("ARGUS · 接続設定").setItems(new String[]{"再読み込み","ログイン情報を消去"},(d,i)->{
            if(i==0){web.reload();return;}
            new AlertDialog.Builder(this).setMessage("ARGUS専用のXログインセッションを削除します。保存した投稿は残ります。").setNegativeButton("取消",null).setPositiveButton("削除",(dd,ww)->{web.stopLoading();CookieManager.getInstance().removeAllCookies(done->{CookieManager.getInstance().flush();WebStorage.getInstance().deleteAllData();web.clearCache(true);web.clearHistory();load("https://x.com/i/flow/login");});}).show();
        }).show();
    }
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);if(web!=null)web.saveState(state);}
    @Override public void onBackPressed(){if(web!=null&&web.canGoBack())web.goBack();else super.onBackPressed();}
    @Override protected void onDestroy(){epoch++;if(web!=null){web.stopLoading();web.destroy();web=null;}if(archive!=null)archive.close();super.onDestroy();}
}
