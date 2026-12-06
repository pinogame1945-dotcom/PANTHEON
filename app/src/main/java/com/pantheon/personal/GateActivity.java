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
    private boolean failed;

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
        root.addView(PantheonHeader.create(this, "GATE · 実験", 0xfff7f8ff,
                this::finish, "⋮", this::menu), new LinearLayout.LayoutParams(-1, dp(56)));
        LinearLayout tabs = new LinearLayout(this);
        android.widget.Button member = new android.widget.Button(this);
        member.setText("入退館"); member.setEnabled(false);
        android.widget.Button preview = new android.widget.Button(this);
        preview.setText("公式UI実験");
        preview.setOnClickListener(v -> startActivity(new Intent(this, GatePreviewActivity.class)));
        tabs.addView(member, new LinearLayout.LayoutParams(0, dp(48), 1));
        tabs.addView(preview, new LinearLayout.LayoutParams(0, dp(48), 1));
        android.widget.Button congestion = new android.widget.Button(this);
        congestion.setText("混雑取得");
        congestion.setOnClickListener(v -> startActivity(new Intent(this, GateCongestionActivity.class)));
        tabs.addView(congestion, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(tabs);
        android.widget.Button api = new android.widget.Button(this);
        api.setText("API接続実験");
        api.setOnClickListener(v -> startActivity(new Intent(this, GateApiActivity.class)));
        root.addView(api, new LinearLayout.LayoutParams(-1, dp(44)));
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
                failed = false;
                status.setText("FIT PLACE 公式マイページ · 読み込み中");
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (!failed && allowed(Uri.parse(url))) status.setText("FIT PLACE 公式マイページ");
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
        web.loadUrl(HOME);
    }

    private int dp(float value) { return PantheonHeader.dp(this, value); }
    private void blocked() {
        failed = true;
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
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    if (allowed(Uri.parse(web.getUrl() == null ? "" : web.getUrl()))) web.reload();
                    else web.loadUrl(HOME);
                    return true;
                case 2: web.loadUrl(HOME); return true;
                case 3:
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(HOME))); }
                    catch (RuntimeException e) { Toast.makeText(this, "ブラウザを開けません", Toast.LENGTH_SHORT).show(); }
                    return true;
                default: return false;
            }
        });
        popup.show();
    }
    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else finish();
    }
    @Override protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }
    @Override protected void onPause() {
        if (web != null) web.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }
    @Override protected void onDestroy() {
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
