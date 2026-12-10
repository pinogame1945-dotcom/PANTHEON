package com.pantheon.personal;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.util.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
final class ArgusStore extends SQLiteOpenHelper {
    ArgusStore(Context c){super(c,"argus.db",null,1);}
    @Override public void onCreate(SQLiteDatabase db){db.execSQL("CREATE TABLE archive (id TEXT PRIMARY KEY, source TEXT NOT NULL, body TEXT NOT NULL, observed INTEGER NOT NULL)");db.execSQL("CREATE INDEX argus_observed ON archive(observed DESC)");}
    @Override public void onUpgrade(SQLiteDatabase db,int a,int b){throw new IllegalStateException("Unknown ARGUS schema");}
    static final class Item {final String id,source,body;final long time;Item(String i,String s,String b,long t){id=i;source=s;body=b;time=t;}}
    static String digest(String s){try{byte[] h=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));StringBuilder b=new StringBuilder();for(byte x:h)b.append(String.format(Locale.ROOT,"%02x",x&255));return b.toString();}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    boolean save(String source,String body,long time){
        if(body==null||body.trim().isEmpty()||body.length()>32000)return false;
        String id=ArgusRules.postId(body);
        id=id.isEmpty()?source+":"+digest(body+(source.equals("notification")?"\n"+time:"")):"post:"+id;
        ContentValues v=new ContentValues();v.put("id",id);v.put("source",source);v.put("body",body);v.put("observed",time);
        return getWritableDatabase().insertWithOnConflict("archive",null,v,SQLiteDatabase.CONFLICT_IGNORE)!=-1;
    }
    ArrayList<Item> list(int limit){
        ArrayList<Item> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().query("archive",null,null,null,null,null,"observed DESC",String.valueOf(limit))){while(c.moveToNext())out.add(new Item(c.getString(0),c.getString(1),c.getString(2),c.getLong(3)));}
        return out;
    }
    int count(){return (int)android.database.DatabaseUtils.queryNumEntries(getReadableDatabase(),"archive");}
    void delete(String id){getWritableDatabase().delete("archive","id=?",new String[]{id});}
    void clear(){getWritableDatabase().delete("archive",null,null);}
}
