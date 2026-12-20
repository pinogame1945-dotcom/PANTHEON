package com.pantheon.personal;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.concurrent.atomic.AtomicBoolean;

/** Refresh the last foreground location's weather while a widget exists. */
public final class WidgetWeatherJob extends JobService {
    private static final int JOB_ID=49270;
    private static final long PERIOD=30*60*1000L;
    private AtomicBoolean current;
    static void schedule(Context c) {
        try {
            JobScheduler s=c.getSystemService(JobScheduler.class);
            if(s.getPendingJob(JOB_ID)==null)
                s.schedule(new JobInfo.Builder(JOB_ID,new ComponentName(c,WidgetWeatherJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(PERIOD).setPersisted(true).build());
        } catch(RuntimeException e) { Diagnostics.record(c,"widget_weather_schedule",e); }
    }
    static void cancel(Context c) {
        try { c.getSystemService(JobScheduler.class).cancel(JOB_ID); }
        catch(RuntimeException e) { Diagnostics.record(c,"widget_weather_cancel",e); }
    }
    @Override public boolean onStartJob(JobParameters p) {
        final AtomicBoolean stop=new AtomicBoolean(false);
        current=stop;
        new Thread(()->{
            try { refresh(stop); }
            catch(Exception e) { if(!stop.get())Diagnostics.record(this,"widget_weather",e); }
            finally {
                if(!stop.get())PantheonWidget.refreshAsync(this,()->new android.os.Handler(getMainLooper()).post(()->{
                    if(current==stop&&!stop.get()) {
                        current=null;
                        jobFinished(p,false);
                    }
                }));
            }
        },"widget-weather").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) {
        if(current!=null)current.set(true);
        current=null;
        return false;
    }
    private void refresh(AtomicBoolean stop)throws Exception {
        if(PantheonWidget.ids(this).length==0||!PantheonWidget.locationAllowed(this))return;
        SharedPreferences cache=getSharedPreferences("weather",MODE_PRIVATE);
        SharedPreferences extra=getSharedPreferences("widget_weather",MODE_PRIVATE);
        long invalid=Double.doubleToLongBits(Double.NaN);
        long lat=cache.getLong("lat",invalid),lon=cache.getLong("lon",invalid);
        double latitude=Double.longBitsToDouble(lat),longitude=Double.longBitsToDouble(lon);
        if(!Double.isFinite(latitude)||!Double.isFinite(longitude))return;
        long latest=cache.getLong("updated",0);
        if(extra.getLong("lat",invalid)==lat&&extra.getLong("lon",invalid)==lon)latest=Math.max(latest,extra.getLong("updated",0));
        if(System.currentTimeMillis()-latest<25*60*1000L)return;
        long started=System.currentTimeMillis();
        JSONObject forecast=Weather.readJson("https://api.open-meteo.com/v1/forecast?latitude="+latitude+"&longitude="+longitude
                +"&current=temperature_2m,weather_code,is_day,cloud_cover,precipitation&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1");
        if(forecast.optJSONObject("current")==null||forecast.optJSONObject("daily")==null)throw new java.io.IOException("Incomplete widget forecast");
        if(!stop.get()&&cache.getBoolean("radarLocation",false)&&PantheonWidget.locationAllowed(this)){
            JSONObject obs=JmaNowcast.fetch(latitude,longitude);
            if(obs!=null&&!stop.get()){
                forecast.put(JmaNowcast.KEY,obs);
                JmaNowcast.attachRadar(forecast,latitude,longitude);
            }
        }
        if(stop.get()||!PantheonWidget.locationAllowed(this)||PantheonWidget.ids(this).length==0
                ||cache.getLong("lat",invalid)!=lat||cache.getLong("lon",invalid)!=lon||cache.getLong("updated",0)>started)return;
        extra.edit().putLong("lat",lat).putLong("lon",lon).putString("json",forecast.toString()).putLong("updated",started).apply();
    }
}
