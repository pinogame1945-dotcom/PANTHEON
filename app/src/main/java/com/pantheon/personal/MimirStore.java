package com.pantheon.personal;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

final class MimirStore extends SQLiteOpenHelper {
    static final long DAY=86400000L,TIMEOUT=3600000L;
    static final int DAILY_CAP=12,QUEUE_CAP=8;
    private static MimirStore instance;
    static synchronized MimirStore get(Context c){if(instance==null)instance=new MimirStore(c.getApplicationContext());return instance;}
    private MimirStore(Context c){super(c,"mimir.db",null,1);setWriteAheadLoggingEnabled(true);}
    @Override public void onConfigure(SQLiteDatabase db){db.setForeignKeyConstraintsEnabled(true);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE topics (id TEXT PRIMARY KEY,name TEXT NOT NULL,objective TEXT NOT NULL,actor TEXT NOT NULL,max_items INTEGER NOT NULL,interval_hours INTEGER NOT NULL,enabled INTEGER NOT NULL,next_at INTEGER NOT NULL,share_context INTEGER NOT NULL,created INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE collection_runs (id TEXT PRIMARY KEY,topic_id TEXT,topic TEXT NOT NULL,objective TEXT NOT NULL,actor TEXT NOT NULL,max_items INTEGER NOT NULL,prompt TEXT NOT NULL,status TEXT NOT NULL,job_id TEXT,queued INTEGER NOT NULL,check_at INTEGER NOT NULL,finished INTEGER NOT NULL DEFAULT 0,raw TEXT,error TEXT,added INTEGER NOT NULL DEFAULT 0,duplicates INTEGER NOT NULL DEFAULT 0,conflicts INTEGER NOT NULL DEFAULT 0,next_topics TEXT NOT NULL DEFAULT '[]')");
        db.execSQL("CREATE INDEX mimir_runs_due ON collection_runs(status,check_at)");
        db.execSQL("CREATE TABLE knowledge (id TEXT PRIMARY KEY,topic_id TEXT,topic TEXT NOT NULL,title TEXT NOT NULL,title_key TEXT NOT NULL,content TEXT NOT NULL,category TEXT NOT NULL,type TEXT NOT NULL,status TEXT NOT NULL,author TEXT NOT NULL,importance TEXT NOT NULL,tags TEXT NOT NULL,sources TEXT NOT NULL,created INTEGER NOT NULL,updated INTEGER NOT NULL,reviewed INTEGER NOT NULL DEFAULT 0,hash TEXT NOT NULL,run_id TEXT,UNIQUE(author,hash))");
        db.execSQL("CREATE INDEX mimir_knowledge_title ON knowledge(title_key)");
        db.execSQL("CREATE INDEX mimir_knowledge_topic ON knowledge(topic_id,updated DESC)");
        db.execSQL("CREATE INDEX mimir_knowledge_time ON knowledge(updated DESC)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int a,int b){}
    static String uid(){return UUID.randomUUID().toString();}
    private static String checked(String s,int max){s=s==null?"":s.trim();if(s.isEmpty()||s.length()>max||s.indexOf(0)>=0)throw new IllegalArgumentException("入力の長さを確認してください");return s;}
    private static String key(String s){return MemoriaQuery.normalize(s).replaceAll("\\s+"," ").trim();}
    static String hash(String title,String content){
        try{byte[] d=MessageDigest.getInstance("SHA-256").digest((key(title)+"\u0000"+key(content)).getBytes(StandardCharsets.UTF_8));StringBuilder b=new StringBuilder();for(byte x:d)b.append(String.format(Locale.ROOT,"%02x",x&255));return b.toString();}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    private static long scalar(SQLiteDatabase db,String sql,String...args){try(Cursor c=db.rawQuery(sql,args)){return c.moveToFirst()?c.getLong(0):0;}}
    static final class Topic{
        String id,name,objective,actor;int max,hours;boolean enabled,share;long next;
        Topic(Cursor c){id=c.getString(0);name=c.getString(1);objective=c.getString(2);actor=c.getString(3);max=c.getInt(4);hours=c.getInt(5);enabled=c.getInt(6)!=0;next=c.getLong(7);share=c.getInt(8)!=0;}
    }
    private static final String T="id,name,objective,actor,max_items,interval_hours,enabled,next_at,share_context";
    synchronized ArrayList<Topic> topics(){ArrayList<Topic> a=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT "+T+" FROM topics ORDER BY created DESC",null)){while(c.moveToNext())a.add(new Topic(c));}return a;}
    synchronized void saveTopic(String id,String name,String objective,String actor,int max,int hours,boolean enabled,boolean share){
        name=checked(name,120);objective=checked(objective,1500);if(!Arrays.asList("chatgpt","muse").contains(actor)||max<1||max>20||hours<1||hours>168)throw new IllegalArgumentException("設定不正");
        ContentValues v=new ContentValues();v.put("name",name);v.put("objective",objective);v.put("actor",actor);v.put("max_items",max);v.put("interval_hours",hours);v.put("enabled",enabled?1:0);v.put("next_at",enabled?System.currentTimeMillis()+hours*3600000L:0);v.put("share_context",share?1:0);
        SQLiteDatabase db=getWritableDatabase();if(id==null){v.put("id",uid());v.put("created",System.currentTimeMillis());db.insertOrThrow("topics",null,v);}else db.update("topics",v,"id=?",new String[]{id});
    }
    synchronized void deleteTopic(String id){getWritableDatabase().delete("topics","id=?",new String[]{id});}
    private JSONArray context(SQLiteDatabase db,String topicId)throws JSONException{
        JSONArray a=new JSONArray();if(topicId==null)return a;
        // Only AI-origin research of this topic, never manually registered or unrelated records.
        try(Cursor c=db.rawQuery("SELECT id,title,substr(content,1,240),status FROM knowledge WHERE topic_id=? AND author IN ('chatgpt','muse') AND status<>'DISPUTED' ORDER BY updated DESC LIMIT 20",new String[]{topicId})){
            while(c.moveToNext())a.put(new JSONObject().put("id",c.getString(0)).put("title",c.getString(1)).put("summary",c.getString(2)).put("status",c.getString(3)));
        }return a;
    }
    private String enqueue(SQLiteDatabase db,String topicId,String name,String objective,String actor,int max,boolean share,long now)throws JSONException{
        if(scalar(db,"SELECT count(*) FROM collection_runs WHERE queued>=?",Long.toString(now-DAY))>=DAILY_CAP)throw new IllegalStateException("24時間の収集上限（12回）");
        if(scalar(db,"SELECT count(*) FROM collection_runs WHERE status IN ('queued','waiting')")>=QUEUE_CAP)throw new IllegalStateException("収集待ち上限（8件）");
        if(topicId!=null&&scalar(db,"SELECT count(*) FROM collection_runs WHERE topic_id=? AND status IN ('queued','waiting')",topicId)>0)throw new IllegalStateException("同じテーマを実行中");
        String id=uid(),prompt=MimirProtocol.prompt(id,name,objective,max,share?context(db,topicId):new JSONArray());
        ContentValues v=new ContentValues();v.put("id",id);v.put("topic_id",topicId);v.put("topic",name);v.put("objective",objective);v.put("actor",actor);v.put("max_items",max);v.put("prompt",prompt);v.put("status","queued");v.put("queued",now);v.put("check_at",now);db.insertOrThrow("collection_runs",null,v);return id;
    }
    synchronized String manualRun(String name,String objective,String actor,int max)throws JSONException{
        name=checked(name,120);objective=checked(objective,1500);if(!Arrays.asList("chatgpt","muse").contains(actor)||max<1||max>20)throw new IllegalArgumentException("設定不正");
        return enqueue(getWritableDatabase(),null,name,objective,actor,max,false,System.currentTimeMillis());
    }
    synchronized String runTopic(String id)throws JSONException{
        SQLiteDatabase db=getWritableDatabase();try(Cursor c=db.rawQuery("SELECT "+T+" FROM topics WHERE id=?",new String[]{id})){
            if(!c.moveToFirst())throw new IllegalArgumentException("テーマなし");Topic t=new Topic(c);return enqueue(db,t.id,t.name,t.objective,t.actor,t.max,t.share,System.currentTimeMillis());
        }
    }
    synchronized void enqueueDue(long now)throws JSONException{
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            ArrayList<Topic> due=new ArrayList<>();
            try(Cursor c=db.rawQuery("SELECT "+T+" FROM topics WHERE enabled=1 AND next_at<=? ORDER BY next_at,id LIMIT 20",new String[]{Long.toString(now)})){while(c.moveToNext())due.add(new Topic(c));}
            for(Topic t:due){
                long next=now+t.hours*3600000L;
                try{enqueue(db,t.id,t.name,t.objective,t.actor,t.max,t.share,now);}
                catch(IllegalStateException e){next=now+3600000L;}
                ContentValues v=new ContentValues();v.put("next_at",next);db.update("topics",v,"id=?",new String[]{t.id});
            }db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    static final class Run{
        String id,topicId,topic,actor,prompt,status,job,error,next;long queued,check;int max,added,duplicates,conflicts;
        Run(Cursor c){id=c.getString(0);topicId=c.getString(1);topic=c.getString(2);actor=c.getString(3);prompt=c.getString(4);status=c.getString(5);job=c.getString(6);queued=c.getLong(7);check=c.getLong(8);max=c.getInt(9);error=c.getString(10);added=c.getInt(11);duplicates=c.getInt(12);conflicts=c.getInt(13);next=c.getString(14);}
    }
    private static final String R="id,topic_id,topic,actor,prompt,status,job_id,queued,check_at,max_items,error,added,duplicates,conflicts,next_topics";
    synchronized ArrayList<Run> runs(boolean due,int limit){
        ArrayList<Run> a=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT "+R+" FROM collection_runs "+(due?"WHERE status IN ('queued','waiting') AND check_at<=? ORDER BY check_at,queued":"ORDER BY queued DESC")+" LIMIT "+limit,due?new String[]{Long.toString(System.currentTimeMillis())}:null)){while(c.moveToNext())a.add(new Run(c));}return a;
    }
    synchronized long nextWork(){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT MIN(at) FROM (SELECT next_at AS at FROM topics WHERE enabled=1 UNION ALL SELECT check_at AS at FROM collection_runs WHERE status IN ('queued','waiting'))",null)){return c.moveToFirst()&&!c.isNull(0)?c.getLong(0):Long.MAX_VALUE;}
    }
    private void patch(String id,ContentValues v){getWritableDatabase().update("collection_runs",v,"id=? AND status IN ('queued','waiting')",new String[]{id});}
    synchronized void waiting(String id,String job,long at,String error){ContentValues v=new ContentValues();v.put("status",job==null?"queued":"waiting");v.put("job_id",job);v.put("check_at",at);v.put("error",error);patch(id,v);}
    synchronized void fail(String id,String status,String error,String raw){ContentValues v=new ContentValues();v.put("status",status);v.put("error",error);v.put("finished",System.currentTimeMillis());if(raw!=null)v.put("raw",raw.length()>MimirProtocol.MAX_REPLY?raw.substring(0,MimirProtocol.MAX_REPLY):raw);patch(id,v);}
    synchronized void cancel(String id){fail(id,"cancelled","端末側の処理を停止（送信済みのAI処理は停止できません）",null);}
    private boolean insert(SQLiteDatabase db,String topicId,String topic,String title,String body,String category,String type,String author,String importance,String tags,String sources,String runId,String status){
        long now=System.currentTimeMillis();ContentValues v=new ContentValues();
        v.put("id",uid());v.put("topic_id",topicId);v.put("topic",topic);v.put("title",title);v.put("title_key",key(title));v.put("content",body);v.put("category",category);v.put("type",type);v.put("status",status);v.put("author",author);v.put("importance",importance);v.put("tags",tags);v.put("sources",sources);v.put("created",now);v.put("updated",now);v.put("hash",hash(title,body));v.put("run_id",runId);
        return db.insertWithOnConflict("knowledge",null,v,SQLiteDatabase.CONFLICT_IGNORE)!=-1;
    }
    synchronized boolean manualKnowledge(String title,String body,String category){
        return insert(getWritableDatabase(),null,"手動登録",checked(title,240),checked(body,6000),checked(category,120),"user","YOU","normal","[]","[]",null,"USER");
    }
    synchronized void finish(Run r,String raw,MimirProtocol.Reply reply){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            if(scalar(db,"SELECT count(*) FROM collection_runs WHERE id=? AND status IN ('queued','waiting')",r.id)==0)return;
            int added=0,duplicates=0,conflicts=0;
            for(MimirProtocol.Item item:reply.items){
                String h=hash(item.title,item.content);
                if(scalar(db,"SELECT count(*) FROM knowledge WHERE hash=?",h)>0){duplicates++;continue;}
                boolean conflict=scalar(db,"SELECT count(*) FROM knowledge WHERE title_key=?",key(item.title))>0;
                if(insert(db,r.topicId,r.topic,item.title,item.content,item.category,item.type,r.actor,item.importance,item.tags,item.sources,r.id,conflict?"DISPUTED":"UNVERIFIED")){added++;if(conflict)conflicts++;}
                else duplicates++;
            }
            ContentValues v=new ContentValues();v.put("status","completed");v.put("finished",System.currentTimeMillis());v.put("raw",raw);v.putNull("error");v.put("added",added);v.put("duplicates",duplicates);v.put("conflicts",conflicts);v.put("next_topics",reply.next);patch(r.id,v);db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    static final class Knowledge{
        String id,title,content,category,type,status,author,importance,tags,sources,topic;long updated;
        Knowledge(Cursor c){id=c.getString(0);title=c.getString(1);content=c.getString(2);category=c.getString(3);type=c.getString(4);status=c.getString(5);author=c.getString(6);importance=c.getString(7);tags=c.getString(8);sources=c.getString(9);topic=c.getString(10);updated=c.getLong(11);}
    }
    private static final String K="id,title,content,category,type,status,author,importance,tags,sources,topic,updated";
    synchronized ArrayList<Knowledge> knowledge(boolean review,int limit){
        ArrayList<Knowledge> a=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT id,title,substr(content,1,220),category,type,status,author,importance,tags,'[]',topic,updated FROM knowledge "+(review?"WHERE status IN ('UNVERIFIED','DISPUTED') ":"")+"ORDER BY updated DESC,id LIMIT "+limit,null)){while(c.moveToNext())a.add(new Knowledge(c));}return a;
    }
    synchronized Knowledge read(String id){try(Cursor c=getReadableDatabase().rawQuery("SELECT "+K+" FROM knowledge WHERE id=?",new String[]{id})){return c.moveToFirst()?new Knowledge(c):null;}}
    synchronized void review(String id){ContentValues v=new ContentValues();v.put("status","REVIEWED");v.put("reviewed",System.currentTimeMillis());getWritableDatabase().update("knowledge",v,"id=? AND status IN ('UNVERIFIED','DISPUTED')",new String[]{id});}
    synchronized void deleteKnowledge(String id){getWritableDatabase().delete("knowledge","id=?",new String[]{id});}
    synchronized String raw(String id){try(Cursor c=getReadableDatabase().rawQuery("SELECT raw FROM collection_runs WHERE id=?",new String[]{id})){return c.moveToFirst()?c.getString(0):null;}}
    synchronized long[] stats(){SQLiteDatabase db=getReadableDatabase();long now=System.currentTimeMillis();return new long[]{scalar(db,"SELECT count(*) FROM knowledge"),scalar(db,"SELECT count(*) FROM knowledge WHERE created>=?",Long.toString(ChronosStore.startOf(java.time.LocalDate.now()))),scalar(db,"SELECT count(*) FROM knowledge WHERE status='UNVERIFIED'"),scalar(db,"SELECT count(*) FROM knowledge WHERE status='DISPUTED'"),scalar(db,"SELECT count(*) FROM knowledge WHERE status='REVIEWED'"),scalar(db,"SELECT count(*) FROM knowledge WHERE status='USER'"),scalar(db,"SELECT count(*) FROM collection_runs WHERE status IN ('queued','waiting')"),scalar(db,"SELECT count(*) FROM collection_runs WHERE queued>=?",Long.toString(now-DAY))};}
    synchronized ArrayList<String> categories(){ArrayList<String> a=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT category,count(*) FROM knowledge GROUP BY category ORDER BY count(*) DESC LIMIT 20",null)){while(c.moveToNext())a.add(c.getString(0)+"  "+c.getInt(1)+"件");}return a;}
}
