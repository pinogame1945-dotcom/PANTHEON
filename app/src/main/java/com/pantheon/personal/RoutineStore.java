package com.pantheon.personal;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.time.ZoneId;
import java.util.*;

final class RoutineStore extends SQLiteOpenHelper {
    private static RoutineStore instance;
    private final Context app;
    static synchronized RoutineStore get(Context c) {
        if(instance==null)instance=new RoutineStore(c.getApplicationContext());
        return instance;
    }
    private RoutineStore(Context c) {
        super(c,"routine.db",null,1);
        app=c.getApplicationContext();
    }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tasks (id TEXT PRIMARY KEY, name TEXT NOT NULL, prompt TEXT NOT NULL, actor TEXT NOT NULL, mode TEXT NOT NULL, minute INTEGER NOT NULL, days INTEGER NOT NULL, interval_min INTEGER NOT NULL, enabled INTEGER NOT NULL, notify INTEGER NOT NULL, next_at INTEGER NOT NULL, archived INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE runs (id TEXT PRIMARY KEY, task_id TEXT NOT NULL, name TEXT NOT NULL, prompt TEXT NOT NULL, actor TEXT NOT NULL, notify INTEGER NOT NULL, queued INTEGER NOT NULL, scheduled INTEGER NOT NULL, status TEXT NOT NULL, job_id TEXT, answer TEXT, error TEXT, finished INTEGER NOT NULL DEFAULT 0, check_at INTEGER NOT NULL, notified INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX runs_task ON runs(task_id,queued DESC)");
        db.execSQL("CREATE INDEX runs_pending ON runs(status,check_at)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int a,int b) {
        throw new IllegalStateException("Unknown schema");
    }
    static final class Task {
        final String id,name,prompt,actor,mode;
        final int minute,days,interval;
        final boolean enabled,notify,archived;
        final long next;
        Task(Cursor c) {
            id=c.getString(0);
            name=c.getString(1);
            prompt=c.getString(2);
            actor=c.getString(3);
            mode=c.getString(4);
            minute=c.getInt(5);
            days=c.getInt(6);
            interval=c.getInt(7);
            enabled=c.getInt(8)!=0;
            notify=c.getInt(9)!=0;
            next=c.getLong(10);
            archived=c.getInt(11)!=0;
        }
    }
    static final class Run {
        final String id,taskId,name,prompt,actor,status,job,answer,error;
        final boolean notify,notified;
        final long queued,scheduled,finished,check;
        Run(Cursor c) {
            id=c.getString(0);
            taskId=c.getString(1);
            name=c.getString(2);
            prompt=c.getString(3);
            actor=c.getString(4);
            notify=c.getInt(5)!=0;
            queued=c.getLong(6);
            scheduled=c.getLong(7);
            status=c.getString(8);
            job=c.getString(9);
            answer=c.getString(10);
            error=c.getString(11);
            finished=c.getLong(12);
            check=c.getLong(13);
            notified=c.getInt(14)!=0;
        }
        boolean active() {
            return "queued".equals(status)||"waiting".equals(status);
        }
    }
    private static final String T="id,name,prompt,actor,mode,minute,days,interval_min,enabled,notify,next_at,archived";
    private static final String R="id,task_id,name,prompt,actor,notify,queued,scheduled,status,job_id,answer,error,finished,check_at,notified";
    synchronized ArrayList<Task> tasks() {
        return queryTasks("SELECT "+T+" FROM tasks ORDER BY archived,name,id");
    }
    synchronized ArrayList<Task> visibleTasks() {
        return queryTasks("SELECT "+T+" FROM tasks WHERE archived=0 ORDER BY name,id");
    }
    synchronized ArrayList<Task> archivedTasks() {
        return queryTasks("SELECT "+T+" FROM tasks WHERE archived=1 ORDER BY name,id");
    }
    private ArrayList<Task> queryTasks(String sql) {
        ArrayList<Task> result=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery(sql,null)) {
            while(c.moveToNext())result.add(new Task(c));
        }
        return result;
    }
    synchronized Task task(String id) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT "+T+" FROM tasks WHERE id=?",new String[]{
            id
        })) {
            return c.moveToFirst()?new Task(c):null;
        }
    }
    synchronized Run run(String id) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT "+R+" FROM runs WHERE id=?",new String[]{
            id
        })) {
            return c.moveToFirst()?new Run(c):null;
        }
    }
    synchronized ArrayList<Run> history(String id,int limit) {
        return runs("task_id=?",new String[]{
            id
        },"queued DESC, id DESC",limit);
    }
    synchronized Task nextWidgetTask() {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT "+T+" FROM tasks WHERE archived=0 AND enabled=1 AND next_at>0 ORDER BY next_at,id LIMIT 1",null)) {
            return c.moveToFirst()?new Task(c):null;
        }
    }
    synchronized Run latestWidgetResult() {
        ArrayList<Run> result=runs("status IN ('completed','failed') AND task_id IN (SELECT id FROM tasks WHERE archived=0)",null,"finished DESC,queued DESC,id DESC",1);
        return result.isEmpty()?null:result.get(0);
    }
    synchronized ArrayList<Run> due(long now) {
        return runs("status IN ('queued','waiting') AND check_at<=?",new String[]{
            Long.toString(now)
        },"check_at,queued",32);
    }
    synchronized ArrayList<Run> notifications() {
        return runs("status IN ('completed','failed') AND notify=1 AND notified=0",null,"finished",100);
    }
    private ArrayList<Run> runs(String where,String[] args,String order,int limit) {
        ArrayList<Run> result=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT "+R+" FROM runs WHERE "+where+" ORDER BY "+order+" LIMIT "+limit,args)) {
            while(c.moveToNext())result.add(new Run(c));
        }
        return result;
    }
    static long next(String mode,int minute,int days,int interval,long now) {
        return RoutineSchedule.next(mode,minute,days,interval,now,ZoneId.systemDefault());
    }
    synchronized String save(String id,String name,String prompt,String actor,String mode,int minute,int days,int interval,boolean enabled,boolean notify) {
        if(name.trim().isEmpty()||name.length()>256||prompt.trim().isEmpty()||prompt.length()>8000||!("muse".equals(actor)||"chatgpt".equals(actor)))throw new IllegalArgumentException("invalid task");
        long next=next(mode,minute,days,interval,System.currentTimeMillis());
        SQLiteDatabase db=getWritableDatabase();
        Task old=id==null?null:task(id);
        if(id!=null&&(old==null||old.archived))throw new IllegalStateException("task unavailable");
        ContentValues v=new ContentValues();
        v.put("name",name);
        v.put("prompt",prompt);
        v.put("actor",actor);
        v.put("mode",mode);
        v.put("minute",minute);
        v.put("days",days);
        v.put("interval_min",interval);
        v.put("enabled",enabled?1:0);
        v.put("notify",notify?1:0);
        boolean unchanged=old!=null&&old.enabled&&old.mode.equals(mode)&&old.minute==minute&&old.days==days&&old.interval==interval;
        v.put("next_at",enabled?(unchanged?old.next:next):0L);
        if(old==null) {
            id=UUID.randomUUID().toString();
            v.put("id",id);
            db.insertOrThrow("tasks",null,v);
        } else db.update("tasks",v,"id=?",new String[]{
            id
        });
        PantheonWidget.requestRefresh(app);
        return id;
    }
    synchronized void toggle(String id) {
        Task t=task(id);
        if(t==null||t.archived)return;
        ContentValues v=new ContentValues();
        v.put("enabled",t.enabled?0:1);
        v.put("next_at",t.enabled?0:next(t.mode,t.minute,t.days,t.interval,System.currentTimeMillis()));
        getWritableDatabase().update("tasks",v,"id=?",new String[]{
            id
        });
        PantheonWidget.requestRefresh(app);
    }
    synchronized void archive(String id) {
        ContentValues v=new ContentValues();
        v.put("enabled",0);
        v.put("next_at",0);
        v.put("archived",1);
        getWritableDatabase().update("tasks",v,"id=?",new String[]{
            id
        });
        PantheonWidget.requestRefresh(app);
    }
    private boolean active(String id) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT 1 FROM runs WHERE task_id=? AND status IN ('queued','waiting') LIMIT 1",new String[]{
            id
        })) {
            return c.moveToFirst();
        }
    }
    private String insert(Task t,long now,long scheduled) {
        String id="routine-"+UUID.randomUUID();
        ContentValues v=new ContentValues();
        v.put("id",id);
        v.put("task_id",t.id);
        v.put("name",t.name);
        v.put("prompt",t.prompt);
        v.put("actor",t.actor);
        v.put("notify",t.notify?1:0);
        v.put("queued",now);
        v.put("scheduled",scheduled);
        v.put("status","queued");
        v.put("check_at",now);
        getWritableDatabase().insertOrThrow("runs",null,v);
        return id;
    }
    synchronized String manual(String id) {
        Task t=task(id);
        if(t==null||t.archived||active(id))return null;
        String runId=insert(t,System.currentTimeMillis(),0);
        PantheonWidget.requestRefresh(app);
        return runId;
    }
    synchronized void enqueueDue(long now) {
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try {
            for(Task t:visibleTasks()) {
                if(t.archived||!t.enabled||t.next>now)continue;
                if(!active(t.id))insert(t,now,t.next);
                ContentValues v=new ContentValues();
                v.put("next_at",next(t.mode,t.minute,t.days,t.interval,now));
                db.update("tasks",v,"id=?",new String[]{
                    t.id
                });
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        PantheonWidget.requestRefresh(app);
    }
    synchronized long nextWork() {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT MIN(at) FROM (SELECT next_at AS at FROM tasks WHERE enabled=1 AND archived=0 UNION ALL SELECT check_at AS at FROM runs WHERE status IN ('queued','waiting'))",null)) {
            return c.moveToFirst()&&!c.isNull(0)?c.getLong(0):Long.MAX_VALUE;
        }
    }
    synchronized void waiting(String id,String job,long at) {
        ContentValues v=new ContentValues();
        v.put("status","waiting");
        v.put("job_id",job);
        v.put("check_at",at);
        v.putNull("error");
        update(id,v);
    }
    synchronized void retry(String id,String error,long at) {
        ContentValues v=new ContentValues();
        v.put("error",error);
        v.put("check_at",at);
        update(id,v);
    }
    synchronized void finish(String id,String job,String answer,String error) {
        ContentValues v=new ContentValues();
        v.put("status",error==null?"completed":"failed");
        v.put("job_id",job);
        v.put("answer",answer);
        v.put("error",error);
        v.put("finished",System.currentTimeMillis());
        update(id,v);
        PantheonWidget.requestRefresh(app);
    }
    synchronized void notified(String id) {
        ContentValues v=new ContentValues();
        v.put("notified",1);
        update(id,v);
    }
    private void update(String id,ContentValues v) {
        getWritableDatabase().update("runs",v,"id=?",new String[]{
            id
        });
    }
}
