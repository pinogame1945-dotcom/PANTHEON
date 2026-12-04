package com.pantheon.personal;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.UUID;

/** Persist request_id and exact prompt before POST so retries are idempotent. */
final class NexusStore extends SQLiteOpenHelper {
    private static NexusStore instance;
    static synchronized NexusStore get(Context c){
        if(instance==null)instance=new NexusStore(c.getApplicationContext());
        return instance;
    }
    private NexusStore(Context c){super(c,"nexus.db",null,1);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE jobs (request_id TEXT PRIMARY KEY, prompt TEXT NOT NULL, job_id TEXT UNIQUE, status TEXT NOT NULL, answer TEXT, created_local INTEGER NOT NULL, created_at TEXT, completed_at TEXT, event_id TEXT, delivery TEXT, error TEXT)");
        db.execSQL("CREATE INDEX nexus_jobs_time ON jobs(created_local DESC)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion){}
    static final class Row {
        final String requestId,prompt,jobId,status,answer,createdAt,completedAt,eventId,delivery,error;
        final long createdLocal;
        Row(Cursor c){
            requestId=c.getString(0);prompt=c.getString(1);jobId=c.getString(2);status=c.getString(3);answer=c.getString(4);
            createdLocal=c.getLong(5);createdAt=c.getString(6);completedAt=c.getString(7);eventId=c.getString(8);
            delivery=c.getString(9);error=c.getString(10);
        }
    }
    private static final String[] COLS={"request_id","prompt","job_id","status","answer","created_local","created_at","completed_at","event_id","delivery","error"};
    String enqueue(String prompt){
        String id="android-"+UUID.randomUUID();
        ContentValues v=new ContentValues();v.put("request_id",id);v.put("prompt",prompt);v.put("status","unsent");v.put("created_local",System.currentTimeMillis());
        getWritableDatabase().insertOrThrow("jobs",null,v);return id;
    }
    Row find(String id){
        try(Cursor c=getReadableDatabase().query("jobs",COLS,"request_id=?",new String[]{id},null,null,null)){return c.moveToFirst()?new Row(c):null;}
    }
    ArrayList<Row> recent(int limit){return rows(null,"created_local DESC",String.valueOf(limit));}
    ArrayList<Row> pending(){return rows("status='pending' AND job_id IS NOT NULL","created_local ASC",null);}
    private ArrayList<Row> rows(String where,String order,String limit){
        ArrayList<Row> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().query("jobs",COLS,where,null,null,null,order,limit)){while(c.moveToNext())out.add(new Row(c));}
        return out;
    }
    void save(String requestId,NexusClient.Job j){
        if(!requestId.equals(j.requestId))throw new IllegalArgumentException("Request mismatch");
        ContentValues v=new ContentValues();v.put("job_id",j.id);v.put("status",j.status);v.put("answer",j.answer);
        v.put("created_at",j.createdAt);v.put("completed_at",j.completedAt);v.put("event_id",j.eventId);v.put("delivery",j.delivery);v.putNull("error");
        if(getWritableDatabase().update("jobs",v,"request_id=?",new String[]{requestId})!=1)throw new IllegalStateException("Job not found");
    }
    void error(String requestId,String message){
        ContentValues v=new ContentValues();v.put("error",message);getWritableDatabase().update("jobs",v,"request_id=?",new String[]{requestId});
    }
}
