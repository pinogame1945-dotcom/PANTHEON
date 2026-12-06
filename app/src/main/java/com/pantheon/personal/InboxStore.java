package com.pantheon.personal;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.io.IOException;

/** Device-local inbox. Server ACK follows committed insert, not UI display or notification. */
final class InboxStore extends SQLiteOpenHelper {
    private static InboxStore instance;
    static synchronized InboxStore get(Context c){if(instance==null)instance=new InboxStore(c.getApplicationContext());return instance;}
    private InboxStore(Context c){super(c,"inbox.db",null,1);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE messages (local_id INTEGER PRIMARY KEY AUTOINCREMENT, message_id TEXT NOT NULL UNIQUE, sender TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, priority TEXT NOT NULL, created_at TEXT NOT NULL, saved_at INTEGER NOT NULL, ack_at TEXT, notified INTEGER NOT NULL DEFAULT 0, opened INTEGER NOT NULL DEFAULT 0)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int a,int b){throw new IllegalStateException("Unknown schema");}
    static final class Row {
        final long localId,saved;final String id,sender,title,body,priority,created,ack;final boolean notified,opened;
        Row(Cursor c){localId=c.getLong(0);id=c.getString(1);sender=c.getString(2);title=c.getString(3);body=c.getString(4);priority=c.getString(5);created=c.getString(6);saved=c.getLong(7);ack=c.getString(8);notified=c.getInt(9)!=0;opened=c.getInt(10)!=0;}
    }
    private static final String[] COLS={"local_id","message_id","sender","title","body","priority","created_at","saved_at","ack_at","notified","opened"};
    boolean save(InboxClient.Message m) throws Exception {
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            Row old=find(m.id);
            if(old!=null){
                if(!old.sender.equals(m.sender)||!old.title.equals(m.title)||!old.body.equals(m.body)||!old.priority.equals(m.priority)||!old.created.equals(m.created))throw new IOException("Conflicting message ID");
                db.setTransactionSuccessful();return false;
            }
            ContentValues v=new ContentValues();v.put("message_id",m.id);v.put("sender",m.sender);v.put("title",m.title);v.put("body",m.body);v.put("priority",m.priority);v.put("created_at",m.created);v.put("saved_at",System.currentTimeMillis());
            db.insertOrThrow("messages",null,v);db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
    Row find(String id){try(Cursor c=getReadableDatabase().query("messages",COLS,"message_id=?",new String[]{id},null,null,null)){return c.moveToFirst()?new Row(c):null;}}
    private ArrayList<Row> rows(String where,String order,String limit){
        ArrayList<Row> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().query("messages",COLS,where,null,null,null,order,limit)){while(c.moveToNext())out.add(new Row(c));}
        return out;
    }
    ArrayList<Row> recent(int limit){return rows(null,"local_id DESC",String.valueOf(limit));}
    ArrayList<Row> unacked(){return rows("ack_at IS NULL","local_id ASC",null);}
    ArrayList<Row> unnotified(){return rows("notified=0 AND opened=0","local_id ASC",null);}
    void acked(String id,String at){ContentValues v=new ContentValues();v.put("ack_at",at);getWritableDatabase().update("messages",v,"message_id=?",new String[]{id});}
    void notified(String id){ContentValues v=new ContentValues();v.put("notified",1);getWritableDatabase().update("messages",v,"message_id=?",new String[]{id});}
    void opened(String id){ContentValues v=new ContentValues();v.put("opened",1);getWritableDatabase().update("messages",v,"message_id=?",new String[]{id});}
}
