package com.pantheon.personal;

import android.app.Activity;
import android.content.Context;
import android.view.*;
import android.widget.*;

/** Home dashboard: renders local data without owning transport or scheduling. */
final class AiDashboard {
    private final Activity activity;
    private final HomeUi homeUi;
    private final LinearLayout host;
    private final boolean dawn;
    private final int white, muted;
    private String signature="";
    AiDashboard(Activity activity,LinearLayout host,boolean dawn,int white,int muted) {
        this.activity=activity;
        this.homeUi=new HomeUi(activity);
        this.host=host;
        this.dawn=dawn;
        this.white=white;
        this.muted=muted;
    }
    private int dp(float v) {
        return PantheonHeader.dp(activity,v);
    }
    private void clickable(View v,int color,float radius,Runnable run) {
        homeUi.clickable(v,color,radius,run);
    }
    private LinearLayout column() {
        return homeUi.column();
    }
    private LinearLayout row() {
        return homeUi.row();
    }
    private TextView txt(String s,float size,int color,boolean bold) {
        return homeUi.txt(s,size,color,bold);
    }
    private void add(LinearLayout p,View v,int height) {
        homeUi.add(p,v,height);
    }
    private void space(LinearLayout p,int h) {
        homeUi.space(p,h);
    }
    private void weight(LinearLayout p,View v) {
        homeUi.weight(p,v);
    }
    private LinearLayout card(LinearLayout p) {
        return homeUi.card(p);
    }
    private void openInbox(String category,InboxStore.Row message,RoutineStore.Run run) {
        android.content.Intent i=new android.content.Intent(activity,InboxActivity.class).putExtra("dawn",dawn).putExtra("category",category);
        if(message!=null)i.putExtra("message_id",message.id).putExtra("sender",message.sender);
        if(run!=null)i.putExtra("routine_run",run.id);
        activity.startActivity(i);
    }
    void refresh() {
        if(host==null)return;
        try {
            InboxStore inbox=InboxStore.get(activity);
            RoutineStore routines=RoutineStore.get(activity);
            int unread=inbox.unread("spontaneous");
            InboxStore.Row newest=inbox.newestVoice();
            java.util.ArrayList<RoutineStore.Task> tasks=routines.tasks();
            java.util.ArrayList<RoutineStore.Run> reports=new java.util.ArrayList<>();
            int chat=0,muse=0,active=0,failed=0;
            long next=Long.MAX_VALUE;
            StringBuilder key=new StringBuilder().append(unread).append(InboxJob.enabled(activity));
            if(newest!=null)key.append(newest.localId).append(newest.opened);
            for(RoutineStore.Task t:tasks) {
                if(t.archived)continue;
                if(t.enabled) {
                    if("muse".equals(t.actor))muse++;
                    else chat++;
                    next=Math.min(next,t.next);
                }
                java.util.ArrayList<RoutineStore.Run> history=routines.history(t.id,1);
                if(!history.isEmpty()) {
                    RoutineStore.Run run=history.get(0);
                    if(run.active())active++;
                    if("failed".equals(run.status))failed++;
                    reports.add(run);
                    key.append(run.id).append(run.status).append(run.finished);
                }
                key.append(t.id).append(t.name).append(t.enabled).append(t.actor).append(t.next);
            }
            String sig=key.toString();
            if(sig.equals(signature))return;
            signature=sig;
            host.removeAllViews();
            LinearLayout topRow=row();
            weight(topRow,txt("AI DASHBOARD",20,white,true));
            boolean expanded=!activity.getPreferences(Context.MODE_PRIVATE).getBoolean("ai_collapsed",false);
            TextView fold=txt(expanded?"⌃":"⌄",22,muted,true);
            fold.setGravity(Gravity.CENTER);
            topRow.addView(fold,new LinearLayout.LayoutParams(dp(44),dp(44)));
            clickable(fold,0x16000000,14,()->{
                activity.getPreferences(Context.MODE_PRIVATE).edit().putBoolean("ai_collapsed",expanded).apply();
                signature="";
                refresh();
            });
            add(host,topRow,-2);
            if(!expanded) {
                add(host,txt("VOICE 未読 "+unread+"件  ·  定期タスク "+(chat+muse)+"件",13,muted,false),-2);
                return;
            }
            LinearLayout voiceCard=card(host);
            LinearLayout vr=row();
            weight(vr,txt("VOICE"+(unread>0?"  ·  未読 "+unread:""),16,white,true));
            vr.addView(txt("›",24,muted,false));
            add(voiceCard,vr,-2);
            space(voiceCard,7);
            if(newest==null)add(voiceCard,txt("まだ発言はありません",13,muted,false),-2);
            else {
                add(voiceCard,txt(newest.sender+"  ·  "+InboxUi.serverDate(newest.created),12,InboxUi.accent(newest.sender),true),-2);
                space(voiceCard,5);
                add(voiceCard,txt(newest.title,15,white,true),-2);
                TextView pv=txt(InboxUi.preview(newest.body),14,white,false);
                pv.setMaxLines(3);
                pv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                add(voiceCard,pv,-2);
            }
            final InboxStore.Row selected=newest;
            clickable(voiceCard,0x25000000,24,()->openInbox("spontaneous",selected,null));
            LinearLayout c=card(host);
            LinearLayout actors=row();
            LinearLayout c1=column(),c2=column();
            add(c1,txt("ChatGPT",15,InboxUi.accent("chatgpt"),true),-2);
            space(c1,4);
            add(c1,txt(chat+"件 有効",13,muted,false),-2);
            add(c2,txt("モガドール",15,InboxUi.accent("muse"),true),-2);
            space(c2,4);
            add(c2,txt(muse+"件 有効",13,muted,false),-2);
            weight(actors,c1);
            weight(actors,c2);
            add(c,actors,-2);
            space(c,12);
            add(c,txt("実行待ち・回答待ち "+active+"件  ·  最終実行失敗 "+failed+"件",12,muted,false),-2);
            space(c,5);
            add(c,txt("次回  "+(next==Long.MAX_VALUE?"予定なし":InboxUi.date(next)),13,white,true),-2);
            LinearLayout routine=card(host);
            LinearLayout rr=row();
            weight(rr,txt("ROUTINE  ·  最新の実行",16,white,true));
            rr.addView(txt("›",24,muted,false));
            add(routine,rr,-2);
            rr.setOnClickListener(v->openInbox("routine",null,null));
            reports.sort((x,y)->Long.compare(y.queued,x.queued));
            if(reports.isEmpty()) {
                space(routine,8);
                add(routine,txt("まだ実行結果はありません",13,muted,false),-2);
            }
            for(int j=0;j<Math.min(2,reports.size());j++) {
                RoutineStore.Run run=reports.get(j);
                space(routine,12);
                LinearLayout item=column();
                add(item,txt(run.name+"  ·  "+InboxUi.date(run.queued),14,white,true),-2);
                space(item,4);
                String state=run.active()?"実行待ち・回答待ち":"completed".equals(run.status)?"完了":"失敗";
                add(item,txt(InboxClient.sender(run.actor)+"  ·  "+state,12,InboxUi.accent(run.actor),true),-2);
                if(run.answer!=null||run.error!=null) {
                    TextView pv=txt(InboxUi.preview(run.answer==null?run.error:run.answer),13,muted,false);
                    pv.setMaxLines(2);
                    pv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    add(item,pv,-2);
                }
                add(routine,item,-2);
                item.setOnClickListener(v->openInbox("routine",null,run));
            }
            space(routine,10);
            TextView all=txt("定期タスクを開く  ›",13,white,true);
            add(routine,all,-2);
            all.setOnClickListener(v->openInbox("routine",null,null));
        } catch(RuntimeException e) {
            Diagnostics.record(activity,"dashboard_read",e);
            signature="";
            host.removeAllViews();
            add(host,txt("AI DASHBOARD · データを読み込めません",14,muted,false),-2);
        }
    }
}
