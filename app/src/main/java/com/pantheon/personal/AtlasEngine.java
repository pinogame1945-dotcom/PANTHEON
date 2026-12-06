package com.pantheon.personal;

import android.Manifest;
import android.app.PendingIntent;
import android.app.job.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.location.Location;
import com.google.android.gms.common.*;
import com.google.android.gms.location.*;
import com.google.android.gms.tasks.Tasks;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** No active location requests: only passive subscription, cache and activity transitions. */
final class AtlasEngine {
    static final int JOB=8043,ONCE=8044;
    static final String PASSIVE="com.pantheon.personal.ATLAS_PASSIVE",MOTION="com.pantheon.personal.ATLAS_MOTION";
    static boolean foregroundAllowed(Context c){
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;
    }
    static boolean backgroundAllowed(Context c){
        return foregroundAllowed(c)&&(Build.VERSION.SDK_INT<29||c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)==PackageManager.PERMISSION_GRANTED);
    }
    static boolean motionAllowed(Context c){
        return Build.VERSION.SDK_INT<29||c.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION)==PackageManager.PERMISSION_GRANTED;
    }
    static boolean available(Context c){return GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(c)==ConnectionResult.SUCCESS;}
    private static PendingIntent pending(Context c,String action,String session){
        Intent i=new Intent(c,AtlasReceiver.class).setAction(action).setData(Uri.parse("pantheon-atlas://"+session+"/"+(action.equals(PASSIVE)?"passive":"motion")));
        int flags=PendingIntent.FLAG_UPDATE_CURRENT;
        if(Build.VERSION.SDK_INT>=31)flags|=PendingIntent.FLAG_MUTABLE;
        return PendingIntent.getBroadcast(c,action.equals(PASSIVE)?8043:8044,i,flags);
    }
    static boolean schedule(Context c,boolean immediate){
        JobScheduler j=c.getSystemService(JobScheduler.class);
        if(j==null)return false;
        JobInfo.Builder b=new JobInfo.Builder(immediate?ONCE:JOB,new ComponentName(c,AtlasJob.class));
        if(immediate)b.setMinimumLatency(0);else b.setPeriodic(15*60*1000L).setPersisted(true);
        return j.schedule(b.build())==JobScheduler.RESULT_SUCCESS;
    }
    static synchronized void recoverIfNeeded(Context c){
        AtlasStore s=AtlasStore.get(c);
        JobScheduler j=c.getSystemService(JobScheduler.class);
        if(s.enabled()&&j!=null&&j.getPendingJob(JOB)==null){
            s.resetRegistration();schedule(c,false);schedule(c,true);
        }
    }
    static synchronized boolean start(Context c){
        AtlasStore s=AtlasStore.get(c);
        if(!backgroundAllowed(c)||!motionAllowed(c)||!available(c))return false;
        s.begin();
        if(!schedule(c,false)){s.disable();return false;}
        schedule(c,true);
        return true;
    }
    static synchronized void stop(Context c){
        AtlasStore s=AtlasStore.get(c);String session=s.session();s.disable();
        JobScheduler j=c.getSystemService(JobScheduler.class);if(j!=null){j.cancel(JOB);j.cancel(ONCE);}
        if(session.isEmpty())return;
        PendingIntent p=pending(c,PASSIVE,session),m=pending(c,MOTION,session);
        try{Tasks.await(LocationServices.getFusedLocationProviderClient(c).removeLocationUpdates(p),5,TimeUnit.SECONDS);}
        catch(Exception e){Diagnostics.record(c,"atlas_remove_location",e);}
        finally{p.cancel();}
        try{Tasks.await(ActivityRecognition.getClient(c).removeActivityTransitionUpdates(m),5,TimeUnit.SECONDS);}
        catch(Exception e){Diagnostics.record(c,"atlas_remove_motion",e);}
        finally{m.cancel();}
    }
    static synchronized void collect(Context c){
        AtlasStore s=AtlasStore.get(c);String session=s.session();
        if(!s.accepts(session))return;
        s.prune();
        if(!available(c)){s.status(session,"passive","Play開発者サービス利用不可");s.status(session,"motion","Play開発者サービス利用不可");return;}
        if(!backgroundAllowed(c))s.status(session,"passive","位置権限なし");
        else {
            FusedLocationProviderClient client=LocationServices.getFusedLocationProviderClient(c);
            if(!"登録済み".equals(s.prefs().getString("passive",""))){
                try{
                    LocationRequest request=new LocationRequest.Builder(Priority.PRIORITY_PASSIVE,60000L)
                        .setMinUpdateIntervalMillis(30000L).setMaxUpdateAgeMillis(0).build();
                    Tasks.await(client.requestLocationUpdates(request,pending(c,PASSIVE,session)),8,TimeUnit.SECONDS);
                    s.status(session,"passive","登録済み");
                }catch(Exception e){s.status(session,"passive","登録失敗・再試行予定");Diagnostics.record(c,"atlas_passive",e);}
            }
            if(!Thread.currentThread().isInterrupted()){
                try{
                    Location l=Tasks.await(client.getLastLocation(),8,TimeUnit.SECONDS);
                    if(l==null)s.probe(session,"null");
                    else if(!backgroundAllowed(c)||l.getTime()<=0||l.getTime()>System.currentTimeMillis()+60000||System.currentTimeMillis()-l.getTime()>AtlasStore.DAY||
                        l.getElapsedRealtimeNanos()<=0||android.os.SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos()<0||
                        android.os.SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos()>AtlasStore.DAY*1000000L)s.probe(session,"invalid");
                    else s.probe(session,s.position(session,"CACHE",l,System.currentTimeMillis())?"new":"duplicate");
                }catch(Exception e){s.probe(session,"error");Diagnostics.record(c,"atlas_cache",e);}
            }
        }
        if(Thread.currentThread().isInterrupted())return;
        if(!motionAllowed(c))s.status(session,"motion","身体活動権限なし");
        else if(!"登録済み".equals(s.prefs().getString("motion",""))){
            try{
                ArrayList<ActivityTransition> list=new ArrayList<>();
                for(int type:new int[]{DetectedActivity.STILL,DetectedActivity.WALKING,DetectedActivity.RUNNING,DetectedActivity.ON_BICYCLE,DetectedActivity.IN_VEHICLE})
                    for(int transition:new int[]{ActivityTransition.ACTIVITY_TRANSITION_ENTER,ActivityTransition.ACTIVITY_TRANSITION_EXIT})
                        list.add(new ActivityTransition.Builder().setActivityType(type).setActivityTransition(transition).build());
                Tasks.await(ActivityRecognition.getClient(c).requestActivityTransitionUpdates(new ActivityTransitionRequest(list),pending(c,MOTION,session)),8,TimeUnit.SECONDS);
                s.status(session,"motion","登録済み");
            }catch(Exception e){s.status(session,"motion","登録失敗・再試行予定");Diagnostics.record(c,"atlas_motion",e);}
        }
    }
}
