package com.pantheon.personal;
import android.app.job.*;
import android.os.Handler;
import java.util.concurrent.*;
public final class GateCollectJob extends JobService {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Future<?> task;private JobParameters active;
    @Override public boolean onStartJob(JobParameters p){
        active=p;
        task=worker.submit(()->{
            try{if(!Thread.currentThread().isInterrupted())GateRepository.collect(getApplicationContext());}
            finally{new Handler(getMainLooper()).post(()->{if(active==p){active=null;task=null;jobFinished(p,false);}});}
        });return true;
    }
    @Override public boolean onStopJob(JobParameters p){
        active=null;if(task!=null)task.cancel(true);task=null;return false;
    }
    @Override public void onDestroy(){active=null;worker.shutdownNow();super.onDestroy();}
}
