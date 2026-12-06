package com.pantheon.personal;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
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
    private TextView status,automatic,test,museTest;
    private int limit=100;private String signature="";
    private final Runnable tick=new Runnable(){public void run(){render();main.postDelayed(this,1500);}};
    private int dp(float n){return PantheonHeader.dp(this,n);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));return t;
    }
    private GradientDrawable rounded(int color){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(16));return g;}
    private void add(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private TextView button(String s,Runnable r){TextView v=text(s,14,white,true);v.setGravity(android.view.Gravity.CENTER);v.setPadding(dp(12),dp(12),dp(12),dp(12));v.setBackground(rounded(0x30ffffff));v.setOnClickListener(w->r.run());return v;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);if(getIntent().getBooleanExtra("dawn",false)){base=0xff343054;top=0xff7b80c8;}
        getWindow().setStatusBarColor(top);getWindow().setNavigationBarColor(base);InboxJob.channels(this);
        LinearLayout root=column();root.setBackgroundColor(base);setContentView(root);
        LinearLayout header=column();header.setPadding(dp(16),dp(12),dp(16),dp(12));
        header.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,base}));
        add(root,header);add(header,PantheonHeader.create(this,"INBOX",white,this::finish,"更新",v->schedule(InboxJob.MANUAL)));
        status=text("",12,muted,false);status.setPadding(0,dp(8),0,dp(8));add(header,status);
        automatic=button("",()->{if(InboxJob.enabled(this)){InboxJob.disable(this);render();}else schedule(InboxJob.PERIODIC);});add(header,automatic);
        test=button("ChatGPT 受信試験",()->schedule(InboxJob.TEST));LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.topMargin=dp(8);header.addView(test,tp);
        museTest=button("モガドール 受信試験",()->schedule(InboxJob.MUSE_TEST));LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-1,-2);mp.topMargin=dp(8);header.addView(museTest,mp);
        ScrollView scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));body=column();body.setPadding(dp(16),dp(8),dp(16),dp(16));scroll.addView(body);
        String id=getIntent().getStringExtra("message_id");if(id!=null){String sender=getIntent().getStringExtra("sender");InboxStore.Row row=InboxStore.get(this).find(sender==null?"ChatGPT":sender,id);if(row!=null)detail(row);}
    }
    @Override protected void onResume(){super.onResume();main.removeCallbacks(tick);main.post(tick);}
    @Override protected void onPause(){main.removeCallbacks(tick);super.onPause();}
    private void schedule(int id){
        NexusCredentials credentials=new NexusCredentials(this);
        boolean ready=InboxJob.isTest(id)?credentials.ready(InboxJob.testActor(id)):(credentials.configured()||credentials.museConfigured());
        if(!ready){Toast.makeText(this,"先にNEXUSで対象AIの認証を設定してください",Toast.LENGTH_LONG).show();return;}
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},4930);Toast.makeText(this,"通知を許可後、再度操作してください",Toast.LENGTH_LONG).show();return;
        }
        if(!getSystemService(NotificationManager.class).areNotificationsEnabled()){Toast.makeText(this,"PANTHEONの通知を有効にしてください",Toast.LENGTH_LONG).show();return;}
        if(InboxJob.pending(this,id)){Toast.makeText(this,"既に予約済みです",Toast.LENGTH_SHORT).show();return;}
        if(InboxJob.schedule(this,id)){
            if(InboxJob.isTest(id)){InboxJob.prefs(this).edit().putString("test_"+InboxJob.testActor(id),"予約済み").apply();Toast.makeText(this,"15秒以降に受信試験を開始。ホームに戻ってください",Toast.LENGTH_LONG).show();}
            else if(id==InboxJob.PERIODIC)Toast.makeText(this,"定期受信を有効化しました",Toast.LENGTH_SHORT).show();
        }else Toast.makeText(this,"OSへの予約に失敗しました",Toast.LENGTH_LONG).show();
        render();
    }
    private String date(long time){return time==0?"未実行":DateFormat.getDateTimeInstance().format(new Date(time));}
    private String serverDate(String value){try{return date(java.time.Instant.parse(value).toEpochMilli());}catch(Exception e){return value;}}
    private void render(){
        SharedPreferences p=InboxJob.prefs(this);
        automatic.setText(InboxJob.enabled(this)?"自動受信 ON · タップで停止":"自動受信 OFF · タップで開始");
        test.setText(InboxJob.pending(this,InboxJob.TEST)?"ChatGPT · 予約／実行中":"ChatGPT 受信試験");
        museTest.setText(InboxJob.pending(this,InboxJob.MUSE_TEST)?"モガドール · 予約／実行中":"モガドール 受信試験");
        StringBuilder summary=new StringBuilder("定期受信：15分周期（OSにより遅延）");
        NexusCredentials credentials=new NexusCredentials(this);
        for(String actor:new String[]{"chatgpt","muse"}){
            summary.append("\n").append(InboxClient.sender(actor)).append("：");
            if(!credentials.ready(actor)){summary.append("認証未設定");continue;}
            summary.append("最終成功 ").append(date(p.getLong("last_success_"+actor,0))).append(" · 新着 ").append(p.getInt("last_count_"+actor,0)).append("件");
            summary.append("\n試験：").append(p.getString("test_"+actor,"未実行"));
            if(p.contains("error_"+actor))summary.append(" · ").append(p.getString("error_"+actor,""));
        }
        status.setText(summary.toString());
        ArrayList<InboxStore.Row> rows=InboxStore.get(this).recent(limit);StringBuilder key=new StringBuilder();
        for(InboxStore.Row r:rows)key.append(r.localId).append(':').append(r.ack).append(':').append(r.notified).append(':').append(r.opened).append(';');
        String k=limit+"|"+key;if(k.equals(signature))return;signature=k;body.removeAllViews();
        if(rows.isEmpty()){add(body,text("受信メッセージはありません。",15,muted,false));return;}
        for(InboxStore.Row r:rows){
            LinearLayout card=column();card.setPadding(dp(14),dp(12),dp(14),dp(12));card.setBackground(rounded(0x25ffffff));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(10);body.addView(card,lp);
            add(card,text((r.opened?"":"●  ")+r.title,17,white,true));
            TextView preview=text(r.body,14,white,false);preview.setMaxLines(4);preview.setEllipsize(android.text.TextUtils.TruncateAt.END);add(card,preview);
            add(card,text(r.sender+" · "+r.priority+" · "+serverDate(r.created)+"\n"+(r.ack==null?"ACK待ち":"ACK済み")+(r.notified?" · 通知処理済み":""),12,muted,false));
            card.setOnClickListener(v->detail(r));
        }
        if(rows.size()>=limit)add(body,button("以前のメッセージを表示",()->{limit+=100;render();}));
    }
    private void detail(InboxStore.Row r){
        InboxStore.get(this).opened(r.sender,r.id);getSystemService(NotificationManager.class).cancel(InboxJob.tag(r),1);
        ScrollView scroll=new ScrollView(this);TextView full=new TextView(this);full.setTextIsSelectable(true);full.setPadding(dp(20),dp(12),dp(20),dp(12));full.setText(r.body+"\n\n"+r.sender+" · "+r.priority+"\n送信："+serverDate(r.created)+"\n端末保存："+date(r.saved)+"\nACK："+(r.ack==null?"待ち":serverDate(r.ack))+"\nID："+r.id);scroll.addView(full);
        new AlertDialog.Builder(this).setTitle(r.title).setView(scroll).setPositiveButton("閉じる",null).show();
        if(body!=null)render();
    }
}
