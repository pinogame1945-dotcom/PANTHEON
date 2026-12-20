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

for required in ["footer-button-qr", ".qr-container > img", "MAX_QR_CHECKS=48", "qrInFlight", "qrEpoch", "QR_CLEANUP", "location.origin", "qrSeen", "enterBrowser()", "exitBrowser()", "reloadQr()", "refreshCongestion()", "cover.setVisibility(View.GONE)", "GateStatsActivity.class", "getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE)"]:
    assert required in gate, required
assert gate.count("evaluateJavascript(") == 2
for forbidden in ["screenBrightness", "FLAG_KEEP_SCREEN_ON", "document.cookie", "localStorage", "toDataURL"]:
    assert forbidden not in gate, forbidden

shortcuts=(src/"ModuleShortcuts.java").read_text()
assert "ModuleShortcuts.show(this,dawn)" in main
for target in ["MainActivity","MemoriaActivity","MimirActivity","ClipboardActivity","NotificationActivity","MonitorActivity","ChronosActivity","AtlasActivity","GateActivity","GateStatsActivity","NexusActivity","InboxActivity","ArgusActivity","MogadorActivity"]:
    assert target+".class" in shortcuts, target
for required in ["requestPinShortcut", "isRequestPinShortcutSupported", "getPinnedShortcuts", "setActivity(new ComponentName(activity,MainActivity.class))", "com.pantheon.personal.WIDGET_WEATHER", 'intent.putExtra("notes",true)', "Icon.createWithAdaptiveBitmap"]:
    assert required in shortcuts, required
assert shortcuts.count("new Entry(")==15
assert main.count("mogadorModule(body);") == 2
assert any(e.get(ns+"name")==".MogadorActivity" and e.get(ns+"exported")=="false" for e in app.findall("activity"))
assert main.count("argusModule(body);") == 2
assert any(e.get(ns+"name") == ".ArgusActivity" and e.get(ns+"exported") == "false"
           for e in app.findall("activity"))
print("Module shortcut routes static checks PASS")
