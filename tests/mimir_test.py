import re,sqlite3
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path("app/src/main")
src=root/"java/com/pantheon/personal"
store=(src/"MimirStore.java").read_text()
protocol=(src/"MimirProtocol.java").read_text()
db=sqlite3.connect(":memory:")
for sql in re.findall(r'db\.execSQL\("((?:CREATE TABLE|CREATE INDEX)[^"]+)"\)',store):db.execute(sql)
db.execute("INSERT INTO topics VALUES(?,?,?,?,?,?,?,?,?,?)",("t","Android","research","chatgpt",10,24,1,100,0,0))
db.execute("INSERT INTO collection_runs(id,topic_id,topic,objective,actor,max_items,prompt,status,queued,check_at) VALUES(?,?,?,?,?,?,?,?,?,?)",("r","t","Android","research","chatgpt",10,"template","queued",1,1))
row=("k","t","Android","title","title","body","category","fact","UNVERIFIED","chatgpt","normal","[]","[]",1,1,0,"hash","r")
db.execute("INSERT INTO knowledge VALUES("+",".join("?" for _ in row)+")",row)
dup=("k2",)+row[1:]
db.execute("INSERT OR IGNORE INTO knowledge VALUES("+",".join("?" for _ in dup)+")",dup)
assert db.execute("SELECT count(*) FROM knowledge").fetchone()[0]==1
assert db.execute("SELECT MIN(at) FROM (SELECT next_at AS at FROM topics WHERE enabled=1 UNION ALL SELECT check_at AS at FROM collection_runs WHERE status IN ('queued','waiting'))").fetchone()[0]==1
assert "author IN ('chatgpt','muse')" in store and "topic_id=?" in store
assert "MIMIR/1.0" in protocol and "run mismatch" in protocol and "source required" in protocol
assert 'case 8:return new Source(MimirStore.get(c)' in (src/"MemoriaSearch.java").read_text()
assert (src/"MainActivity.java").read_text().count("mimirModule(body);")==2
ns="{http://schemas.android.com/apk/res/android}"
app=ET.parse(root/"AndroidManifest.xml").find("application")
for tag,name in [("activity",".MimirActivity"),("service",".MimirJob")]:assert any(e.get(ns+"name")==name and e.get(ns+"exported")=="false" for e in app.findall(tag))
print("MIMIR SQLite schema, dedup, schedule and integration PASS")
