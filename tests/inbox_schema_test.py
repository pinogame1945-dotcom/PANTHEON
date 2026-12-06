"""Run the actual InboxStore schema and upgrade SQL against SQLite.
This is a host-side schema test, not an Android instrumentation test."""
from pathlib import Path
import re
import sqlite3

source = Path("app/src/main/java/com/pantheon/personal/InboxStore.java").read_text(encoding="utf-8")
create = re.search(r'db\.execSQL\("(CREATE TABLE messages [^"]+)"\)', source).group(1)
v1_sql = create.replace(", category TEXT NOT NULL DEFAULT 'spontaneous', task_id TEXT, task_name TEXT, run_id TEXT, UNIQUE(sender,message_id)", "").replace("message_id TEXT NOT NULL,", "message_id TEXT NOT NULL UNIQUE,")
v2_sql = create.replace(", category TEXT NOT NULL DEFAULT 'spontaneous', task_id TEXT, task_name TEXT, run_id TEXT", "")
migration1, migration2 = re.split(r'}\s*else\s+if\s*\(a==2&&b==3\)\s*{', re.split(r'if\s*\(a==1&&b==3\)\s*{', source, maxsplit=1)[1], maxsplit=1)
migration2 = re.split(r'}\s*else\s+throw', migration2, maxsplit=1)[0]
def statements(code):
    for line in code.splitlines():
        if "onCreate(db);" in line:
            yield create
        match = re.search(r'db\.execSQL\("([^"]+)"\)', line)
        if match:
            yield match.group(1)
def verify(db):
    row = db.execute("SELECT message_id,sender,body,ack_at,notified,opened,category,task_id FROM messages").fetchone()
    assert row == ("id","ChatGPT","body","ack",1,1,"spontaneous",None), row
    db.execute("INSERT INTO messages(message_id,sender,title,body,priority,created_at,saved_at) VALUES ('id','モガドール','title','body','normal','date',1)")
    assert db.execute("SELECT count(*) FROM messages").fetchone()[0] == 2
    try:
        db.execute("INSERT INTO messages(message_id,sender,title,body,priority,created_at,saved_at) VALUES ('id','ChatGPT','title','body','normal','date',1)")
        raise AssertionError("duplicate accepted")
    except sqlite3.IntegrityError:
        pass
for schema,migration in [(v1_sql,migration1),(v2_sql,migration2)]:
    with sqlite3.connect(":memory:") as db:
        db.execute(schema)
        db.execute("INSERT INTO messages(message_id,sender,title,body,priority,created_at,saved_at,ack_at,notified,opened) VALUES ('id','ChatGPT','title','body','normal','date',1,'ack',1,1)")
        for sql in statements(migration):
            db.execute(sql)
        verify(db)
print("Inbox schema migrations v1/v2 -> v3 PASS")
