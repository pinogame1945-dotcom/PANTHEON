from pathlib import Path
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1] / "app/src/main"
src = root / "java/com/pantheon/personal"
preview = (src / "GatePreviewActivity.java").read_text()
gate = (src / "GateActivity.java").read_text()
ns = "{http://schemas.android.com/apk/res/android}"
manifest = ET.parse(root / "AndroidManifest.xml").getroot()
assert any(e.get(ns+"name") == "jp.fitplace.app" for e in manifest.findall("queries/package"))
assert any(e.get(ns+"name") == ".GatePreviewActivity" and e.get(ns+"exported") == "false"
           and e.get(ns+"process") == ":gatepreview" for e in manifest.findall("application/activity"))
assert "GatePreviewActivity.class" in gate
for required in ["getApplicationInfo", "new ZipFile(info.sourceDir)", "assets/public/",
                 "setDataDirectorySuffix", "setBlockNetworkLoads(true)", "connect-src 'self'",
                 "form-action 'none'", "setAcceptCookie(false)", "setDomStorageEnabled(false)",
                 "setAllowFileAccess(false)", "setAllowContentAccess(false)", "setGeolocationEnabled(false)", "onConsoleMessage", "localMisses", "summary(errorKinds)", "private void runStep()", "private String inventory", "summary(missingNames)", "summary(pageErrors)", "getContentHeight()", "handler.postDelayed", "newPlainText", "summary(jsLocations)", "setJavaScriptEnabled(!staticMode)", "fontWarnings", "assetKind(name)",
                 "shouldInterceptRequest", "IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS",
                 "h.cancel()"]:
    assert required in preview, required
for forbidden in ["addJavascriptInterface(", "evaluateJavascript(", "h.proceed(",
                  "api.app.fitplace.jp", "setBlockNetworkLoads(false)", "FLAG_SECURE"]:
    assert forbidden not in preview, forbidden
print("GATE preview static configuration PASS")
