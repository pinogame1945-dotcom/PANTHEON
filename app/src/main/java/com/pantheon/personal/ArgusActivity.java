package com.pantheon.personal;
import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public final class ArgusActivity extends Activity {
    private static final String X="com.twitter.android";
    private static final int WHITE=0xfff7f8ff,MUTED=0xffcbd6e8,ACCENT=0xffa5e8d3;
    private int base=0xff102c60,tab=0;
    private ArgusStore archive;
    private LinearLayout content;
    private List<String> rules;
    private String exportJson;
    private int dp(float n){return PantheonHeader.dp(this,n);}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));return t;}
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private GradientDrawable shape(int color){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(16));return g;}
    private void add(LinearLayout p,View v){p.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void button(LinearLayout p,String title,Runnable action){Button b=new Button(this);b.setAllCaps(false);b.setText(title);b.setOnClickListener(v->action.run());add(p,b);}
    private void note(LinearLayout p,String s){TextView t=text(s,13,MUTED,false);t.setPadding(0,dp(6),0,dp(10));add(p,t);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override public void onCreate(Bundle b){super.onCreate(b);if(getIntent().getBooleanExtra("dawn",false))base=0xff343054;archive=new ArgusStore(this);if(b!=null)tab=b.getInt("tab");render();}
    @Override protected void onResume(){super.onResume();if(archive!=null)render();}
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putInt("tab",tab);}
    @Override protected void onDestroy(){if(archive!=null)archive.close();super.onDestroy();}
    private void render(){
        rules=ArgusRules.parse(getSharedPreferences("argus",MODE_PRIVATE).getString("rules",""));
        getWindow().setStatusBarColor(base);getWindow().setNavigationBarColor(base);
        LinearLayout root=col();root.setBackgroundColor(base);root.setPadding(dp(16),dp(10),dp(16),0);setContentView(root);
        root.addView(PantheonHeader.create(this,"ARGUS",WHITE,this::finish,"更新",v->render()),new LinearLayout.LayoutParams(-1,dp(48)));
        add(root,text("X 情報監視 · 試験版",19,ACCENT,true));
        note(root,"今回の実機試験はXログインだけ。投稿取得・定期巡回・非公開API通信は行いません。");
        LinearLayout nav=new LinearLayout(this);
        String[] labels={"ログイン試験","通知","監視条件","保存"};
        for(int i=0;i<labels.length;i++){final int n=i;TextView t=text(labels[i],15,WHITE,true);t.setGravity(Gravity.CENTER);t.setBackground(shape(tab==i?0x40ffffff:0x16000000));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(44),1);lp.setMargins(dp(2),0,dp(2),0);nav.addView(t,lp);t.setOnClickListener(v->{tab=n;render();});}add(root,nav);
        ScrollView sc=new ScrollView(this);root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));content=col();content.setPadding(0,dp(12),0,dp(20));sc.addView(content);
        if(tab==0)webScreen();else if(tab==1)notifications();else if(tab==2)ruleScreen();else archiveScreen();
    }
    private void webScreen(){
        add(content,text("X ログイン試験",21,WHITE,true));
        note(content,"Xのログイン画面を専用WebViewで開きます。投稿読み取り、アプリによるCookie・トークン読み出し、外部API通信は行いません。ホームの表示を目視確認する試験です。");
        button(content,"ログイン試験を開く",()->{
            Intent i=new Intent(this,ArgusWebActivity.class);
            i.putExtra("dawn",getIntent().getBooleanExtra("dawn",false));startActivity(i);
        });
        note(content,"Android 9以上。外部認証への遷移は停止します。ログインできない場合は無理に再試行しないでください。");
    }
    private String time(long t){return new SimpleDateFormat("MM/dd HH:mm",Locale.JAPAN).format(new Date(t));}
    private ArrayList<NotificationStore.Entry> notices(){return NotificationStore.get(this).list(X,"",false,500);}
    private String body(NotificationStore.Entry e){return (e.title==null?"":e.title)+"\n"+(e.body==null?"":e.body);}
    private void notifications(){
        boolean allowed=PantheonNotificationListener.allowed(this);
        note(content,allowed?"通知アクセス：許可済み（既存の通知履歴を参照）":"通知アクセス：未許可");
        if(!allowed)button(content,"通知アクセス設定",()->{try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}catch(RuntimeException e){toast("設定を開けません");}});
        ArrayList<NotificationStore.Entry> rows=notices();int matches=0;for(NotificationStore.Entry e:rows)if(ArgusRules.any(rules,body(e)))matches++;
        add(content,text("直近 "+rows.size()+" 件 · 条件一致 "+matches+" 件",19,WHITE,true));
        note(content,"最新500件まで表示。監視条件は通知に含まれる文字列との一致判定です。");
        button(content,"一致した通知を保存",()->{int n=0;for(NotificationStore.Entry e:rows){NotificationStore.Entry full=NotificationStore.get(this).read(e.id);if(full!=null&&ArgusRules.any(rules,body(full))&&archive.save("notification",body(full),full.time))n++;}toast(n+" 件を保存");render();});
        for(NotificationStore.Entry e:rows){
            boolean hit=ArgusRules.any(rules,body(e));
            card(content,time(e.time)+(hit?" · 条件一致":""),body(e),()->{
                NotificationStore.Entry full=NotificationStore.get(this).read(e.id);
                if(full==null){toast("通知が削除されています");return;}
                new AlertDialog.Builder(this).setTitle("X通知").setMessage(body(full)).setPositiveButton("保存",(d,w)->{toast(archive.save("notification",body(full),full.time)?"保存しました":"保存済み、または保存できません");}).setNegativeButton("閉じる",null).show();
            });
        }
        if(rows.isEmpty())note(content,"Xで投稿通知を有効化すると、ここに表示されます。DM等も通知種別を識別できない場合があるため、保存前に内容を確認してください。");
    }
    private void card(LinearLayout p,String title,String body,Runnable action){
        LinearLayout c=col();c.setPadding(dp(13),dp(12),dp(13),dp(12));c.setBackground(shape(0x25000000));
        add(c,text(title,13,ACCENT,true));TextView t=text(body,15,WHITE,false);t.setMaxLines(5);add(c,t);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);p.addView(c,lp);c.setOnClickListener(v->action.run());
    }
    private void ruleScreen(){
        note(content,"1行に1条件。@アカウント名またはキーワード。検索ボタンは通常のX画面を開きます。");
        EditText e=new EditText(this);e.setTextColor(WHITE);e.setHintTextColor(MUTED);e.setHint("@OpenAI\nゼロデイ");e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);e.setMinLines(4);e.setText(android.text.TextUtils.join("\n",rules));add(content,e);
        button(content,"監視条件を保存",()->{List<String> parsed=ArgusRules.parse(e.getText().toString());getSharedPreferences("argus",MODE_PRIVATE).edit().putString("rules",android.text.TextUtils.join("\n",parsed)).apply();render();toast("保存しました");});
        for(String rule:rules)button(content,"Xで開く： "+rule,()->open(rule.startsWith("@")&&rule.substring(1).matches("[A-Za-z0-9_]{1,15}")?"https://x.com/"+rule.substring(1):"https://x.com/search?q="+Uri.encode(rule)+"&f=live"));
    }
    private void open(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(RuntimeException e){toast("Xを開けません");}}
    private void archiveScreen(){
        add(content,text(archive.count()+" 件の保存",21,WHITE,true));
        note(content,"保存データは端末内。通知の自動消去とは独立しています。");
        button(content,"投稿URL・本文を保存",()->{
            EditText input=new EditText(this);input.setHint("https://x.com/…/status/…\n本文（任意）");input.setMinLines(3);
            new AlertDialog.Builder(this).setTitle("手動保存").setView(input).setPositiveButton("保存",(d,w)->{toast(archive.save("manual",input.getText().toString(),System.currentTimeMillis())?"保存しました":"重複、空欄、または32,000文字超過");render();}).setNegativeButton("取消",null).show();
        });
        button(content,"JSON出力（最大10,000件）",()->{
            try{JSONArray a=new JSONArray();for(ArgusStore.Item i:archive.list(10000)){JSONObject o=new JSONObject();o.put("id",i.id);o.put("source",i.source);o.put("body",i.body);o.put("observed_at_ms",i.time);a.put(o);}JSONObject root=new JSONObject();root.put("schema","pantheon.argus.v1");root.put("total",archive.count());root.put("items",a);root.put("truncated",a.length()<archive.count());exportJson=root.toString(2);Intent pick=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE,"argus.json");startActivityForResult(pick,123);}catch(Exception e){toast("出力の準備に失敗しました");}
        });
        button(content,"保存をすべて削除",()->new AlertDialog.Builder(this).setTitle("ARGUS保存を全削除").setMessage("元の通知履歴は削除しません。").setPositiveButton("削除",(d,w)->{archive.clear();render();}).setNegativeButton("取消",null).show());
        note(content,"最新200件を表示。");
        for(ArgusStore.Item i:archive.list(200))card(content,time(i.time)+" · "+(i.source.equals("manual")?"手動":i.source.equals("web")?"X画面":"通知"),i.body,()->{
            AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("保存データ").setMessage(i.body).setNegativeButton("閉じる",null).setNeutralButton("削除",(d,w)->new AlertDialog.Builder(this).setMessage("この保存データを削除しますか").setPositiveButton("削除",(dd,ww)->{archive.delete(i.id);render();}).setNegativeButton("取消",null).show());
            String id=ArgusRules.postId(i.body);if(!id.isEmpty())dialog.setPositiveButton("Xで開く",(d,w)->open("https://x.com/i/web/status/"+id));dialog.show();
        });
    }
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request!=123)return;String json=exportJson;exportJson=null;if(result!=RESULT_OK||data==null||data.getData()==null)return;if(json==null){toast("再度JSON出力を実行してください");return;}try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"w")){if(out==null)throw new java.io.IOException();out.write(json.getBytes(StandardCharsets.UTF_8));toast("JSONを保存しました");}catch(Exception e){toast("保存に失敗しました");}}
}
