package com.pantheon.personal;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.*;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;

public final class InboxActivity extends Activity {
    private int base=0xff102c60,top=0xff4f5de7;
    private final int white=0xfff7f8ff,muted=0xffc1cce5;
    private final Handler main=new Handler(Looper.getMainLooper());
    private LinearLayout body;
    private TextView status,automatic,test,museTest,routineTab,voiceTab;
    private String category="spontaneous";
    private ScrollView scroll;
    private RoutinePanel routinePanel;
    private InboxUi ui;
    private boolean showVoiceControls=false;
    private final java.util.HashSet<String> collapsed=new java.util.HashSet<>();
    private int limit=100;
    private String signature="";
    private final Runnable tick=new Runnable() {
        public void run() {
            render();
            main.postDelayed(this,1500);
        }
    };
    private int dp(float n) {
        return PantheonHeader.dp(this,n);
    }
    private LinearLayout column() {
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    private TextView text(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        return t;
    }
    private GradientDrawable rounded(int color) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(16));
        return g;
    }
    private void add(LinearLayout l,View v) {
        l.addView(v,new LinearLayout.LayoutParams(-1,-2));
    }
    private TextView button(String s,Runnable r) {
        TextView v=text(s,14,white,true);
        v.setGravity(android.view.Gravity.CENTER);
        v.setPadding(dp(12),dp(12),dp(12),dp(12));
        v.setBackground(rounded(0x30ffffff));
        v.setOnClickListener(w->r.run());
        return v;
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        ui=new InboxUi(this);
        if(getIntent().getBooleanExtra("dawn",false)) {
            base=0xff343054;
            top=0xff7b80c8;
        }
        getWindow().setStatusBarColor(top);
        getWindow().setNavigationBarColor(base);
        InboxJob.channels(this);
        LinearLayout root=column();
        root.setBackgroundColor(base);
        setContentView(root);
        LinearLayout header=column();
        header.setPadding(dp(16),dp(12),dp(16),dp(12));
        header.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{
            top,base
        }));
        add(root,header);
        add(header,PantheonHeader.create(this,"INBOX",white,this::finish,"⋮",this::headerMenu));
        status=text("",12,muted,false);
        status.setPadding(0,dp(8),0,dp(8));
        add(header,status);
        automatic=button("",()->{
            if(InboxJob.enabled(this)) {
                InboxJob.disable(this);
                render();
            } else schedule(InboxJob.PERIODIC);
        });
        add(header,automatic);
        test=button("ChatGPT 受信試験",()->schedule(InboxJob.TEST));
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);
        tp.topMargin=dp(8);
        header.addView(test,tp);
        museTest=button("モガドール 受信試験",()->schedule(InboxJob.MUSE_TEST));
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-1,-2);
        mp.topMargin=dp(8);
        header.addView(museTest,mp);
        LinearLayout tabs=new LinearLayout(this);
        tabs.setPadding(dp(16),dp(4),dp(16),dp(4));
        routineTab=button("ROUTINE",()->select("routine"));
        voiceTab=button("VOICE",()->select("spontaneous"));
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-2,1);
        left.rightMargin=dp(8);
        tabs.addView(routineTab,left);
        tabs.addView(voiceTab,new LinearLayout.LayoutParams(0,-2,1));
        add(root,tabs);
        category="routine".equals(getIntent().getStringExtra("category"))?"routine":"spontaneous";
        if(b!=null)category=b.getString("category",category);
        scroll=new ScrollView(this);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=column();
        body.setPadding(dp(16),dp(8),dp(16),dp(16));
        scroll.addView(body);
        routinePanel=new RoutinePanel(this,()->{
            signature="";
            render();
        });
        if(RoutineStore.get(this).nextWork()!=Long.MAX_VALUE)RoutineJob.kick(this);
        String runId=getIntent().getStringExtra("routine_run");
        if(runId!=null) {
            category="routine";
            routinePanel.detail(runId);
        }
        String id=getIntent().getStringExtra("message_id");
        if(id!=null) {
            String sender=getIntent().getStringExtra("sender");
            InboxStore.Row row=InboxStore.get(this).find(sender==null?"ChatGPT":sender,id);
            if(row!=null) {
                category=row.category;
                detail(row);
            }
        }
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("category",category);
    }
    private void headerMenu(View anchor) {
        if("routine".equals(category))ui.menu(anchor,new String[]{
            "定期タスクを追加","削除済みタスクの履歴","受信更新","診断情報"
        },new Runnable[]{
            routinePanel::create,routinePanel::archivedHistory,()->schedule(InboxJob.MANUAL),()->Diagnostics.show(this)
        });
        else ui.menu(anchor,new String[]{
            "今すぐ受信","受信設定・試験","診断情報"
        },new Runnable[]{
            ()->schedule(InboxJob.MANUAL),()->{
                showVoiceControls=!showVoiceControls;
                render();
            },()->Diagnostics.show(this)
        });
    }
    private void select(String value) {
        if(category.equals(value))return;
        category=value;
        limit=100;
        signature="";
        render();
        scroll.scrollTo(0,0);
    }
    @Override protected void onResume() {
        super.onResume();
        main.removeCallbacks(tick);
        main.post(tick);
    }
    @Override protected void onPause() {
        main.removeCallbacks(tick);
        super.onPause();
    }
    private void schedule(int id) {
        NexusCredentials credentials=new NexusCredentials(this);
        boolean ready=InboxJob.isTest(id)?credentials.ready(InboxJob.testActor(id)):(credentials.configured()||credentials.museConfigured());
        if(!ready) {
            Toast.makeText(this,"先にNEXUSで対象AIの認証を設定してください",Toast.LENGTH_LONG).show();
            return;
        }
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                Manifest.permission.POST_NOTIFICATIONS
            },4930);
            Toast.makeText(this,"通知を許可後、再度操作してください",Toast.LENGTH_LONG).show();
            return;
        }
        if(!getSystemService(NotificationManager.class).areNotificationsEnabled()) {
            Toast.makeText(this,"PANTHEONの通知を有効にしてください",Toast.LENGTH_LONG).show();
            return;
        }
        if(InboxJob.pending(this,id)) {
            Toast.makeText(this,"既に予約済みです",Toast.LENGTH_SHORT).show();
            return;
        }
        if(InboxJob.schedule(this,id)) {
            if(InboxJob.isTest(id)) {
                InboxJob.prefs(this).edit().putString("test_"+InboxJob.testActor(id),"予約済み").apply();
                Toast.makeText(this,"15秒以降に受信試験を開始。ホームに戻ってください",Toast.LENGTH_LONG).show();
            }
            else if(id==InboxJob.PERIODIC)Toast.makeText(this,"定期受信を有効化しました",Toast.LENGTH_SHORT).show();
        } else Toast.makeText(this,"OSへの予約に失敗しました",Toast.LENGTH_LONG).show();
        render();
    }
    private String date(long time) {
        return time==0?"未実行":DateFormat.getDateTimeInstance().format(new Date(time));
    }
    private String serverDate(String value) {
        return InboxUi.serverDate(value);
    }
    private void render() {
        SharedPreferences p=InboxJob.prefs(this);
        automatic.setText(InboxJob.enabled(this)?"自動受信 ON · タップで停止":"自動受信 OFF · タップで開始");
        test.setText(InboxJob.pending(this,InboxJob.TEST)?"ChatGPT · 予約／実行中":"ChatGPT 受信試験");
        museTest.setText(InboxJob.pending(this,InboxJob.MUSE_TEST)?"モガドール · 予約／実行中":"モガドール 受信試験");
        StringBuilder summary=new StringBuilder("定期受信：15分周期（OSにより遅延）");
        NexusCredentials credentials=new NexusCredentials(this);
        for(String actor:new String[]{
            "chatgpt","muse"
        }) {
            summary.append("\n").append(InboxClient.sender(actor)).append("：");
            if(!credentials.ready(actor)) {
                summary.append("認証未設定");
                continue;
            }
            summary.append("最終成功 ").append(date(p.getLong("last_success_"+actor,0))).append(" · 新着 ").append(p.getInt("last_count_"+actor,0)).append("件");
            summary.append("\n試験：").append(p.getString("test_"+actor,"未実行"));
            if(p.contains("error_"+actor))summary.append(" · ").append(p.getString("error_"+actor,""));
        }
        status.setText(summary.toString());
        int voiceControls="routine".equals(category)||!showVoiceControls?View.GONE:View.VISIBLE;
        status.setVisibility(voiceControls);
        automatic.setVisibility(voiceControls);
        test.setVisibility(voiceControls);
        museTest.setVisibility(voiceControls);
        InboxStore store=InboxStore.get(this);
        int routineUnread=store.unread("routine"),voiceUnread=store.unread("spontaneous");
        routineTab.setText("ROUTINE"+(routineUnread>0?" · "+routineUnread:""));
        voiceTab.setText("VOICE"+(voiceUnread>0?" · "+voiceUnread:""));
        routineTab.setBackground(rounded("routine".equals(category)?0x806b79ff:0x30ffffff));
        voiceTab.setBackground(rounded("spontaneous".equals(category)?0x806b79ff:0x30ffffff));
        ArrayList<InboxStore.Row> rows=store.recent(category,limit);
        StringBuilder key=new StringBuilder();
        for(InboxStore.Row r:rows)key.append(r.localId).append(':').append(r.ack).append(':').append(r.notified).append(':').append(r.opened).append(';');
        String k=category+"|"+limit+"|"+InboxJob.enabled(this)+"|"+key+("routine".equals(category)?routinePanel.signature():"");
        if(k.equals(signature))return;
        signature=k;
        body.removeAllViews();
        boolean routine="routine".equals(category);
        if(routine) {
            routinePanel.render(body);
            if(!rows.isEmpty())add(body,text("AI側から直接届いた定期報告（旧方式）",13,muted,false));
        }
        else {
            add(body,text("AIからの自発的な発言",13,muted,false));
            add(body,text(InboxJob.enabled(this)?"自動受信 ON · 15分周期":"自動受信 OFF · 右上メニューから設定",12,muted,false));
        }
        if(rows.isEmpty()) {
            if(!routine)add(body,text("受信メッセージはありません。",15,muted,false));
            return;
        }
        if(routine) {
            java.util.LinkedHashMap<String,ArrayList<InboxStore.Row>> groups=new java.util.LinkedHashMap<>();
            for(InboxStore.Row r:rows) {
                String group=r.sender.length()+":"+r.sender+r.taskId;
                groups.computeIfAbsent(group,x->new ArrayList<>()).add(r);
            }
            for(java.util.Map.Entry<String,ArrayList<InboxStore.Row>> entry:groups.entrySet()) {
                String group=entry.getKey();
                ArrayList<InboxStore.Row> reports=entry.getValue();
                InboxStore.Row latest=reports.get(0);
                boolean hidden=collapsed.contains(group);
                TextView heading=button((hidden?"▸ ":"▾ ")+latest.taskName+" · "+latest.sender+" ("+reports.size()+")",()->{
                    if(!collapsed.add(group))collapsed.remove(group);
                    signature="";
                    render();
                });
                LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);
                hp.topMargin=dp(12);
                hp.bottomMargin=dp(8);
                body.addView(heading,hp);
                if(!hidden)for(InboxStore.Row r:reports)addCard(r);
            }
        } else for(InboxStore.Row r:rows)addCard(r);
        if(rows.size()>=limit)add(body,button("以前のメッセージを表示",()->{
            limit+=100;
            render();
        }));
    }
    private void addCard(InboxStore.Row r) {
        LinearLayout card=ui.card(body);
        LinearLayout line=ui.row();
        ui.weight(line,ui.text((r.opened?"":"●  ")+r.sender,13,InboxUi.accent(r.sender),true));
        line.addView(ui.text(serverDate(r.created),12,muted,false));
        add(card,line);
        ui.space(card,5);
        add(card,ui.text(r.title,17,white,true));
        ui.space(card,4);
        TextView preview=ui.text(InboxUi.preview(r.body),15,white,false);
        preview.setMaxLines(3);
        preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(card,preview);
        if("high".equals(r.priority))add(card,ui.text("重要",12,0xffffc7a6,true));
        card.setOnClickListener(v->detail(r));
    }
    private void detail(InboxStore.Row r) {
        InboxStore.get(this).opened(r.sender,r.id);
        getSystemService(NotificationManager.class).cancel(InboxJob.tag(r),1);
        InboxUi.Page page=ui.page("routine".equals(r.category)?"ROUTINE":"VOICE","コピー",v->ui.copy(r.body));
        LinearLayout l=page.content;
        add(l,ui.text(r.sender+"  ·  "+serverDate(r.created)+("high".equals(r.priority)?"  ·  重要":""),13,InboxUi.accent(r.sender),true));
        ui.space(l,10);
        add(l,ui.text(r.title,22,white,true));
        ui.space(l,16);
        ui.markdown(l,r.body);
        ui.space(l,12);
        ui.fold(l,"受信・開発情報","送信："+InboxUi.serverFullDate(r.created)+"\n端末保存："+InboxUi.fullDate(r.saved)+"\nACK："+(r.ack==null?"待ち":InboxUi.serverFullDate(r.ack))+"\n優先度："+r.priority+"\nID："+r.id+"\n分類："+r.category+("routine".equals(r.category)?"\nタスク："+r.taskName+"\nタスクID："+r.taskId+"\n実行ID："+r.runId:""));
        if(body!=null)render();
    }
}
