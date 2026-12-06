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
    static synchronized ClipboardStore get(Context c) {
        if(instance==null)instance=new ClipboardStore(c.getApplicationContext());
        return instance;
    }
    private final Context context;
    private ClipboardStore(Context c) {
        super(c,"clipboard_history.db",null,2);
        context=c;
    }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE clips (_id INTEGER PRIMARY KEY, body TEXT NOT NULL UNIQUE, created INTEGER NOT NULL, touched INTEGER NOT NULL, pinned INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX clips_order ON clips(pinned DESC,touched DESC)");
        createNotes(db);
    }
    private void createNotes(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE notes (_id INTEGER PRIMARY KEY, title TEXT NOT NULL DEFAULT '', body TEXT NOT NULL, created INTEGER NOT NULL, touched INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX notes_order ON notes(touched DESC)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion) {
        if(oldVersion<2) {
            createNotes(db);
            db.execSQL("INSERT INTO notes (_id,title,body,created,touched) SELECT _id,'',body,created,touched FROM clips WHERE pinned=1");
            db.execSQL("UPDATE clips SET pinned=0 WHERE pinned=1");
        }
    }
    static final class Entry {
        long id,time;
        String preview,title;
        boolean note;
        Entry(long id,String preview,long time,String title,boolean note) {
            this.id=id;
            this.preview=preview;
            this.time=time;
            this.title=title;
            this.note=note;
        }
    }
    synchronized boolean save(String text) {
        if(text==null||text.isEmpty())return false;
        SQLiteDatabase db=getWritableDatabase();
        long now=System.currentTimeMillis();
        ContentValues v=new ContentValues();
        v.put("body",text);
        v.put("created",now);
        v.put("touched",now);
        long id=db.insertWithOnConflict("clips",null,v,SQLiteDatabase.CONFLICT_IGNORE);
        if(id==-1) {
            ContentValues u=new ContentValues();
            u.put("touched",now);
            db.update("clips",u,"body=?",new String[]{
                text
            });
        }
        return true;
    }
    synchronized boolean capture(Context c) {
        return capture(c,false);
    }
    synchronized boolean capture(Context c,boolean force) {
        try {
            ClipboardManager cm=(ClipboardManager)c.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip=cm.getPrimaryClip();
            if(clip==null||clip.getItemCount()==0)return false;
            ClipDescription desc=clip.getDescription();
            long stamp=desc==null?0:desc.getTimestamp();
            StringBuilder b=new StringBuilder();
            for(int i=0;i<clip.getItemCount();i++) {
                CharSequence t=clip.getItemAt(i).getText();
                if(t==null)continue;
                if(b.length()>0)b.append('\n');
                b.append(t);
            }
            String text=b.toString();
            if(text.isEmpty())return false;
            android.content.SharedPreferences prefs=context.getSharedPreferences("clipboard_capture",Context.MODE_PRIVATE);
            String marker=stamp+":"+digest(text);
            if(!force&&marker.equals(prefs.getString("last","")))return false;
            if(!save(text))return false;
            prefs.edit().putString("last",marker).apply();
            return true;
        } catch(RuntimeException e) {
            return false;
        }
    }
    private static String digest(String value) {
        try {
            byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return android.util.Base64.encodeToString(hash,android.util.Base64.NO_WRAP);
        }
        catch(java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
    private String table(boolean note) {
        return note?"notes":"clips";
    }
    synchronized ArrayList<Entry> list(String q,boolean note,int limit) {
        ArrayList<Entry> out=new ArrayList<>();
        String key=q==null?"":q;
        String where=note?"(instr(lower(body),lower(?))>0 OR instr(lower(title),lower(?))>0)":"instr(lower(body),lower(?))>0";
        try(Cursor c=getReadableDatabase().query(table(note),new String[]{
            "_id","substr(body,1,300)","touched",note?"title":"''","length(body)"
        },where,note?new String[]{
            key,key
        }:new String[]{
            key
        },null,null,"touched DESC,_id DESC",Integer.toString(limit))) {
            while(c.moveToNext())out.add(new Entry(c.getLong(0),c.getString(1)+(c.getLong(4)>300?"…":""),c.getLong(2),c.getString(3),note));
        }
        return out;
    }
    synchronized int count(boolean note) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT count(*) FROM "+table(note),null)) {
            return c.moveToFirst()?c.getInt(0):0;
        }
    }
    synchronized String read(long id,boolean note) {
        StringBuilder b=new StringBuilder();
        int offset=1;
        while(true) {
            try(Cursor c=getReadableDatabase().rawQuery("SELECT substr(body,?,32768) FROM "+table(note)+" WHERE _id=?",new String[]{
                String.valueOf(offset),String.valueOf(id)
            })) {
                if(!c.moveToFirst())return null;
                String part=c.getString(0);
                if(part==null||part.isEmpty())break;
                b.append(part);
                int n=part.codePointCount(0,part.length());
                if(n<32768)break;
                offset+=n;
            }
        }
        return b.toString();
    }
    synchronized long saveNote(long id,String title,String body) {
        if(body==null||title==null||(body.isEmpty()&&title.trim().isEmpty()))return -1;
        SQLiteDatabase db=getWritableDatabase();
        long now=System.currentTimeMillis();
        ContentValues v=new ContentValues();
        v.put("title",title.trim());
        v.put("body",body);
        v.put("touched",now);
        if(id<0) {
            v.put("created",now);
            return db.insertOrThrow("notes",null,v);
        }
        return db.update("notes",v,"_id=?",new String[]{
            String.valueOf(id)
        })==1?id:-1;
    }
    synchronized void delete(long id,boolean note) {
        getWritableDatabase().delete(table(note),"_id=?",new String[]{
            String.valueOf(id)
        });
    }
    synchronized void clearHistory() {
        getWritableDatabase().delete("clips",null,null);
    }
}
