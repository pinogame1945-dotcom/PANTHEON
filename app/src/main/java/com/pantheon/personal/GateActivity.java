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
    private boolean foreground, autoOpen=true, clicked, probing;
    private int probeGeneration, attempts;
    private final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
    // Only inspect public DOM structure. Never read QR contents, credentials or storage.
    private static final String CARD_PROBE = """
        (function(allowClick) {
          if (location.origin !== 'https://mypage.fitplace.jp' || location.pathname !== '/') return 'outside';
          const visible = e => !!e && e.getClientRects().length > 0 &&
            getComputedStyle(e).visibility === 'visible' && getComputedStyle(e).display !== 'none';
          const modals = Array.from(document.querySelectorAll('.m_modal')).filter(visible);
          const card = modals.find(m => visible(m.querySelector('.qr-container > img')));
          const styleId = 'pantheon-card-presentation';
          let style = document.getElementById(styleId);
          if (card) {
            if (!style) {
              style = document.createElement('style');
              style.id = styleId;
              style.textContent = 'div.l_root_container > header.header:not(:has(.m_modal)),div.l_root_container > nav.bottom-navigation:not(:has(.m_modal)){visibility:hidden!important;}';
              document.head.appendChild(style);
            }
            return 'card';
          }
          if (style) style.remove();
          if (modals.length) return 'other-modal';
          if (allowClick) {
            const button = document.querySelector('button[data-testid="footer-button-qr"]');
            if (visible(button) && !button.disabled && button.getAttribute('aria-disabled') !== 'true') {
              button.click();
              return 'clicked';
            }
          }
          return 'waiting';
        })
        """;
    private static final String CLEAR_PRESENTATION = """
        (function(){if(location.origin==='https://mypage.fitplace.jp'){
          const s=document.getElementById('pantheon-card-presentation');if(s)s.remove();
        }})()
        """;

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
        focus.setText("会員証を表示");
        focus.setOnClickListener(v -> { if(focused) stopCardMode(); else openCard(); });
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
                cancelProbe();
                if(focused)setFocused(false);
                failed = false;
                status.setText("FIT PLACE 公式マイページ · 読み込み中");
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (!failed && allowed(Uri.parse(url))) {
                    status.setText("FIT PLACE 公式マイページ");
                    if(autoOpen && foreground && isCardHome()) startProbe();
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

    private boolean isCardHome(){
        if(web==null||web.getUrl()==null)return false;
        Uri uri=Uri.parse(web.getUrl());
        return allowed(uri)&&"/".equals(uri.getPath());
    }
    private void openCard(){
        autoOpen=true;
        if(isCardHome()&&!failed)startProbe();
        else web.loadUrl(HOME);
    }
    private void cancelProbe(){
        probeGeneration++;probing=false;
        handler.removeCallbacksAndMessages(null);
    }
    private void startProbe(){
        if(probing)return;
        cancelProbe();probing=true;clicked=false;attempts=0;
        int generation=probeGeneration;
        probe(generation);
    }
    private void probe(int generation){
        if(generation!=probeGeneration)return;
        if(!foreground||failed||!isCardHome()){cancelProbe();return;}
        final boolean allowClick=autoOpen&&!clicked&&!focused;
        web.evaluateJavascript(CARD_PROBE+"("+allowClick+")", result->{
            if(generation!=probeGeneration||!foreground||web==null)return;
            if("\"card\"".equals(result)){
                autoOpen=false;
                if(!focused)setFocused(true);
                status.setText("公式会員証 · 表示中");
            }else if(focused){
                autoOpen=false;setFocused(false);cancelProbe();
                status.setText("FIT PLACE 公式マイページ");return;
            }else if("\"clicked\"".equals(result)){
                clicked=true;
                status.setText("公式会員証 · 読み込み中");
            }else if(("\"other-modal\"".equals(result)&&!clicked)||"\"outside\"".equals(result)){
                autoOpen=false;cancelProbe();
                status.setText("公式画面をご確認ください");return;
            }
            if(!focused&&++attempts>=24){
                autoOpen=false;cancelProbe();
                status.setText("会員証を自動表示できませんでした。ログイン後、会員証を表示してください。");return;
            }
            handler.postDelayed(()->probe(generation),500);
        });
    }
    private void stopCardMode(){
        autoOpen=false;cancelProbe();
        if(isCardHome())web.evaluateJavascript(CLEAR_PRESENTATION,null);
        if(focused)setFocused(false);
        status.setText("FIT PLACE 公式マイページ");
    }
    /** Keep the official modal, including all warnings, expiry and refresh controls, intact. */
    private void setFocused(boolean enabled) {
        focused=enabled;
        tabs.setVisibility(enabled?View.GONE:View.VISIBLE);
        focus.setText(enabled?"通常表示に戻す":"会員証を表示");
        WindowManager.LayoutParams attrs=getWindow().getAttributes();
        attrs.screenBrightness=enabled?0.85f:normalBrightness;
        getWindow().setAttributes(attrs);
        if(enabled){
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        }else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private int dp(float value) { return PantheonHeader.dp(this, value); }
    private void blocked() {
        failed = true;
        stopCardMode();
        status.setText("別サイトへの遷移を停止しました。必要ならメニューからブラウザで開いてください。");
    }
    private void showError() {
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
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    stopCardMode();autoOpen=true;
                    if (allowed(Uri.parse(web.getUrl() == null ? "" : web.getUrl()))) web.reload();
                    else web.loadUrl(HOME);
                    return true;
                case 2: stopCardMode();web.loadUrl(HOME); return true;
                case 3:
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(HOME))); }
                    catch (RuntimeException e) { Toast.makeText(this, "ブラウザを開けません", Toast.LENGTH_SHORT).show(); }
                    return true;
                case 4: startActivity(new Intent(this, GateCongestionActivity.class)); return true;
                case 5: startActivity(new Intent(this, GatePreviewActivity.class)); return true;
                default: return false;
            }
        });
        popup.show();
    }
    @Override public void onBackPressed() {
        if (focused) { stopCardMode(); return; }
        if (web != null && web.canGoBack()) web.goBack();
        else finish();
    }
    @Override protected void onResume() {
        super.onResume();
        foreground=true;
        if (web != null) web.onResume();
        if(autoOpen&&!failed&&isCardHome())startProbe();
    }
    @Override protected void onPause() {
        foreground=false;
        boolean reopen=focused||autoOpen;
        stopCardMode();
        autoOpen=reopen;
        if (web != null) web.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }
    @Override protected void onDestroy() {
        foreground=false;cancelProbe();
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
