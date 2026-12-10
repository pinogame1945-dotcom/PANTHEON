from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]/"app/src/main"
src=root/"java/com/pantheon/personal"
s=(src/"ArgusWebActivity.java").read_text()
for forbidden in ("evaluateJavascript(", "addJavascriptInterface(", "getCookie(", "getCookies(", "Log.", "System.out", "handler.proceed(", "h.proceed(", "ArgusStore", "HttpURLConnection"):
    assert forbidden not in s, forbidden
for required in ('setDataDirectorySuffix("argus")', "Build.VERSION.SDK_INT<28", "FLAG_SECURE", "MIXED_CONTENT_NEVER_ALLOW", "h.cancel()", "setAllowFileAccess(false)", "setAllowContentAccess(false)", "setAcceptThirdPartyCookies(web,false)", "removeAllCookies(", "setWebContentsDebuggingEnabled(false)", "URLだけでは認証成功と判定しません"):
    assert required in s, required
ns="{http://schemas.android.com/apk/res/android}"
app=ET.parse(root/"AndroidManifest.xml").find("application")
a=next(e for e in app.findall("activity") if e.get(ns+"name")==".ArgusWebActivity")
assert a.get(ns+"exported")=="false" and a.get(ns+"process")==":argusweb"
print("ARGUS login-only static checks PASS")

client=(src/'ArgusClient.java').read_text()
assert 'setInstanceFollowRedirects(false)' in client
assert 'CookieManager.getInstance().getCookie(API)' in client
assert 'Log.' not in client and 'System.out' not in client
assert 'if(code!=200)throw new Failure' in client
assert 'API 1件取得試験' in s
print('ARGUS single request static checks PASS')

ui=(src/'ArgusDiagnosticActivity.java').read_text()
assert 'FLAG_SECURE' not in ui and 'WebView' not in ui and 'CookieManager' not in ui
assert 'setPrimaryClip' in ui
assert 'i.putExtra("report",lastDiagnostic' in s
assert 'diagnostic.response' in client
screen=next(e for e in app.findall("activity") if e.get(ns+"name")==".ArgusDiagnosticActivity")
assert screen.get(ns+"exported")=="false"
print("ARGUS diagnostic isolation checks PASS")

assert 'home?ArgusPublicRedirect.next' in client
assert 'diagnostic.followed()' in client
assert 'setInstanceFollowRedirects(false)' in client
print('ARGUS redirect scope checks PASS')

assert 'ArgusPayload.timeline' in client and 'ArgusFetchGuard.delayFor' in s
assert 'pageNumber<3' in s and 'argus_fetch_guard' in s
print('ARGUS manual fetch scope checks PASS')
