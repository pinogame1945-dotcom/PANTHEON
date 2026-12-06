"""Validate widget data selection against the actual SQLite schema and resource wiring."""
from pathlib import Path
import sqlite3
import re
import xml.etree.ElementTree as ET

root=Path("app/src/main")
java=root/"java/com/pantheon/personal"
source=(java/"RoutineStore.java").read_text()
cols=re.search(r'private static final String T="([^"]+)"',source).group(1)
runs=re.search(r'private static final String R="([^"]+)"',source).group(1)
next_sql="SELECT "+cols+re.search(r'nextWidgetTask\(\).*?rawQuery\("SELECT "\+T\+"([^"]+)"',source,re.S).group(1)
where,order=re.search(r'latestWidgetResult\(\).*?runs\("([^"]+)",null,"([^"]+)",1\)',source,re.S).groups()
with sqlite3.connect(":memory:") as db:
    for sql in re.findall(r'db\.execSQL\("(CREATE TABLE [^"]+)"\)',source):
        db.execute(sql)
    for id,enabled,archived,next_at in [("later",1,0,300),("soon",1,0,200),("disabled",0,0,100),("archived",1,1,50)]:
        db.execute("INSERT INTO tasks VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",(id,id,"prompt","chatgpt","daily",480,1,60,enabled,1,next_at,archived))
    assert db.execute(next_sql).fetchone()[0]=="soon"
    for id,task,status,finished in [("good","soon","completed",100),("old","later","failed",50),("removed","archived","completed",500),("waiting","later","waiting",900)]:
        db.execute("INSERT INTO runs(id,task_id,name,prompt,actor,notify,queued,scheduled,status,finished,check_at) VALUES (?,?,?,?,?,?,?,?,?,?,?)",(id,task,task,"prompt","chatgpt",1,10,0,status,finished,10))
    assert db.execute("SELECT "+runs+" FROM runs WHERE "+where+" ORDER BY "+order+" LIMIT 1").fetchone()[0]=="good"
    db.execute("UPDATE tasks SET enabled=0 WHERE archived=0")
    assert db.execute(next_sql).fetchone() is None
ns="{http://schemas.android.com/apk/res/android}"
layout=ET.parse(root/"res/layout/pantheon_widget.xml")
ids={e.attrib[ns+"id"].split("/")[-1] for e in layout.iter() if ns+"id" in e.attrib}
roomy=ET.parse(root/"res/layout/pantheon_widget_roomy.xml")
roomy_ids={e.attrib[ns+"id"].split("/")[-1] for e in roomy.iter() if ns+"id" in e.attrib}
assert ids == roomy_ids
def view(tree,id):
    return next(e for e in tree.iter() if e.attrib.get(ns+"id","").endswith("/"+id))
assert view(roomy,"widget_temp").attrib[ns+"textSize"]=="42sp"
assert view(roomy,"widget_weather").attrib[ns+"layout_weight"]=="0.42"
weather_card=view(roomy,"widget_weather")
assert list(weather_card)[1].attrib[ns+"layout_weight"]=="1"
weather_group=list(weather_card)[1]
assert list(weather_group)[0].attrib[ns+"id"]=="@+id/widget_place"
assert list(weather_group)[1].attrib[ns+"layout_height"]=="wrap_content"
assert view(roomy,"widget_voice_body").attrib[ns+"maxLines"]=="3"
provider=(java/"PantheonWidget.java").read_text()
assert "OPTION_APPWIDGET_MIN_HEIGHT" in provider and "R.layout.pantheon_widget_roomy" in provider
assert set(re.findall(r'R\.id\.(widget_\w+)',provider)) <= ids
assert "widget_updated" not in ids
assert "widget_weather" in ids and "widget_voice" in ids and "widget_routine" in ids
info=ET.parse(root/"res/xml/pantheon_widget_info.xml").getroot()
assert info.attrib[ns+"targetCellWidth"]=="4" and info.attrib[ns+"targetCellHeight"]=="2"
assert "spontaneous" in provider and "newestVoice()" in provider
print("Widget queries and resource wiring PASS")
