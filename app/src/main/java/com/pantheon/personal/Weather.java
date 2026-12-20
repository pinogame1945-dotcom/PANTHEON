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
    JSONObject data, air;
    JmaWarnings.Result warnings=new JmaWarnings.Result();
    private final JmaWarnings jmaWarnings=new JmaWarnings();
    long airUpdated=0;
    double latitude=Double.NaN, longitude=Double.NaN;
    String airStatus="未取得";
    String place="現在地", status="位置情報を許可すると天気を表示します";
    long updated=0, lastAttempt=0;
    boolean busy=false;
    volatile boolean stopped=false;
    volatile int generation=0;
    LocationListener listener;
    Runnable timeout;
    Weather(Activity a,Runnable changed) {
        activity=a;
        this.changed=changed;
        cache=a.getSharedPreferences("weather",Context.MODE_PRIVATE);
        manager=(LocationManager)a.getSystemService(Context.LOCATION_SERVICE);
        try {
            data=new JSONObject(cache.getString("json",""));
            place=cache.getString("place","現在地");
            updated=cache.getLong("updated",0);
            status="保存済み予報";
            latitude=Double.longBitsToDouble(cache.getLong("lat",Double.doubleToLongBits(Double.NaN)));
            longitude=Double.longBitsToDouble(cache.getLong("lon",Double.doubleToLongBits(Double.NaN)));
        } catch(Exception ignored) {}
        try {
            air=new JSONObject(cache.getString("air",""));
            airUpdated=cache.getLong("airUpdated",0);
            airStatus="保存済み";
        } catch(Exception ignored) {}
    }
    boolean allowed() {
        return activity.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED || activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
    }
    void permission() {
        if(!allowed()) {
            activity.requestPermissions(new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION
            },REQUEST);
        } else refresh(true);
    }
    void resume() {
        stopped=false;
        PantheonWidget.requestRefresh(activity);
        if(allowed())refresh(false);
    }
    void pause() {
        stopped=true;
        generation++;
        clearLocation();
        busy=false;
    }
    void clearLocation() {
        if(listener!=null) {
            try {
                manager.removeUpdates(listener);
            } catch(Exception ignored) {}
            listener=null;
        }
        if(timeout!=null) {
            main.removeCallbacks(timeout);
            timeout=null;
        }
    }
    void fail(String s) {
        busy=false;
        status=s;
        if(warnings.status.equals("警報を確認中…")) {
            warnings.status="警報未取得";
        }
        changed.run();
    }
    void refresh(boolean force) {
        if(stopped||busy)return;
        if(!allowed()) {
            status="位置情報の許可が必要です";
            warnings=new JmaWarnings.Result();
            warnings.status="位置情報の許可が必要です";
            changed.run();
            return;
        }
        long now=System.currentTimeMillis();
        if(!force&&now-lastAttempt<300000)return;
        lastAttempt=now;
        busy=true;
        status="現在地を取得中…";
        warnings=new JmaWarnings.Result();
        warnings.status="警報を確認中…";
        changed.run();
        final int token=++generation;
        Location best=null;
        ArrayList<String> providers=new ArrayList<>();
        try {
            for(String p:manager.getProviders(true)) {
                if(!p.equals(LocationManager.GPS_PROVIDER)&&!p.equals(LocationManager.NETWORK_PROVIDER)&&!p.equals("fused"))continue;
                providers.add(p);
                try {
                    Location l=manager.getLastKnownLocation(p);
                    if(l!=null&&(best==null||l.getTime()>best.getTime()))best=l;
                } catch(SecurityException ignored) {}
            }
            if(best!=null&&now-best.getTime()<120000) {
                fetch(best,token);
                return;
            }
            final Location fallback=best;
            listener=new LocationListener() {
                public void onLocationChanged(Location l) {
                    if(token!=generation||stopped||listener!=this)return;
                    clearLocation();
                    fetch(l,token);
                }
                public void onProviderEnabled(String p) {}
                public void onProviderDisabled(String p) {}
                public void onStatusChanged(String p,int s,Bundle b) {}
            };
            int registered=0;
            for(String p:providers)try {
                manager.requestLocationUpdates(p,1000,0,listener,Looper.getMainLooper());
                registered++;
            } catch(Exception ignored) {}
            if(registered==0) {
                clearLocation();
                fail("位置情報をONにして再取得してください");
                return;
            }
            timeout=()->{
                if(token!=generation||stopped)return;
                clearLocation();
                if(fallback!=null&&System.currentTimeMillis()-fallback.getTime()<900000) {
                    fetch(fallback,token);
                } else fail("現在地を取得できませんでした。再取得してください");
            };
            main.postDelayed(timeout,12000);
        } catch(Exception e) {
            clearLocation();
            fail("位置情報を取得できませんでした");
        }
    }
    void fetch(Location loc,int token) {
        status="天気を更新中…";
        changed.run();
        new Thread(()->{
            try {
                double lat=Math.round(loc.getLatitude()*1000)/1000.0,lon=Math.round(loc.getLongitude()*1000)/1000.0;
                String label="現在地",pref="",city="",district="";
                try {
                    List<Address> addresses=new Geocoder(activity,Locale.JAPAN).getFromLocation(loc.getLatitude(),loc.getLongitude(),1);
                    if(addresses!=null&&!addresses.isEmpty()) {
                        Address a=addresses.get(0);
                        String locality=a.getLocality(),sub=a.getSubLocality();
                        pref=a.getAdminArea()==null?"":a.getAdminArea();
                        city=locality==null?"":locality;
                        district=sub==null?"":sub;
                        if(!district.isEmpty())label=district;
                        else if(!city.isEmpty())label=city;
                        else if(!pref.isEmpty())label=pref;
                    }
                } catch(Exception ignored) {}
                final String name=label, warningPref=pref, warningCity=city, warningDistrict=district;
                new Thread(()->{
                    JmaWarnings.Result result;
                    synchronized(jmaWarnings) {
                        result=jmaWarnings.fetch(warningPref,warningCity,warningDistrict);
                    }
                    final JmaWarnings.Result warningResult=result;
                    main.post(()->{
                        if(stopped||generation!=token)return;
                        warnings=warningResult;
                        changed.run();
                    });
                },"jma-warnings").start();
                String url="https://api.open-meteo.com/v1/forecast?latitude="+lat+"&longitude="+lon
                +"&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,is_day,wind_speed_10m,wind_direction_10m,surface_pressure,precipitation"
                +"&hourly=temperature_2m,weather_code,is_day,precipitation_probability,precipitation"
                +"&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset,uv_index_max"
                +"&timezone=auto&forecast_days=10&wind_speed_unit=ms";
                JSONObject result;
                try {
                    String extended=url.replace("&hourly=",",cloud_cover,cloud_cover_low,cloud_cover_mid,cloud_cover_high,visibility,dew_point_2m,wet_bulb_temperature_2m,wind_gusts_10m,pressure_msl,snow_depth,snowfall,rain,showers,uv_index,cape,shortwave_radiation&hourly=")
                    .replace("&timezone=",",precipitation_sum,precipitation_hours,sunshine_duration,daylight_duration,wind_gusts_10m_max,snowfall_sum,rain_sum,moonrise,moonset,moon_phase&timezone=");
                    result=readJson(extended);
                } catch(Exception extendedError) {
                    result=readJson(url);
                }
                if(result.optJSONObject("current")==null||result.optJSONObject("hourly")==null||result.optJSONObject("daily")==null)throw new IOException("Incomplete forecast");
                final JSONObject forecast=result;
                // Only use local radar for a reasonably accurate location; model fallback is always available.
                if(loc.hasAccuracy()&&loc.getAccuracy()<=500&&System.currentTimeMillis()-loc.getTime()<300000){
                    JSONObject observation=JmaNowcast.fetch(lat,lon);
                    if(observation!=null)forecast.put(JmaNowcast.KEY,observation);
                    RainAlertJob.foreground(activity,loc,observation,()->!stopped&&generation==token);
                }

                main.post(()->{
                    if(stopped||generation!=token)return;
                    data=forecast;
                    place=name;
                    latitude=lat;
                    longitude=lon;
                    updated=System.currentTimeMillis();
                    status="更新済み";
                    air=null;
                    airUpdated=0;
                    airStatus="取得中…";
                    cache.edit().putString("json",data.toString()).putString("place",place).putLong("updated",updated).putLong("lat",Double.doubleToLongBits(lat)).putLong("lon",Double.doubleToLongBits(lon)).remove("air").remove("airUpdated").apply();
                    PantheonWidget.requestRefresh(activity);
                    changed.run();
                });
                try {
                    JSONObject aq=readJson("https://air-quality-api.open-meteo.com/v1/air-quality?latitude="+lat+"&longitude="+lon+"&current=us_aqi,pm2_5,pm10,dust,ozone,nitrogen_dioxide,sulphur_dioxide,carbon_monoxide,aerosol_optical_depth&timezone=auto");
                    if(aq.optJSONObject("current")==null)throw new IOException("No air quality");
                    main.post(()->{
                        if(stopped||generation!=token)return;
                        air=aq;
                        airUpdated=System.currentTimeMillis();
                        airStatus="更新済み";
                        busy=false;
                        cache.edit().putString("air",aq.toString()).putLong("airUpdated",airUpdated).apply();
                        changed.run();
                    });
                } catch(Exception e) {
                    main.post(()->{
                        if(stopped||generation!=token)return;
                        busy=false;
                        airStatus="大気質の取得に失敗";
                        changed.run();
                    });
                }
            } catch(Exception e) {
                main.post(()->{
                    if(!stopped&&generation==token)fail("天気の更新に失敗しました");
                });
            }
        },"weather-fetch").start();
    }
    static JSONObject readJson(String url)throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try(InputStream in=c.getInputStream()) {
                byte[] buf=new byte[8192];
                int n;
                while((n=in.read(buf))!=-1) {
                    out.write(buf,0,n);
                    if(out.size()>4*1024*1024)throw new IOException("Response too large");
                }
            }
            return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
        } finally {
            c.disconnect();
        }
    }
    String radarUrl() {
        String root="https://www.jma.go.jp/bosai/nowc/";
        if(!allowed()||!Double.isFinite(latitude)||!Double.isFinite(longitude))return root;
        return root+String.format(Locale.US,"#zoom:11/lat:%.3f/lon:%.3f/colordepth:normal/elements:hrpns",latitude,longitude);
    }
    double airValue(String key) {
        JSONObject c=air==null?null:air.optJSONObject("current");
        return c==null?Double.NaN:c.optDouble(key,Double.NaN);
    }
    String airTime() {
        return airStatus+(airUpdated==0?"":" · "+new java.text.SimpleDateFormat("MM/dd HH:mm",Locale.JAPAN).format(new Date(airUpdated))+"取得");
    }
    static String direction(double degrees) {
        if(!Double.isFinite(degrees))return "—";
        String[] d={
            "北","北北東","北東","東北東","東","東南東","南東","南南東","南","南南西","南西","西南西","西","西北西","北西","北北西"
        };
        return d[(int)Math.floor(((degrees%360+360)%360+11.25)/22.5)%16];
    }
    static String duration(double seconds) {
        if(!Double.isFinite(seconds))return "—";
        long m=Math.round(seconds/60);
        return (m/60)+"時間"+(m%60)+"分";
    }
    JSONObject section(String s) {
        JSONObject o=data==null?null:data.optJSONObject(s);
        return o==null?new JSONObject():o;
    }
    String text(String key) {
        return section("current").optString(key,"");
    }
    double current(String key) {
        return section("current").optDouble(key,Double.NaN);
    }
    double value(String section,String key,int i) {
        JSONArray a=section(section).optJSONArray(key);
        return a==null?Double.NaN:a.optDouble(i,Double.NaN);
    }
    String item(String section,String key,int i) {
        JSONArray a=section(section).optJSONArray(key);
        return a==null?"":a.optString(i,"");
    }
    int count(String section) {
        JSONArray a=section(section).optJSONArray("time");
        return a==null?0:a.length();
    }
    static String fmt(double v,String unit) {
        return Double.isFinite(v)?Math.round(v)+unit:"—";
    }
    static String decimal(double v,String unit) {
        return Double.isFinite(v)?String.format(Locale.JAPAN,"%.1f%s",v,unit):"—";
    }
    String temp() {
        return fmt(current("temperature_2m"),"°");
    }
    String highLow() {
        return "↑ "+fmt(value("daily","temperature_2m_max",0),"°")+" / ↓ "+fmt(value("daily","temperature_2m_min",0),"°");
    }
    void recordRadarPhase(int phase,int strength){
        if(data==null||!allowed())return;
        try{
            if(phase>=0){data.put("_pantheon_wni_snow_at",System.currentTimeMillis());data.put("_pantheon_wni_phase",phase);data.put("_pantheon_wni_strength",strength);}
            else data.remove("_pantheon_wni_snow_at");
            cache.edit().putString("json",data.toString()).apply();
            PantheonWidget.requestRefresh(activity);
            changed.run();
        }catch(JSONException ignored){}
    }
    int code() {
        return JmaNowcast.displayCode(data,System.currentTimeMillis());
    }
    static int currentCode(double v) {
        return Double.isFinite(v)?(int)v:-1;
    }
    String condition() {
        return condition(code());
    }
    String nowcastSummary() {
        return JmaNowcast.summary(data,System.currentTimeMillis());
    }
    static String condition(int c) {
        if(c<0)return "天気未取得";
        if(c==0)return "晴れ";
        if(c==1)return "おおむね晴れ";
        if(c==2)return "晴れ時々曇り";
        if(c==3)return "曇り";
        if(c==45||c==48)return "霧";
        if(c>=51&&c<=57)return "霧雨";
        if(c>=61&&c<=67)return "雨";
        if(c>=71&&c<=77)return "雪";
        if(c>=80&&c<=82)return "にわか雨";
        if(c==85||c==86)return "にわか雪";
        if(c>=95)return "雷雨";
        return "不明";
    }
    String timeLabel() {
        if(updated==0)return status;
        return status+" · "+new java.text.SimpleDateFormat("HH:mm",Locale.JAPAN).format(new Date(updated))+"取得"
            +(JmaNowcast.snowRadarFresh(data,System.currentTimeMillis())?" · 雨雪レーダーで補正":code()!=currentCode(current("weather_code"))?" · 気象庁実況で補正":"");
    }
    int firstHour() {
        String t=text("time");
        for(int i=0;i<count("hourly");i++) {
            if(item("hourly","time",i).compareTo(t)>=0)return i;
        }
        return 0;
    }
    static String clock(String s) {
        return s.length()>=16?s.substring(11,16):"—";
    }
}
