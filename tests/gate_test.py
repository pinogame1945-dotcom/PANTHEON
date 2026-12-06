from pathlib import Path
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1] / "app/src/main"
src = root / "java/com/pantheon/personal"
gate = (src / "GateActivity.java").read_text()
main = (src / "MainActivity.java").read_text()
ns = "{http://schemas.android.com/apk/res/android}"
app = ET.parse(root / "AndroidManifest.xml").find("application")
assert any(e.get(ns+"name") == ".GateActivity" and e.get(ns+"exported") == "false"
           for e in app.findall("activity"))
assert main.count("gateModule(body);") == 2
assert "GateActivity.class" in main
for required in ['https://mypage.fitplace.jp/', 'setDomStorageEnabled(true)',
                 'setAcceptThirdPartyCookies(web, false)', 'handler.cancel()',
                 'MIXED_CONTENT_NEVER_ALLOW', 'setAllowFileAccess(false)',
                 'setAllowContentAccess(false)', 'CookieManager.getInstance().flush()',
                 'FLAG_SECURE', 'request.isForMainFrame()', 'view.stopLoading()']:
    assert required in gate, required
for forbidden in ['addJavascriptInterface(', 'handler.proceed(',
                  'removeAllCookies(', 'clearHistory(', 'setWebContentsDebuggingEnabled(true)']:
    assert forbidden not in gate, forbidden
print("GATE navigation, manifest and WebView configuration PASS")

for required in ["if(focused||opening)leaveQr()", "FLAG_KEEP_SCREEN_ON", "setBuiltInZoomControls(true)", "attrs.screenBrightness=enabled?0.85f:normalBrightness", "if(focused)setFocused(false)", "GateApiActivity.class"]:
    assert required in gate, required

for required in ["QR_ATTEMPTS=24", "maybeAutoOpen()", "if(!homePage()){leaveQr();return;}", "opening&&!clicked?", "cancelQr(true)", "pageReady", "footer-button-qr", ".qr-container > img", "location.origin", "location.pathname", "QR_SCRIPT"]:
    assert required in gate, required
assert gate.count("web.evaluateJavascript(") == 2
for forbidden in ["localStorage", "sessionStorage", "document.cookie", "toDataURL(", "innerHTML", "outerHTML", "fetch(", ".src", "setAttribute(\"src\""]:
    assert forbidden not in gate, forbidden
print("GATE QR DOM scope and fallback configuration PASS")
