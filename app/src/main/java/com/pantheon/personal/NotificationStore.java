package com.pantheon.personal;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicLong;

final class NotificationStore extends SQLiteOpenHelper {
    private static NotificationStore instance;
    static final AtomicLong revision=new AtomicLong();
    static synchronized NotificationStore get(Context c){if(instance==null)instance=new NotificationStore(c.getApplicationContext());return instance;}
    private NotificationStore(Context c){super(c,"notification_history.db",null,1);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE notices (_id INTEGER PRIMARY KEY, fingerprint TEXT NOT NULL UNIQUE, nkey TEXT NOT NULL, pkg TEXT NOT NULL, app TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, posted INTEGER NOT NULL, unread INTEGER NOT NULL DEFAULT 1)");
        db.execSQL("CREATE INDEX notices_pkg_time ON notices(pkg,posted DESC)");
        db.execSQL("CREATE INDEX notices_time ON notices(posted DESC)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int a,int b){}
    static final class Entry{
        long id,time;String key,pkg,app,title,body;boolean unread;
        Entry(Cursor c){id=c.getLong(0);key=c.getString(1);pkg=c.getString(2);app=c.getString(3);title=c.getString(4);body=c.getString(5);time=c.getLong(6);unread=c.getInt(7)!=0;}
    }
    static final class Group{
        String pkg,app;long latest;int total,unread;
        Group(Cursor c){pkg=c.getString(0);app=c.getString(1);total=c.getInt(2);unread=c.getInt(3);latest=c.getLong(4);}
    }
    synchronized void save(String fingerprint,String key,String pkg,String app,String title,String body,long time){
        ContentValues v=new ContentValues();v.put("fingerprint",fingerprint);v.put("nkey",key);v.put("pkg",pkg);v.put("app",app);v.put("title",title);v.put("body",body);v.put("posted",time);
        if(getWritableDatabase().insertWithOnConflict("notices",null,v,SQLiteDatabase.CONFLICT_IGNORE)!=-1)revision.incrementAndGet();
    }
    private String where(String pkg,boolean unread){return (pkg!=null?"pkg=? AND ":"")+(unread?"unread=1 AND ":"")+"(instr(lower(app),lower(?))>0 OR instr(lower(title),lower(?))>0 OR instr(lower(body),lower(?))>0)";}
    private String[] args(String pkg,String q){return pkg==null?new String[]{q,q,q}:new String[]{pkg,q,q,q};}
    synchronized ArrayList<Group> groups(String q,boolean unread){
        ArrayList<Group> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT pkg,app,count(*),sum(unread),max(posted) FROM notices WHERE "+where(null,unread)+" GROUP BY pkg ORDER BY max(posted) DESC",args(null,q))){while(c.moveToNext())out.add(new Group(c));}return out;
    }
    synchronized ArrayList<Entry> list(String pkg,String q,boolean unread,int limit){
        ArrayList<Entry> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().query("notices",new String[]{"_id","nkey","pkg","app","substr(title,1,300)","substr(body,1,500)","posted","unread"},where(pkg,unread),args(pkg,q),null,null,"posted DESC,_id DESC",String.valueOf(limit))){while(c.moveToNext())out.add(new Entry(c));}return out;
    }
    synchronized Entry read(long id){try(Cursor c=getReadableDatabase().query("notices",new String[]{"_id","nkey","pkg","app","title","body","posted","unread"},"_id=?",new String[]{String.valueOf(id)},null,null,null)){return c.moveToFirst()?new Entry(c):null;}}
    synchronized int unread(String pkg){try(Cursor c=getReadableDatabase().rawQuery("SELECT count(*) FROM notices WHERE unread=1"+(pkg==null?"":" AND pkg=?"),pkg==null?null:new String[]{pkg})){return c.moveToFirst()?c.getInt(0):0;}}
    synchronized void mark(long id,boolean unread){ContentValues v=new ContentValues();v.put("unread",unread?1:0);getWritableDatabase().update("notices",v,"_id=?",new String[]{String.valueOf(id)});revision.incrementAndGet();}
    synchronized void markAll(String pkg){ContentValues v=new ContentValues();v.put("unread",0);getWritableDatabase().update("notices",v,pkg==null?null:"pkg=?",pkg==null?null:new String[]{pkg});revision.incrementAndGet();}
    synchronized void delete(long id){getWritableDatabase().delete("notices","_id=?",new String[]{String.valueOf(id)});revision.incrementAndGet();}
}
