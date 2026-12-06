package com.pantheon.personal;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.*;
import android.os.CancellationSignal;
import java.util.*;
/** Search live originals; no copied index, network or payload logging. */
final class MemoriaSearch {
    static final String[] LABELS={"すべて","通知","コピー","メモ","NEXUS","VOICE / INBOX","ROUTINE","CHRONOS","MIMIR"};
    static final int PAGE=60,CHUNK=16384;
    static final class Source {
        final SQLiteOpenHelper db;final String select;
        Source(SQLiteOpenHelper d,String s){db=d;select=s;}
    }
    static final class Hit {
        final int kind;final String id,title,preview,ref,aux;final long time;
        Hit(int k,String i,long t,String n,String p,String r,String a){kind=k;id=i;time=t;title=n;preview=p;ref=r;aux=a;}
    }
    static final class Result {
        final ArrayList<Hit> hits=new ArrayList<>();final ArrayList<String> errors=new ArrayList<>();long total;
    }
    private final Context c;private final HashMap<String,String> labels=new HashMap<>();
    MemoriaSearch(Context c){this.c=c.getApplicationContext();}
    private Source source(int k){
        switch(k){
            case 1:return new Source(NotificationStore.get(c),"SELECT CAST(_id AS TEXT) AS id,posted AS stamp,app||CASE WHEN title='' THEN '' ELSE ' · '||title END AS title,app||char(10)||title||char(10)||body||char(10)||details AS payload,pkg AS ref,'' AS aux FROM notices WHERE ongoing_hidden=0");
            case 2:return new Source(ClipboardStore.get(c),"SELECT CAST(_id AS TEXT) AS id,touched AS stamp,'クリップボード' AS title,body AS payload,'' AS ref,'' AS aux FROM clips");
            case 3:return new Source(ClipboardStore.get(c),"SELECT CAST(_id AS TEXT) AS id,touched AS stamp,CASE WHEN title='' THEN 'メモ' ELSE title END AS title,title||char(10)||body AS payload,'' AS ref,'' AS aux FROM notes");
            case 4:return new Source(NexusStore.get(c),"SELECT j.request_id AS id,j.created_local AS stamp,COALESCE(t.name,'NEXUS')||' · '||j.actor AS title,COALESCE(p.name,'')||char(10)||COALESCE(t.name,'')||char(10)||j.actor||char(10)||COALESCE(j.user_text,j.prompt)||char(10)||COALESCE(j.answer,'') AS payload,j.thread_id AS ref,COALESCE(t.project_id,'') AS aux FROM jobs j LEFT JOIN threads t ON t.id=j.thread_id LEFT JOIN projects p ON p.id=t.project_id");
            case 5:return new Source(InboxStore.get(c),"SELECT CAST(local_id AS TEXT) AS id,saved_at AS stamp,sender||' · '||title AS title,sender||char(10)||title||char(10)||body||char(10)||COALESCE(task_name,'') AS payload,message_id AS ref,sender AS aux FROM messages");
            case 6:return new Source(RoutineStore.get(c),"SELECT id,queued AS stamp,name AS title,name||char(10)||actor||char(10)||prompt||char(10)||COALESCE(answer,'')||char(10)||COALESCE(error,'') AS payload,id AS ref,'' AS aux FROM runs");
            case 7:return new Source(ChronosStore.get(c),"SELECT CAST(time AS TEXT)||':'||kind||':'||pkg AS id,time AS stamp,pkg AS title,pkg AS payload,CAST(kind AS TEXT) AS ref,'' AS aux FROM events");
            case 8:return new Source(MimirStore.get(c),"SELECT id,updated AS stamp,title,category||char(10)||status||char(10)||author||char(10)||topic||char(10)||content||char(10)||tags||char(10)||sources AS payload,id AS ref,'' AS aux FROM knowledge");
            default:throw new IllegalArgumentException("source");
        }
    }
    private String appLabel(String pkg){
        String name=labels.get(pkg);if(name!=null)return name;name=pkg;
        try{name=c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception ignored){}
        labels.put(pkg,name);return name;
    }
    private String chronosTitle(String pkg,String kind){
        switch(kind){case "1":return appLabel(pkg)+" · 前面化";case "2":return appLabel(pkg)+" · 前面から離脱";case "15":return "画面点灯";case "16":return "画面消灯";case "17":return "ロック画面表示";case "18":return "ロック画面解除";default:return pkg;}
    }
    private static String nz(String s){return s==null?"":s;}
    private static String sql(Source s){return "WITH records AS ("+s.select+") ";}
    private void prune(int k){
        if(k==1)NotificationStore.get(c).prune(false);
        if(k==7)ChronosStore.get(c).pruneForSearch();
    }
    private String payload(Source s,SQLiteDatabase db,String id,String first,long length,CancellationSignal cancel){
        StringBuilder b=new StringBuilder(first);
        int offset=first.codePointCount(0,first.length())+1;
        while(offset<=length){
            cancel.throwIfCanceled();
            try(Cursor q=db.rawQuery(sql(s)+"SELECT substr(payload,?,?) FROM records WHERE id=?",new String[]{Integer.toString(offset),Integer.toString(CHUNK),id},cancel)){
                if(!q.moveToFirst())return null;
                String part=nz(q.getString(0));if(part.isEmpty())break;b.append(part);offset+=part.codePointCount(0,part.length());
            }
        }
        return b.toString();
    }
    Result search(MemoriaQuery query,int source,long start,long end,int limit,CancellationSignal cancel){
        Result result=new Result();
        Comparator<Hit> order=Comparator.comparingLong((Hit h)->h.time).thenComparingInt(h->h.kind).thenComparing(h->h.id);
        PriorityQueue<Hit> top=new PriorityQueue<>(limit+1,order);
        for(int kind=1;kind<LABELS.length;kind++){
            if(source!=0&&kind!=source)continue;cancel.throwIfCanceled();
            try{
                prune(kind);Source s=source(kind);SQLiteDatabase db=s.db.getReadableDatabase();
                try(Cursor q=db.rawQuery(sql(s)+"SELECT id,stamp,substr(title,1,512),substr(payload,1,16384),length(payload),ref,aux FROM records WHERE stamp>=? AND stamp<?",new String[]{Long.toString(start),Long.toString(end)},cancel)){
                    while(q.moveToNext()){
                        cancel.throwIfCanceled();
                        String id=q.getString(0),title=nz(q.getString(2)),ref=nz(q.getString(5)),aux=nz(q.getString(6));long time=q.getLong(1);
                        if(kind==7)title=chronosTitle(title,ref);
                        String text=payload(s,db,id,nz(q.getString(3)),q.getLong(4),cancel);if(text==null)continue;
                        if(!query.matches(MemoriaQuery.normalize(title+"\n"+text)))continue;result.total++;
                        Hit hit=new Hit(kind,id,time,title,query.excerpt(text),ref,aux);
                        if(top.size()<limit)top.add(hit);else if(order.compare(hit,top.peek())>0){top.poll();top.add(hit);}
                    }
                }
            }catch(android.os.OperationCanceledException e){throw e;}
            catch(RuntimeException e){Diagnostics.record(c,"memoria_source",e);result.errors.add(LABELS[kind]);}
        }
        result.hits.addAll(top);result.hits.sort(order.reversed());return result;
    }
    String read(Hit hit,CancellationSignal cancel){
        prune(hit.kind);Source s=source(hit.kind);SQLiteDatabase db=s.db.getReadableDatabase();
        try(Cursor q=db.rawQuery(sql(s)+"SELECT substr(payload,1,16384),length(payload) FROM records WHERE id=?",new String[]{hit.id},cancel)){
            if(!q.moveToFirst())return null;return payload(s,db,hit.id,nz(q.getString(0)),q.getLong(1),cancel);
        }
    }
}
