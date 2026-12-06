package com.pantheon.personal;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.location.Location;
import android.os.SystemClock;
import java.util.*;

/** Experimental, local-only archive. Time of observation and time of measurement are distinct. */
final class AtlasStore extends SQLiteOpenHelper {
    static final long DAY=86400000L;
    private static AtlasStore instance;
    final Context context;
    static synchronized AtlasStore get(Context c){
        if(instance==null)instance=new AtlasStore(c.getApplicationContext());
        return instance;
    }
    private AtlasStore(Context c){super(c,"atlas.db",null,1);context=c;}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE observations (source TEXT NOT NULL, measured INTEGER NOT NULL, elapsed INTEGER NOT NULL, received INTEGER NOT NULL, lat REAL, lon REAL, accuracy REAL, speed REAL, activity INTEGER, transition INTEGER, PRIMARY KEY(source,measured,elapsed,activity,transition))");
        db.execSQL("CREATE INDEX observations_received ON observations(received DESC)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int a,int b){}
    SharedPreferences prefs(){return context.getSharedPreferences("atlas_experiment",Context.MODE_PRIVATE);}
    boolean enabled(){return prefs().getBoolean("enabled",false);}
    String session(){return prefs().getString("session","");}
    synchronized boolean accepts(String session){return enabled()&&!session.isEmpty()&&session.equals(session());}
    synchronized String begin(){
        if(enabled())return session();
        String session=UUID.randomUUID().toString();
        if(!prefs().edit().putBoolean("enabled",true).putString("session",session).putLong("started",System.currentTimeMillis()).putString("passive","未登録").putString("motion","未登録").commit())throw new IllegalStateException("start");
        return session;
    }
    synchronized void disable(){
        if(!prefs().edit().putBoolean("enabled",false).putString("passive","停止").putString("motion","停止").commit())throw new IllegalStateException("stop");
    }
    synchronized void resetRegistration(){
        if(enabled())prefs().edit().putString("passive","再登録待ち").putString("motion","再登録待ち").apply();
    }
    synchronized void status(String session,String key,String value){
        if(accepts(session))prefs().edit().putString(key,value).apply();
    }
    synchronized void probe(String session,String result){
        if(!accepts(session))return;
        SharedPreferences p=prefs();
        p.edit().putLong("attempts",p.getLong("attempts",0)+1).putLong("cache_"+result,p.getLong("cache_"+result,0)+1)
            .putLong("last_probe",System.currentTimeMillis()).putString("cache_state",result).apply();
    }
    private void prune(SQLiteDatabase db,long now){db.delete("observations","received<?",new String[]{Long.toString(now-30*DAY)});}
    synchronized void prune(){prune(getWritableDatabase(),System.currentTimeMillis());}
    synchronized boolean position(String session,String source,Location l,long received){
        if(!accepts(session)||l==null||!AtlasEngine.backgroundAllowed(context))return false;
        if(!source.equals("PASSIVE")&&!source.equals("CACHE"))return false;
        long measured=l.getTime(),elapsed=l.getElapsedRealtimeNanos(),age=SystemClock.elapsedRealtimeNanos()-elapsed;
        if(measured<=0||measured>received+60000||received-measured>DAY||elapsed<=0||age<0||age>DAY*1000000L)return false;
        double lat=l.getLatitude(),lon=l.getLongitude();
        if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180)return false;
        ContentValues v=new ContentValues();
        v.put("source",source);v.put("measured",measured);v.put("elapsed",elapsed);v.put("received",received);
        v.put("lat",lat);v.put("lon",lon);
        if(l.hasAccuracy())v.put("accuracy",l.getAccuracy());
        if(l.hasSpeed())v.put("speed",l.getSpeed());
        v.put("activity",-1);v.put("transition",-1);
        SQLiteDatabase db=getWritableDatabase();prune(db,received);
        return db.insertWithOnConflict("observations",null,v,SQLiteDatabase.CONFLICT_IGNORE)!=-1;
    }
    synchronized void motion(String session,int activity,int transition,long elapsed,long received){
        if(!accepts(session)||!AtlasEngine.motionAllowed(context))return;
        long age=SystemClock.elapsedRealtimeNanos()-elapsed;
        if(elapsed<=0||age<0||age>DAY*1000000L)return;
        ContentValues v=new ContentValues();
        v.put("source","MOTION");v.put("measured",received-age/1000000L);v.put("elapsed",elapsed);v.put("received",received);
        v.put("activity",activity);v.put("transition",transition);
        SQLiteDatabase db=getWritableDatabase();prune(db,received);
        // Wall-clock reconstruction can vary slightly on repeated delivery; elapsed time is stable.
        try(Cursor q=db.rawQuery("SELECT 1 FROM observations WHERE source='MOTION' AND elapsed=? AND activity=? AND transition=? AND measured BETWEEN ? AND ?",new String[]{Long.toString(elapsed),Integer.toString(activity),Integer.toString(transition),Long.toString(received-age/1000000L-60000),Long.toString(received-age/1000000L+60000)})){if(q.moveToFirst())return;}
        db.insertWithOnConflict("observations",null,v,SQLiteDatabase.CONFLICT_IGNORE);
    }
    static final class Row{
        final String source;final long measured,received;final Double lat,lon,accuracy,speed;final int activity,transition;
        Row(Cursor q){source=q.getString(0);measured=q.getLong(1);received=q.getLong(2);lat=num(q,3);lon=num(q,4);accuracy=num(q,5);speed=num(q,6);activity=q.getInt(7);transition=q.getInt(8);}
        private static Double num(Cursor q,int i){return q.isNull(i)?null:q.getDouble(i);}
    }
    synchronized ArrayList<Row> rows(long start,long end,int limit){
        SQLiteDatabase db=getWritableDatabase();prune(db,System.currentTimeMillis());
        ArrayList<Row> out=new ArrayList<>();
        try(Cursor q=db.rawQuery("SELECT source,measured,received,lat,lon,accuracy,speed,activity,transition FROM observations WHERE received>=? AND received<? ORDER BY received DESC,measured DESC LIMIT ?",new String[]{Long.toString(start),Long.toString(end),Integer.toString(limit)})){while(q.moveToNext())out.add(new Row(q));}
        return out;
    }
    synchronized int[] counts(long start,long end){
        int[] n=new int[4];String[] args={Long.toString(start),Long.toString(end)};
        SQLiteDatabase db=getReadableDatabase();
        try(Cursor q=db.rawQuery("SELECT source,count(*) FROM observations WHERE received>=? AND received<? GROUP BY source",args)){
            while(q.moveToNext()){String s=q.getString(0);n[s.equals("PASSIVE")?0:s.equals("CACHE")?1:2]=q.getInt(1);}
        }
        try(Cursor q=db.rawQuery("SELECT count(*) FROM (SELECT DISTINCT measured,elapsed FROM observations WHERE source IN ('PASSIVE','CACHE') AND received>=? AND received<?)",args)){if(q.moveToFirst())n[3]=q.getInt(0);}
        return n;
    }
    synchronized void clear(){
        if(enabled())throw new IllegalStateException("stop first");
        getWritableDatabase().delete("observations",null,null);
        prefs().edit().remove("attempts").remove("cache_new").remove("cache_duplicate").remove("cache_null").remove("cache_invalid").remove("cache_error").remove("last_probe").remove("cache_state").apply();
    }
}
