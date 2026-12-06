package com.pantheon.personal;

import android.app.AppOpsManager;
import android.app.job.*;
import android.app.usage.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.os.*;
import java.time.*;
import java.util.*;

/** Local, opt-in archive of Android usage-event metadata. No content or network access. */
final class ChronosStore extends SQLiteOpenHelper {
    static final int JOB=8042;
    static final int APP_OPEN=1,APP_CLOSE=2,SCREEN_ON=15,SCREEN_OFF=16,LOCK=17,UNLOCK=18;
    static final long DAY=86400000L,OVERLAP=300000L;
    static final int KEEP_DAYS=30;
    private static ChronosStore instance;
    private final Context context;
    static synchronized ChronosStore get(Context c) {
        if(instance==null)instance=new ChronosStore(c.getApplicationContext());
        return instance;
    }
    private ChronosStore(Context c) {super(c,"chronos.db",null,1);context=c;}
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE events (time INTEGER NOT NULL, kind INTEGER NOT NULL, pkg TEXT NOT NULL, PRIMARY KEY(time,kind,pkg))");
        db.execSQL("CREATE TABLE state (id INTEGER PRIMARY KEY CHECK(id=1), checkpoint INTEGER NOT NULL, floor INTEGER NOT NULL)");
        db.execSQL("INSERT INTO state VALUES(1,0,0)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int old,int next) {}
    private SharedPreferences prefs() {return context.getSharedPreferences("chronos",Context.MODE_PRIVATE);}
    boolean enabled() {return prefs().getBoolean("enabled",false);}
    static boolean allowed(Context c) {
        try {
            AppOpsManager a=c.getSystemService(AppOpsManager.class);
            return a!=null&&a.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),c.getPackageName())==AppOpsManager.MODE_ALLOWED;
        } catch(RuntimeException e){return false;}
    }
    static long startOf(LocalDate date) {return date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();}
    synchronized boolean setEnabled(boolean enable) {
        JobScheduler scheduler=context.getSystemService(JobScheduler.class);
        if(scheduler==null)return false;
        if(enable) {
            if(!allowed(context))return false;
            if(scheduler.schedule(new JobInfo.Builder(JOB,new ComponentName(context,ChronosJob.class)).setPeriodic(15*60*1000L).setPersisted(true).build())!=JobScheduler.RESULT_SUCCESS)return false;
            if(!enabled()) {
                long today=startOf(LocalDate.now());
                getWritableDatabase().execSQL("UPDATE state SET checkpoint=?,floor=max(floor,?) WHERE id=1",new Object[]{today,today});
            }
            if(!prefs().edit().putBoolean("enabled",true).commit()){scheduler.cancel(JOB);return false;}
        } else {
            if(!prefs().edit().putBoolean("enabled",false).commit())return false;
            scheduler.cancel(JOB);
        }
        return true;
    }
    synchronized void clear() {
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("events",null,null);
            long now=System.currentTimeMillis();
            db.execSQL("UPDATE state SET checkpoint=?,floor=? WHERE id=1",new Object[]{now,now});
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}

    }
    synchronized long checkpoint() {
        try(Cursor q=getReadableDatabase().rawQuery("SELECT checkpoint FROM state WHERE id=1",null)){return q.moveToFirst()?q.getLong(0):0;}
    }
    private void prune(SQLiteDatabase db,long now) {
        db.delete("events","time<?",new String[]{Long.toString(now-KEEP_DAYS*DAY)});
    }
    synchronized void pruneForSearch(){prune(getWritableDatabase(),System.currentTimeMillis());}
    static boolean appEvent(int type){return type==APP_OPEN||type==APP_CLOSE;}
    static boolean supported(int type) {
        return appEvent(type)||type==SCREEN_ON||type==SCREEN_OFF||type==LOCK||type==UNLOCK;
    }
    synchronized boolean collect() {
        long now=System.currentTimeMillis();
        SQLiteDatabase db=getWritableDatabase();
        prune(db,now);
        if(!enabled()||!allowed(context))return false;
        UserManager um=context.getSystemService(UserManager.class);
        if(um!=null&&!um.isUserUnlocked())return false;
        long prev=0,floor=0;
        try(Cursor q=db.rawQuery("SELECT checkpoint,floor FROM state WHERE id=1",null)){
            if(q.moveToFirst()){prev=q.getLong(0);floor=q.getLong(1);}
        }
        long start=Math.max(floor,Math.max(now-3*DAY,prev>0&&prev<=now?prev-OVERLAP:startOf(LocalDate.now())));
        if(start>=now)return true;
        UsageStatsManager manager=context.getSystemService(UsageStatsManager.class);
        UsageEvents events=manager==null?null:manager.queryEvents(start,now);
        if(events==null)return false;
        db.beginTransaction();
        try {
            UsageEvents.Event event=new UsageEvents.Event();
            while(events.hasNextEvent()) {
                if(Thread.currentThread().isInterrupted())return false;
                events.getNextEvent(event);
                int type=event.getEventType();
                if(!supported(type)||event.getTimeStamp()<start||event.getTimeStamp()>=now)continue;
                String pkg=appEvent(type)?event.getPackageName():"";
                if(pkg==null)continue;
                ContentValues v=new ContentValues();
                v.put("time",event.getTimeStamp());v.put("kind",type);v.put("pkg",pkg);
                db.insertWithOnConflict("events",null,v,SQLiteDatabase.CONFLICT_IGNORE);
            }
            if(Thread.currentThread().isInterrupted()||!allowed(context))return false;
            db.execSQL("UPDATE state SET checkpoint=? WHERE id=1",new Object[]{now});
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}
        return true;
    }
    static final class Event {
        final long time;final String category,title,detail;
        Event(long t,String c,String n,String d){time=t;category=c;title=n;detail=d;}
    }
    synchronized ArrayList<Event> read(long start,long end) {
        SQLiteDatabase db=getWritableDatabase();prune(db,System.currentTimeMillis());
        ArrayList<Event> out=new ArrayList<>();
        HashMap<String,String> labels=new HashMap<>();
        try(Cursor q=db.rawQuery("SELECT time,kind,pkg FROM events WHERE time>=? AND time<? ORDER BY time DESC,kind,pkg",new String[]{Long.toString(start),Long.toString(end)})) {
            while(q.moveToNext()) {
                long t=q.getLong(0);int k=q.getInt(1);String pkg=q.getString(2);
                if(appEvent(k)) {
                    String label=labels.get(pkg);
                    if(label==null) {
                        label=pkg;
                        try{label=context.getPackageManager().getApplicationLabel(context.getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception ignored){}
                        labels.put(pkg,label);
                    }
                    out.add(new Event(t,"APP",label,k==APP_OPEN?"前面化":"前面から離脱"));
                } else {
                    String title=k==SCREEN_ON?"画面点灯":k==SCREEN_OFF?"画面消灯":k==LOCK?"ロック画面表示":"ロック画面解除";
                    out.add(new Event(t,"SCREEN",title,"Android利用イベント"));
                }
            }
        }
        return out;
    }
}
