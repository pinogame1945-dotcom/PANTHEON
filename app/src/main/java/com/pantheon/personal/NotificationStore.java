package com.pantheon.personal;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicLong;

final class NotificationStore extends SQLiteOpenHelper {
    private static NotificationStore instance;
    static final AtomicLong revision=new AtomicLong();
    static synchronized NotificationStore get(Context c) {
        if(instance==null)instance=new NotificationStore(c.getApplicationContext());
        return instance;
    }
    private final Context context;
    private NotificationStore(Context c) {
        super(c,"notification_history.db",null,3);
        context=c;
    }
    private SharedPreferences settings() {
        return context.getSharedPreferences("notification_retention",Context.MODE_PRIVATE);
    }
    synchronized int retentionDays() {
        return settings().getInt("days",0);
    }
    synchronized void setRetention(int days) {
        if(!NotificationRetention.valid(days))throw new IllegalArgumentException("retention");
        if(!settings().edit().putInt("days",days).remove("last_prune").commit())throw new IllegalStateException("retention save failed");
        prune(true);
    }
    synchronized int prune(boolean force) {
        int days=retentionDays();
        if(days==0)return 0;
        long now=System.currentTimeMillis(),last=settings().getLong("last_prune",0);
        if(!force&&last<=now&&now-last<3600000L)return 0;
        int removed=getWritableDatabase().delete("notices","posted<?",new String[]{
            Long.toString(NotificationRetention.cutoff(days,now))
        });
        settings().edit().putLong("last_prune",now).apply();
        if(removed>0)revision.incrementAndGet();
        return removed;
    }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE notices (_id INTEGER PRIMARY KEY, fingerprint TEXT NOT NULL UNIQUE, nkey TEXT NOT NULL, pkg TEXT NOT NULL, app TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, posted INTEGER NOT NULL, unread INTEGER NOT NULL DEFAULT 1, details TEXT NOT NULL DEFAULT '', source_posted INTEGER NOT NULL DEFAULT 0, ongoing_hidden INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX notices_pkg_time ON notices(pkg,posted DESC)");
        db.execSQL("CREATE INDEX notices_time ON notices(posted DESC)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int a,int b) {
        if(a<2) {
            db.execSQL("ALTER TABLE notices ADD COLUMN details TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE notices ADD COLUMN source_posted INTEGER NOT NULL DEFAULT 0");
            db.execSQL("UPDATE notices SET source_posted=posted");
        }
        if(a<3) {
            db.execSQL("ALTER TABLE notices ADD COLUMN ongoing_hidden INTEGER NOT NULL DEFAULT 0");
            try(Cursor c=db.rawQuery("SELECT _id,details FROM notices WHERE details<>\'\'",null)) {
                while(c.moveToNext()) {
                    try {
                        int flags=new org.json.JSONObject(c.getString(1)).optInt("flags");
                        if((flags&(android.app.Notification.FLAG_ONGOING_EVENT|android.app.Notification.FLAG_FOREGROUND_SERVICE))!=0) {
                            ContentValues v=new ContentValues();
                            v.put("ongoing_hidden",1);
                            db.update("notices",v,"_id=?",new String[]{
                                String.valueOf(c.getLong(0))
                            });
                        }
                    } catch(org.json.JSONException error) {
                        Diagnostics.record(context,"notification_migration",error);
                    }
                }
            }
        }
    }
    static final class Entry {
        long id,time,sourceTime;
        String key,pkg,app,title,body,details="";
        boolean unread;
        Entry(Cursor c) {
            id=c.getLong(0);
            key=c.getString(1);
            pkg=c.getString(2);
            app=c.getString(3);
            title=c.getString(4);
            body=c.getString(5);
            time=c.getLong(6);
            unread=c.getInt(7)!=0;
            sourceTime=c.getLong(8);
            if(c.getColumnCount()>9)details=c.getString(9);
        }
        Entry(String key,String pkg,String app,String title,String body,long time,String details) {
            this.key=key;
            this.pkg=pkg;
            this.app=app;
            this.title=title;
            this.body=body;
            this.time=time;
            this.sourceTime=time;
            this.details=details;
            this.id=-1;
            this.unread=false;
        }
    }
    static final class Group {
        String pkg,app;
        long latest;
        int total,unread;
        Group(Cursor c) {
            pkg=c.getString(0);
            app=c.getString(1);
            total=c.getInt(2);
            unread=c.getInt(3);
            latest=c.getLong(4);
        }
    }
    synchronized void save(String fingerprint,String key,String pkg,String app,String title,String body,long time,long sourceTime,String details,boolean unread) {
        prune(false);
        if(!NotificationRetention.keep(retentionDays(),System.currentTimeMillis(),time))return;
        ContentValues v=new ContentValues();
        v.put("fingerprint",fingerprint);
        v.put("nkey",key);
        v.put("pkg",pkg);
        v.put("app",app);
        v.put("title",title);
        v.put("body",body);
        v.put("posted",time);
        v.put("source_posted",sourceTime);
        v.put("details",details);
        v.put("unread",unread?1:0);
        SQLiteDatabase db=getWritableDatabase();
        if(db.insertWithOnConflict("notices",null,v,SQLiteDatabase.CONFLICT_IGNORE)!=-1)revision.incrementAndGet();
        else {
            ContentValues patch=new ContentValues();
            patch.put("details",details);
            if(db.update("notices",patch,"fingerprint=? AND details=''",new String[]{
                fingerprint
            })>0)revision.incrementAndGet();
        }
    }
    private String where(String pkg,boolean unread) {
        return "ongoing_hidden=0 AND "+(pkg!=null?"pkg=? AND ":"")+(unread?"unread=1 AND ":"")+"(instr(lower(app),lower(?))>0 OR instr(lower(title),lower(?))>0 OR instr(lower(body),lower(?))>0 OR instr(lower(details),lower(?))>0)";
    }
    private String[] args(String pkg,String q) {
        return pkg==null?new String[]{
            q,q,q,q
        }:new String[]{
            pkg,q,q,q,q
        };
    }
    synchronized ArrayList<Group> groups(String q,boolean unread) {
        ArrayList<Group> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT pkg,app,count(*),sum(unread),max(posted) FROM notices WHERE "+where(null,unread)+" GROUP BY pkg ORDER BY max(posted) DESC",args(null,q))) {
            while(c.moveToNext())out.add(new Group(c));
        }
        return out;
    }
    synchronized ArrayList<Entry> list(String pkg,String q,boolean unread,int limit) {
        ArrayList<Entry> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().query("notices",new String[]{
            "_id","nkey","pkg","app","substr(title,1,300)","substr(body,1,500)","posted","unread","source_posted"
        },where(pkg,unread),args(pkg,q),null,null,"posted DESC,_id DESC",String.valueOf(limit))) {
            while(c.moveToNext())out.add(new Entry(c));
        }
        return out;
    }
    synchronized Entry read(long id) {
        try(Cursor c=getReadableDatabase().query("notices",new String[]{
            "_id","nkey","pkg","app","title","body","posted","unread","source_posted","details"
        },"_id=?",new String[]{
            String.valueOf(id)
        },null,null,null)) {
            return c.moveToFirst()?new Entry(c):null;
        }
    }
    // Metadata only; existing notification retention/deletion still governs these rows.
    synchronized ArrayList<ChronosStore.Event> chronos(long start,long end) {
        prune(false);
        ArrayList<ChronosStore.Event> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT posted,app FROM notices WHERE ongoing_hidden=0 AND posted>=? AND posted<? ORDER BY posted DESC,_id DESC",new String[]{Long.toString(start),Long.toString(end)})) {
            while(c.moveToNext())out.add(new ChronosStore.Event(c.getLong(0),"NOTICE",c.getString(1),"通知受信"));
        }
        return out;
    }
    synchronized int unread(String pkg) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT count(*) FROM notices WHERE ongoing_hidden=0 AND unread=1"+(pkg==null?"":" AND pkg=?"),pkg==null?null:new String[]{
            pkg
        })) {
            return c.moveToFirst()?c.getInt(0):0;
        }
    }
    synchronized void mark(long id,boolean unread) {
        ContentValues v=new ContentValues();
        v.put("unread",unread?1:0);
        getWritableDatabase().update("notices",v,"_id=?",new String[]{
            String.valueOf(id)
        });
        revision.incrementAndGet();
    }
    synchronized void markAll(String pkg) {
        ContentValues v=new ContentValues();
        v.put("unread",0);
        getWritableDatabase().update("notices",v,pkg==null?"ongoing_hidden=0":"ongoing_hidden=0 AND pkg=?",pkg==null?null:new String[]{
            pkg
        });
        revision.incrementAndGet();
    }
    // Reclassify older rows only when the active ongoing notification matches its key and title.
    synchronized void hideLegacyOngoing(String key,String title) {
        ContentValues v=new ContentValues();
        v.put("ongoing_hidden",1);
        if(getWritableDatabase().update("notices",v,"ongoing_hidden=0 AND details='' AND nkey=? AND title=?",new String[]{
            key,title
        })>0)revision.incrementAndGet();
    }
    synchronized java.util.Map<String,Integer> countsSince(long since) {
        java.util.Map<String,Integer> out=new java.util.HashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT pkg,count(*) FROM notices WHERE ongoing_hidden=0 AND posted>=? GROUP BY pkg",new String[]{
            Long.toString(since)
        })) {
            while(c.moveToNext())out.put(c.getString(0),c.getInt(1));
        }
        return out;
    }
    synchronized void delete(long id) {
        getWritableDatabase().delete("notices","_id=?",new String[]{
            String.valueOf(id)
        });
        revision.incrementAndGet();
    }
}
