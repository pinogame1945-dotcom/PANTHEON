package com.pantheon.personal;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/** GATE experiment: display the official member site without handling its credentials. */
public final class GateActivity extends Activity {
    private static final String HOME = "https://mypage.fitplace.jp/";
    private WebView web;
    private TextView status;
    private ProgressBar progress;
    private boolean failed, focused;
    private LinearLayout tabs;
    private android.widget.Button focus;
    private float normalBrightness;
    private final android.os.Handler qrHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean qrInFlight;
    private boolean foreground, autoMember = true, qrWanted = true, qrClicked, qrSeen;
    private int qrEpoch, qrChecks;
    private static final int MAX_QR_CHECKS = 48;
    private final Runnable qrTick = this::probeQr;
    // Fixed UI selectors only; no image URLs, pixels, credentials or page text leave the WebView.
    private static final String QR_PROBE = """
        (function(allowClick){
          if(location.origin!=='https://mypage.fitplace.jp')return 'foreign';
          const visible=e=>{if(!e||!e.isConnected||!e.getClientRects().length)return false;
            const r=e.getBoundingClientRect(),s=getComputedStyle(e);
            return r.width>0&&r.height>0&&s.visibility==='visible'&&s.display!=='none';};
          const modals=Array.from(document.querySelectorAll('.m_modal')).filter(visible);
          const matches=modals.filter(m=>Array.from(m.querySelectorAll('.qr-container > img')).some(visible));
          if(matches.length===1){
            const m=matches[0],r=m.getBoundingClientRect();
            // Only change the background of a confirmed full-screen QR overlay, never its contents.
            if(modals.length===1&&r.left<=1&&r.top<=1&&r.right>=innerWidth-1&&r.bottom>=innerHeight-1){
              if(!document.getElementById('pantheon-qr-style')){
                const style=document.createElement('style');style.id='pantheon-qr-style';
                style.textContent='.m_modal.pantheon-qr-focus { background-color: #fff !important; }';
                document.head.appendChild(style);
              }
              m.classList.add('pantheon-qr-focus');
            }else m.classList.remove('pantheon-qr-focus');
            return 'qr';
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

    static boolean allowed(Uri uri) {
        return uri != null && "https".equalsIgnoreCase(uri.getScheme())
                && "mypage.fitplace.jp".equalsIgnoreCase(uri.getHost())
                && uri.getUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        int color = getIntent().getBooleanExtra("dawn", false) ? 0xff343054 : 0xff102c60;
        getWindow().setStatusBarColor(color);
        getWindow().setNavigationBarColor(color);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(color);
        root.addView(PantheonHeader.create(this, "GATE · 会員証", 0xfff7f8ff,
                this::finish, "⋮", this::menu), new LinearLayout.LayoutParams(-1, dp(56)));
        tabs = new LinearLayout(this);
        android.widget.Button member = new android.widget.Button(this);
        member.setText("入退館"); member.setEnabled(false);
        android.widget.Button api = new android.widget.Button(this);
        api.setText("混雑状況");
        api.setOnClickListener(v -> startActivity(new Intent(this, GateApiActivity.class)));
        tabs.addView(member, new LinearLayout.LayoutParams(0, dp(48), 1));
        tabs.addView(api, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(tabs);
        focus = new android.widget.Button(this);
        focus.setText("通常表示に戻す");
        focus.setOnClickListener(v -> { if (qrWanted || focused) leaveQr(); else startQr(); });
        root.addView(focus, new LinearLayout.LayoutParams(-1, dp(44)));
        status = new TextView(this);
        status.setTextColor(0xffd2d9ec);
        status.setTextSize(12);
        status.setPadding(dp(16), dp(4), dp(16), dp(8));
        status.setText("FIT PLACE 公式マイページ");
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(3)));

        web = new WebView(this);
        web.setBackgroundColor(0xffffffff);
        web.setSaveEnabled(false);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSafeBrowsingEnabled(true);
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                if (allowed(request.getUrl())) return false;
                blocked();
                return true;
            }
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                if (!allowed(Uri.parse(url))) {
                    view.stopLoading();
                    blocked();
                    return;
                }
                cancelQrProbe();
                qrClicked=false;qrSeen=false;qrChecks=0;
                if(focused)setFocused(false);
                qrWanted=autoMember;
                focus.setText(qrWanted?"通常表示に戻す":"会員証を表示");
                failed = false;
                status.setText("FIT PLACE 公式マイページ · 読み込み中");
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (!failed && allowed(Uri.parse(url))) {
                    status.setText("FIT PLACE 公式マイページ");
                    if(qrWanted && foreground) scheduleQr(250);
                }
                CookieManager.getInstance().flush();
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) showError();
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame()) showError();
            }
            @Override public void onReceivedSslError(WebView view, android.webkit.SslErrorHandler handler,
                                                     android.net.http.SslError error) {
                handler.cancel();
                showError();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int value) {
                progress.setProgress(value);
                progress.setVisibility(value < 100 ? View.VISIBLE : View.INVISIBLE);
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        normalBrightness=getWindow().getAttributes().screenBrightness;
        web.loadUrl(HOME);
    }

    private void cancelQrProbe() {
        qrEpoch++;
        qrInFlight=false;
        qrHandler.removeCallbacks(qrTick);
    }
    private void scheduleQr(long delay) {
        qrHandler.removeCallbacks(qrTick);
        if(foreground && qrWanted && !failed && web!=null) qrHandler.postDelayed(qrTick,delay);
    }
    private boolean officialPage() {
        return web!=null && allowed(Uri.parse(web.getUrl()==null?"":web.getUrl()));
    }
    private void startQr() {
        cancelQrProbe();
        autoMember=true;qrWanted=true;qrClicked=false;qrSeen=false;qrChecks=0;
        if(failed){web.loadUrl(HOME);return;}
        focus.setText("通常表示に戻す");
        status.setText("公式会員証を表示中…");
        scheduleQr(0);
    }
    private void leaveQr() {
        cancelQrProbe();
        autoMember=false;qrWanted=false;qrClicked=false;qrSeen=false;
        if(officialPage())web.evaluateJavascript(QR_CLEANUP,null);
        setFocused(false);
        status.setText("FIT PLACE 公式マイページ");
    }
    private void probeQr() {
        if(!foreground||!qrWanted||failed||qrInFlight||!officialPage())return;
        qrInFlight=true;
        final int epoch=qrEpoch;
        boolean allowClick=!qrClicked&&!qrSeen;
        web.evaluateJavascript(QR_PROBE+"("+allowClick+")", value -> {
            if(epoch!=qrEpoch)return;
            qrInFlight=false;
            if(!foreground||!qrWanted||failed||!officialPage())return;
            if("\"qr\"".equals(value)){
                qrSeen=true;
                if(!focused)setFocused(true);
                status.setText("公式会員証 · 入退館");
                scheduleQr(1000);
            }else if(qrSeen){
                // Closing or replacing the official modal restores normal navigation, never reopens it.
                leaveQr();
            }else{
                if("\"clicked\"".equals(value))qrClicked=true;
                if(++qrChecks<MAX_QR_CHECKS)scheduleQr(350);
                else{
                    leaveQr();
                    status.setText("会員証を自動表示できません。ログインまたは公式QRボタンをご利用ください。");
                }
            }
        });
    }

    /** Native focus is applied only after the official QR modal is visible. */
    private void setFocused(boolean enabled) {
        focused=enabled;
        tabs.setVisibility(enabled?View.GONE:View.VISIBLE);
        focus.setText(enabled||qrWanted?"通常表示に戻す":"会員証を表示");
        WindowManager.LayoutParams attrs=getWindow().getAttributes();
        attrs.screenBrightness=enabled?0.85f:normalBrightness;
        getWindow().setAttributes(attrs);
        if(enabled){
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        }else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private int dp(float value) { return PantheonHeader.dp(this, value); }
    private void blocked() {
        leaveQr();
        failed = true;
        status.setText("別サイトへの遷移を停止しました。必要ならメニューからブラウザで開いてください。");
    }
    private void showError() {
        leaveQr();
        failed = true;
        status.setText("表示できません。メニューから再読込またはブラウザをお試しください。");
    }
    private void menu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 1, 0, "再読込");
        popup.getMenu().add(0, 2, 1, "マイページに戻る");
        popup.getMenu().add(0, 3, 2, "公式サイトをブラウザで開く");
        popup.getMenu().add(0, 4, 3, "旧混雑取得実験");
        popup.getMenu().add(0, 5, 4, "旧公式UI実験");
        popup.getMenu().add(0, 6, 5, "混雑状況");
        popup.getMenu().add(0, 7, 6, "会員証を表示");
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    startQr();
                    if (allowed(Uri.parse(web.getUrl() == null ? "" : web.getUrl()))) web.reload();
                    else web.loadUrl(HOME);
                    return true;
                case 2: leaveQr(); web.loadUrl(HOME); return true;
                case 3:
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(HOME))); }
                    catch (RuntimeException e) { Toast.makeText(this, "ブラウザを開けません", Toast.LENGTH_SHORT).show(); }
                    return true;
                case 4: startActivity(new Intent(this, GateCongestionActivity.class)); return true;
                case 5: startActivity(new Intent(this, GatePreviewActivity.class)); return true;
                case 6: startActivity(new Intent(this, GateApiActivity.class)); return true;
                case 7: startQr(); return true;
                default: return false;
            }
        });
        popup.show();
    }
    @Override public void onBackPressed() {
        if (qrWanted || focused) { leaveQr(); return; }
        if (web != null && web.canGoBack()) web.goBack();
        else finish();
    }
    @Override protected void onResume() {
        super.onResume();
        foreground=true;
        if (web != null) web.onResume();
        if(qrWanted)scheduleQr(250);
    }
    @Override protected void onPause() {
        foreground=false;
        cancelQrProbe();
        if(officialPage())web.evaluateJavascript(QR_CLEANUP,null);
        if(focused)setFocused(false);
        if (web != null) web.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }
    @Override protected void onDestroy() {
        foreground=false;
        cancelQrProbe();
        if (web != null) {
            web.stopLoading();
            if (web.getParent() instanceof android.view.ViewGroup)
                ((android.view.ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
