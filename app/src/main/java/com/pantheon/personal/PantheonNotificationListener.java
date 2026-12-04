package com.pantheon.personal;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.os.Build;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public final class PantheonNotificationListener extends NotificationListenerService {
    private static volatile PantheonNotificationListener current;
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    static boolean connected(){return current!=null;}
    static boolean allowed(Context c){
        ComponentName name=new ComponentName(c,PantheonNotificationListener.class);
        if(Build.VERSION.SDK_INT>=27)return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(name);
        String enabled=Settings.Secure.getString(c.getContentResolver(),"enabled_notification_listeners");
        if(enabled!=null)for(String s:enabled.split(":"))if(name.equals(ComponentName.unflattenFromString(s)))return true;return false;
    }
    @Override public void onListenerConnected(){super.onListenerConnected();current=this;try{StatusBarNotification[] active=getActiveNotifications();if(active!=null)for(StatusBarNotification n:active)record(n);}catch(RuntimeException ignored){}}
    @Override public void onListenerDisconnected(){if(current==this)current=null;super.onListenerDisconnected();}
    @Override public void onDestroy(){if(current==this)current=null;super.onDestroy();}
    @Override public void onNotificationPosted(StatusBarNotification sbn){record(sbn);}
    private String text(Bundle b,String key){CharSequence s=b.getCharSequence(key);return s==null?"":s.toString();}
    private void record(StatusBarNotification sbn){
        if(sbn==null||getPackageName().equals(sbn.getPackageName()))return;
        try{
            Notification n=sbn.getNotification();
            if(n==null||(n.flags&Notification.FLAG_GROUP_SUMMARY)!=0)return;
            Bundle x=n.extras;String title="",body="";
            if(x!=null){
                title=text(x,Notification.EXTRA_TITLE);if(title.isEmpty())title=text(x,Notification.EXTRA_TITLE_BIG);
                body=text(x,Notification.EXTRA_BIG_TEXT);if(body.isEmpty())body=text(x,Notification.EXTRA_TEXT);
                if(body.isEmpty()){CharSequence[] lines=x.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);if(lines!=null){StringBuilder b=new StringBuilder();for(CharSequence l:lines){if(l==null)continue;if(b.length()>0)b.append('\n');b.append(l);}body=b.toString();}}
                if(body.isEmpty())body=text(x,Notification.EXTRA_SUB_TEXT);
            }
            if(title.isEmpty()&&body.isEmpty())return;
            final String pkg=sbn.getPackageName(),key=sbn.getKey(),t=title,b=body;final long time=sbn.getPostTime();
            io.execute(()->{try{
                String app=pkg;try{app=getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception ignored){}
                MessageDigest md=MessageDigest.getInstance("SHA-256");String fp=android.util.Base64.encodeToString(md.digest((key+"\n"+time+"\n"+t+"\n"+b).getBytes(StandardCharsets.UTF_8)),android.util.Base64.NO_WRAP);
                NotificationStore.get(this).save(fp,key,pkg,app,t,b,time);
            }catch(Exception ignored){}});
        }catch(RuntimeException ignored){}
    }
    static boolean dismiss(String key,long time){
        PantheonNotificationListener s=current;if(s==null)return false;
        try{StatusBarNotification[] list=s.getActiveNotifications(new String[]{key});if(list!=null)for(StatusBarNotification n:list)if(key.equals(n.getKey())&&n.getPostTime()==time&&n.isClearable()){s.cancelNotification(key);return true;}}catch(RuntimeException ignored){}return false;
    }
}
