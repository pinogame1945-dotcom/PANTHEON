package com.pantheon.personal;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import com.google.android.gms.location.DetectedActivity;

public final class AtlasActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private HomeUi ui;private LinearLayout content;
    private final int white=0xfff7f8ff,muted=0xffd2d9ec;
    private int base=0xff102c60,top=0xff4f5de7,generation,limit=150;
    private boolean resumed;
    private LocalDate day=LocalDate.now();
    private TextView date;
    private int dp(float n){return PantheonHeader.dp(this,n);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        if(getIntent().getBooleanExtra("dawn",false)){base=0xff343054;top=0xff7b80c8;}
        if(b!=null)try{day=LocalDate.parse(b.getString("day"));}catch(Exception ignored){}
        ui=new HomeUi(this);LinearLayout root=ui.column();
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,base}));
        getWindow().setStatusBarColor(top);getWindow().setNavigationBarColor(base);
        ui.add(root,PantheonHeader.create(this,"ATLAS · 実験",white,this::finish,"更新",v->refresh()),56);
        LinearLayout dates=ui.row();dates.setPadding(dp(16),0,dp(16),dp(8));
        dates.addView(button("‹",()->move(-1)),new LinearLayout.LayoutParams(dp(48),dp(42)));
        date=ui.txt("",18,white,true);date.setGravity(Gravity.CENTER);dates.addView(date,new LinearLayout.LayoutParams(0,dp(42),1));
        dates.addView(button("›",()->move(1)),new LinearLayout.LayoutParams(dp(48),dp(42)));ui.add(root,dates,-2);
        ScrollView scroll=new ScrollView(this);content=ui.column();content.setPadding(dp(16),dp(8),dp(16),dp(24));
        scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
    }
    @Override protected void onSaveInstanceState(Bundle b){b.putString("day",day.toString());super.onSaveInstanceState(b);}
    @Override protected void onResume(){super.onResume();resumed=true;refresh();}
    @Override protected void onPause(){resumed=false;generation++;super.onPause();}
    @Override protected void onDestroy(){worker.shutdown();super.onDestroy();}
    @Override public void onRequestPermissionsResult(int request,String[] p,int[] g){super.onRequestPermissionsResult(request,p,g);refresh();}
    private TextView button(String title,Runnable action){TextView t=ui.txt(title,14,white,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(8),dp(11),dp(8),dp(11));ui.clickable(t,0x25ffffff,12,action);return t;}
    private void move(int delta){LocalDate next=day.plusDays(delta),today=LocalDate.now();if(next.isAfter(today)||next.isBefore(today.minusDays(29)))return;day=next;limit=150;refresh();}
    private void settings(){try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}catch(RuntimeException e){Toast.makeText(this,"設定を開けません",Toast.LENGTH_SHORT).show();}}
    private void permission(){
        if(!AtlasEngine.foregroundAllowed(this)){requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},81);return;}
        if(!AtlasEngine.backgroundAllowed(this)){
            new AlertDialog.Builder(this).setTitle("バックグラウンド位置情報").setMessage("ATLASは他アプリの測位結果を受動的に記録します。画面を閉じた状態で実験するには、アプリの位置情報を常に許可してください。")
                .setNegativeButton("取消",null).setPositiveButton("設定へ",(d,w)->{
                    if(Build.VERSION.SDK_INT==29)requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION},82);else settings();
                }).show();return;
        }
        if(!AtlasEngine.motionAllowed(this)){requestPermissions(new String[]{Manifest.permission.ACTIVITY_RECOGNITION},83);}
    }
    private interface Action{void run();}
    private void work(Action action){
        worker.execute(()->{
            boolean ok=true;try{action.run();}catch(RuntimeException e){ok=false;Diagnostics.record(this,"atlas_action",e);}
            final boolean success=ok;
            runOnUiThread(()->{if(resumed){if(!success)Toast.makeText(this,"操作に失敗しました",Toast.LENGTH_SHORT).show();refresh();}});
        });
    }
    private void refresh(){
        if(!resumed)return;int token=++generation;LocalDate selected=day;int max=limit;
        date.setText(selected.format(DateTimeFormatter.ofPattern("M/d (E)",Locale.JAPAN)));
        content.removeAllViews();ui.add(content,ui.txt("読み込み中…",14,muted,false),-2);
        worker.execute(()->{
            try{
                AtlasEngine.recoverIfNeeded(this);
                AtlasStore s=AtlasStore.get(this);long from=ChronosStore.startOf(selected),to=ChronosStore.startOf(selected.plusDays(1));
                ArrayList<AtlasStore.Row> rows=s.rows(from,to,max);int[] counts=s.counts(from,to);
                Map<String,?> state=s.prefs().getAll();
                runOnUiThread(()->{if(resumed&&token==generation)show(rows,counts,state);});
            }catch(RuntimeException e){Diagnostics.record(this,"atlas_read",e);runOnUiThread(()->{if(resumed&&token==generation){content.removeAllViews();ui.add(content,ui.txt("記録の読み込みに失敗",14,white,false),-2);ui.add(content,button("再試行",this::refresh),-2);}});}
        });
    }
    private String value(Map<String,?> p,String k,String fallback){Object v=p.get(k);return v==null?fallback:String.valueOf(v);}
    private void line(LinearLayout c,String s){ui.add(c,ui.txt(s,13,muted,false),-2);ui.space(c,6);}
    private void show(ArrayList<AtlasStore.Row> rows,int[] n,Map<String,?> state){
        content.removeAllViews();boolean enabled=Boolean.TRUE.equals(state.get("enabled"));
        boolean permitted=AtlasEngine.backgroundAllowed(this)&&AtlasEngine.motionAllowed(this),available=AtlasEngine.available(this);
        LinearLayout c=ui.card(content);ui.add(c,ui.txt(enabled?"実験中":"実験停止中",21,white,true),-2);ui.space(c,8);
        line(c,"能動GPS要求なし · 常駐サービスなし · 端末内30日保存");
        line(c,"位置権限 "+(AtlasEngine.backgroundAllowed(this)?"許可":"未許可")+" / 身体活動 "+(AtlasEngine.motionAllowed(this)?"許可":"未許可")+" / Play開発者サービス "+(available?"利用可能":"利用不可"));
        line(c,"受動測位: "+value(state,"passive","未登録")+"\n移動検知: "+value(state,"motion","未登録"));
        line(c,"キャッシュ照会: "+value(state,"attempts","0")+"回（新規 "+value(state,"cache_new","0")+" / 重複 "+value(state,"cache_duplicate","0")+" / 空 "+value(state,"cache_null","0")+" / 古い等 "+value(state,"cache_invalid","0")+" / 失敗 "+value(state,"cache_error","0")+"）");
        Object probe=state.get("last_probe");if(probe instanceof Long)line(c,"最終照会 "+format((Long)probe));
        if(enabled)ui.add(c,button("実験を停止",()->work(()->AtlasEngine.stop(this))),-2);
        else if(!permitted)ui.add(c,button("必要な権限を設定",this::permission),-2);
        else if(available)ui.add(c,button("実験を開始",()->new AlertDialog.Builder(this).setTitle("ATLAS実験開始").setMessage("受動位置・キャッシュ・移動状態を端末内に記録します。位置情報は外部送信しません。").setNegativeButton("取消",null).setPositiveButton("開始",(d,w)->work(()->{if(!AtlasEngine.start(this))throw new IllegalStateException("start");})).show()),-2);
        if(enabled&&!permitted){ui.space(c,6);ui.add(c,button("必要な権限を設定",this::permission),-2);}
        if(!permitted){ui.space(c,6);ui.add(c,button("アプリ権限設定を開く",this::settings),-2);}
        if(enabled){
            ui.space(c,6);ui.add(c,button("キャッシュ照会・登録の再試行",()->work(()->{AtlasStore.get(this).resetRegistration();if(!AtlasEngine.schedule(this,true))throw new IllegalStateException("schedule");})), -2);
        }
        ui.space(c,6);ui.add(c,button("記録を消去（停止してから）",()->{
            if(enabled){Toast.makeText(this,"先に実験を停止してください",Toast.LENGTH_SHORT).show();return;}
            new AlertDialog.Builder(this).setTitle("ATLASの全記録を消去").setMessage("CHRONOSなど他の記録は変更しません。").setNegativeButton("取消",null).setPositiveButton("消去",(d,w)->work(()->AtlasStore.get(this).clear())).show();
        }),-2);
        LinearLayout summary=ui.card(content);ui.add(summary,ui.txt("受信日の実測",18,white,true),-2);ui.space(summary,8);
        ui.add(summary,ui.txt("受動 "+n[0]+"件　キャッシュ "+n[1]+"件\n移動変化 "+n[2]+"件　位置の重複除外 "+n[3]+"件",15,white,false),-2);
        ui.space(summary,6);line(summary,"受動・キャッシュは別々に計数。測位時刻は受信時刻とは異なります。0件は未取得を含みます。キャッシュ照会回数は累計です。");
        for(AtlasStore.Row r:rows){
            LinearLayout card=ui.card(content);
            String title=r.source.equals("PASSIVE")?"受動測位":r.source.equals("CACHE")?"キャッシュ":"移動: "+motionName(r.activity)+(r.transition==0?" 開始":" 終了");
            ui.add(card,ui.txt(title,16,white,true),-2);ui.space(card,6);
            line(card,"受信 "+format(r.received)+" / 測定 "+format(r.measured));
            if(r.lat!=null&&r.lon!=null)line(card,String.format(Locale.US,"%.6f, %.6f · 精度 %s",r.lat,r.lon,r.accuracy==null?"不明":String.format(Locale.US,"%.0fm",r.accuracy)));
            long age=Math.max(0,(r.received-r.measured)/1000);line(card,"受信遅延・キャッシュ経過 "+age+"秒"+(r.speed==null?"":String.format(Locale.US," · %.1f km/h",r.speed*3.6)));
        }
        if(rows.isEmpty())ui.add(content,ui.txt("この日の受信記録なし",14,muted,false),-2);
        if(n[0]+n[1]+n[2]>rows.size())ui.add(content,button("さらに表示",()->{limit+=150;refresh();}),-2);
    }
    private static String format(long t){return new java.text.SimpleDateFormat("M/d HH:mm:ss",Locale.JAPAN).format(new Date(t));}
    private static String motionName(int t){switch(t){case DetectedActivity.STILL:return "静止";case DetectedActivity.WALKING:return "徒歩";case DetectedActivity.RUNNING:return "走行";case DetectedActivity.ON_BICYCLE:return "自転車";case DetectedActivity.IN_VEHICLE:return "車両";default:return "不明";}}
}
