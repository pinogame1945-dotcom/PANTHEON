package com.pantheon.personal;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.RemoteViews;
import org.json.JSONObject;
import org.json.JSONArray;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/** Read-only dashboard. No AI requests, new inbox sync, or background location polling. */
public final class PantheonWidget extends AppWidgetProvider {
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    private static Runnable pending;
    static int[] ids(Context c) {
        return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c,PantheonWidget.class));
    }
    static boolean locationAllowed(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED
            ||c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
    }
    static void requestRefresh(Context context) {
        Context app=context.getApplicationContext();
        MAIN.post(()->{
            if(pending!=null)MAIN.removeCallbacks(pending);
            pending=()->{
                pending=null;
                refreshAsync(app,()->{});
            };
            MAIN.postDelayed(pending,180);
        });
    }
    static void refreshAsync(Context context,Runnable done) {
        Context app=context.getApplicationContext();
        WORK.execute(()->{
            try {
                int[] all=ids(app);
                if(all.length>0)render(app,all);
            } catch(RuntimeException e) { Diagnostics.record(app,"widget_render",e); }
            finally { done.run(); }
        });
    }
    private void refreshBroadcast(Context c) {
        final PendingResult result=goAsync();
        refreshAsync(c,()->{if(result!=null)result.finish();});
    }
    @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids) {
        WidgetWeatherJob.schedule(c);
        refreshBroadcast(c);
    }
    @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,Bundle options) {
        refreshBroadcast(c);
    }
    @Override public void onEnabled(Context c) {
        WidgetWeatherJob.schedule(c);
        requestRefresh(c);
    }
    @Override public void onDisabled(Context c) {
        WidgetWeatherJob.cancel(c);
    }
    private static PendingIntent open(Context c,int request,Intent i) {
        return PendingIntent.getActivity(c,request,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    private static String date(long t) {
        if(t<=0)return "—";
        String pattern=android.text.format.DateUtils.isToday(t)?"HH:mm":"M/d HH:mm";
        return new SimpleDateFormat(pattern,Locale.JAPAN).format(new Date(t));
    }
    private static String serverTime(String t) {
        try { return date(java.time.Instant.parse(t).toEpochMilli()); }
        catch(Exception e) { return ""; }
    }
    private static double daily(JSONObject j,String name) {
        JSONObject d=j.optJSONObject("daily");
        JSONArray a=d==null?null:d.optJSONArray(name);
        return a==null?Double.NaN:a.optDouble(0,Double.NaN);
    }
    private static String icon(int code,boolean day) {
        if(code<0)return "—";
        if(code==0||code==1)return day?"☀️":"🌙";
        if(code==2)return day?"⛅":"☁️";
        if(code==3)return "☁️";
        if(code==45||code==48)return "🌫️";
        if(code==68)return "🌨️";
        if(code>=95)return "⛈️";
        if((code>=71&&code<=77)||code==85||code==86)return "❄️";
        return "🌧️";
    }
    private static void weather(Context c,RemoteViews v) {
        v.setTextViewText(R.id.widget_temp,"—°");
        v.setTextViewText(R.id.widget_icon,"—");
        v.setTextViewText(R.id.widget_place,"天気を取得");
        v.setTextViewText(R.id.widget_condition,"アプリを開く");
        v.setTextViewText(R.id.widget_range,"↑ —°  ↓ —°");
        if(!locationAllowed(c))return;
        SharedPreferences cache=c.getSharedPreferences("weather",Context.MODE_PRIVATE);
        SharedPreferences extra=c.getSharedPreferences("widget_weather",Context.MODE_PRIVATE);
        long updated=cache.getLong("updated",0);
        String json=cache.getString("json","");
        long invalid=Double.doubleToLongBits(Double.NaN);
        if(extra.getLong("updated",0)>updated&&extra.getLong("lat",invalid)==cache.getLong("lat",invalid)
                &&extra.getLong("lon",invalid)==cache.getLong("lon",invalid)) {
            updated=extra.getLong("updated",0);
            json=extra.getString("json","");
        }
        try {
            JSONObject j=new JSONObject(json);
            JSONObject cur=j.getJSONObject("current");
            int code=JmaNowcast.displayCode(j,System.currentTimeMillis());
            boolean old=System.currentTimeMillis()-updated>3*60*60*1000L;
            v.setTextViewText(R.id.widget_temp,Weather.fmt(cur.optDouble("temperature_2m",Double.NaN),"°"));
            v.setTextViewText(R.id.widget_icon,icon(code,cur.optInt("is_day",1)==1));
            v.setTextViewText(R.id.widget_place,cache.getString("place","現在地"));
            v.setTextViewText(R.id.widget_condition,Weather.condition(code)+(old?" · 保存済み":""));
            v.setTextViewText(R.id.widget_range,"↑ "+Weather.fmt(daily(j,"temperature_2m_max"),"°")+"  ↓ "+Weather.fmt(daily(j,"temperature_2m_min"),"°"));
        } catch(Exception ignored) {}
    }
    private static void render(Context c,int[] ids) {
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        for(int id:ids) {
            Bundle options=manager.getAppWidgetOptions(id);
            float scale=Math.max(1f,c.getResources().getConfiguration().fontScale);
            boolean roomy=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)>=Math.ceil(180*scale)
                    &&options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)>=Math.ceil(250*scale);
            renderOne(c,manager,id,roomy);
        }
    }
    private static void renderOne(Context c,AppWidgetManager manager,int id,boolean roomy) {
        RemoteViews v=new RemoteViews(c.getPackageName(),roomy?R.layout.pantheon_widget_roomy:R.layout.pantheon_widget);
        weather(c,v);
        v.setTextViewText(R.id.widget_voice_header,"VOICE");
        v.setTextViewText(R.id.widget_voice_sender,"新着なし");
        v.setTextViewText(R.id.widget_voice_body,"AIからのメッセージ");
        try {
            InboxStore store=InboxStore.get(c);
            int unread=store.unread("spontaneous");
            InboxStore.Row voice=store.newestVoice();
            if(unread>0)v.setTextViewText(R.id.widget_voice_header,"VOICE  ·  "+unread+"件");
            if(voice!=null) {
                v.setTextViewText(R.id.widget_voice_sender,voice.sender+"  "+serverTime(voice.created));
                String body=InboxUi.preview(voice.body);
                v.setTextViewText(R.id.widget_voice_body,body.isEmpty()?voice.title:body);
            }
        } catch(RuntimeException e) {
            v.setTextViewText(R.id.widget_voice_sender,"取得できません");
            Diagnostics.record(c,"widget_voice",e);
        }
        v.setTextViewText(R.id.widget_routine_next,"次回予定なし");
        v.setTextViewText(R.id.widget_routine_result,"実行履歴なし");
        try {
            RoutineStore store=RoutineStore.get(c);
            RoutineStore.Task next=store.nextWidgetTask();
            RoutineStore.Run last=store.latestWidgetResult();
            if(next!=null)v.setTextViewText(R.id.widget_routine_next,"次回 "+date(next.next)+"  "+next.name);
            if(last!=null)v.setTextViewText(R.id.widget_routine_result,("completed".equals(last.status)?"完了 ":"失敗 ")+last.name);
        } catch(RuntimeException e) {
            v.setTextViewText(R.id.widget_routine_next,"取得できません");
            Diagnostics.record(c,"widget_routine",e);
        }
        v.setOnClickPendingIntent(R.id.widget_weather,open(c,2601,new Intent(c,MainActivity.class)
                .setAction("com.pantheon.personal.WIDGET_WEATHER").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)));
        v.setOnClickPendingIntent(R.id.widget_voice,open(c,2602,new Intent(c,InboxActivity.class)
                .setAction("com.pantheon.personal.WIDGET_VOICE").putExtra("category","spontaneous")));
        v.setOnClickPendingIntent(R.id.widget_routine,open(c,2603,new Intent(c,InboxActivity.class)
                .setAction("com.pantheon.personal.WIDGET_ROUTINE").putExtra("category","routine")));
        manager.updateAppWidget(id,v);
    }
}
