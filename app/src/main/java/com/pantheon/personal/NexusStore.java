package com.pantheon.personal;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.UUID;

/** All user text, transmitted context and request IDs are stored locally before POST. */
final class NexusStore extends SQLiteOpenHelper {
    private static NexusStore instance;
    static synchronized NexusStore get(Context c){
        if(instance==null)instance=new NexusStore(c.getApplicationContext());
        return instance;
    }
    private NexusStore(Context c){super(c,"nexus.db",null,2);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE jobs (request_id TEXT PRIMARY KEY, prompt TEXT NOT NULL, job_id TEXT UNIQUE, status TEXT NOT NULL, answer TEXT, created_local INTEGER NOT NULL, created_at TEXT, completed_at TEXT, event_id TEXT, delivery TEXT, error TEXT)");
        db.execSQL("CREATE INDEX nexus_jobs_time ON jobs(created_local DESC)");
        migrate(db);
    }
    @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion){
        if(oldVersion<2)migrate(db);
    }
    private void migrate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE projects (id TEXT PRIMARY KEY, name TEXT NOT NULL, created_local INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE threads (id TEXT PRIMARY KEY, project_id TEXT NOT NULL, name TEXT NOT NULL, created_local INTEGER NOT NULL, updated_local INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX nexus_threads_project ON threads(project_id,updated_local DESC)");
        long now=System.currentTimeMillis();
        db.execSQL("INSERT INTO projects VALUES (?,?,?)",new Object[]{"general","一般",now});
        boolean existing;
        try(Cursor c=db.rawQuery("SELECT EXISTS(SELECT 1 FROM jobs)",null)){c.moveToFirst();existing=c.getInt(0)!=0;}
        db.execSQL("INSERT INTO threads VALUES (?,?,?,?,?)",new Object[]{"legacy-thread","general",existing?"NEXUS 履歴":"新しい会話",now,now});
        db.execSQL("ALTER TABLE jobs ADD COLUMN thread_id TEXT NOT NULL DEFAULT 'legacy-thread'");
        db.execSQL("ALTER TABLE jobs ADD COLUMN user_text TEXT");
        db.execSQL("UPDATE jobs SET user_text=prompt WHERE user_text IS NULL");
        db.execSQL("CREATE INDEX nexus_jobs_thread ON jobs(thread_id,created_local DESC)");
    }
    static final class Item {
        final String id,name;final long updated;final int count;
        Item(Cursor c){id=c.getString(0);name=c.getString(1);updated=c.getLong(2);count=c.getInt(3);}
    }
    static final class Row {
        final String requestId,prompt,jobId,status,answer,createdAt,completedAt,eventId,delivery,error,threadId,userText;
        final long createdLocal;
        Row(Cursor c){
            requestId=c.getString(0);prompt=c.getString(1);jobId=c.getString(2);status=c.getString(3);answer=c.getString(4);
            createdLocal=c.getLong(5);createdAt=c.getString(6);completedAt=c.getString(7);eventId=c.getString(8);
            delivery=c.getString(9);error=c.getString(10);threadId=c.getString(11);userText=c.getString(12)==null?prompt:c.getString(12);
        }
    }
    private static final String[] COLS={"request_id","prompt","job_id","status","answer","created_local","created_at","completed_at","event_id","delivery","error","thread_id","user_text"};
    ArrayList<Item> projects(){return items("SELECT p.id,p.name,COALESCE(MAX(t.updated_local),p.created_local),COUNT(t.id) FROM projects p LEFT JOIN threads t ON t.project_id=p.id GROUP BY p.id ORDER BY 3 DESC,p.name",null);}
    ArrayList<Item> threads(String project){return items("SELECT t.id,t.name,t.updated_local,COUNT(j.request_id) FROM threads t LEFT JOIN jobs j ON j.thread_id=t.id WHERE t.project_id=? GROUP BY t.id ORDER BY t.updated_local DESC,t.name",new String[]{project});}
    private ArrayList<Item> items(String sql,String[] args){
        ArrayList<Item> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery(sql,args)){while(c.moveToNext())out.add(new Item(c));}
        return out;
    }
    String name(String table,String id){
        if(id==null)return null;
        if(!"projects".equals(table)&&!"threads".equals(table))throw new IllegalArgumentException();
        try(Cursor c=getReadableDatabase().query(table,new String[]{"name"},"id=?",new String[]{id},null,null,null)){return c.moveToFirst()?c.getString(0):null;}
    }
    String createProject(String name){
        String id=UUID.randomUUID().toString();
        getWritableDatabase().execSQL("INSERT INTO projects VALUES (?,?,?)",new Object[]{id,name,System.currentTimeMillis()});return id;
    }
    String createThread(String project,String name){
        if(name("projects",project)==null)throw new IllegalArgumentException("Project not found");
        String id=UUID.randomUUID().toString();long now=System.currentTimeMillis();
        getWritableDatabase().execSQL("INSERT INTO threads VALUES (?,?,?,?,?)",new Object[]{id,project,name,now,now});return id;
    }
    void rename(String table,String id,String name){
        if(!"projects".equals(table)&&!"threads".equals(table))throw new IllegalArgumentException();
        ContentValues v=new ContentValues();v.put("name",name);
        getWritableDatabase().update(table,v,"id=?",new String[]{id});
    }
    boolean hasOpen(String thread){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT EXISTS(SELECT 1 FROM jobs WHERE thread_id=? AND status!='completed')",new String[]{thread})){c.moveToFirst();return c.getInt(0)!=0;}
    }
    int openCount(){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT COUNT(*) FROM jobs WHERE status!='completed'",null)){c.moveToFirst();return c.getInt(0);}
    }
    String enqueue(String thread,String userText){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            if(name("threads",thread)==null||hasOpen(thread))throw new IllegalStateException("回答待ちの依頼があります");
            ArrayList<NexusConversation.Turn> history=new ArrayList<>();
            for(Row row:rows("thread_id=? AND status='completed'",new String[]{thread},"created_local DESC,rowid DESC","50")){
                history.add(new NexusConversation.Turn(row.userText,row.answer));
            }
            String payload=NexusConversation.build(userText,history);
            String id="android-"+UUID.randomUUID();long now=System.currentTimeMillis();
            ContentValues v=new ContentValues();v.put("request_id",id);v.put("thread_id",thread);v.put("prompt",payload);v.put("user_text",userText);v.put("status","unsent");v.put("created_local",now);
            db.insertOrThrow("jobs",null,v);touch(db,thread,now);
            db.setTransactionSuccessful();return id;
        }finally{db.endTransaction();}
    }
    Row find(String id){
        try(Cursor c=getReadableDatabase().query("jobs",COLS,"request_id=?",new String[]{id},null,null,null)){return c.moveToFirst()?new Row(c):null;}
    }
    ArrayList<Row> recent(String thread,int limit){return rows("thread_id=?",new String[]{thread},"created_local DESC,rowid DESC",String.valueOf(limit));}
    ArrayList<Row> pending(){return rows("status='pending' AND job_id IS NOT NULL",null,"created_local ASC,rowid ASC",null);}
    private ArrayList<Row> rows(String where,String[] args,String order,String limit){
        ArrayList<Row> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().query("jobs",COLS,where,args,null,null,order,limit)){while(c.moveToNext())out.add(new Row(c));}
        return out;
    }
    private void touch(SQLiteDatabase db,String thread,long now){
        db.execSQL("UPDATE threads SET updated_local=? WHERE id=?",new Object[]{now,thread});
    }
    void save(String requestId,NexusClient.Job j){
        Row row=find(requestId);
        if(row==null||!requestId.equals(j.requestId)||!row.prompt.equals(j.prompt)||(row.jobId!=null&&!row.jobId.equals(j.id)))throw new IllegalArgumentException("Request mismatch");
        ContentValues v=new ContentValues();v.put("job_id",j.id);v.put("status",j.status);v.put("answer",j.answer);
        v.put("created_at",j.createdAt);v.put("completed_at",j.completedAt);v.put("event_id",j.eventId);v.put("delivery",j.delivery);v.putNull("error");
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            if(db.update("jobs",v,"request_id=?",new String[]{requestId})!=1)throw new IllegalStateException("Job not found");
            if("completed".equals(j.status)&&!"completed".equals(row.status))touch(db,row.threadId,System.currentTimeMillis());
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    void error(String requestId,String message){
        ContentValues v=new ContentValues();v.put("error",message);getWritableDatabase().update("jobs",v,"request_id=?",new String[]{requestId});
    }
}
