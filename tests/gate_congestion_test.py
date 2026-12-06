from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]/"app/src/main"
src=root/"java/com/pantheon/personal"
service=(src/"GateCongestionService.java").read_text()
activity=(src/"GateCongestionActivity.java").read_text()
gate=(src/"GateActivity.java").read_text()
ns="{http://schemas.android.com/apk/res/android}"
app=ET.parse(root/"AndroidManifest.xml").find("application")
assert any(e.get(ns+"name")==".GateCongestionActivity" and e.get(ns+"exported")=="false" for e in app.findall("activity"))
assert any(e.get(ns+"name")==".GateCongestionService" and e.get(ns+"permission")=="android.permission.BIND_ACCESSIBILITY_SERVICE" for e in app.findall("service"))
cfg=ET.parse(root/"res/xml/gate_congestion_service.xml").getroot()
assert cfg.get(ns+"packageNames")=="jp.fitplace.app"
assert cfg.get(ns+"accessibilityFlags")=="flagRequestAccessibilityButton"
assert cfg.get(ns+"canRetrieveWindowContent")=="true"
assert "GateCongestionActivity.class" in gate
for x in ["onClicked(AccessibilityButtonController c){buttonSeen=true;capture();}", "now-start>ARM_MS", "armedAt=-1", "getRootInActiveWindow()", "TARGET.contentEquals", "n.isPassword()", "n.isEditable()", "n.isAccessibilityDataSensitive()", "n.isVisibleToUser()", "visible.clear()", "parsed.success()", "JSONObject.NULL"]:
    assert x in service,x
for x in ["performAction(", "dispatchGesture(", "takeScreenshot(", "HttpURLConnection", "Log.", "putString(\"raw\"", "getWindow()"]:
    assert x not in service,x
assert "onAccessibilityEvent(AccessibilityEvent event){/* No passive inspection. */}" in service
assert "SystemClock.elapsedRealtime()" in activity and "getLaunchIntentForPackage" in activity
print("GATE congestion scope and explicit capture wiring PASS")

assert "boolean ready=GateCongestionService.connected;" in activity
assert "if(!GateCongestionService.connected)" in activity
assert "connected&&GateCongestionService.buttonAvailable" not in activity
assert "!GateCongestionService.connected||!GateCongestionService.buttonAvailable" not in activity

assert "GateCongestionCards.parse(visible)" in service
assert "getBoundsInScreen(bounds)" in service
assert 'json.put("stores",stores)' in service
