package com.pantheon.personal;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.util.concurrent.*;

/** Dashboard: the official live QR modal and independent native congestion cards. */
public final class GateActivity extends Activity {
    private static final String HOME="https://mypage.fitplace.jp/";
    private WebView web;
    private FrameLayout cardFrame,browserFrame,cover;
    private ScrollView dashboard;
    private LinearLayout cards;
    private TextView qrStatus,congestionStatus,coverText;
    private Button qrRefresh,congestionRefresh;
    private boolean foreground,browserMode,failed,qrInFlight,qrClicked,qrSeen,busy,destroyed;
    private int qrEpoch,qrChecks;
    private static final int MAX_QR_CHECKS=48;
    private final Handler qrHandler=new Handler(android.os.Looper.getMainLooper());
    private final Runnable qrTick=this::probeQr;
    private final Runnable qrTimeout=()->{if(!destroyed&&!browserMode&&!qrSeen)showError("会員証の読み込みがタイムアウトしました");};
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private String trace="";
    // Presentation only; no QR content or credential extraction. Keep every official modal child.
    private static final String QR_PROBE = """
        (function(allowClick){
          if(location.origin!=='https://mypage.fitplace.jp')return 'foreign';
          const visible=e=>{if(!e||!e.isConnected||!e.getClientRects().length)return false;
            const r=e.getBoundingClientRect(),s=getComputedStyle(e);
            return r.width>0&&r.height>0&&s.visibility==='visible'&&s.display!=='none';};
          const modals=Array.from(document.querySelectorAll('.m_modal')).filter(visible);
          const matches=modals.filter(m=>Array.from(m.querySelectorAll('.qr-container > img')).some(visible));
          if(matches.length===1&&modals.length===1){
            const m=matches[0];
            if(!document.getElementById('pantheon-qr-style')){
              const style=document.createElement('style');style.id='pantheon-qr-style';
              style.textContent='.m_modal.pantheon-qr-focus { position:fixed!important;inset:0!important;width:100%!important;height:100%!important;max-width:none!important;max-height:none!important;margin:0!important;background:#fff!important;overflow:auto!important;z-index:2147483646!important; }';
              document.head.appendChild(style);
            }
            m.classList.add('pantheon-qr-focus');
            const r=m.getBoundingClientRect();
            return r.left<=1&&r.top<=1&&r.right>=innerWidth-1&&r.bottom>=innerHeight-1?'qr':'layout';
          }
          document.querySelectorAll('.pantheon-qr-focus').forEach(m=>m.classList.remove('pantheon-qr-focus'));
          if(modals.length)return 'modal';
          const buttons=Array.from(document.querySelectorAll('button[data-testid="footer-button-qr"]')).filter(visible);
          if(allowClick&&buttons.length===1&&!buttons[0].disabled&&buttons[0].getAttribute('aria-disabled')!=='true'){
            buttons[0].click();return 'clicked';
          }
          return 'waiting';
        })
        """;
    private static final String QR_CLEANUP = "(function(){if(location.origin!=='https://mypage.fitplace.jp')return;document.querySelectorAll('.pantheon-qr-focus').forEach(m=>m.classList.remove('pantheon-qr-focus'));const s=document.getElementById('pantheon-qr-style');if(s)s.remove();})()";
    static boolean allowed(Uri uri){
        return uri!=null&&"https".equalsIgnoreCase(uri.getScheme())&&"mypage.fitplace.jp".equalsIgnoreCase(uri.getHost())
            &&uri.getUserInfo()==null&&(uri.getPort()==-1||uri.getPort()==443);
    }
    private int dp(float n){return PantheonHeader.dp(this,n);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        int color=getIntent().getBooleanExtra("dawn",false)?0xff343054:0xff102c60;
        getWindow().setStatusBarColor(color);getWindow().setNavigationBarColor(color);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(color);
        root.addView(PantheonHeader.create(this,"GATE",0xfff7f8ff,this::onBackPressed,"⋮",this::menu),new LinearLayout.LayoutParams(-1,dp(56)));
        FrameLayout content=new FrameLayout(this);root.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        dashboard=new ScrollView(this);dashboard.setFillViewport(true);content.addView(dashboard,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(14),dp(8),dp(14),dp(24));dashboard.addView(body);
        qrRefresh=section(body,"会員証","更新",this::reloadQr);
        qrStatus=text(body,"公式会員証を読み込み中…",12,0xffc6d2e7);
        cardFrame=new FrameLayout(this);cardFrame.setBackgroundColor(0xffffffff);
        int height=Math.max(dp(360),Math.min(dp(480),getResources().getDisplayMetrics().heightPixels-dp(180)));
        body.addView(cardFrame,new LinearLayout.LayoutParams(-1,height));
        web=new WebView(this);web.setBackgroundColor(0xffffffff);web.setSaveEnabled(false);
        cardFrame.addView(web,new FrameLayout.LayoutParams(-1,-1));
        cover=new FrameLayout(this);cover.setBackgroundColor(0xff1a3768);cover.setClickable(true);
        LinearLayout message=new LinearLayout(this);message.setOrientation(1);message.setGravity(Gravity.CENTER);message.setPadding(dp(16),dp(12),dp(16),dp(12));
        coverText=text(message,"公式会員証を取得しています",16,0xfff7f8ff);coverText.setGravity(Gravity.CENTER);
        TextView hint=text(message,"ログイン・公式ページは右上の ⋮ から",12,0xffc6d2e7);hint.setGravity(Gravity.CENTER);
        cardFrame.addView(cover,new FrameLayout.LayoutParams(-1,-1));cover.addView(message,new FrameLayout.LayoutParams(-1,-1));
        congestionRefresh=section(body,"混雑状況","更新",this::refreshCongestion);
        congestionStatus=text(body,"未取得",12,0xffc6d2e7);
        cards=new LinearLayout(this);cards.setOrientation(1);body.addView(cards);
        Button stats=new Button(this);stats.setText("混雑統計");stats.setOnClickListener(v->startActivity(new Intent(this,GateStatsActivity.class)));body.addView(stats);
        browserFrame=new FrameLayout(this);browserFrame.setVisibility(View.GONE);content.addView(browserFrame,new FrameLayout.LayoutParams(-1,-1));

        WebSettings settings=web.getSettings();
        settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);settings.setDisplayZoomControls(false);settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);settings.setJavaScriptCanOpenWindowsAutomatically(false);settings.setSafeBrowsingEnabled(true);
        CookieManager cookies=CookieManager.getInstance();cookies.setAcceptCookie(true);cookies.setAcceptThirdPartyCookies(web, false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
                if(!request.isForMainFrame())return false;
                if(allowed(request.getUrl()))return false;
                showError("別サイトへの遷移を停止しました");return true;
            }
            @Override public void onPageStarted(WebView view,String url,android.graphics.Bitmap icon){
                if(!allowed(Uri.parse(url))){view.stopLoading();showError("別サイトへの遷移を停止しました");return;}
                cancelQrProbe();qrClicked=false;qrSeen=false;qrChecks=0;failed=false;
                if(!browserMode){hideQr("公式会員証を読み込み中…");qrRefresh.setEnabled(false);armTimeout();}
            }
            @Override public void onPageFinished(WebView view,String url){
                CookieManager.getInstance().flush();
                if(!failed&&!browserMode&&allowed(Uri.parse(url)))scheduleQr(250);
            }
            @Override public void onReceivedError(WebView view,WebResourceRequest request,WebResourceError error){if(request.isForMainFrame())showError("公式ページを読み込めません");}
            @Override public void onReceivedHttpError(WebView view,WebResourceRequest request,WebResourceResponse response){if(request.isForMainFrame())showError("公式ページを読み込めません");}
            @Override public void onReceivedSslError(WebView view,SslErrorHandler handler,android.net.http.SslError error){handler.cancel();showError("安全な通信を確立できません");}
        });
        setContentView(root);reloadQr();
    }
    private Button section(LinearLayout body,String title,String action,Runnable callback){
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(0,dp(8),0,0);
        TextView label=new TextView(this);label.setText(title);label.setTextSize(20);label.setTextColor(0xfff7f8ff);label.setTypeface(null,android.graphics.Typeface.BOLD);
        bar.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        Button b=new Button(this);b.setText(action);b.setOnClickListener(v->callback.run());bar.addView(b,new LinearLayout.LayoutParams(-2,-2));body.addView(bar);return b;
    }
    private TextView text(LinearLayout p,String v,int size,int color){TextView t=new TextView(this);t.setText(v);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(4),0,dp(4));p.addView(t);return t;}
    private boolean officialPage(){return web!=null&&allowed(Uri.parse(web.getUrl()==null?"":web.getUrl()));}
    private void cancelQrProbe(){qrEpoch++;qrInFlight=false;qrHandler.removeCallbacks(qrTick);qrHandler.removeCallbacks(qrTimeout);}
    private void armTimeout(){qrHandler.removeCallbacks(qrTimeout);qrHandler.postDelayed(qrTimeout,20000);}
    private void scheduleQr(long delay){qrHandler.removeCallbacks(qrTick);if(foreground&&!browserMode&&!failed&&web!=null)qrHandler.postDelayed(qrTick,delay);}
    private void hideQr(String message){qrSeen=false;coverText.setText(message);qrStatus.setText(message);cover.setVisibility(View.VISIBLE);qrRefresh.setEnabled(true);}
    private void reloadQr(){
        if(browserMode){exitBrowser();return;}
        cancelQrProbe();qrClicked=false;qrChecks=0;failed=false;
        hideQr("公式会員証を更新中…");qrRefresh.setEnabled(false);
        web.stopLoading();web.loadUrl(HOME);
        armTimeout();
    }
    private void probeQr(){
        if(!foreground||browserMode||failed||qrInFlight||!officialPage())return;
        qrInFlight=true;int epoch=qrEpoch;
        boolean allowClick=!qrClicked&&!qrSeen;
        web.evaluateJavascript(QR_PROBE+"("+allowClick+")",value->{
            if(epoch!=qrEpoch)return;qrInFlight=false;
            if(!foreground||browserMode||failed||!officialPage())return;
            if("\"qr\"".equals(value)){
                qrSeen=true;qrHandler.removeCallbacks(qrTimeout);cover.setVisibility(View.GONE);qrStatus.setText("公式会員証 · 有効期限は公式表示を確認");qrRefresh.setEnabled(true);scheduleQr(1000);
            }else if(qrSeen||"\"layout\"".equals(value)){
                showError("会員証が閉じたか、公式画面の確認が必要です。更新してください。");
            }else{
                if("\"clicked\"".equals(value))qrClicked=true;
                if(++qrChecks<MAX_QR_CHECKS)scheduleQr(350);
                else showError("会員証を取得できません。ブラウザモードでログイン・公式画面を確認してください。");
            }
        });
    }
    private void showError(String message){
        failed=true;cancelQrProbe();
        if(!browserMode)hideQr(message);else Toast.makeText(this,message,Toast.LENGTH_LONG).show();
    }
    private void enterBrowser(){
        if(browserMode)return;
        cancelQrProbe();browserMode=true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(officialPage())web.evaluateJavascript(QR_CLEANUP,null);
        cardFrame.removeView(web);browserFrame.addView(web,new FrameLayout.LayoutParams(-1,-1));
        dashboard.setVisibility(View.GONE);browserFrame.setVisibility(View.VISIBLE);
        if(failed)web.loadUrl(HOME);
    }
    private void exitBrowser(){
        if(!browserMode)return;
        browserMode=false;browserFrame.removeView(web);cardFrame.addView(web,0,new FrameLayout.LayoutParams(-1,-1));
        hideQr("公式会員証を読み込み中…");dashboard.setVisibility(View.VISIBLE);browserFrame.setVisibility(View.GONE);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);reloadQr();
    }
    private void refreshCongestion(){
        if(busy||destroyed)return;
        if(!GateRepository.saved(this)){cards.removeAllViews();congestionStatus.setText("⋮ → 混雑情報ログイン");return;}
        busy=true;congestionRefresh.setEnabled(false);congestionStatus.setText("取得中…");
        worker.execute(()->{GateRepository.Result result=GateRepository.refresh(getApplicationContext());runOnUiThread(()->{
            if(destroyed)return;busy=false;congestionRefresh.setEnabled(true);trace=result.message+"\n"+result.trace;
            congestionStatus.setText(result.message);cards.removeAllViews();
            if(result.data!=null)renderCards(result.data);
            else if(!result.saved)congestionStatus.setText(result.message+" · ⋮ → 混雑情報ログイン");
        });});
    }
    private android.graphics.drawable.GradientDrawable surface(int color,int radius){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private static int level(String c){switch(c){case "空いています":return 0;case "やや空いています":return 1;case "やや混んでいます":return 2;case "混んでいます":return 3;default:return -1;}}
    private void renderCards(JSONObject response){
        JSONArray rows=response.optJSONArray("stores");if(rows==null||rows.length()==0){text(cards,"表示できる混雑データがありません",14,0xfff7f8ff);return;}
        long captured=response.optLong("captured_at_ms");if(captured>0)text(cards,"取得 "+new java.text.SimpleDateFormat("MM/dd HH:mm:ss",java.util.Locale.JAPAN).format(new java.util.Date(captured)),12,0xffc6d2e7);
        int[] colors={0xff43c997,0xff8fd16a,0xffffbd64,0xffff7979};
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);if(row==null)continue;
            LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setPadding(dp(16),dp(10),dp(16),dp(10));card.setBackground(surface(0xff1a3768,16));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(4),0,dp(6));cards.addView(card,lp);
            text(card,row.optString("store","店舗名不明"),18,0xfff7f8ff).setTypeface(null,android.graphics.Typeface.BOLD);
            String condition=row.optString("condition","不明");int l=level(condition);int accent=l<0?0xffb5c4de:colors[l];
            LinearLayout metric=new LinearLayout(this);metric.setGravity(Gravity.CENTER_VERTICAL);
            TextView count=new TextView(this);count.setText((row.isNull("count")?"—":row.optString("count","—"))+" 人");count.setTextSize(32);count.setTextColor(0xfff7f8ff);count.setTypeface(null,android.graphics.Typeface.BOLD);metric.addView(count,new LinearLayout.LayoutParams(0,-2,1));
            TextView label=new TextView(this);label.setText(condition);label.setTextColor(accent);label.setTextSize(15);metric.addView(label);card.addView(metric);
            LinearLayout scale=new LinearLayout(this);for(int k=0;k<4;k++){View seg=new View(this);seg.setBackground(surface(k==l?accent:0xff41577c,4));LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,dp(7),1);sp.setMargins(k==0?0:dp(3),dp(5),0,dp(4));scale.addView(seg,sp);}card.addView(scale);
            text(card,"公式更新: "+(row.isNull("sync_at")?"不明":row.optString("sync_at","不明")),12,0xffc6d2e7);
        }
    }
    private void menu(View anchor){
        PopupMenu popup=new PopupMenu(this,anchor);
        popup.getMenu().add(0,1,0,browserMode?"会員証モード":"ブラウザモード");
        popup.getMenu().add(0,2,1,"混雑情報ログイン・設定");
        popup.getMenu().add(0,3,2,"混雑統計");
        popup.getMenu().add(0,4,3,"診断をコピー");
        popup.getMenu().add(0,5,4,"旧混雑取得実験");
        popup.getMenu().add(0,6,5,"旧公式UI実験");
        popup.setOnMenuItemClickListener(item->{switch(item.getItemId()){
            case 1:if(browserMode)exitBrowser();else enterBrowser();return true;
            case 2:startActivity(new Intent(this,GateApiActivity.class));return true;
            case 3:startActivity(new Intent(this,GateStatsActivity.class));return true;
            case 4:((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("GATE 診断",trace));return true;
            case 5:startActivity(new Intent(this,GateCongestionActivity.class));return true;
            case 6:startActivity(new Intent(this,GatePreviewActivity.class));return true;
            default:return false;
        }});popup.show();
    }
    @Override public void onBackPressed(){if(browserMode){exitBrowser();return;}finish();}
    @Override protected void onResume(){super.onResume();foreground=true;if(web!=null)web.onResume();if(!browserMode&&!failed){if(!qrSeen)armTimeout();scheduleQr(250);}refreshCongestion();}
    @Override protected void onPause(){foreground=false;cancelQrProbe();if(!browserMode){cover.setVisibility(View.VISIBLE);coverText.setText("公式会員証を確認中…");qrChecks=0;}if(web!=null)web.onPause();CookieManager.getInstance().flush();super.onPause();}
    @Override protected void onDestroy(){destroyed=true;foreground=false;cancelQrProbe();qrHandler.removeCallbacksAndMessages(null);worker.shutdown();if(web!=null){web.stopLoading();if(web.getParent() instanceof ViewGroup)((ViewGroup)web.getParent()).removeView(web);web.destroy();web=null;}super.onDestroy();}
}
