package com.pantheon.personal;
import android.content.*;
import android.location.Location;
import com.google.android.gms.location.*;
public final class AtlasReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        String action=i.getAction();
        if(Intent.ACTION_BOOT_COMPLETED.equals(action)||Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)){
            AtlasStore s=AtlasStore.get(c);
            if(s.enabled()){s.resetRegistration();AtlasEngine.schedule(c,false);AtlasEngine.schedule(c,true);}
            return;
        }
        if(!AtlasEngine.PASSIVE.equals(action)&&!AtlasEngine.MOTION.equals(action))return;
        String session=i.getData()==null?"":i.getData().getHost();
        AtlasStore s=AtlasStore.get(c);
        if(session==null||!s.accepts(session))return;
        PendingResult result=goAsync();
        new Thread(()->{
            try{
                long received=System.currentTimeMillis();
                if(AtlasEngine.PASSIVE.equals(action)&&LocationResult.hasResult(i)){
                    LocationResult r=LocationResult.extractResult(i);
                    if(r!=null)for(Location l:r.getLocations())s.position(session,"PASSIVE",l,received);
                }else if(AtlasEngine.MOTION.equals(action)&&ActivityTransitionResult.hasResult(i)){
                    ActivityTransitionResult r=ActivityTransitionResult.extractResult(i);
                    if(r!=null)for(ActivityTransitionEvent e:r.getTransitionEvents())s.motion(session,e.getActivityType(),e.getTransitionType(),e.getElapsedRealTimeNanos(),received);
                }
            }catch(RuntimeException e){Diagnostics.record(c,"atlas_receive",e);}
            finally{result.finish();}
        },"atlas-receiver").start();
    }
}
