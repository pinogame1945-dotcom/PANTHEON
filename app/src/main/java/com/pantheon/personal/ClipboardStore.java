package com.pantheon.personal;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;

final class ClipboardStore extends SQLiteOpenHelper {
    private static ClipboardStore instance;
    static synchronized ClipboardStore get(Context c){
        if(instance==null)instance=new ClipboardStore(c.getApplicationContext());return instance;
    }
    private final Context context;
    private ClipboardStore(Context c){super(c,"clipboard_history.db",null,1);context=c;}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE clips (_id INTEGER PRIMARY KEY, body TEXT NOT NULL UNIQUE, created INTEGER NOT NULL, touched INTEGER NOT NULL, pinned INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX clips_order ON clips(pinned DESC,touched DESC)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion){}
    static final class Entry{
        long id,time;String preview;boolean pinned;
        Entry(long id,String preview,long time,boolean pinned){this.id=id;this.preview=preview;this.time=time;this.pinned=pinned;}
    }
    synchronized boolean save(String text){
        if(text==null||text.isEmpty())return false;
        SQLiteDatabase db=getWritableDatabase();long now=System.currentTimeMillis();
        ContentValues v=new ContentValues();v.put("body",text);v.put("created",now);v.put("touched",now);
        long id=db.insertWithOnConflict("clips",null,v,SQLiteDatabase.CONFLICT_IGNORE);
        if(id==-1){ContentValues u=new ContentValues();u.put("touched",now);db.update("clips",u,"body=?",new String[]{text});}
        return true;
    }
    synchronized boolean capture(Context c){return capture(c,false);}
    synchronized boolean capture(Context c,boolean force){
        try{
            ClipboardManager cm=(ClipboardManager)c.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip=cm.getPrimaryClip();if(clip==null||clip.getItemCount()==0)return false;
            ClipDescription desc=clip.getDescription();
            long stamp=desc==null?0:desc.getTimestamp();
            StringBuilder b=new StringBuilder();
            for(int i=0;i<clip.getItemCount();i++){CharSequence t=clip.getItemAt(i).getText();if(t==null)continue;if(b.length()>0)b.append('\n');b.append(t);}
            String text=b.toString();if(text.isEmpty())return false;
            android.content.SharedPreferences prefs=context.getSharedPreferences("clipboard_capture",Context.MODE_PRIVATE);
            String marker=stamp+":"+digest(text);
            if(!force&&marker.equals(prefs.getString("last","")))return false;
            if(!save(text))return false;prefs.edit().putString("last",marker).apply();return true;
        }catch(RuntimeException e){return false;}
    }
    private static String digest(String value){
        try{byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));return android.util.Base64.encodeToString(hash,android.util.Base64.NO_WRAP);}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    synchronized ArrayList<Entry> list(String q,boolean pinned,int limit){
        ArrayList<Entry> out=new ArrayList<>();String where=(pinned?"pinned=1 AND ":"")+"instr(lower(body),lower(?))>0";
        try(Cursor c=getReadableDatabase().query("clips",new String[]{"_id","substr(body,1,300)","touched","pinned"},where,new String[]{q==null?"":q},null,null,"pinned DESC,touched DESC,_id DESC",Integer.toString(limit))){while(c.moveToNext())out.add(new Entry(c.getLong(0),c.getString(1),c.getLong(2),c.getInt(3)!=0));}
        return out;
    }
    synchronized int count(){try(Cursor c=getReadableDatabase().rawQuery("SELECT count(*) FROM clips",null)){return c.moveToFirst()?c.getInt(0):0;}}
    synchronized String read(long id){
        // Fetch long entries in chunks to avoid CursorWindow limits.
        StringBuilder b=new StringBuilder();int offset=1;
        while(true){try(Cursor c=getReadableDatabase().rawQuery("SELECT substr(body,?,32768) FROM clips WHERE _id=?",new String[]{String.valueOf(offset),String.valueOf(id)})){if(!c.moveToFirst())return null;String part=c.getString(0);if(part==null||part.isEmpty())break;b.append(part);int n=part.codePointCount(0,part.length());if(n<32768)break;offset+=n;}}
        return b.toString();
    }
    synchronized void pin(long id,boolean pinned){ContentValues v=new ContentValues();v.put("pinned",pinned?1:0);getWritableDatabase().update("clips",v,"_id=?",new String[]{String.valueOf(id)});}
    synchronized void delete(long id){getWritableDatabase().delete("clips","_id=?",new String[]{String.valueOf(id)});}
    synchronized void clearUnpinned(){getWritableDatabase().delete("clips","pinned=0",null);}
}
