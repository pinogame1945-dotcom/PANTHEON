package com.pantheon.personal;
import android.app.job.*;
import android.content.*;
import android.os.*;
import java.util.*;
public final class MimirJob extends JobService {
    private static final int WATCH=49341,WAKE=49342,KICK=49343;
    private static final Object LOCK=new Object();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Map<Integer,Execution> active=new HashMap<>();
    private static final class Execution{volatile boolean stopped;Thread thread;}
    private static JobInfo.Builder builder(Context c,int id){return new JobInfo.Builder(id,new ComponentName(c,MimirJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true);}
    static boolean kick(Context c){
        try{
            JobScheduler s=c.getSystemService(JobScheduler.class);if(s==null)return false;
            if(s.getPendingJob(WATCH)==null&&s.schedule(builder(c,WATCH).setPeriodic(15*60*1000L).build())!=JobScheduler.RESULT_SUCCESS)return false;
            return s.getPendingJob(KICK)!=null||s.schedule(builder(c,KICK).setMinimumLatency(0).build())==JobScheduler.RESULT_SUCCESS;
        }catch(RuntimeException e){Diagnostics.record(c,"mimir_schedule",e);return false;}
    }
    private void plan(){
        try{
            JobScheduler s=getSystemService(JobScheduler.class);long next=MimirStore.get(this).nextWork();
            if(next==Long.MAX_VALUE){if(!active.containsKey(WAKE))s.cancel(WAKE);if(!active.containsKey(WATCH))s.cancel(WATCH);return;}
            if(s.getPendingJob(WATCH)==null)s.schedule(builder(this,WATCH).setPeriodic(15*60*1000L).build());
            if(!active.containsKey(WAKE))s.schedule(builder(this,WAKE).setMinimumLatency(Math.max(1000,next-System.currentTimeMillis())).build());
        }catch(RuntimeException e){Diagnostics.record(this,"mimir_plan",e);}
    }
    @Override public boolean onStartJob(JobParameters p){
        Execution e=new Execution();active.put(p.getJobId(),e);
        e.thread=new Thread(()->{
            boolean retry=false;try{synchronized(LOCK){if(!e.stopped)work(e);}}catch(Exception ex){retry=true;Diagnostics.record(this,"mimir_worker",ex);}
            final boolean again=retry;main.post(()->{if(active.get(p.getJobId())==e&&!e.stopped){active.remove(p.getJobId());jobFinished(p,again);if(!again)plan();}});
        },"mimir-worker");e.thread.start();return true;
    }
    @Override public boolean onStopJob(JobParameters p){Execution e=active.remove(p.getJobId());if(e!=null){e.stopped=true;e.thread.interrupt();}return true;}
    @Override public void onDestroy(){for(Execution e:active.values()){e.stopped=true;e.thread.interrupt();}active.clear();super.onDestroy();}
    private void work(Execution e)throws Exception{
        MimirStore s=MimirStore.get(this);s.enqueueDue(System.currentTimeMillis());long deadline=SystemClock.elapsedRealtime()+90000;
        for(MimirStore.Run r:s.runs(true,8)){if(e.stopped||SystemClock.elapsedRealtime()>=deadline)break;process(s,r,e);}
    }
    private void process(MimirStore s,MimirStore.Run r,Execution e){
        String job=r.job;long now=System.currentTimeMillis();
        if(now-r.queued>=MimirStore.TIMEOUT){s.fail(r.id,"failed","回答待ち期限超過（60分）",null);return;}
        try{
            NexusCredentials c=new NexusCredentials(this);if(!c.ready(r.actor)){s.fail(r.id,"failed","NEXUS認証未設定",null);return;}
            NexusClient client=new NexusClient(c.loadFor(r.actor),r.actor);
            NexusClient.Job result=job==null?client.create(r.id,r.prompt):client.get(job);
            if(e.stopped)return;
            if(!r.id.equals(result.requestId)||!r.prompt.equals(result.prompt))throw new IllegalStateException("response mismatch");
            job=result.id;
            if(!"completed".equals(result.status)){s.waiting(r.id,job,System.currentTimeMillis()+30000,null);return;}
            MimirProtocol.Reply parsed;
            try{parsed=MimirProtocol.parse(result.answer,r.id,r.max);}
            catch(Exception ex){s.fail(r.id,"quarantined","回答形式・必須項目・出典URL等の検証に失敗",result.answer);return;}
            if(!e.stopped)s.finish(r,result.answer,parsed);
        }catch(Exception ex){
            if(e.stopped)return;
            boolean permanent=ex instanceof IllegalStateException||ex instanceof IllegalArgumentException||(ex instanceof NexusClient.ApiException&&((NexusClient.ApiException)ex).http>=400&&((NexusClient.ApiException)ex).http<500&&((NexusClient.ApiException)ex).http!=408&&((NexusClient.ApiException)ex).http!=429);
            Diagnostics.record(this,"mimir_execution",ex);
            if(permanent)s.fail(r.id,"failed",NexusClient.errorMessage(ex),null);else s.waiting(r.id,job,System.currentTimeMillis()+60000,NexusClient.errorMessage(ex));
        }
    }
}
