package com.pantheon.personal;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Weather {
    static final int REQUEST=41;
    final Activity activity;
    final Runnable changed;
    final Handler main=new Handler(Looper.getMainLooper());
    final SharedPreferences cache;
    final LocationManager manager;
    JSONObject data;
    String place="現在地", status="位置情報を許可すると天気を表示します";
    long updated=0, lastAttempt=0;
    boolean busy=false, stopped=false;
    int generation=0;
    LocationListener listener;
    Runnable timeout;
    Weather(Activity a,Runnable changed){
        activity=a;this.changed=changed;
        cache=a.getSharedPreferences("weather",Context.MODE_PRIVATE);
        manager=(LocationManager)a.getSystemService(Context.LOCATION_SERVICE);
        try{data=new JSONObject(cache.getString("json",""));place=cache.getString("place","現在地");updated=cache.getLong("updated",0);status="保存済み予報";}catch(Exception ignored){}
    }
    boolean allowed(){return activity.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED || activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    void permission(){if(!allowed()){activity.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},REQUEST);}else refresh(true);}
    void resume(){stopped=false;if(allowed())refresh(false);}
    void pause(){stopped=true;generation++;clearLocation();busy=false;}
    void clearLocation(){if(listener!=null){try{manager.removeUpdates(listener);}catch(Exception ignored){}listener=null;}if(timeout!=null){main.removeCallbacks(timeout);timeout=null;}}
    void fail(String s){busy=false;status=s;changed.run();}
    void refresh(boolean force){
        if(stopped||busy)return;
        if(!allowed()){status="位置情報の許可が必要です";changed.run();return;}
        long now=System.currentTimeMillis();
        if(!force&&now-lastAttempt<300000)return;
        lastAttempt=now;busy=true;status="現在地を取得中…";changed.run();
        final int token=++generation;
        Location best=null;
        ArrayList<String> providers=new ArrayList<>();
        try{
            for(String p:manager.getProviders(true)){
                if(!p.equals(LocationManager.GPS_PROVIDER)&&!p.equals(LocationManager.NETWORK_PROVIDER)&&!p.equals("fused"))continue;
                providers.add(p);
                try{Location l=manager.getLastKnownLocation(p);if(l!=null&&(best==null||l.getTime()>best.getTime()))best=l;}catch(SecurityException ignored){}
            }
            if(best!=null&&now-best.getTime()<120000){fetch(best,token);return;}
            final Location fallback=best;
            listener=new LocationListener(){
                public void onLocationChanged(Location l){if(token!=generation||stopped||listener!=this)return;clearLocation();fetch(l,token);}
                public void onProviderEnabled(String p){}
                public void onProviderDisabled(String p){}
                public void onStatusChanged(String p,int s,Bundle b){}
            };
            int registered=0;
            for(String p:providers)try{manager.requestLocationUpdates(p,1000,0,listener,Looper.getMainLooper());registered++;}catch(Exception ignored){}
            if(registered==0){clearLocation();fail("位置情報をONにして再取得してください");return;}
            timeout=()->{if(token!=generation||stopped)return;clearLocation();if(fallback!=null&&System.currentTimeMillis()-fallback.getTime()<900000){fetch(fallback,token);}else fail("現在地を取得できませんでした。再取得してください");};
            main.postDelayed(timeout,12000);
        }catch(Exception e){clearLocation();fail("位置情報を取得できませんでした");}
    }
    void fetch(Location loc,int token){
        status="天気を更新中…";changed.run();
        new Thread(()->{
            HttpURLConnection conn=null;
            try{
                double lat=Math.round(loc.getLatitude()*1000)/1000.0,lon=Math.round(loc.getLongitude()*1000)/1000.0;
                String url="https://api.open-meteo.com/v1/forecast?latitude="+lat+"&longitude="+lon
                    +"&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,is_day,wind_speed_10m,wind_direction_10m,surface_pressure,precipitation"
                    +"&hourly=temperature_2m,weather_code,is_day,precipitation_probability,precipitation"
                    +"&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset,uv_index_max"
                    +"&timezone=auto&forecast_days=10&wind_speed_unit=ms";
                conn=(HttpURLConnection)new URL(url).openConnection();conn.setConnectTimeout(10000);conn.setReadTimeout(15000);
                if(conn.getResponseCode()!=200)throw new IOException("HTTP "+conn.getResponseCode());
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                try(InputStream in=conn.getInputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}
                JSONObject result=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
                if(result.optJSONObject("current")==null||result.optJSONObject("hourly")==null||result.optJSONObject("daily")==null)throw new IOException("Incomplete forecast");
                String label="現在地";
                try{
                    List<Address> addresses=new Geocoder(activity,Locale.JAPAN).getFromLocation(lat,lon,1);
                    if(addresses!=null&&!addresses.isEmpty()){Address a=addresses.get(0);String locality=a.getLocality(),sub=a.getSubLocality();if(sub!=null&&!sub.isEmpty())label=sub;else if(locality!=null&&!locality.isEmpty())label=locality;else if(a.getAdminArea()!=null)label=a.getAdminArea();}
                }catch(Exception ignored){}
                final String name=label;
                main.post(()->{if(stopped||generation!=token)return;data=result;place=name;updated=System.currentTimeMillis();busy=false;status="更新済み";cache.edit().putString("json",data.toString()).putString("place",place).putLong("updated",updated).apply();changed.run();});
            }catch(Exception e){main.post(()->{if(!stopped&&generation==token)fail("天気の更新に失敗しました");});}
            finally{if(conn!=null)conn.disconnect();}
        },"weather-fetch").start();
    }
    JSONObject section(String s){JSONObject o=data==null?null:data.optJSONObject(s);return o==null?new JSONObject():o;}
    String text(String key){return section("current").optString(key,"");}
    double current(String key){return section("current").optDouble(key,Double.NaN);}
    double value(String section,String key,int i){JSONArray a=section(section).optJSONArray(key);return a==null?Double.NaN:a.optDouble(i,Double.NaN);}
    String item(String section,String key,int i){JSONArray a=section(section).optJSONArray(key);return a==null?"":a.optString(i,"");}
    int count(String section){JSONArray a=section(section).optJSONArray("time");return a==null?0:a.length();}
    static String fmt(double v,String unit){return Double.isFinite(v)?Math.round(v)+unit:"—";}
    static String decimal(double v,String unit){return Double.isFinite(v)?String.format(Locale.JAPAN,"%.1f%s",v,unit):"—";}
    String temp(){return fmt(current("temperature_2m"),"°");}
    String highLow(){return "↑ "+fmt(value("daily","temperature_2m_max",0),"°")+" / ↓ "+fmt(value("daily","temperature_2m_min",0),"°");}
    int code(){return (int)currentCode(current("weather_code"));}
    static int currentCode(double v){return Double.isFinite(v)?(int)v:-1;}
    String condition(){return condition(code());}
    static String condition(int c){if(c<0)return "天気未取得";if(c==0)return "晴れ";if(c==1)return "おおむね晴れ";if(c==2)return "晴れ時々曇り";if(c==3)return "曇り";if(c==45||c==48)return "霧";if(c>=51&&c<=57)return "霧雨";if(c>=61&&c<=67)return "雨";if(c>=71&&c<=77)return "雪";if(c>=80&&c<=82)return "にわか雨";if(c==85||c==86)return "にわか雪";if(c>=95)return "雷雨";return "不明";}
    String timeLabel(){if(updated==0)return status;return status+" · "+new java.text.SimpleDateFormat("HH:mm",Locale.JAPAN).format(new Date(updated))+"取得";}
    int firstHour(){String t=text("time");for(int i=0;i<count("hourly");i++){if(item("hourly","time",i).compareTo(t)>=0)return i;}return 0;}
    static String clock(String s){return s.length()>=16?s.substring(11,16):"—";}
}
