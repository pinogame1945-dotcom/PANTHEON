package com.pantheon.personal;
import android.app.job.*;
import java.util.concurrent.*;
public final class ChronosJob extends JobService {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Future<?> task;
    private volatile JobParameters active;
    @Override public boolean onStartJob(JobParameters p) {
        active=p;
        task=worker.submit(()->{
            try{ChronosStore.get(this).collect();}
            catch(RuntimeException e){Diagnostics.record(this,"chronos_collect",e);}
            finally{new android.os.Handler(getMainLooper()).post(()->{if(active==p){active=null;jobFinished(p,false);}});}
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) {
        active=null;
        if(task!=null)task.cancel(true);
        return ChronosStore.get(this).enabled();
    }
    @Override public void onDestroy(){active=null;worker.shutdownNow();super.onDestroy();}
}
