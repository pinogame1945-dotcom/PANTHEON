package com.pantheon.personal;

import android.app.ActivityManager;
import android.app.job.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.net.*;
import android.os.*;
import java.util.ArrayList;

final class DeviceMonitor extends SQLiteOpenHelper {
    private static DeviceMonitor instance;
    static synchronized DeviceMonitor get(Context c) {
        if(instance==null)instance=new DeviceMonitor(c.getApplicationContext());
        return instance;
    }
    private final Context c;
    private DeviceMonitor(Context context) {
        super(context,"device_monitor.db",null,1);
        c=context;
    }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE samples (time INTEGER PRIMARY KEY, battery INTEGER, temp INTEGER, mv INTEGER, current INTEGER, plugged INTEGER, ram INTEGER, ram_total INTEGER, free INTEGER, storage INTEGER, rx INTEGER, tx INTEGER, uptime INTEGER, thermal INTEGER)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int a,int b) {}
    static final class Sample {
        long time,ram=-1,ramTotal=-1,free=-1,storage=-1,rx=-1,tx=-1,uptime=-1;
        int battery=-1,temp=Integer.MIN_VALUE,mv=-1,current=Integer.MIN_VALUE,plugged=-1,thermal=-1,status=-1;
        String network="取得不可",health="取得不可";
    }
    static Sample read(Context c) {
        Sample s=new Sample();
        s.time=System.currentTimeMillis();
        s.uptime=SystemClock.elapsedRealtime();
        Intent i=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if(i!=null) {
            int level=i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=i.getIntExtra(BatteryManager.EXTRA_SCALE,-1);
            if(level>=0&&scale>0)s.battery=Math.round(100f*level/scale);
            s.temp=i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Integer.MIN_VALUE);
            s.mv=i.getIntExtra(BatteryManager.EXTRA_VOLTAGE,-1);
            s.plugged=i.getIntExtra(BatteryManager.EXTRA_PLUGGED,-1);
            s.status=i.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
            switch(i.getIntExtra(BatteryManager.EXTRA_HEALTH,-1)) {
                case BatteryManager.BATTERY_HEALTH_GOOD:s.health="正常";
                break;
                case BatteryManager.BATTERY_HEALTH_OVERHEAT:s.health="過熱";
                break;
                case BatteryManager.BATTERY_HEALTH_COLD:s.health="低温";
                break;
                case BatteryManager.BATTERY_HEALTH_DEAD:s.health="異常";
                break;
                case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE:s.health="過電圧";
                break;
            }
        }
        BatteryManager bm=c.getSystemService(BatteryManager.class);
        if(bm!=null)s.current=bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        ActivityManager am=c.getSystemService(ActivityManager.class);
        if(am!=null) {
            ActivityManager.MemoryInfo mi=new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            s.ram=mi.availMem;
            s.ramTotal=mi.totalMem;
        }
        StatFs fs=new StatFs(c.getFilesDir().getAbsolutePath());
        s.free=fs.getAvailableBytes();
        s.storage=fs.getTotalBytes();
        s.rx=TrafficStats.getTotalRxBytes();
        s.tx=TrafficStats.getTotalTxBytes();
        if(Build.VERSION.SDK_INT>=29) {
            PowerManager pm=c.getSystemService(PowerManager.class);
            if(pm!=null)s.thermal=pm.getCurrentThermalStatus();
        }
        try {
            ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
            NetworkCapabilities nc=cm.getNetworkCapabilities(cm.getActiveNetwork());
            if(nc==null)s.network="未接続";
            else {
                ArrayList<String> types=new ArrayList<>();
                if(nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))types.add("Wi-Fi");
                if(nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))types.add("モバイル");
                if(nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN))types.add("VPN");
                if(nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))types.add("有線");
                s.network=types.isEmpty()?"接続中":String.join(" / ",types);
            }
        } catch(RuntimeException ignored) {}
        return s;
    }
    synchronized void record(Sample s) {
        SQLiteDatabase db=getWritableDatabase();
        try(Cursor q=db.rawQuery("SELECT max(time) FROM samples",null)) {
            if(q.moveToFirst()&&!q.isNull(0)) {
                long diff=s.time-q.getLong(0);
                if(diff>=0&&diff<60000)return;
            }
        }
        ContentValues v=new ContentValues();
        v.put("time",s.time);
        v.put("battery",s.battery);
        v.put("temp",s.temp);
        v.put("mv",s.mv);
        v.put("current",s.current);
        v.put("plugged",s.plugged);
        v.put("ram",s.ram);
        v.put("ram_total",s.ramTotal);
        v.put("free",s.free);
        v.put("storage",s.storage);
        v.put("rx",s.rx);
        v.put("tx",s.tx);
        v.put("uptime",s.uptime);
        v.put("thermal",s.thermal);
        db.insertWithOnConflict("samples",null,v,SQLiteDatabase.CONFLICT_REPLACE);
    }
    synchronized ArrayList<Sample> recent(long since) {
        ArrayList<Sample> out=new ArrayList<>();
        try(Cursor q=getReadableDatabase().rawQuery("SELECT time,battery,temp,plugged FROM samples WHERE time>=? ORDER BY time",new String[]{
            Long.toString(since)
        })) {
            while(q.moveToNext()) {
                Sample s=new Sample();
                s.time=q.getLong(0);
                s.battery=q.getInt(1);
                s.temp=q.getInt(2);
                s.plugged=q.getInt(3);
                out.add(s);
            }
        }
        return out;
    }
    static final int JOB=8041;
    static boolean enabled(Context c) {
        return c.getSharedPreferences("device_monitor",0).getBoolean("enabled",false);
    }
    static void schedule(Context c,boolean enable) {
        JobScheduler j=c.getSystemService(JobScheduler.class);
        if(j==null)return;
        if(enable) {
            JobInfo job=new JobInfo.Builder(JOB,new ComponentName(c,MonitorJob.class)).setPeriodic(15*60*1000L).setPersisted(true).build();
            if(j.schedule(job)!=JobScheduler.RESULT_SUCCESS)return;
        } else j.cancel(JOB);
        c.getSharedPreferences("device_monitor",0).edit().putBoolean("enabled",enable).apply();
    }
}
