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
    private final Context app;
    static synchronized InboxStore get(Context c) {
        if(instance==null)instance=new InboxStore(c.getApplicationContext());
        return instance;
    }
    private InboxStore(Context c) {
        super(c,"inbox.db",null,3);
        app=c.getApplicationContext();
    }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE messages (local_id INTEGER PRIMARY KEY AUTOINCREMENT, message_id TEXT NOT NULL, sender TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, priority TEXT NOT NULL, created_at TEXT NOT NULL, saved_at INTEGER NOT NULL, ack_at TEXT, notified INTEGER NOT NULL DEFAULT 0, opened INTEGER NOT NULL DEFAULT 0, category TEXT NOT NULL DEFAULT 'spontaneous', task_id TEXT, task_name TEXT, run_id TEXT, UNIQUE(sender,message_id))");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int a,int b) {
        if(a==1&&b==3) {
            db.execSQL("ALTER TABLE messages RENAME TO messages_v1");
            onCreate(db);
            db.execSQL("INSERT INTO messages (local_id,message_id,sender,title,body,priority,created_at,saved_at,ack_at,notified,opened) SELECT local_id,message_id,sender,title,body,priority,created_at,saved_at,ack_at,notified,opened FROM messages_v1");
            db.execSQL("DROP TABLE messages_v1");
        } else if(a==2&&b==3) {
            db.execSQL("ALTER TABLE messages ADD COLUMN category TEXT NOT NULL DEFAULT 'spontaneous'");
            db.execSQL("ALTER TABLE messages ADD COLUMN task_id TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN task_name TEXT");
            db.execSQL("ALTER TABLE messages ADD COLUMN run_id TEXT");
        } else throw new IllegalStateException("Unknown schema");
    }
    static final class Row {
        final long localId,saved;
        final String id,sender,title,body,priority,created,ack,category,taskId,taskName,runId;
        final boolean notified,opened;
        Row(Cursor c) {
            localId=c.getLong(0);
            id=c.getString(1);
            sender=c.getString(2);
            title=c.getString(3);
            body=c.getString(4);
            priority=c.getString(5);
            created=c.getString(6);
            saved=c.getLong(7);
            ack=c.getString(8);
            notified=c.getInt(9)!=0;
            opened=c.getInt(10)!=0;
            category=c.getString(11);
            taskId=c.getString(12);
            taskName=c.getString(13);
            runId=c.getString(14);
        }
    }
    private static final String[] COLS={
        "local_id","message_id","sender","title","body","priority","created_at","saved_at","ack_at","notified","opened","category","task_id","task_name","run_id"
    };
    boolean save(InboxClient.Message m) throws Exception {
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try {
            Row old=find(m.sender,m.id);
            if(old!=null) {
                if(!old.sender.equals(m.sender)||!old.title.equals(m.title)||!old.body.equals(m.body)||!old.priority.equals(m.priority)||!old.created.equals(m.created)||!old.category.equals(m.category)||!java.util.Objects.equals(old.taskId,m.taskId)||!java.util.Objects.equals(old.taskName,m.taskName)||!java.util.Objects.equals(old.runId,m.runId))throw new IOException("Conflicting message ID");
                db.setTransactionSuccessful();
                return false;
            }
            ContentValues v=new ContentValues();
            v.put("message_id",m.id);
            v.put("sender",m.sender);
            v.put("title",m.title);
            v.put("body",m.body);
            v.put("priority",m.priority);
            v.put("created_at",m.created);
            v.put("saved_at",System.currentTimeMillis());
            v.put("category",m.category);
            v.put("task_id",m.taskId);
            v.put("task_name",m.taskName);
            v.put("run_id",m.runId);
            db.insertOrThrow("messages",null,v);
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
            PantheonWidget.requestRefresh(app);
        }
    }
    Row find(String sender,String id) {
        try(Cursor c=getReadableDatabase().query("messages",COLS,"sender=? AND message_id=?",new String[]{
            sender,id
        },null,null,null)) {
            return c.moveToFirst()?new Row(c):null;
        }
    }
    private ArrayList<Row> rows(String where,String[] args,String order,String limit) {
        ArrayList<Row> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().query("messages",COLS,where,args,null,null,order,limit)) {
            while(c.moveToNext())out.add(new Row(c));
        }
        return out;
    }
    ArrayList<Row> recent(String category,int limit) {
        return rows("category=?",new String[]{
            category
        },"julianday(created_at) DESC, local_id DESC",String.valueOf(limit));
    }
    Row newestVoice() {
        ArrayList<Row> rows=rows("category=? AND opened=0",new String[]{
            "spontaneous"
        },"julianday(created_at) DESC, local_id DESC","1");
        if(rows.isEmpty())rows=recent("spontaneous",1);
        return rows.isEmpty()?null:rows.get(0);
    }
    int unread(String category) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT COUNT(*) FROM messages WHERE category=? AND opened=0",new String[]{
            category
        })) {
            return c.moveToFirst()?c.getInt(0):0;
        }
    }
    ArrayList<Row> unacked(String sender) {
        return rows("sender=? AND ack_at IS NULL",new String[]{
            sender
        },"local_id ASC",null);
    }
    ArrayList<Row> unnotified(String sender) {
        return rows("sender=? AND notified=0 AND opened=0",new String[]{
            sender
        },"local_id ASC",null);
    }
    void acked(String sender,String id,String at) {
        ContentValues v=new ContentValues();
        v.put("ack_at",at);
        getWritableDatabase().update("messages",v,"sender=? AND message_id=?",new String[]{
            sender,id
        });
    }
    void notified(String sender,String id) {
        ContentValues v=new ContentValues();
        v.put("notified",1);
        getWritableDatabase().update("messages",v,"sender=? AND message_id=?",new String[]{
            sender,id
        });
    }
    void opened(String sender,String id) {
        ContentValues v=new ContentValues();
        v.put("opened",1);
        getWritableDatabase().update("messages",v,"sender=? AND message_id=?",new String[]{
            sender,id
        });
        PantheonWidget.requestRefresh(app);
    }
}
