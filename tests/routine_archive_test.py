"""Host-side SQLite regression for ROUTINE archive visibility; not a UI test."""
from pathlib import Path
import re
import sqlite3

base = Path("app/src/main/java/com/pantheon/personal")
source = (base / "RoutineStore.java").read_text(encoding="utf-8")
panel = (base / "RoutinePanel.java").read_text(encoding="utf-8")
dashboard = (base / "AiDashboard.java").read_text(encoding="utf-8")
activity = (base / "InboxActivity.java").read_text(encoding="utf-8")
columns = re.search(r'private static final String T="([^"]+)"', source).group(1)
def query(method):
    suffix = re.search(
        r'ArrayList<Task> ' + method + r'\(\)\s*\{\s*return queryTasks\("SELECT "\+T\+"([^"]+)"\);',
        source,
    ).group(1)
    return "SELECT " + columns + suffix

archive = source.split("synchronized void archive(String id)", 1)[1].split("private boolean active", 1)[0]
updates = dict((key, int(value)) for key, value in re.findall(r'v\.put\("([^"]+)",(\d+)\);', archive))
assert updates == {"enabled": 0, "next_at": 0, "archived": 1}
assert 'update("tasks",v,"id=?"' in archive
assert "store.visibleTasks()" in panel.split("String signature()", 1)[1].split("void create()", 1)[0]
assert "renderTasks(body,store.visibleTasks()" in panel
assert "renderTasks(page.content,store.archivedTasks()" in panel
assert "routines.visibleTasks()" in dashboard
assert "routinePanel::archivedHistory" in activity
assert "for(Task t:visibleTasks())" in source

with sqlite3.connect(":memory:") as db:
    for sql in re.findall(r'db\.execSQL\("(CREATE TABLE [^"]+)"\)', source):
        db.execute(sql)
    for task_id, enabled, archived in [("active", 1, 0), ("off", 0, 0), ("old", 0, 1)]:
        db.execute("INSERT INTO tasks VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                   (task_id, "same name", "prompt", "chatgpt", "daily", 480, 1,
                    60, enabled, 1, 123 if enabled else 0, archived))
    db.execute("INSERT INTO runs (id,task_id,name,prompt,actor,notify,queued,scheduled,status,answer,check_at) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
               ("run", "active", "same name", "prompt", "chatgpt", 1, 1, 1,
                "completed", "answer", 1))
    def ids(method):
        return [row[0] for row in db.execute(query(method))]
    assert ids("visibleTasks") == ["active", "off"]
    assert ids("archivedTasks") == ["old"]
    db.execute("UPDATE tasks SET " + ",".join(k+"=?" for k in updates) + " WHERE id=?",
               (*updates.values(), "active"))
    assert ids("visibleTasks") == ["off"]
    assert ids("archivedTasks") == ["active", "old"]
    assert len(ids("tasks")) == 3
    assert db.execute("SELECT enabled,next_at,archived FROM tasks WHERE id='active'").fetchone() == (0,0,1)
    assert db.execute("SELECT answer FROM runs WHERE task_id='active'").fetchone() == ("answer",)
    db.execute("UPDATE tasks SET archived=1 WHERE id='off'")
    assert ids("visibleTasks") == []
print("Routine archive visibility and history PASS")
