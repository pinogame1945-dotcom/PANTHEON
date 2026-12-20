package com.pantheon.personal;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import org.json.JSONArray;
import java.util.HashMap;
import java.util.Map;

/** Periodic inbox sync and opt-in bounded background receive test. */
public final class InboxJob extends JobService {
    static final int PERIODIC=49301, MANUAL=49302, TEST=49303, MUSE_TEST=49304;
    private static final String NORMAL="inbox_normal_v1", HIGH="inbox_high_v1", LOW="inbox_low_v1";
    private static final Object CHAT_LOCK=new Object(), MUSE_LOCK=new Object();
    static boolean isTest(int id) {
        return id==TEST||id==MUSE_TEST;
    }
    static String testActor(int id) {
        return id==MUSE_TEST?"muse":"chatgpt";
    }
    static String tag(InboxStore.Row row) {
        return "inbox:"+("モガドール".equals(row.sender)?"muse:":"")+row.id;
    }
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Map<Integer,Run> runs=new HashMap<>();
    private static final class Run {
        final JobParameters params;
        volatile boolean stopped;
        Thread thread;
        Run(JobParameters p) {
            params=p;
        }
    }
    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("inbox_settings",MODE_PRIVATE);
    }
    static JobScheduler scheduler(Context c) {
        return c.getSystemService(JobScheduler.class);
    }
    static boolean enabled(Context c) {
        return scheduler(c).getPendingJob(PERIODIC)!=null;
    }
    static boolean pending(Context c,int id) {
        return scheduler(c).getPendingJob(id)!=null;
    }
    static boolean schedule(Context c,int id) {
        if(pending(c,id))return true;
        JobInfo.Builder b=new JobInfo.Builder(id,new ComponentName(c,InboxJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
        if(id==PERIODIC)b.setPeriodic(15*60*1000L).setPersisted(true);
        else if(isTest(id))b.setMinimumLatency(15000L);
        else b.setMinimumLatency(0);
        try {
            return scheduler(c).schedule(b.build())==JobScheduler.RESULT_SUCCESS;
        } catch(RuntimeException e) {
            Diagnostics.record(c,"inbox_schedule",e);
            return false;
        }
    }
    static void disable(Context c) {
        scheduler(c).cancel(PERIODIC);
    }
    static void channels(Context c) {
        NotificationManager n=c.getSystemService(NotificationManager.class);
        n.createNotificationChannel(new NotificationChannel(LOW,"INBOX · 低",NotificationManager.IMPORTANCE_LOW));
        n.createNotificationChannel(new NotificationChannel(NORMAL,"INBOX · 通常",NotificationManager.IMPORTANCE_DEFAULT));
        n.createNotificationChannel(new NotificationChannel(HIGH,"INBOX · 高",NotificationManager.IMPORTANCE_HIGH));
    }
    @Override public boolean onStartJob(JobParameters p) {
        Run run=new Run(p);
        runs.put(p.getJobId(),run);
        run.thread=new Thread(()->{
            boolean retry=false;
            try {
                if(isTest(p.getJobId())) {
                    String actor=testActor(p.getJobId());
                    long end=SystemClock.elapsedRealtime()+180000L;
                    do {
                        int count=sync(run,actor);
                        if(run.stopped)break;
                        if(count>0) {
                            prefs(this).edit().putString("test_"+actor,"新着受信成功").apply();
                            break;
                        }
                        if(SystemClock.elapsedRealtime()>=end) {
                            prefs(this).edit().putString("test_"+actor,"新着なし（試験終了）").apply();
                            break;
                        }
                        Thread.sleep(5000);
                    }
                    while(!run.stopped);
                } else {
                    NexusCredentials credentials=new NexusCredentials(this);
                    for(String actor:new String[]{
                        "chatgpt","muse"
                    }) {
                        if(run.stopped)break;
                        if(!credentials.ready(actor))continue;
                        try {
                            sync(run,actor);
                        } catch(Exception e) {
                            recordError(actor,e);
                            if(!(e instanceof NexusClient.ApiException && (((NexusClient.ApiException)e).http==401||((NexusClient.ApiException)e).http==403)))retry=p.getJobId()==PERIODIC;
                        }
                    }
                }
            } catch(InterruptedException e) {
                retry=false;
            }
            catch(Exception e) {
                if(!run.stopped) {
                    String msg=NexusClient.errorMessage(e);
                    if(isTest(p.getJobId())) {
                        String actor=testActor(p.getJobId());
                        recordError(actor,e);
                        prefs(this).edit().putString("test_"+actor,"試験失敗："+msg).apply();
                    }
                    retry=p.getJobId()==PERIODIC && !(e instanceof NexusClient.ApiException && (((NexusClient.ApiException)e).http==401||((NexusClient.ApiException)e).http==403));
                }
            }
            final boolean again=retry;
            main.post(()->{
                if(runs.get(p.getJobId())==run&&!run.stopped) {
                    runs.remove(p.getJobId());
                    jobFinished(p,again);
                }
            });
        },"inbox-"+p.getJobId());
        run.thread.start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) {
        Run run=runs.remove(p.getJobId());
        if(run!=null) {
            run.stopped=true;
            run.thread.interrupt();
        }
        if(isTest(p.getJobId()))prefs(this).edit().putString("test_"+testActor(p.getJobId()),"OSにより中断").apply();
        return p.getJobId()==PERIODIC;
    }
    @Override public void onDestroy() {
        for(Run r:runs.values()) {
            r.stopped=true;
            r.thread.interrupt();
        }
        runs.clear();
        super.onDestroy();
    }
    private void recordError(String actor,Exception e) {
        Diagnostics.record(this,"inbox_sync",e);
        prefs(this).edit().putString("error_"+actor,NexusClient.errorMessage(e)).apply();
    }
    private int sync(Run run,String actor) throws Exception {
        synchronized("muse".equals(actor)?MUSE_LOCK:CHAT_LOCK) {
            if(run.stopped)return 0;
            SharedPreferences p=prefs(this);
            p.edit().putLong("last_attempt_"+actor,System.currentTimeMillis()).apply();
            InboxStore store=InboxStore.get(this);
            String sender=InboxClient.sender(actor);
            InboxClient client=new InboxClient(new NexusCredentials(this).loadFor(actor),actor);
            JSONArray data=client.list();
            java.util.ArrayList<Object> deliveries=new java.util.ArrayList<>();
            for(int index=0;index<data.length();index++){
                Object value=data.opt(index);
                if("muse".equals(actor)&&value instanceof org.json.JSONObject){
                    org.json.JSONObject row=(org.json.JSONObject)value;
                    if("MOGADOR/1".equals(row.optString("title"))&&"spontaneous".equals(row.optString("category","spontaneous"))){
                        try {
                            InboxClient.Message reserved=new InboxClient.Message(row,actor);
                            client.ack(reserved.id);
                        } catch(Exception e) {
                            Diagnostics.record(InboxJob.this,"mogador_reserved_ack",e);
                        }
                        continue;
                    }
                }
                deliveries.add(value);
            }
            int count=InboxSync.run(deliveries,new InboxSync.Adapter<Object,InboxStore.Row>() {
                public String deliveryId(Object value) {
                    if(!(value instanceof org.json.JSONObject))return null;
                    Object id=((org.json.JSONObject)value).opt("message_id");
                    return id instanceof String?(String)id:null;
                }
                public boolean save(Object value)throws Exception {
                    if(!(value instanceof org.json.JSONObject))throw new java.io.IOException("Invalid inbox delivery");
                    return store.save(new InboxClient.Message((org.json.JSONObject)value,actor));
                }
                public java.util.List<InboxStore.Row> unnotified() {
                    return store.unnotified(sender);
                }
                public java.util.List<InboxStore.Row> unacked() {
                    return store.unacked(sender);
                }
                public String rowId(InboxStore.Row row) {
                    return row.id;
                }
                public void notify(InboxStore.Row row) {
                    notifyRow(store,row);
                }
                public void ack(InboxStore.Row row)throws Exception {
                    store.acked(sender,row.id,client.ack(row.id));
                }
                public boolean stopAck(Exception e) {
                    return e instanceof NexusClient.ApiException&&(((NexusClient.ApiException)e).http==401||((NexusClient.ApiException)e).http==403);
                }
                public boolean stopped() {
                    return run.stopped;
                }
                public void error(String stage,Exception e) {
                    Diagnostics.record(InboxJob.this,"inbox_"+stage,e);
                }
            });
            p.edit().putLong("last_success_"+actor,System.currentTimeMillis()).putInt("last_count_"+actor,count).remove("error_"+actor).apply();
            return count;
        }
    }
    private void notifyRow(InboxStore store,InboxStore.Row row) {
        NotificationManager nm=getSystemService(NotificationManager.class);
        channels(this);
        String ch=row.priority.equals("high")?HIGH:row.priority.equals("low")?LOW:NORMAL;
        if(!nm.areNotificationsEnabled()||nm.getNotificationChannel(ch).getImportance()==NotificationManager.IMPORTANCE_NONE)return;
        Intent i=new Intent(this,InboxActivity.class).setData(Uri.parse("pantheon://inbox/message/"+Uri.encode(row.sender)+"/"+Uri.encode(row.id))).putExtra("message_id",row.id).putExtra("sender",row.sender);
        PendingIntent pi=PendingIntent.getActivity(this,0,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        String body=row.body.length()>2000?row.body.substring(0,2000):row.body;
        Notification n=new Notification.Builder(this,ch).setSmallIcon(android.R.drawable.ic_dialog_email)
        .setContentTitle(row.sender+" · "+("routine".equals(row.category)?"ROUTINE":"VOICE")+" · "+row.title).setContentText(body)
        .setStyle(new Notification.BigTextStyle().bigText(body)).setContentIntent(pi)
        .setAutoCancel(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();
        nm.notify(tag(row),1,n);
        store.notified(row.sender,row.id);
    }
}
