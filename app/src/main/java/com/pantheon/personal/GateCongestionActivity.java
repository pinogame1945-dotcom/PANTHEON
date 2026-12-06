package com.pantheon.personal;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;
import java.text.DateFormat;
import java.util.Date;

/** User-controlled, single-shot congestion read experiment. */
public final class GateCongestionActivity extends Activity {
    private TextView status, latest;
    private Button arm;
    private int dp(float n){return PantheonHeader.dp(this,n);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        int color=0xff102c60;
        getWindow().setStatusBarColor(color);getWindow().setNavigationBarColor(color);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(color);
        root.addView(PantheonHeader.create(this,"GATE · 混雑取得",0xfff7f8ff,this::finish,null,null),new LinearLayout.LayoutParams(-1,dp(56)));
        ScrollView scroll=new ScrollView(this);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(12),dp(16),dp(24));
        scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        addText(body,"公式アプリの表示から混雑度・人数・店舗名候補だけを取得する実験。常時監視・自動操作・外部送信は行いません。",15);
        status=addText(body,"",14);
        addButton(body,"ユーザー補助の設定",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        addText(body,"設定で「GATE 混雑取得」を有効にし、ショートカットをユーザー補助ボタンに設定してください。Androidの警告と権限を確認の上で有効にしてください。",14);
        arm=addButton(body,"取得準備・公式アプリを開く",this::launch);
        addText(body,"公式アプリのホームで混雑状況を表示し、2分以内にユーザー補助ボタンを押してください。取得後は手動でGATEに戻ります。",14);
        addButton(body,"取得準備を取り消す",()->{
            GateCongestionService.armedAt=-1;
            GateCongestionService.prefs(this).edit().putString("last_status","取得準備取消").apply();refresh();
        });
        addText(body,"最新の取得結果（候補・公式表示と照合してください）",17);
        latest=addText(body,"未取得",15);
        addButton(body,"JSONをコピー",()->{
            String data=GateCongestionService.prefs(this).getString("latest",null);
            if(data==null){Toast.makeText(this,"まだ取得していません",Toast.LENGTH_SHORT).show();return;}
            android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            c.setPrimaryClip(android.content.ClipData.newPlainText("GATE 混雑候補",data));
            Toast.makeText(this,"コピーしました",Toast.LENGTH_SHORT).show();
        });
        addButton(body,"保存結果を消去",()->new android.app.AlertDialog.Builder(this).setTitle("取得結果を消去")
            .setMessage("GATEの混雑取得結果のみ消去します。")
            .setNegativeButton("取消",null).setPositiveButton("消去",(d,w)->{
                GateCongestionService.armedAt=-1;GateCongestionService.prefs(this).edit().clear().apply();refresh();
            }).show());
        setContentView(root);
    }
    private TextView addText(LinearLayout p,String s,int size){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(0xfff7f8ff);
        t.setPadding(0,dp(8),0,dp(8));p.addView(t,new LinearLayout.LayoutParams(-1,-2));return t;
    }
    private Button addButton(LinearLayout p,String s,Runnable run){
        Button b=new Button(this);b.setText(s);b.setOnClickListener(v->run.run());p.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;
    }
    private void launch(){
        if(!GateCongestionService.connected){refresh();Toast.makeText(this,"ユーザー補助サービスを有効にしてください",Toast.LENGTH_LONG).show();return;}
        Intent launch=getPackageManager().getLaunchIntentForPackage(GateCongestionService.TARGET);
        if(launch==null){Toast.makeText(this,"FIT PLACEが見つかりません",Toast.LENGTH_SHORT).show();return;}
        GateCongestionService.armedAt=SystemClock.elapsedRealtime();
        GateCongestionService.prefs(this).edit().putString("last_status","取得準備中").apply();
        try{startActivity(launch);}catch(RuntimeException e){
            GateCongestionService.armedAt=-1;
            GateCongestionService.prefs(this).edit().putString("last_status","公式アプリを開けません").apply();
        }
        refresh();
    }
    @Override protected void onResume(){super.onResume();refresh();}
    private void refresh(){
        if(status==null)return;
        SharedPreferences p=GateCongestionService.prefs(this);
        boolean ready=GateCongestionService.connected;
        arm.setEnabled(ready);
        long start=GateCongestionService.armedAt, elapsed=SystemClock.elapsedRealtime()-start;
        boolean armed=start>=0&&elapsed>=0&&elapsed<=GateCongestionService.ARM_MS;
        status.setText("サービス: "+(GateCongestionService.connected?"有効":"無効")+" / ボタン: "+(GateCongestionService.buttonAvailable?"利用可能":GateCongestionService.buttonSeen?"押下確認済み":"OS判定未確認")
            +"\n準備: "+(armed?"有効":"なし")+"\n最終結果: "+p.getString("last_status","未実行"));
        String data=p.getString("latest",null);
        if(data==null){latest.setText("未取得");return;}
        try{
            JSONObject j=new JSONObject(data);
            if(j.optJSONArray("stores")!=null){
                org.json.JSONArray rows=j.getJSONArray("stores");
                StringBuilder b=new StringBuilder();
                for(int i=0;i<rows.length();i++){
                    JSONObject row=rows.getJSONObject(i);
                    b.append(row.getString("store")).append("\n人数: ").append(row.getInt("count")).append("人（候補）")
                        .append("\n混雑度: ").append(row.getString("condition"))
                        .append("\n公式表示時刻: ").append(row.isNull("displayed_update_time")?"不明":row.getString("displayed_update_time")).append("\n\n");
                }
                b.append("取得時刻: ").append(DateFormat.getDateTimeInstance().format(new Date(j.getLong("captured_at_ms"))));
                latest.setText(b.toString());return;
            }
            latest.setText("店舗: "+(j.isNull("store")?"不明":j.getString("store"))
                +"\n混雑度: "+j.getString("condition")
                +"\n人数: "+(j.isNull("count")?"不明":j.getInt("count")+"人（候補）")
                +"\n取得時刻: "+DateFormat.getDateTimeInstance().format(new Date(j.getLong("captured_at_ms")))
                +"\n公式データ更新時刻は未取得");
        }catch(Exception e){latest.setText("保存結果を表示できません");}
    }
}
