package com.pantheon.personal;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import org.json.*;
import java.util.*;

/** Local observation history. Missing counts are never converted to zero. */
final class GateHistory extends SQLiteOpenHelper {
    GateHistory(Context c){super(c,"gate-history.db",null,1);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE samples(store TEXT NOT NULL, sample_key TEXT NOT NULL, observed INTEGER NOT NULL, official TEXT, count INTEGER, condition TEXT, PRIMARY KEY(store,sample_key))");
        db.execSQL("CREATE INDEX samples_time ON samples(store,observed)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int old,int next){}
    void record(JSONObject result)throws JSONException{
        long time=result.getLong("captured_at_ms");JSONArray rows=result.getJSONArray("stores");
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.getJSONObject(i);String store=row.getString("store");
                String official=row.isNull("sync_at")?null:row.getString("sync_at");
                // A time-only label repeats daily; scope it to the local Japanese calendar day.
                String day=java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.of("Asia/Tokyo")).toLocalDate().toString();
                String key=official==null?"bucket:"+time/900000L:
                    "official:"+(official.matches("[0-9]{1,2}:[0-9]{2}(:[0-9]{2})?")?day+" ":"")+official;
                ContentValues v=new ContentValues();v.put("store",store);v.put("sample_key",key);v.put("observed",time);
                v.put("official",official);if(row.isNull("count"))v.putNull("count");else v.put("count",row.getInt("count"));
                v.put("condition",row.optString("condition","不明"));
                db.insertWithOnConflict("samples",null,v,SQLiteDatabase.CONFLICT_IGNORE);
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    List<String> stores(){
        ArrayList<String> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT DISTINCT store FROM samples ORDER BY store",null)){while(c.moveToNext())out.add(c.getString(0));}
        return out;
    }
    static final class Sample{
        final long time;final int count;
        Sample(long t,int n){time=t;count=n;}
    }
    List<Sample> samples(String store,long since){
        ArrayList<Sample> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT observed,count FROM samples WHERE store=? AND observed>=? AND count IS NOT NULL ORDER BY observed",new String[]{store,Long.toString(since)})){
            while(c.moveToNext())out.add(new Sample(c.getLong(0),c.getInt(1)));
        }
        return out;
    }
}
