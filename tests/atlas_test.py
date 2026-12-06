"""Static wiring and actual SQLite schema checks for ATLAS; Android callbacks require a device."""
import re, sqlite3
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path("app/src/main"); src=root/"java/com/pantheon/personal"
store=(src/"AtlasStore.java").read_text(); engine=(src/"AtlasEngine.java").read_text()
db=sqlite3.connect(":memory:")
for sql in re.findall(r'db\.execSQL\("((?:CREATE TABLE|CREATE INDEX)[^"]+)"\)',store): db.execute(sql)
rows=[("PASSIVE",100,200,300,1.,2.,3.,None,-1,-1),("CACHE",100,200,301,1.,2.,3.,None,-1,-1),("PASSIVE",100,200,302,1.,2.,3.,None,-1,-1),("MOTION",110,210,310,None,None,None,None,3,0)]
db.executemany("INSERT OR IGNORE INTO observations VALUES(?,?,?,?,?,?,?,?,?,?)",rows)
assert db.execute("SELECT count(*) FROM observations").fetchone()[0]==3
assert db.execute("SELECT count(*) FROM (SELECT DISTINCT measured,elapsed FROM observations WHERE source IN ('PASSIVE','CACHE'))").fetchone()[0]==1
db.execute("DELETE FROM observations WHERE received<?",(301,))
assert db.execute("SELECT count(*) FROM observations").fetchone()[0]==2
assert "Priority.PRIORITY_PASSIVE" in engine and ".getLastLocation()" in engine
assert "getCurrentLocation(" not in engine and "PRIORITY_HIGH_ACCURACY" not in engine
assert "requestActivityTransitionUpdates" in engine and "removeActivityTransitionUpdates" in engine
assert 'getBoolean("enabled",false)' in store and "session.equals(session())" in store
ns="{http://schemas.android.com/apk/res/android}"; manifest=ET.parse(root/"AndroidManifest.xml")
app=manifest.find("application")
for tag,name in [("activity",".AtlasActivity"),("service",".AtlasJob"),("receiver",".AtlasReceiver")]:
    assert any(e.get(ns+"name")==name and e.get(ns+"exported")=="false" for e in app.findall(tag))
assert (src/"MainActivity.java").read_text().count("atlasModule(body);")==2
print("ATLAS storage, deduplication, passive API and wiring PASS")
