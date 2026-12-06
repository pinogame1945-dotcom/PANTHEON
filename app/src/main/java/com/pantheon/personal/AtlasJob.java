package com.pantheon.personal;
import android.app.job.*;
import android.os.Handler;
import java.util.concurrent.*;
public final class AtlasJob extends JobService {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final java.util.Map<Integer,Future<?>> tasks=new java.util.HashMap<>();
    private final java.util.Map<Integer,JobParameters> active=new java.util.HashMap<>();
    @Override public boolean onStartJob(JobParameters p){
        int id=p.getJobId();active.put(id,p);
        tasks.put(id,worker.submit(()->{
            try{AtlasEngine.collect(this);}catch(RuntimeException e){Diagnostics.record(this,"atlas_job",e);}
            finally{new Handler(getMainLooper()).post(()->{if(active.get(id)==p){active.remove(id);tasks.remove(id);jobFinished(p,false);}});}
        }));return true;
    }
    @Override public boolean onStopJob(JobParameters p){
        int id=p.getJobId();active.remove(id);Future<?> f=tasks.remove(id);if(f!=null)f.cancel(true);
        return AtlasStore.get(this).enabled();
    }
    @Override public void onDestroy(){active.clear();tasks.clear();worker.shutdownNow();super.onDestroy();}
}
