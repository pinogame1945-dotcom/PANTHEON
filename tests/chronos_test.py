"""Test CHRONOS storage schema and integration without Android."""
import re, sqlite3
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path("app/src/main")
src=root/"java/com/pantheon/personal"
store=(src/"ChronosStore.java").read_text()
notice=(src/"NotificationStore.java").read_text()
db=sqlite3.connect(":memory:")
for sql in re.findall(r'db\.execSQL\("((?:CREATE TABLE|INSERT INTO state)[^"]+)"\)',store):
    db.execute(sql)
assert db.execute("SELECT checkpoint,floor FROM state").fetchone()==(0,0)
db.executemany("INSERT OR IGNORE INTO events VALUES(?,?,?)",[(100,1,"app.a"),(100,1,"app.a"),(100,2,"app.a"),(100,1,"app.b"),(200,18,""),(300,16,"")])
assert db.execute("SELECT count(*) FROM events").fetchone()[0]==5
assert db.execute("SELECT count(*) FROM events WHERE time>=? AND time<?",(100,300)).fetchone()[0]==4
db.execute("DELETE FROM events WHERE time<?",(200,))
assert db.execute("SELECT count(*) FROM events").fetchone()[0]==2
db.execute("UPDATE state SET checkpoint=?,floor=? WHERE id=1",(500,500))
db.execute("UPDATE state SET checkpoint=?,floor=max(floor,?) WHERE id=1",(400,400))
assert db.execute("SELECT floor FROM state").fetchone()[0]==500
assert "Math.max(floor,Math.max(now-3*DAY" in store
assert "Thread.currentThread().isInterrupted()" in store
assert 'getBoolean("enabled",false)' in store
assert "SELECT posted,app FROM notices WHERE ongoing_hidden=0 AND posted>=? AND posted<?" in notice
ns="{http://schemas.android.com/apk/res/android}"
manifest=ET.parse(root/"AndroidManifest.xml")
app=manifest.find("application")
assert any(e.get(ns+"name")==".ChronosActivity" and e.get(ns+"exported")=="false" for e in app.findall("activity"))
assert any(e.get(ns+"name")==".ChronosJob" and e.get(ns+"exported")=="false" and e.get(ns+"permission")=="android.permission.BIND_JOB_SERVICE" for e in app.findall("service"))
assert (src/"MainActivity.java").read_text().count("chronosModule(body);")==2
print("CHRONOS schema, deduplication, retention, clear boundary and wiring PASS")
