package com.pantheon.personal;

import android.app.*;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;

public final class ChronosActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private HomeUi ui;
    private LinearLayout content,events,filters;
    private TextView dateLabel,status;
    private LocalDate day=LocalDate.now();
    private final int white=0xfff7f8ff,muted=0xffd2d9ec;
    private int base=0xff102c60,top=0xff4f5de7,generation;
    private int limit=150;
    private String filter="ALL";
    private ArrayList<ChronosStore.Event> rows=new ArrayList<>();
    private boolean resumed;
    private int dp(float n){return PantheonHeader.dp(this,n);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        if(getIntent().getBooleanExtra("dawn",false)){base=0xff343054;top=0xff7b80c8;}
        if(b!=null){try{day=LocalDate.parse(b.getString("day"));}catch(Exception ignored){}filter=b.getString("filter","ALL");}
        if(b==null&&getIntent().hasExtra("memoria_day"))try{day=LocalDate.parse(getIntent().getStringExtra("memoria_day"));}catch(Exception ignored){}
        ui=new HomeUi(this);
        LinearLayout root=ui.column();
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,base}));
        getWindow().setStatusBarColor(top);getWindow().setNavigationBarColor(base);
        LinearLayout header=PantheonHeader.create(this,"CHRONOS",white,this::finish,"⋮",this::menu);
        header.setPadding(dp(12),0,dp(12),0);ui.add(root,header,56);
        LinearLayout dates=ui.row();dates.setPadding(dp(16),dp(4),dp(16),dp(8));
        TextView previous=button("‹",()->move(-1));dates.addView(previous,new LinearLayout.LayoutParams(dp(48),dp(42)));
        dateLabel=ui.txt("",18,white,true);dateLabel.setGravity(Gravity.CENTER);
        dates.addView(dateLabel,new LinearLayout.LayoutParams(0,dp(42),1));
        TextView next=button("›",()->move(1));dates.addView(next,new LinearLayout.LayoutParams(dp(48),dp(42)));
        ui.add(root,dates,-2);
        ScrollView scroll=new ScrollView(this);content=ui.column();content.setPadding(dp(16),dp(4),dp(16),dp(24));
        scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
    }
    @Override protected void onSaveInstanceState(Bundle b){b.putString("day",day.toString());b.putString("filter",filter);super.onSaveInstanceState(b);}
    @Override protected void onResume(){super.onResume();resumed=true;refresh();}
    @Override protected void onPause(){resumed=false;generation++;super.onPause();}
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
    private TextView button(String title,Runnable action){
        TextView v=ui.txt(title,14,white,true);v.setGravity(Gravity.CENTER);v.setPadding(dp(8),dp(10),dp(8),dp(10));
        ui.clickable(v,0x25ffffff,12,action);return v;
    }
    private void menu(View anchor){
        PopupMenu m=new PopupMenu(this,anchor);
        m.getMenu().add("再取得").setOnMenuItemClickListener(x->{refresh();return true;});
        m.getMenu().add("使用状況へのアクセス設定").setOnMenuItemClickListener(x->{settings();return true;});
        m.getMenu().add("CHRONOSの記録を消去").setOnMenuItemClickListener(x->{
            new AlertDialog.Builder(this).setTitle("CHRONOSの記録を消去")
                .setMessage("保存したアプリ・画面イベントだけを消去します。通知履歴と端末分析の原本は変更しません。")
                .setNegativeButton("取消",null).setPositiveButton("消去",(d,w)->action(()->{ChronosStore.get(this).clear();return true;})).show();
            return true;
        });m.show();
    }
    private void settings(){try{startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));}catch(RuntimeException e){Toast.makeText(this,"設定を開けません",Toast.LENGTH_SHORT).show();}}
    private void move(int delta){
        LocalDate target=day.plusDays(delta),today=LocalDate.now();
        if(target.isAfter(today)||target.isBefore(today.minusDays(29)))return;
        day=target;limit=150;refresh();
    }
    private interface Work{boolean run();}
    private void action(Work work){
        worker.execute(()->{
            boolean ok=false;
            try{ok=work.run();}catch(RuntimeException e){Diagnostics.record(this,"chronos_action",e);}
            boolean result=ok;runOnUiThread(()->{if(resumed){if(!result)Toast.makeText(this,"操作できませんでした",Toast.LENGTH_SHORT).show();refresh();}});
        });
    }
    private void refresh(){
        if(!resumed)return;
        final int token=++generation;final LocalDate selected=day;
        dateLabel.setText(day.equals(LocalDate.now())?"今日  "+day.format(DateTimeFormatter.ofPattern("M/d")):day.format(DateTimeFormatter.ofPattern("M/d (E)",Locale.JAPAN)));
        content.removeAllViews();ui.add(content,ui.txt("読み込み中…",14,muted,false),-2);
        worker.execute(()->{
            ChronosStore store=ChronosStore.get(this);
            boolean enabled=store.enabled(),allowed=ChronosStore.allowed(this),synced=false;
            long checkpoint=0;String error="";
            ArrayList<ChronosStore.Event> data=new ArrayList<>();
            long start=ChronosStore.startOf(selected),end=ChronosStore.startOf(selected.plusDays(1));
            if(enabled&&allowed)try{synced=store.collect();}catch(RuntimeException e){Diagnostics.record(this,"chronos_collect",e);error="利用履歴の取得に失敗";}
            try{checkpoint=store.checkpoint();data.addAll(store.read(start,end));}catch(RuntimeException e){Diagnostics.record(this,"chronos_read",e);error="利用履歴の読み込みに失敗";}
            try{data.addAll(NotificationStore.get(this).chronos(start,end));}catch(RuntimeException e){Diagnostics.record(this,"chronos_notices",e);error+=" 通知履歴の取得に失敗";}
            try{
                DeviceMonitor.Sample prev=null;
                for(DeviceMonitor.Sample sample:DeviceMonitor.get(this).recent(start-86400000L)){
                    if(sample.time>=end)break;
                    if(prev!=null&&sample.time>=start&&prev.plugged>=0&&sample.plugged>=0&&(prev.plugged==0)!=(sample.plugged==0))
                        data.add(new ChronosStore.Event(sample.time,"POWER",sample.plugged==0?"充電なしを確認":"充電中を確認","端末分析の記録時刻（変化時刻は不明）"));
                    prev=sample;
                }
            }catch(RuntimeException e){Diagnostics.record(this,"chronos_power",e);error+=" 充電履歴の取得に失敗";}
            data.sort((a,b)->Long.compare(b.time,a.time));
            final boolean ok=synced;final long cp=checkpoint;final String message=error;
            runOnUiThread(()->{if(resumed&&token==generation){rows=data;show(enabled,allowed,ok,cp,message);}});
        });
    }
    private void show(boolean enabled,boolean allowed,boolean synced,long checkpoint,String error){
        content.removeAllViews();
        LinearLayout card=ui.card(content);
        ui.add(card,ui.txt("行動記録",20,white,true),-2);ui.space(card,7);
        String state=!allowed?"利用履歴へのアクセス未許可":!enabled?"自動保存 OFF":synced?"自動保存 ON":"自動保存 ON · 今回の取得未確認";
        ui.add(card,ui.txt(state,14,muted,false),-2);
        if(enabled&&checkpoint>0){ui.space(card,4);ui.add(card,ui.txt("最終照会 "+new java.text.SimpleDateFormat("M/d HH:mm",Locale.JAPAN).format(new Date(Math.min(checkpoint,System.currentTimeMillis()))),12,muted,false),-2);}
        ui.space(card,8);
        ui.add(card,ui.txt("アプリ名・前面化・画面状態のみ30日間端末内に保存。通知・充電は既存の記録を参照。本文・入力内容は収集せず、外部送信もしません。Androidの制限により欠落することがあります。",12,muted,false),-2);
        ui.space(card,10);
        ui.add(card,button(enabled?"自動保存を停止":!allowed?"利用履歴の権限を設定":"自動保存を開始",()->{
            if(enabled){action(()->ChronosStore.get(this).setEnabled(false));return;}
            if(!allowed){settings();return;}
            new AlertDialog.Builder(this).setTitle("CHRONOSの自動保存")
                .setMessage("今日の取得可能な利用履歴から記録を開始し、約15分間隔で取得します。記録は端末内に30日間保存されます。")
                .setNegativeButton("取消",null).setPositiveButton("開始",(d,w)->action(()->ChronosStore.get(this).setEnabled(true))).show();
        }),-2);
        if(enabled&&!allowed){ui.space(card,6);ui.add(card,button("利用履歴の権限を設定",this::settings),-2);}
        if(!error.trim().isEmpty()){ui.space(card,8);ui.add(card,ui.txt(error,12,0xffffd0b8,false),-2);}
        int apps=0,screen=0,notices=0,power=0;
        for(ChronosStore.Event e:rows){switch(e.category){case "APP":if(e.detail.equals("前面化"))apps++;break;case "SCREEN":if(e.title.equals("ロック画面解除"))screen++;break;case "NOTICE":notices++;break;case "POWER":power++;break;}}
        LinearLayout summary=ui.card(content);ui.add(summary,ui.txt("この日の記録",17,white,true),-2);ui.space(summary,8);
        ui.add(summary,ui.txt("前面化 "+apps+"回   ·   ロック解除 "+screen+"回\n通知 "+notices+"件   ·   充電変化の確認 "+power+"回",14,white,false),-2);
        ui.space(summary,5);ui.add(summary,ui.txt("0件は未取得を含みます。充電は定期端末記録から推定。",11,muted,false),-2);
        filters=ui.row();ui.add(content,filters,-2);ui.space(content,8);
        events=ui.column();ui.add(content,events,-2);drawRows();
    }
    private void drawRows(){
        filters.removeAllViews();String[] ids={"ALL","APP","SCREEN","NOTICE","POWER"},labels={"全て","アプリ","画面","通知","充電"};
        for(int i=0;i<ids.length;i++){String id=ids[i];TextView b=button(labels[i],()->{filter=id;limit=150;drawRows();});
            b.setTextSize(12);b.setTextColor(filter.equals(id)?0xffa5e8d3:white);filters.addView(b,new LinearLayout.LayoutParams(0,dp(40),1));}
        events.removeAllViews();int count=0,total=0;
        java.text.SimpleDateFormat time=new java.text.SimpleDateFormat("HH:mm:ss",Locale.JAPAN);
        for(ChronosStore.Event e:rows){
            if(!filter.equals("ALL")&&!filter.equals(e.category))continue;
            total++;if(count>=limit)continue;count++;
            LinearLayout r=ui.card(events);r.setPadding(dp(12),dp(10),dp(12),dp(10));
            LinearLayout line=ui.row();TextView clock=ui.txt(time.format(new Date(e.time)),12,muted,true);
            line.addView(clock,new LinearLayout.LayoutParams(dp(72),-2));
            LinearLayout words=ui.column();ui.add(words,ui.txt(e.title,15,white,true),-2);ui.space(words,3);ui.add(words,ui.txt(e.detail,12,muted,false),-2);ui.weight(line,words);ui.add(r,line,-2);
        }
        if(total==0)ui.add(events,ui.txt("記録なし（取得範囲外・権限未許可を含む）",14,muted,false),-2);
        if(total>limit)ui.add(events,button("さらに表示（"+(total-limit)+"件）",()->{limit+=150;drawRows();}),-2);
    }
}
