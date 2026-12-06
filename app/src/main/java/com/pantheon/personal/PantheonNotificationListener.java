package com.pantheon.personal;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Person;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.os.Build;
import android.os.Parcelable;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import org.json.*;

public final class PantheonNotificationListener extends NotificationListenerService {
    private static volatile PantheonNotificationListener current;
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    private static final Map<String,NotificationStore.Entry> ongoing=new HashMap<>();
    static boolean connected() {
        return current!=null;
    }
    static synchronized ArrayList<NotificationStore.Entry> ongoingList() {
        ArrayList<NotificationStore.Entry> out=new ArrayList<>(ongoing.values());
        out.sort((a,b)->Long.compare(b.time,a.time));
        return out;
    }
    private static synchronized void clearOngoing() {
        if(!ongoing.isEmpty()) {
            ongoing.clear();
            NotificationStore.revision.incrementAndGet();
        }
    }
    private static synchronized void removeOngoing(String key) {
        if(ongoing.remove(key)!=null)NotificationStore.revision.incrementAndGet();
    }
    private static synchronized void putOngoing(NotificationStore.Entry e) {
        NotificationStore.Entry prev=ongoing.put(e.key,e);
        if(prev==null||!prev.title.equals(e.title)||!prev.body.equals(e.body)||!prev.details.equals(e.details))NotificationStore.revision.incrementAndGet();
    }
    static boolean allowed(Context c) {
        ComponentName name=new ComponentName(c,PantheonNotificationListener.class);
        if(Build.VERSION.SDK_INT>=27)return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(name);
        String enabled=Settings.Secure.getString(c.getContentResolver(),"enabled_notification_listeners");
        if(enabled!=null)for(String s:enabled.split(":"))if(name.equals(ComponentName.unflattenFromString(s)))return true;
        return false;
    }
    @Override public void onListenerConnected() {
        super.onListenerConnected();
        current=this;
        clearOngoing();
        io.execute(()->{
            try {
                NotificationStore.get(this).prune(false);
            } catch(RuntimeException error) {
                Diagnostics.record(this,"notification_retention",error);
            }
        });
        try {
            StatusBarNotification[] active=getActiveNotifications();
            if(active!=null)for(StatusBarNotification n:active)record(n);
        } catch(RuntimeException error) {
            Diagnostics.record(this,"notification_connect",error);
        }
    }
    @Override public void onListenerDisconnected() {
        if(current==this) {
            current=null;
            clearOngoing();
        }
        super.onListenerDisconnected();
    }
    @Override public void onDestroy() {
        if(current==this) {
            current=null;
            clearOngoing();
        }
        super.onDestroy();
    }
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        record(sbn);
    }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        if(sbn!=null)removeOngoing(sbn.getKey());
    }
    private static String text(Bundle b,String key) {
        try {
            CharSequence s=b.getCharSequence(key);
            return s==null?"":s.toString();
        } catch(RuntimeException e) {
            return "";
        }
    }
    private static String first(String... ss) {
        for(String s:ss)if(s!=null&&!s.isEmpty())return s;
        return "";
    }
    private static void addText(ArrayList<String> list,String s) {
        if(s==null||s.isEmpty())return;
        for(String old:list)if(old.equals(s)||old.contains(s))return;
        list.removeIf(old->s.contains(old));
        list.add(s);
    }
    private static String body(Bundle x) {
        ArrayList<String> list=new ArrayList<>();
        addText(list,text(x,Notification.EXTRA_BIG_TEXT));
        try {
            CharSequence[] lines=x.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            if(lines!=null) {
                StringBuilder b=new StringBuilder();
                for(CharSequence l:lines) {
                    if(l==null)continue;
                    if(b.length()>0)b.append('\n');
                    b.append(l);
                }
                addText(list,b.toString());
            }
        } catch(RuntimeException ignored) {}
        addText(list,text(x,Notification.EXTRA_TEXT));
        addText(list,text(x,Notification.EXTRA_SUB_TEXT));
        addText(list,text(x,Notification.EXTRA_SUMMARY_TEXT));
        addText(list,text(x,Notification.EXTRA_INFO_TEXT));
        return String.join("\n",list);
    }
    // Keep portable values only: never deserialize arbitrary objects or read attachment URIs.
    private static Object portable(Object v,int depth,int[] budget)throws JSONException {
        if(v==null)return JSONObject.NULL;
        if(depth>8||budget[0]--<=0)return "[omitted: nesting/size limit]";
        if(v instanceof CharSequence) {
            String t=v.toString();
            int n=Math.min(t.length(),Math.max(0,budget[1]));
            budget[1]-=n;
            return n<t.length()?t.substring(0,n)+" [metadata truncated]":t;
        }
        if(v instanceof Boolean)return v;
        if(v instanceof Number) {
            double d=((Number)v).doubleValue();
            return Double.isNaN(d)||Double.isInfinite(d)?String.valueOf(v):v;
        }
        if(v instanceof Bundle) {
            JSONObject o=new JSONObject();
            Bundle b=(Bundle)v;
            for(String k:new TreeSet<>(b.keySet())) {
                if(budget[0]<=0||budget[1]<=0) {
                    o.put("_omitted","metadata size limit");
                    break;
                }
                try {
                    o.put(k,portable(b.get(k),depth+1,budget));
                } catch(RuntimeException ignored) {
                    o.put(k,"[unavailable]");
                }
            }
            return o;
        }
        if(Build.VERSION.SDK_INT>=28&&v instanceof Person) {
            Person p=(Person)v;
            JSONObject o=new JSONObject();
            o.put("name",portable(p.getName(),depth+1,budget));
            o.put("key",portable(p.getKey(),depth+1,budget));
            o.put("bot",p.isBot());
            o.put("important",p.isImportant());
            return o;
        }
        if(v instanceof android.net.Uri)return portable(v.toString(),depth+1,budget);
        if(v.getClass().isArray()) {
            JSONArray a=new JSONArray();
            int len=java.lang.reflect.Array.getLength(v);
            if(v instanceof byte[])return "[binary "+len+" bytes]";
            for(int i=0;i<len&&budget[0]>0&&budget[1]>0;i++)a.put(portable(java.lang.reflect.Array.get(v,i),depth+1,budget));
            return a;
        }
        if(v instanceof List) {
            JSONArray a=new JSONArray();
            for(Object item:(List<?>)v) {
                if(budget[0]<=0||budget[1]<=0)break;
                a.put(portable(item,depth+1,budget));
            }
            return a;
        }
        return "[unsupported: "+v.getClass().getSimpleName()+"]";
    }
    private static String metadata(StatusBarNotification sbn,Notification n,Bundle x) {
        try {
            JSONObject o=new JSONObject();
            o.put("category",n.category==null?"":n.category);
            o.put("channel",n.getChannelId());
            o.put("group",sbn.getGroupKey());
            o.put("flags",n.flags);
            o.put("when",n.when);
            o.put("extras",portable(x,0,new int[]{
                2000,65536
            }));
            return o.toString(2);
        } catch(Exception e) {
            return "追加データの一部を取得できません";
        }
    }
    private static class Msg {
        String sender="",identity="",body="",mime="",uri="";
        long time;
        boolean historic;
    }
    private static void messages(Bundle x,String key,boolean historic,ArrayList<Msg> out) {
        try {
            Parcelable[] arr=x.getParcelableArray(key);
            if(arr==null)return;
            for(Parcelable p:arr) {
                if(!(p instanceof Bundle))continue;
                try {
                    Bundle b=(Bundle)p;
                    Msg m=new Msg();
                    m.historic=historic;
                    m.body=text(b,"text");
                    m.time=b.getLong("time",0);
                    m.sender=text(b,"sender");
                    m.identity=m.sender;
                    if(Build.VERSION.SDK_INT>=28) {
                        Object person=b.get("sender_person");
                        if(person instanceof Person) {
                            Person q=(Person)person;
                            m.sender=first(q.getName()==null?"":q.getName().toString(),m.sender);
                            m.identity=first(q.getKey(),m.sender);
                        }
                    }
                    m.mime=first(b.getString("type"));
                    Object uri=b.get("uri");
                    if(uri instanceof android.net.Uri)m.uri=uri.toString();
                    if(!m.body.isEmpty()||!m.mime.isEmpty()||!m.uri.isEmpty())out.add(m);
                } catch(RuntimeException ignored) {}
            }
        } catch(RuntimeException ignored) {}
    }
    private static String hash(String value)throws Exception {
        return android.util.Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)),android.util.Base64.NO_WRAP);
    }
    private String appName(String pkg) {
        try {
            return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();
        } catch(Exception e) {
            return pkg;
        }
    }
    private void record(StatusBarNotification sbn) {
        if(sbn==null||getPackageName().equals(sbn.getPackageName()))return;
        try {
            Notification n=sbn.getNotification();
            if(n==null)return;
            String key=sbn.getKey(),pkg=sbn.getPackageName();
            long time=sbn.getPostTime();
            Bundle x=n.extras==null?new Bundle():n.extras;
            String title=first(text(x,Notification.EXTRA_TITLE_BIG),text(x,Notification.EXTRA_TITLE)),conversation=text(x,Notification.EXTRA_CONVERSATION_TITLE),body=body(x),details=metadata(sbn,n,x);
            ArrayList<Msg> msgs=new ArrayList<>();
            messages(x,Notification.EXTRA_MESSAGES,false,msgs);
            messages(x,Notification.EXTRA_HISTORIC_MESSAGES,true,msgs);
            if(sbn.isOngoing()||(n.flags&Notification.FLAG_FOREGROUND_SERVICE)!=0) {
                putOngoing(new NotificationStore.Entry(key,pkg,appName(pkg),first(title,conversation),body,time,details));
                final String legacyTitle=first(text(x,Notification.EXTRA_TITLE),text(x,Notification.EXTRA_TITLE_BIG));
                io.execute(()->{
                    try {
                        NotificationStore.get(this).hideLegacyOngoing(key,legacyTitle);
                    } catch(RuntimeException error) {
                        Diagnostics.record(this,"notification_ongoing",error);
                    }
                });
                return;
            }
            removeOngoing(key);
            // Group summaries usually repeat their child notifications; do not count them again.
            if((n.flags&Notification.FLAG_GROUP_SUMMARY)!=0)return;
            final String t=title,b=body,c=conversation,d=details;
            final String shortcut=n.getShortcutId();
            if(t.isEmpty()&&b.isEmpty()&&msgs.isEmpty()&&x.isEmpty())return;
            io.execute(()->{
                try {
                    NotificationStore store=NotificationStore.get(this);
                    String app=appName(pkg);
                    if(!msgs.isEmpty()) {
                        String scope=first(shortcut,key);
                        HashSet<String> seen=new HashSet<>();
                        for(Msg m:msgs) {
                            String fp=hash("message-v2\n"+pkg+"\n"+scope+"\n"+m.identity+"\n"+(m.time>0?m.time:time)+"\n"+m.body+"\n"+m.mime+"\n"+m.uri);
                            if(!seen.add(fp))continue;
                            String mt=first(c,t);
                            if(!m.sender.isEmpty()&&!mt.equals(m.sender))mt=mt.isEmpty()?m.sender:mt+" · "+m.sender;
                            String mb=m.body;
                            if(!m.mime.isEmpty())mb+=(mb.isEmpty()?"":"\n")+"[添付: "+m.mime+"]";
                            store.save(fp,key,pkg,app,mt,mb,m.time>0?m.time:time,time,d,!m.historic);
                        }
                    } else {
                        String fp=hash(key+"\n"+time+"\n"+t+"\n"+b);
                        store.save(fp,key,pkg,app,t,b,time,time,d,true);
                    }
                } catch(Exception error) {
                    Diagnostics.record(this,"notification_save",error);
                }
            });
        } catch(RuntimeException error) {
            Diagnostics.record(this,"notification_record",error);
        }
    }
    static boolean dismiss(String key,long time) {
        PantheonNotificationListener s=current;
        if(s==null)return false;
        try {
            StatusBarNotification[] list=s.getActiveNotifications(new String[]{
                key
            });
            if(list!=null)for(StatusBarNotification n:list)if(key.equals(n.getKey())&&n.getPostTime()==time&&n.isClearable()) {
                s.cancelNotification(key);
                return true;
            }
        } catch(RuntimeException error) {
            Diagnostics.record(s,"notification_dismiss",error);
        }
        return false;
    }
}
