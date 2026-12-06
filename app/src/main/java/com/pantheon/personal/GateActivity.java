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
    private final android.os.Handler qrHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private int qrGeneration, qrAttempts;
    private boolean resumed, pageReady, autoPending=true, opening, clicked;
    private static final int QR_ATTEMPTS=24;
    // Only public, user-visible controls on the official top-level member page.
    // The QR image, URL, contents, timers and account data are never read.
    private static final String QR_SCRIPT = """
        (function(action){
          if(location.origin!=='https://mypage.fitplace.jp')return 'outside';
          const marker='data-pantheon-qr-focus';
          const styleId='pantheon-qr-focus-style';
          function restore(){
            document.querySelectorAll('['+marker+']').forEach(e=>e.removeAttribute(marker));
            const style=document.getElementById(styleId);if(style)style.remove();
          }
          if(action==='restore'){restore();return 'restored';}
          if(location.pathname!=='/'){restore();return 'outside';}
          function visible(e){
            if(!e||!e.isConnected||!e.getClientRects().length)return false;
            const r=e.getBoundingClientRect(),s=getComputedStyle(e);
            return r.width>0&&r.height>0&&r.bottom>0&&r.right>0&&
              r.top<innerHeight&&r.left<innerWidth&&s.visibility==='visible'&&
              s.display!=='none'&&s.opacity!=='0';
          }
          const modal=Array.from(document.querySelectorAll('.m_modal')).find(m=>
            visible(m)&&visible(m.querySelector('.qr-container > img')));
          if(modal){
            // Only cover the background when the original modal already spans the viewport.
            // Never hide siblings, error banners, buttons, or any modal children.
            const r=modal.getBoundingClientRect();
            if(r.left<=1&&r.top<=1&&r.right>=innerWidth-1&&r.bottom>=innerHeight-1){
              if(modal.hasAttribute(marker)&&document.getElementById(styleId))return 'visible';
              restore();
              const style=document.createElement('style');style.id=styleId;
              style.textContent='.m_modal[data-pantheon-qr-focus="1"]{background-color:#102c60!important;}';
              (document.head||document.documentElement).appendChild(style);
              modal.setAttribute(marker,'1');
            }else restore();
            return 'visible';
          }
          restore();
          if(action==='open'){
            // Do not open a QR over any existing official modal or dialog.
            if(Array.from(document.querySelectorAll('.m_modal,[role="dialog"]')).some(visible))return 'blocked';
            const b=document.querySelector('button[data-testid="footer-button-qr"]');
            if(visible(b)&&!b.disabled&&b.getAttribute('aria-disabled')!=='true'){
              b.click();return 'clicked';
            }
          }
          return 'waiting';
        })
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
        focus.setText("会員証を開く");
        focus.setOnClickListener(v -> { if(focused||opening)leaveQr();else beginQr(); });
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
                pageReady=false;
                cancelQr(false);
                failed = false;
                status.setText("FIT PLACE 公式マイページ · 読み込み中");
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (!failed && allowed(Uri.parse(url))) {
                    pageReady=true;
                    status.setText("FIT PLACE 公式マイページ");
                    maybeAutoOpen();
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

    /** Native focus only; the official modal and its update logic stay intact. */
    private void setFocused(boolean enabled) {
        focused=enabled;
        tabs.setVisibility(enabled?View.GONE:View.VISIBLE);
        focus.setText(enabled?"通常表示に戻す":"会員証を開く");
        WindowManager.LayoutParams attrs=getWindow().getAttributes();
        attrs.screenBrightness=enabled?0.85f:normalBrightness;
        getWindow().setAttributes(attrs);
        if(enabled){
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            status.setText("公式会員証 · 有効期限・更新は公式ページに従います");
        }else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private boolean homePage(){
        if(web==null||web.getUrl()==null)return false;
        Uri u=Uri.parse(web.getUrl());
        return allowed(u)&&"/".equals(u.getPath());
    }
    private void maybeAutoOpen(){
        if(autoPending&&resumed&&pageReady&&!failed&&homePage()&&!opening&&!focused){
            autoPending=false;
            beginQr();
        }
    }
    private void beginQr(){
        if(!resumed||failed||web==null)return;
        if(!homePage()){
            status.setText("公式ページでログインし、マイページを開いてください。");return;
        }
        if(!pageReady){autoPending=true;return;}
        autoPending=false;
        cancelQr(false);
        opening=true;clicked=false;qrAttempts=0;
        focus.setText("会員証を開いています · 中止");
        status.setText("公式会員証を確認中…");
        pollQr(qrGeneration);
    }
    private void pollQr(int generation){
        if(generation!=qrGeneration||!resumed||failed)return;
        if(!homePage()){leaveQr();return;}
        if(!opening&&!focused)return;
        String action=opening&&!clicked?"open":"inspect";
        web.evaluateJavascript(QR_SCRIPT+"("+org.json.JSONObject.quote(action)+")",result->{
            if(generation!=qrGeneration||!resumed||web==null||failed)return;
            if(!homePage()){leaveQr();return;}
            if("\"visible\"".equals(result)){
                opening=false;
                if(!focused)setFocused(true);
                qrHandler.postDelayed(()->pollQr(generation),1000);
                return;
            }
            if(focused){leaveQr();return;}
            if("\"clicked\"".equals(result))clicked=true;
            if("\"blocked\"".equals(result)||"\"outside\"".equals(result)||++qrAttempts>=QR_ATTEMPTS){
                leaveQr();
                status.setText("会員証の自動表示ができません。公式ページでログイン・確認してください。");
                return;
            }
            qrHandler.postDelayed(()->pollQr(generation),500);
        });
    }
    private void cancelQr(boolean restore){
        ++qrGeneration;qrHandler.removeCallbacksAndMessages(null);
        opening=false;clicked=false;
        if(focused)setFocused(false);
        else if(focus!=null)focus.setText("会員証を開く");
        if(restore&&web!=null&&web.getUrl()!=null&&allowed(Uri.parse(web.getUrl())))
            web.evaluateJavascript(QR_SCRIPT+"(\"restore\")",null);
    }
    private void leaveQr(){
        autoPending=false;cancelQr(true);
        if(!failed)status.setText("FIT PLACE 公式マイページ");
    }
    private int dp(float value) { return PantheonHeader.dp(this, value); }
    private void blocked() {
        failed = true;
        cancelQr(true);
        status.setText("別サイトへの遷移を停止しました。必要ならメニューからブラウザで開いてください。");
    }
    private void showError() {
        failed = true;
        cancelQr(true);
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
                    leaveQr();autoPending=true;
                    if (allowed(Uri.parse(web.getUrl() == null ? "" : web.getUrl()))) web.reload();
                    else web.loadUrl(HOME);
                    return true;
                case 2: leaveQr();web.loadUrl(HOME); return true;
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
        if (focused||opening) { leaveQr(); return; }
        if (web != null && web.canGoBack()) web.goBack();
        else finish();
    }
    @Override protected void onResume() {
        super.onResume();
        resumed=true;
        if (web != null) web.onResume();
        maybeAutoOpen();
    }
    @Override protected void onPause() {
        resumed=false;
        cancelQr(true);
        if (web != null) web.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }
    @Override protected void onDestroy() {
        resumed=false;cancelQr(false);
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
