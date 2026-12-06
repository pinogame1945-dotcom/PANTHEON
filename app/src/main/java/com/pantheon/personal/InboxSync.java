package com.pantheon.personal;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Only committed local rows may be acknowledged. Rejected deliveries block ACK of the same ID. */
final class InboxSync {
    interface Adapter<M,R> {
        String deliveryId(M message);
        boolean save(M message) throws Exception;
        List<R> unnotified() throws Exception;
        List<R> unacked() throws Exception;
        String rowId(R row);
        void notify(R row) throws Exception;
        void ack(R row) throws Exception;
        boolean stopAck(Exception e);
        boolean stopped();
        void error(String stage,Exception e);
    }
    static <M,R> int run(List<M> deliveries, Adapter<M,R> adapter) throws Exception {
        Set<String> blocked=new HashSet<>();
        int count=0;
        Exception problem=null;
        boolean unknownRejected=false;
        for(M message:deliveries) {
            if(adapter.stopped())return count;
            try {
                if(adapter.save(message))count++;
            } catch(Exception e) {
                String id=adapter.deliveryId(message);
                if(id==null)unknownRejected=true;
                else blocked.add(id);
                adapter.error("save",e);
                problem=e;
            }
        }
        for(R row:adapter.unnotified()) {
            if(adapter.stopped())return count;
            if(blocked.contains(adapter.rowId(row)))continue;
            try {
                adapter.notify(row);
            }
            catch(Exception e) {
                adapter.error("notify",e);
                problem=e;
            }
        }
        if(!unknownRejected) {
            for(R row:adapter.unacked()) {
                if(adapter.stopped())return count;
                if(blocked.contains(adapter.rowId(row)))continue;
                try {
                    adapter.ack(row);
                }
                catch(Exception e) {
                    adapter.error("ack",e);
                    problem=e;
                    if(adapter.stopAck(e))break;
                }
            }
        }
        if(problem!=null)throw problem;
        return count;
    }
}
