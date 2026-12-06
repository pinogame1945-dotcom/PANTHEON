package com.pantheon.personal;

import android.Manifest;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Build;
import android.net.Uri;
import android.provider.Settings;
import com.google.android.gms.location.*;
import com.google.android.gms.tasks.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/** Opt-in local precipitation alerts. No foreground service or exact-alarm permission. */
public final class RainAlertJob extends JobService {
    private static final int JOB=49271,REQUEST=49272,NOTIFICATION=49273;
    private static final String CHANNEL="weather_precipitation";
    private static final AtomicBoolean checking=new AtomicBoolean();
    private static long lastCheck=0;
    private AtomicBoolean stop;
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("rain_alerts",MODE_PRIVATE);}
    static boolean enabled(Context c){return prefs(c).getBoolean("enabled",false);}
    static boolean locationOk(Context c){return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    static boolean backgroundOk(Context c){return locationOk(c)&&(Build.VERSION.SDK_INT<29||c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)==PackageManager.PERMISSION_GRANTED);}
    static boolean canNotify(Context c){
        NotificationManager n=c.getSystemService(NotificationManager.class);
        if(n==null||!n.areNotificationsEnabled()||(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED))return false;
        NotificationChannel ch=n.getNotificationChannel(CHANNEL);return ch==null||ch.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    static void schedule(Context c){
        try{
            JobScheduler j=c.getSystemService(JobScheduler.class);if(j==null)return;
            if(!enabled(c)||!backgroundOk(c)||!canNotify(c)){j.cancel(JOB);return;}
            if(j.getPendingJob(JOB)==null)j.schedule(new JobInfo.Builder(JOB,new ComponentName(c,RainAlertJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60000L).setPersisted(true).build());
        }catch(RuntimeException e){Diagnostics.record(c,"rain_alert_schedule",e);}
    }
    static void settings(Activity a,Runnable refresh){
        boolean on=enabled(a);
        String status="通知："+(canNotify(a)?"許可済み":"未許可")+" / 位置情報："+(backgroundOk(a)?"常時許可":locationOk(a)?"使用中のみ":"正確な位置情報が必要");
        new AlertDialog.Builder(a).setTitle("降雨接近通知")
            .setMessage((on?"現在ON":"現在OFF")+"\n"+status+"\n\n気象庁の30分先までの降水予測を照合します。前面は5分ごと、バックグラウンドは最短15分間隔（遅延あり）。常時位置情報を許可しない場合は前面のみ。雨・雪の区別はできません。")
            .setPositiveButton(on?"OFFにする":"ONにする",(d,w)->{
                synchronized(RainAlertJob.class){
                    prefs(a).edit().putBoolean("enabled",!on).putLong("session",System.currentTimeMillis()).remove("lastSent1").remove("lastSent2").remove("lastSent3").apply();
                    lastCheck=0;
                }
                if(on){NotificationManager n=a.getSystemService(NotificationManager.class);if(n!=null)n.cancel(NOTIFICATION);}
                else if(Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                    a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},REQUEST);
                schedule(a);if(!on)refresh.run();
            })
            .setNeutralButton("Androidの権限設定",(d,w)->a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+a.getPackageName()))))
            .setNegativeButton("閉じる",null).show();
    }
    static boolean permissionResult(int request){return request==REQUEST;}
    private static boolean accurate(Location l){
        return l!=null&&l.hasAccuracy()&&l.getAccuracy()<=500&&l.getElapsedRealtimeNanos()>0&&
            android.os.SystemClock.elapsedRealtimeNanos()>=l.getElapsedRealtimeNanos()&&
            android.os.SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos()<=5*60*1000000000L;
    }
    static void foreground(Context c,Location l,JSONObject observation,BooleanSupplier active){
        if(!enabled(c)||!locationOk(c)||!canNotify(c)||!accurate(l))return;
        Context app=c.getApplicationContext();
        long session=prefs(app).getLong("session",0);
        new Thread(()->check(app,l,observation,session,()->!active.getAsBoolean()||!locationOk(app)),"rain-alert-foreground").start();
    }
    @Override public boolean onStartJob(JobParameters p){
        if(!enabled(this)||!backgroundOk(this)||!canNotify(this))return false;
        AtomicBoolean cancelled=new AtomicBoolean();stop=cancelled;
        long session=prefs(this).getLong("session",0);
        new Thread(()->{
            CancellationTokenSource token=new CancellationTokenSource();
            try{
                FusedLocationProviderClient client=LocationServices.getFusedLocationProviderClient(this);
                Location l=Tasks.await(client.getLastLocation(),6,TimeUnit.SECONDS);
                if(!accurate(l)&&!cancelled.get())l=Tasks.await(client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY,token.getToken()),12,TimeUnit.SECONDS);
                if(accurate(l)&&!cancelled.get())check(this,l,null,session,()->cancelled.get()||!backgroundOk(this));
            }catch(Exception e){if(!cancelled.get())Diagnostics.record(this,"rain_alert_location",e);}
            finally{token.cancel();new android.os.Handler(getMainLooper()).post(()->{
                if(stop==cancelled&&!cancelled.get()){stop=null;jobFinished(p,false);}
            });}
        },"rain-alert-background").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters p){if(stop!=null)stop.set(true);stop=null;return false;}
    private static boolean allowed(Context c,long session,BooleanSupplier cancelled){
        return !cancelled.getAsBoolean()&&enabled(c)&&canNotify(c)&&prefs(c).getLong("session",0)==session;
    }
    private static void check(Context c,Location l,JSONObject observation,long session,BooleanSupplier cancelled){
        if(!allowed(c,session,cancelled)||!checking.compareAndSet(false,true))return;
        try{
            synchronized(RainAlertJob.class){
                long now=System.currentTimeMillis();
                if(now>=lastCheck&&now-lastCheck<4*60000L)return;
                lastCheck=now;
            }
            double lat=Math.round(l.getLatitude()*1000)/1000.0,lon=Math.round(l.getLongitude()*1000)/1000.0;
            JSONObject obs=observation==null?JmaNowcast.fetch(lat,lon):observation;
            if(!allowed(c,session,cancelled))return;
            int current=obs!=null&&JmaNowcast.fresh(obs.optLong("observed",0),System.currentTimeMillis())?obs.optInt("level",-1):-1;
            java.util.ArrayList<JmaNowcast.Frame> frames=JmaNowcast.outlook(lat,lon,()->!allowed(c,session,cancelled));
            if(!allowed(c,session,cancelled)||!accurate(l))return;
            long now=System.currentTimeMillis();
            RainAlertPolicy.Event e=RainAlertPolicy.choose(current,frames,now);
            if(e!=null)publish(c,e,l,session,cancelled,now);
        }catch(Exception e){Diagnostics.record(c,"rain_alert_check",e);}
        finally{checking.set(false);}
    }
    private static synchronized void publish(Context c,RainAlertPolicy.Event e,Location l,long session,BooleanSupplier cancelled,long now){
        if(!allowed(c,session,cancelled))return;
        SharedPreferences p=prefs(c);
        String key=Integer.toString(e.kind==RainAlertPolicy.PREDICTED?RainAlertPolicy.START:e.kind);
        long lastSent=p.getLong("lastSent"+key,0);
        float[] distance=new float[1];
        if(lastSent>0)Location.distanceBetween(l.getLatitude(),l.getLongitude(),
            Double.longBitsToDouble(p.getLong("lastLat"+key,0)),Double.longBitsToDouble(p.getLong("lastLon"+key,0)),distance);
        if(lastSent>0&&distance[0]<2000&&RainAlertPolicy.duplicate(lastSent,p.getLong("lastAt"+key,0),p.getInt("lastKind"+key,0),e,now))return;
        NotificationManager n=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=new NotificationChannel(CHANNEL,"天気 · 降雨接近",NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("気象庁の降水ナウキャストに基づく降水予測");n.createNotificationChannel(ch);
        if(!canNotify(c))return;
        long minutes=Math.max(1,(e.at-now+59999)/60000);
        String title=e.kind==RainAlertPolicy.START?"降水接近":e.kind==RainAlertPolicy.STOP?"降水が弱まる見込み":e.kind==RainAlertPolicy.STRONG?"強い降水の予測":"現在地周辺の降水予測";
        String body="約"+minutes+"分後に"+(e.kind==RainAlertPolicy.STOP?"降水が検出されなくなる":e.level>=6?"強い降水":"降水")+"見込み。";
        if(e.kind==RainAlertPolicy.STOP)body+=" その後の予測も確認してください。";
        PendingIntent open=PendingIntent.getActivity(c,NOTIFICATION,new Intent(c,MainActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification note=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title)
            .setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body+"\n出典：気象庁（PANTHEONによる判定）"))
            .setContentIntent(open).setAutoCancel(true).build();
        n.notify(NOTIFICATION,note);
        p.edit().putLong("lastSent"+key,now).putLong("lastAt"+key,e.at).putInt("lastKind"+key,e.kind)
            .putLong("lastLat"+key,Double.doubleToLongBits(l.getLatitude())).putLong("lastLon"+key,Double.doubleToLongBits(l.getLongitude())).apply();
    }
}
