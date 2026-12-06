package com.pantheon.personal;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import java.util.*;

public final class RoutineJob extends JobService {
    private static final int WATCH=49321, WAKE=49322, KICK=49323;
    private static final String CHANNEL="routine_result_v1";
    private static final Object LOCK=new Object();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Map<Integer,Execution> running=new HashMap<>();
    private static final class Execution {
        final JobParameters p;
        volatile boolean stopped;
        Thread thread;
        Execution(JobParameters p) {
            this.p=p;
        }
    }
    private static JobScheduler scheduler(Context c) {
        return c.getSystemService(JobScheduler.class);
    }
    private static JobInfo.Builder builder(Context c,int id) {
        return new JobInfo.Builder(id,new ComponentName(c,RoutineJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true);
    }
    static boolean kick(Context c) {
        try {
            JobScheduler s=scheduler(c);
            if(s.getPendingJob(WATCH)==null&&s.schedule(builder(c,WATCH).setPeriodic(15*60*1000L).build())!=JobScheduler.RESULT_SUCCESS)return false;
            return s.getPendingJob(KICK)!=null||s.schedule(builder(c,KICK).setMinimumLatency(0).build())==JobScheduler.RESULT_SUCCESS;
        } catch(RuntimeException e) {
            Diagnostics.record(c,"routine_schedule",e);
            return false;
        }
    }
    private void plan() {
        try {
            long next=RoutineStore.get(this).nextWork();
            JobScheduler s=scheduler(this);
            if(next==Long.MAX_VALUE) {
                if(!running.containsKey(WAKE))s.cancel(WAKE);
                if(!running.containsKey(WATCH))s.cancel(WATCH);
                return;
            }
            if(s.getPendingJob(WATCH)==null)s.schedule(builder(this,WATCH).setPeriodic(15*60*1000L).build());
            if(!running.containsKey(WAKE))s.schedule(builder(this,WAKE).setMinimumLatency(Math.max(1000L,next-System.currentTimeMillis())).build());
        } catch(RuntimeException error) {
            Diagnostics.record(this,"routine_plan",error);
        }
    }
    @Override public boolean onStartJob(JobParameters p) {
        Execution e=new Execution(p);
        running.put(p.getJobId(),e);
        e.thread=new Thread(()->{
            boolean retry=false;
            try {
                synchronized(LOCK) {
                    if(!e.stopped)work(e);
                }
            } catch(Exception ex) {
                Diagnostics.record(this,"routine_worker",ex);
                retry=true;
            }
            final boolean again=retry;
            main.post(()->{
                if(running.get(p.getJobId())==e&&!e.stopped) {
                    running.remove(p.getJobId());
                    jobFinished(p,again);
                    if(!again)plan();
                }
            });
        },"routine-"+p.getJobId());
        e.thread.start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) {
        Execution e=running.remove(p.getJobId());
        if(e!=null) {
            e.stopped=true;
            e.thread.interrupt();
        }
        return true;
    }
    @Override public void onDestroy() {
        for(Execution e:running.values()) {
            e.stopped=true;
            e.thread.interrupt();
        }
        running.clear();
        super.onDestroy();
    }
    private void work(Execution e) {
        RoutineStore store=RoutineStore.get(this);
        store.enqueueDue(System.currentTimeMillis());
        long until=SystemClock.elapsedRealtime()+90000L;
        for(RoutineStore.Run r:store.due(System.currentTimeMillis())) {
            if(e.stopped||SystemClock.elapsedRealtime()>=until)break;
            process(e,store,r);
        }
        if(!e.stopped)for(RoutineStore.Run r:store.notifications()) {
            if(e.stopped)break;
            publish(store,r);
        }
    }
    private void process(Execution e,RoutineStore store,RoutineStore.Run r) {
        String job=r.job;
        long now=System.currentTimeMillis();
        if(now-r.queued>=60*60*1000L) {
            store.finish(r.id,job,null,"回答待ちの期限超過（60分）");
            return;
        }
        try {
            NexusCredentials credentials=new NexusCredentials(this);
            if(!credentials.ready(r.actor)) {
                store.finish(r.id,job,null,"認証未設定");
                return;
            }
            NexusClient client=new NexusClient(credentials.loadFor(r.actor),r.actor);
            NexusClient.Job response=job==null?client.create(r.id,r.prompt):client.get(job);
            if(e.stopped)return;
            if(!r.id.equals(response.requestId)||!r.prompt.equals(response.prompt))throw new IllegalStateException("response mismatch");
            job=response.id;
            if("completed".equals(response.status))store.finish(r.id,job,response.answer,null);
            else store.waiting(r.id,job,System.currentTimeMillis()+30000L);
        } catch(Exception ex) {
            if(e.stopped)return;
            boolean permanent=ex instanceof IllegalStateException||ex instanceof IllegalArgumentException||(ex instanceof NexusClient.ApiException&&((NexusClient.ApiException)ex).http>=400&&((NexusClient.ApiException)ex).http<500&&((NexusClient.ApiException)ex).http!=408&&((NexusClient.ApiException)ex).http!=429);
            Diagnostics.record(this,"routine_execution",ex);
            String error=NexusClient.errorMessage(ex);
            if(permanent)store.finish(r.id,job,null,error);
            else store.retry(r.id,error,System.currentTimeMillis()+60000L);
        }
    }
    private void publish(RoutineStore store,RoutineStore.Run r) {
        try {
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,"ROUTINE · 定期報告",NotificationManager.IMPORTANCE_DEFAULT));
            if(!nm.areNotificationsEnabled()||nm.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)return;
            Intent i=new Intent(this,InboxActivity.class).setData(Uri.parse("pantheon://routine/run/"+Uri.encode(r.id))).putExtra("routine_run",r.id);
            PendingIntent open=PendingIntent.getActivity(this,0,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            String body=r.answer==null?r.error:r.answer;
            if(body==null)body="";
            if(body.length()>2000)body=body.substring(0,2000);
            nm.notify("routine:"+r.id,1,new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(InboxClient.sender(r.actor)+" · "+r.name+("failed".equals(r.status)?" · 失敗":"")).setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body)).setContentIntent(open).setOnlyAlertOnce(true).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build());
            store.notified(r.id);
        } catch(RuntimeException error) {
            Diagnostics.record(this,"routine_notify",error);
        }
    }
}
