package com.pantheon.personal;
import android.app.job.JobService;
import android.app.job.JobParameters;
public final class MonitorJob extends JobService {
    private volatile boolean stopped;
    @Override public boolean onStartJob(JobParameters p) {
        stopped=false;
        new Thread(()->{
            try {
                if(!stopped&&DeviceMonitor.enabled(this)) {
                    DeviceMonitor.Sample s=DeviceMonitor.read(this);
                    if(!stopped)DeviceMonitor.get(this).record(s);
                }
            } catch(RuntimeException error) {
                Diagnostics.record(this,"monitor_sample",error);
            } finally {
                if(!stopped)jobFinished(p,false);
            }
        },"device-monitor").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) {
        stopped=true;
        return DeviceMonitor.enabled(this);
    }
}
