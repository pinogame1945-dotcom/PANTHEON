package com.pantheon.personal;

import java.io.IOException;
import java.util.*;

final class InboxSyncTest {
    static class Row {
        final String id,body;boolean notified,acked;
        Row(String id,String body){this.id=id;this.body=body;}
    }
    static final class Fake implements InboxSync.Adapter<Row,Row> {
        Map<String,Row> db=new LinkedHashMap<>();List<String> trace=new ArrayList<>();
        String failSave,failAck,failNotify;boolean stopped,stopAfterSave,authFailure;
        public String deliveryId(Row r){return r==null?null:r.id;}
        public boolean save(Row r)throws Exception{
            if(r==null)throw new IOException("invalid");
            trace.add("save:"+r.id);
            if(r.id.equals(failSave))throw new IOException("disk");
            Row old=db.get(r.id);
            if(old!=null){if(!old.body.equals(r.body))throw new IOException("conflict");return false;}
            db.put(r.id,r);if(stopAfterSave)stopped=true;return true;
        }
        public List<Row> unnotified(){List<Row> out=new ArrayList<>();for(Row r:db.values())if(!r.notified)out.add(r);return out;}
        public List<Row> unacked(){List<Row> out=new ArrayList<>();for(Row r:db.values())if(!r.acked)out.add(r);return out;}
        public String rowId(Row r){return r.id;}
        public void notify(Row r)throws Exception{check(db.containsKey(r.id));trace.add("notify:"+r.id);if(r.id.equals(failNotify))throw new IOException("notify");r.notified=true;}
        public void ack(Row r)throws Exception{check(db.containsKey(r.id));trace.add("ack:"+r.id);if(r.id.equals(failAck))throw new IOException("ack");r.acked=true;}
        public boolean stopAck(Exception e){return authFailure;}
        public boolean stopped(){return stopped;}
        public void error(String stage,Exception e){trace.add("error:"+stage);}
    }
    static Row msg(String id){return new Row(id,"body");}
    static void check(boolean condition){if(!condition)throw new AssertionError();}
    static void fails(Fake f,List<Row> input)throws Exception{try{InboxSync.run(input,f);throw new AssertionError("expected exception");}catch(IOException expected){}}
    public static void main(String[] args)throws Exception{
        Fake f=new Fake();check(InboxSync.run(List.of(msg("a")),f)==1);
        check(f.trace.equals(List.of("save:a","notify:a","ack:a")));
        check(InboxSync.run(List.of(msg("a")),f)==0);check(f.db.size()==1);
        f=new Fake();f.failSave="a";fails(f,List.of(msg("a"),msg("b")));check(!f.db.containsKey("a"));check(!f.trace.contains("ack:a"));check(f.db.get("b").acked);
        f=new Fake();f.failAck="a";fails(f,List.of(msg("a")));check(f.db.get("a").notified&&!f.db.get("a").acked);
        f.failAck=null;f.trace.clear();check(InboxSync.run(List.of(msg("a")),f)==0);check(f.trace.equals(List.of("save:a","ack:a")));
        f=new Fake();f.failAck="a";fails(f,List.of(msg("a")));f.failAck=null;f.trace.clear();
        fails(f,List.of(new Row("a","conflicting"),msg("b")));check(!f.trace.contains("ack:a"));check(f.db.get("b").acked);
        f=new Fake();f.stopAfterSave=true;check(InboxSync.run(List.of(msg("a")),f)==1);check(!f.db.get("a").acked);f.stopped=false;f.stopAfterSave=false;check(InboxSync.run(List.of(msg("a")),f)==0);check(f.db.get("a").acked);
        f=new Fake();f.failNotify="a";fails(f,List.of(msg("a")));check(f.db.get("a").acked&&!f.db.get("a").notified);f.failNotify=null;InboxSync.run(List.of(),f);check(f.db.get("a").notified);
        f=new Fake();f.failAck="a";f.authFailure=true;fails(f,List.of(msg("a"),msg("b")));check(!f.trace.contains("ack:b"));
        f=new Fake();fails(f,Arrays.asList(null,msg("b")));check(!f.db.get("b").acked);
        System.out.println("InboxSync PASS (save, duplicate, storage failure, ACK retry, conflict, cancellation, notification retry, authorization, malformed delivery)");
    }
}
