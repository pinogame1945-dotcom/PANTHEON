from pathlib import Path
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[1]/"app/src/main"
src=root/"java/com/pantheon/personal"
client=(src/"FitPlaceClient.java").read_text()
ui=(src/"GateApiActivity.java").read_text()
gate=(src/"GateActivity.java").read_text()
ns="{http://schemas.android.com/apk/res/android}"
app=ET.parse(root/"AndroidManifest.xml").find("application")
assert any(a.get(ns+"name")==".GateApiActivity" and a.get(ns+"exported")=="false"
           and a.get(ns+"process")==":gateapi" for a in app.findall("activity"))
assert "GateApiActivity.class" in gate
for required in ['https://api.app.fitplace.jp','CookiePolicy.ACCEPT_ORIGINAL_SERVER',
                 'setInstanceFollowRedirects(false)','setConnectTimeout(12000)','setReadTimeout(12000)',
                 'request("GET","/status",null)','request("POST","/account/login",body)',
                 'request("GET","/wp-studio/favorite?limit=3",null)','request("POST","/account/logout"',
                 'status.optJSONObject("user")','con.setRequestProperty("csrf",csrf)',
                 'code==401||code==403','getCookieStore().removeAll()','out.size()+n>LIMIT',
                 'data.optJSONArray("wpStudios")','studio.optJSONObject("studioCongestion")',
                 'row.put("sync_at"','Arrays.fill(payload,(byte)0)']:
    assert required in client, required
for forbidden in ['setHostnameVerifier(', 'setSSLSocketFactory(', 'TrustManager', 'getSharedPreferences(',
                  'CookieHandler.setDefault(', 'android.webkit.CookieManager', 'Log.', '/hacomono/get-auth',
                  '/hacomono/manual-sync', 'setInstanceFollowRedirects(true)']:
    assert forbidden not in client, forbidden
for required in ['FLAG_SECURE','setSaveEnabled(false)','IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS',
                 'consent.isChecked()','password.setText("")','client.close()','worker.shutdownNow()',
                 'TYPE_TEXT_VARIATION_PASSWORD']:
    assert required in ui, required
assert 'getSharedPreferences(' not in ui
assert 'getSharedPreferences(' not in client
print("GATE API static session, scope and consent configuration PASS")

for required in ["inspectError(con)", "getErrorStream()", "out.size()+n>32768", "classifyError(message)", "Cookie件数"]:
    assert required in client, required
assert 'step("エラー分類: "+classifyError(message))' in client

for required in ["renderCards(response)", "authPanel.setVisibility(session?View.GONE:View.VISIBLE)", "private static int level", "row.isNull(\"count\")", "row.isNull(\"sync_at\")", "diagnostics.setVisibility(View.GONE)", "表示できる混雑データがありません"]:
    assert required in ui, required
