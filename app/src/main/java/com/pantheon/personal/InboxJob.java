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
    static final int PERIODIC=49301, MANUAL=49302, TEST=49303;
    private static final String NORMAL="inbox_normal_v1", HIGH="inbox_high_v1", LOW="inbox_low_v1";
    private static final Object SYNC=new Object();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Map<Integer,Run> runs=new HashMap<>();
    private static final class Run {
        final JobParameters params; volatile boolean stopped; Thread thread;
        Run(JobParameters p){params=p;}
    }
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("inbox_settings",MODE_PRIVATE);}
    static JobScheduler scheduler(Context c){return c.getSystemService(JobScheduler.class);}
    static boolean enabled(Context c){return scheduler(c).getPendingJob(PERIODIC)!=null;}
    static boolean pending(Context c,int id){return scheduler(c).getPendingJob(id)!=null;}
    static boolean schedule(Context c,int id){
        if(pending(c,id))return true;
        JobInfo.Builder b=new JobInfo.Builder(id,new ComponentName(c,InboxJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
        if(id==PERIODIC)b.setPeriodic(15*60*1000L).setPersisted(true);
        else if(id==TEST)b.setMinimumLatency(15000L);
        else b.setMinimumLatency(0);
        try{return scheduler(c).schedule(b.build())==JobScheduler.RESULT_SUCCESS;}catch(RuntimeException e){return false;}
    }
    static void disable(Context c){scheduler(c).cancel(PERIODIC);}
    static void channels(Context c){
        NotificationManager n=c.getSystemService(NotificationManager.class);
        n.createNotificationChannel(new NotificationChannel(LOW,"INBOX · 低",NotificationManager.IMPORTANCE_LOW));
        n.createNotificationChannel(new NotificationChannel(NORMAL,"INBOX · 通常",NotificationManager.IMPORTANCE_DEFAULT));
        n.createNotificationChannel(new NotificationChannel(HIGH,"INBOX · 高",NotificationManager.IMPORTANCE_HIGH));
    }
    @Override public boolean onStartJob(JobParameters p){
        Run run=new Run(p);runs.put(p.getJobId(),run);
        run.thread=new Thread(()->{
            boolean retry=false;
            try{
                if(p.getJobId()==TEST){
                    long end=SystemClock.elapsedRealtime()+180000L;
                    do{
                        int count=sync(run);
                        if(run.stopped)break;
                        if(count>0){prefs(this).edit().putString("test","新着受信成功").apply();break;}
                        if(SystemClock.elapsedRealtime()>=end){prefs(this).edit().putString("test","新着なし（試験終了）").apply();break;}
                        Thread.sleep(5000);
                    }while(!run.stopped);
                }else sync(run);
            }catch(InterruptedException e){retry=false;}
            catch(Exception e){
                if(!run.stopped){
                    String msg=NexusClient.errorMessage(e);
                    prefs(this).edit().putString("error",msg).apply();
                    if(p.getJobId()==TEST)prefs(this).edit().putString("test","試験失敗："+msg).apply();
                    retry=p.getJobId()==PERIODIC && !(e instanceof NexusClient.ApiException && (((NexusClient.ApiException)e).http==401||((NexusClient.ApiException)e).http==403));
                }
            }
            final boolean again=retry;
            main.post(()->{if(runs.get(p.getJobId())==run&&!run.stopped){runs.remove(p.getJobId());jobFinished(p,again);}});
        },"inbox-"+p.getJobId());run.thread.start();return true;
    }
    @Override public boolean onStopJob(JobParameters p){
        Run run=runs.remove(p.getJobId());
        if(run!=null){run.stopped=true;run.thread.interrupt();}
        if(p.getJobId()==TEST)prefs(this).edit().putString("test","OSにより中断").apply();
        return p.getJobId()==PERIODIC;
    }
    @Override public void onDestroy(){for(Run r:runs.values()){r.stopped=true;r.thread.interrupt();}runs.clear();super.onDestroy();}
    private int sync(Run run) throws Exception {
        synchronized(SYNC){
            if(run.stopped)return 0;
            SharedPreferences p=prefs(this);p.edit().putLong("last_attempt",System.currentTimeMillis()).apply();
            InboxStore store=InboxStore.get(this);
            InboxClient client=new InboxClient(new NexusCredentials(this).load());
            JSONArray data=client.list();
            int count=0;Exception problem=null;
            for(int i=0;i<data.length();i++){
                if(run.stopped)return count;
                try{if(store.save(new InboxClient.Message(data.getJSONObject(i))))count++;}
                catch(Exception e){problem=e;}
            }
            for(InboxStore.Row row:store.unnotified()){
                if(run.stopped)return count;
                try{notifyRow(store,row);}catch(RuntimeException e){problem=e;}
            }
            for(InboxStore.Row row:store.unacked()){
                if(run.stopped)return count;
                try{store.acked(row.id,client.ack(row.id));}
                catch(Exception e){problem=e;if(e instanceof NexusClient.ApiException&&(((NexusClient.ApiException)e).http==401||((NexusClient.ApiException)e).http==403))break;}
            }
            if(problem!=null)throw problem;
            p.edit().putLong("last_success",System.currentTimeMillis()).putInt("last_count",count).remove("error").apply();
            return count;
        }
    }
    private void notifyRow(InboxStore store,InboxStore.Row row){
        NotificationManager nm=getSystemService(NotificationManager.class);
        channels(this);
        String ch=row.priority.equals("high")?HIGH:row.priority.equals("low")?LOW:NORMAL;
        if(!nm.areNotificationsEnabled()||nm.getNotificationChannel(ch).getImportance()==NotificationManager.IMPORTANCE_NONE)return;
        Intent i=new Intent(this,InboxActivity.class).setData(Uri.parse("pantheon://inbox/message/"+Uri.encode(row.id))).putExtra("message_id",row.id);
        PendingIntent pi=PendingIntent.getActivity(this,0,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        String body=row.body.length()>2000?row.body.substring(0,2000):row.body;
        Notification n=new Notification.Builder(this,ch).setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(row.sender+" · "+row.title).setContentText(body)
            .setStyle(new Notification.BigTextStyle().bigText(body)).setContentIntent(pi)
            .setAutoCancel(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();
        nm.notify("inbox:"+row.id,1,n);store.notified(row.id);
    }
}
