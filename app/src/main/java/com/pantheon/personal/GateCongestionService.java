package com.pantheon.personal;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityButtonController;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import org.json.JSONObject;
import java.util.*;

public final class GateCongestionService extends AccessibilityService {
    static final String TARGET="jp.fitplace.app";
    static final String PREF="gate_congestion";
    static final long ARM_MS=120_000L;
    static volatile boolean connected, buttonAvailable;
    private AccessibilityButtonController controller;
    private final AccessibilityButtonController.AccessibilityButtonCallback callback=
        new AccessibilityButtonController.AccessibilityButtonCallback(){
            @Override public void onClicked(AccessibilityButtonController c){capture();}
            @Override public void onAvailabilityChanged(AccessibilityButtonController c,boolean available){buttonAvailable=available;}
        };
    static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,Context.MODE_PRIVATE);}
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        connected=true;
        controller=getAccessibilityButtonController();
        buttonAvailable=controller.isAccessibilityButtonAvailable();
        controller.registerAccessibilityButtonCallback(callback);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event){/* No passive inspection. */}
    @Override public void onInterrupt(){}
    @Override public boolean onUnbind(android.content.Intent intent){detach();return super.onUnbind(intent);}
    @Override public void onDestroy(){detach();super.onDestroy();}
    private void detach(){
        if(controller!=null){controller.unregisterAccessibilityButtonCallback(callback);controller=null;}
        connected=false;buttonAvailable=false;
        prefs(this).edit().remove("armed").apply();
    }
    private void result(String status){
        prefs(this).edit().putString("last_status",status).apply();
        Toast.makeText(this,status,Toast.LENGTH_SHORT).show();
    }
    private void capture(){
        SharedPreferences p=prefs(this);
        long start=p.getLong("armed",-1), now=SystemClock.elapsedRealtime();
        if(start<0||now<start||now-start>ARM_MS){p.edit().remove("armed").apply();result("GATEで取得準備を押してください");return;}
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root==null){result("公式アプリの画面を取得できません");return;}
        if(!TARGET.contentEquals(root.getPackageName()==null?"":root.getPackageName())){root.recycle();result("FIT PLACEの混雑画面を開いてください");return;}
        p.edit().remove("armed").apply();
        ArrayList<String> visible=new ArrayList<>();
        ArrayDeque<AccessibilityNodeInfo> queue=new ArrayDeque<>();
        queue.add(root);
        int seen=0;
        boolean truncated=false;
        try{
            while(!queue.isEmpty()&&seen<600){
                AccessibilityNodeInfo n=queue.removeFirst();
                try{
                    seen++;
                    if(!TARGET.contentEquals(n.getPackageName()==null?"":n.getPackageName())||n.isPassword()||n.isEditable())continue;
                    if(android.os.Build.VERSION.SDK_INT>=34&&n.isAccessibilityDataSensitive())continue;
                    if(n.isVisibleToUser()){
                        CharSequence t=n.getText(),d=n.getContentDescription();
                        if(t!=null&&t.length()<=240)visible.add(t.toString());
                        if(d!=null&&d.length()<=240&&(t==null||!d.toString().contentEquals(t)))visible.add(d.toString());
                    }
                    for(int i=0;i<n.getChildCount();i++){
                        if(queue.size()+seen>=600){truncated=true;break;}
                        AccessibilityNodeInfo child=n.getChild(i);
                        if(child!=null)queue.addLast(child);
                    }
                }finally{n.recycle();}
            }
        }catch(RuntimeException e){result("画面読み取り失敗");return;}
        finally{while(!queue.isEmpty())queue.removeFirst().recycle();}
        if(truncated){result("画面が大きすぎます。店舗1件の混雑画面で再試行");return;}
        GateCongestionParser.Result parsed=GateCongestionParser.parse(visible);
        visible.clear();
        if(!parsed.success()){result("ambiguous".equals(parsed.status)?"複数候補あり。店舗1件の画面で再試行":"混雑表示を認識できません");return;}
        try{
            JSONObject json=new JSONObject();
            json.put("source","fitplace_visible_ui");
            json.put("captured_at_ms",System.currentTimeMillis());
            json.put("condition",parsed.condition);
            json.put("count",parsed.count==null?JSONObject.NULL:parsed.count);
            json.put("store",parsed.store==null?JSONObject.NULL:parsed.store);
            p.edit().putString("latest",json.toString()).putString("last_status","取得成功").apply();
            Toast.makeText(this,"GATE: 混雑情報を取得",Toast.LENGTH_SHORT).show();
        }catch(org.json.JSONException e){result("データ保存失敗");}
    }
}
