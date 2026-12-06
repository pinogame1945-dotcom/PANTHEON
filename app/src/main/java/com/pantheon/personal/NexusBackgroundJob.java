package com.pantheon.personal;

import android.Manifest;
import android.app.Activity;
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
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;
import java.text.DateFormat;
import java.util.Date;
import java.util.UUID;

/** Isolated, one-shot OS-scheduled test. Never accesses chat history or sends user data. */
public final class NexusBackgroundJob extends JobService {
    private static final int JOB_ID=49261, NOTIFICATION_ID=49262;
    private static final String CHANNEL="nexus_background_result_v1";
    private static final String PROMPT="バックグラウンド通信試験です。1+1の答えを数字だけで返してください。";
    private static final long DELAY=15000L, EXPIRY=15*60*1000L, SLICE=120000L;
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("nexus_background_test",MODE_PRIVATE);
    }
    private static JobScheduler scheduler(Context c) {
        return c.getSystemService(JobScheduler.class);
    }
    private static NotificationManager notifications(Context c) {
        return c.getSystemService(NotificationManager.class);
    }
    private static void channel(Context c) {
        NotificationChannel ch=new NotificationChannel(CHANNEL,"NEXUS バックグラウンド回答",NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("バックグラウンド通信試験の回答・エラー");
        notifications(c).createNotificationChannel(ch);
    }
    private static String time(long t) {
        return t==0?"未実行":DateFormat.getDateTimeInstance().format(new Date(t));
    }
    static void show(Activity a) {
        channel(a);
        SharedPreferences p=prefs(a);
        boolean active=scheduler(a).getPendingJob(JOB_ID)!=null;
        String status=p.getString("status","未実行");
        if(!active && ("予約済み".equals(status)||"送信中".equals(status)||"回答待ち".equals(status)||"再試行待ち".equals(status)))status="中断（OS停止等）";
        String message="固定命令：1+1\n約15秒後以降にOSが送信を開始します。ホームに戻るか画面を消してください。\n\n状態："+status
        +"\n予約："+time(p.getLong("scheduled",0))+"\n送信開始："+time(p.getLong("sent",0))
        +"\n回答取得："+time(p.getLong("received",0))+"\n通知処理："+time(p.getLong("notified",0))
        +"\nジョブID："+p.getString("job","—")+"\n回答："+p.getString("answer","—")+"\n詳細："+p.getString("error","—");
        PantheonDialog.infoAction(a,"バックグラウンド試験",message,active?"更新":"試験を予約",active?()->show(a):()->schedule(a));
    }
    private static void schedule(Activity a) {
        if(!new NexusCredentials(a).configured()) {
            Toast.makeText(a,"ChatGPT認証を先に設定してください",Toast.LENGTH_LONG).show();
            return;
        }
        if(Build.VERSION.SDK_INT>=33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{
                Manifest.permission.POST_NOTIFICATIONS
            },4926);
            Toast.makeText(a,"許可後にもう一度試験を予約してください",Toast.LENGTH_LONG).show();
            return;
        }
        if(!notifications(a).areNotificationsEnabled()||notifications(a).getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE) {
            Toast.makeText(a,"PANTHEONの通知を許可してください",Toast.LENGTH_LONG).show();
            return;
        }
        JobScheduler js=scheduler(a);
        if(js.getPendingJob(JOB_ID)!=null)return;
        long now=System.currentTimeMillis();
        SharedPreferences p=prefs(a);
        if(!p.edit().clear().putString("request","android-bg-"+UUID.randomUUID()).putString("status","予約済み").putLong("scheduled",now).commit()) {
            Toast.makeText(a,"試験記録の保存に失敗",Toast.LENGTH_LONG).show();
            return;
        }
        JobInfo info=new JobInfo.Builder(JOB_ID,new ComponentName(a,NexusBackgroundJob.class))
        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(DELAY)
        .setBackoffCriteria(15000L,JobInfo.BACKOFF_POLICY_EXPONENTIAL).setPersisted(true).build();
        try {
            if(js.schedule(info)!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException();
            notifications(a).cancel(NOTIFICATION_ID);
            Toast.makeText(a,"予約完了。画面を閉じてください",Toast.LENGTH_LONG).show();
        } catch(RuntimeException e) {
            p.edit().putString("status","予約失敗").commit();
            Toast.makeText(a,"予約に失敗しました",Toast.LENGTH_LONG).show();
        }
    }
    private final Handler main=new Handler(Looper.getMainLooper());
    private Run current;
    private static final class Run {
        final JobParameters params;
        volatile boolean stopped;
        Thread thread;
        Run(JobParameters p) {
            params=p;
        }
    }
    @Override public boolean onStartJob(JobParameters p) {
        Run run=new Run(p);
        current=run;
        run.thread=new Thread(()->{
            boolean retry=execute(run);
            main.post(()->{
                if(current==run&&!run.stopped) {
                    current=null;
                    jobFinished(p,retry);
                }
            });
        },"nexus-background-test");
        run.thread.start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) {
        Run run=current;
        if(run!=null) {
            run.stopped=true;
            run.thread.interrupt();
            current=null;
        }
        return true;
    }
    @Override public void onDestroy() {
        Run run=current;
        if(run!=null) {
            run.stopped=true;
            run.thread.interrupt();
            current=null;
        }
        super.onDestroy();
    }
    private boolean execute(Run run) {
        SharedPreferences p=prefs(this);
        String request=p.getString("request",null);
        if(request==null)return false;
        long deadline=p.getLong("scheduled",0)+EXPIRY;
        long until=SystemClock.elapsedRealtime()+SLICE;
        try {
            if(run.stopped)return true;
            if("完了".equals(p.getString("status",""))||"失敗".equals(p.getString("status",""))) {
                if(p.getLong("notified",0)==0)publish(run,p,"完了".equals(p.getString("status","")));
                return false;
            }
            if(System.currentTimeMillis()>=deadline) {
                fail(run,p,"試験の有効期限を超過");
                return false;
            }
            NexusClient client=new NexusClient(new NexusCredentials(this).load(),"chatgpt");
            String id=p.getString("job",null);
            if(id==null) {
                p.edit().putString("status","送信中").putLong("sent",System.currentTimeMillis()).commit();
                NexusClient.Job created=client.create(request,PROMPT);
                if(run.stopped)return true;
                if(!p.edit().putString("job",created.id).putString("status","回答待ち").commit())throw new IllegalStateException();
                if("completed".equals(created.status)) {
                    complete(run,p,created.answer);
                    return false;
                }
                id=created.id;
            }
            while(!run.stopped && SystemClock.elapsedRealtime()<until && System.currentTimeMillis()<deadline) {
                NexusClient.Job job=client.get(id);
                if(run.stopped)return true;
                if(!request.equals(job.requestId)||!PROMPT.equals(job.prompt))throw new IllegalStateException("request mismatch");
                if("completed".equals(job.status)) {
                    complete(run,p,job.answer);
                    return false;
                }
                p.edit().putString("status","回答待ち").remove("error").commit();
                Thread.sleep(5000L);
            }
            if(run.stopped)return true;
            if(System.currentTimeMillis()>=deadline) {
                fail(run,p,"回答待ちタイムアウト");
                return false;
            }
            p.edit().putString("status","再試行待ち").commit();
            return true;
        } catch(InterruptedException e) {
            return true;
        }
        catch(Exception e) {
            if(run.stopped)return true;
            String message=NexusClient.errorMessage(e);
            boolean permanent=e instanceof IllegalStateException || e instanceof IllegalArgumentException
            || (e instanceof NexusClient.ApiException && ((NexusClient.ApiException)e).http>=400
            && ((NexusClient.ApiException)e).http<500 && ((NexusClient.ApiException)e).http!=408
            && ((NexusClient.ApiException)e).http!=429);
            if(permanent||System.currentTimeMillis()>=deadline) {
                fail(run,p,message);
                return false;
            }
            p.edit().putString("status","再試行待ち").putString("error",message).commit();
            return true;
        }
    }
    private void complete(Run run,SharedPreferences p,String answer) {
        if(run.stopped)return;
        if(!p.edit().putString("status","完了").putString("answer",answer).putLong("received",System.currentTimeMillis()).remove("error").commit())throw new IllegalStateException();
        publish(run,p,true);
    }
    private void fail(Run run,SharedPreferences p,String message) {
        if(run.stopped)return;
        p.edit().putString("status","失敗").putString("error",message).commit();
        publish(run,p,false);
    }
    private void publish(Run run,SharedPreferences p,boolean success) {
        if(run.stopped)return;
        try {
            channel(this);
            if(!notifications(this).areNotificationsEnabled()||notifications(this).getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE) {
                p.edit().putString("error","通知権限またはチャネルが無効").commit();
                return;
            }
            String body=success?p.getString("answer",""):p.getString("error","試験失敗");
            if(body.length()>2000)body=body.substring(0,2000);
            Intent intent=new Intent(this,NexusActivity.class).putExtra("background_test",true);
            PendingIntent open=PendingIntent.getActivity(this,NOTIFICATION_ID,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification n=new Notification.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(success?"NEXUS · 回答を受信":"NEXUS · バックグラウンド試験失敗")
            .setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body))
            .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();
            notifications(this).notify(NOTIFICATION_ID,n);
            p.edit().putLong("notified",System.currentTimeMillis()).commit();
        } catch(RuntimeException e) {
            p.edit().putString("error","通知処理に失敗").commit();
        }
    }
}
