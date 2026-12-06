package com.pantheon.personal;
import android.app.*;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class MimirActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final int white=0xfff7f8ff,muted=0xffd2d9ec,accent=0xffa5e8d3;
    private int base=0xff102c60,top=0xff4f5de7,tab=0,generation=0,limit=60;
    private final String[] tabs={"概要","知識","テーマ","収集","検証"};
    private HomeUi ui;private LinearLayout body,tabBar;private boolean resumed,busy;
    private final Runnable tick=new Runnable(){public void run(){if(resumed){if(!busy&&tab==3)refresh();main.postDelayed(this,5000);}}};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);if(getIntent().getBooleanExtra("dawn",false)){base=0xff343054;top=0xff7b80c8;}
        if(b!=null){tab=b.getInt("tab");limit=b.getInt("limit",60);}
        ui=new HomeUi(this);LinearLayout root=ui.column();root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,base}));
        getWindow().setStatusBarColor(top);getWindow().setNavigationBarColor(base);
        ui.add(root,PantheonHeader.create(this,"MIMIR",white,this::finish,"更新",v->refresh()),56);
        tabBar=ui.row();tabBar.setPadding(dp(12),0,dp(12),0);ui.add(root,tabBar,48);
        ScrollView scroll=new ScrollView(this);body=ui.column();body.setPadding(dp(16),dp(8),dp(16),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
        if(b==null&&getIntent().hasExtra("mimir_id")){tab=1;String id=getIntent().getStringExtra("mimir_id");body.post(()->detail(id));}
        drawTabs();
    }
    @Override protected void onSaveInstanceState(Bundle b){b.putInt("tab",tab);b.putInt("limit",limit);super.onSaveInstanceState(b);}
    @Override protected void onResume(){super.onResume();resumed=true;refresh();main.removeCallbacks(tick);main.postDelayed(tick,5000);worker.execute(()->{if(MimirStore.get(this).nextWork()!=Long.MAX_VALUE)MimirJob.kick(this);});}
    @Override protected void onPause(){resumed=false;generation++;main.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
    private int dp(float n){return PantheonHeader.dp(this,n);}
    private TextView button(String title,Runnable action){TextView t=ui.txt(title,14,white,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(8),dp(11),dp(8),dp(11));ui.clickable(t,0x25ffffff,12,action);return t;}
    private void line(LinearLayout c,String s){ui.add(c,ui.txt(s,13,muted,false),-2);ui.space(c,7);}
    private void title(LinearLayout c,String s){ui.add(c,ui.txt(s,18,white,true),-2);ui.space(c,8);}
    private void drawTabs(){tabBar.removeAllViews();for(int i=0;i<tabs.length;i++){final int selected=i;TextView t=button(tabs[i],()->{tab=selected;limit=60;drawTabs();refresh();});t.setTextSize(12);t.setTextColor(tab==i?accent:white);tabBar.addView(t,new LinearLayout.LayoutParams(0,dp(44),1));}}
    private void refresh(){
        if(!resumed)return;int token=++generation,selected=tab,max=limit;
        worker.execute(()->{
            try{
                MimirStore s=MimirStore.get(this);long[] stats=s.stats();
                ArrayList<String> categories=selected==0?s.categories():new ArrayList<>();
                ArrayList<MimirStore.Knowledge> knowledge=selected==1||selected==4?s.knowledge(selected==4,max):new ArrayList<>();
                ArrayList<MimirStore.Topic> topics=selected==2?s.topics():new ArrayList<>();
                ArrayList<MimirStore.Run> runs=selected==3?s.runs(false,max):new ArrayList<>();
                runOnUiThread(()->{if(resumed&&token==generation){body.removeAllViews();switch(selected){case 0:overview(stats,categories);break;case 1:case 4:knowledge(knowledge,selected==4);break;case 2:topics(topics);break;case 3:runs(runs);break;}}});
            }catch(RuntimeException e){Diagnostics.record(this,"mimir_read",e);runOnUiThread(()->{if(resumed&&token==generation){body.removeAllViews();line(body,"読み込み失敗");ui.add(body,button("再試行",this::refresh),-2);}});}
        });
    }
    private interface Action{void run()throws Exception;}
    private void work(Action action,boolean kick){
        busy=true;
        worker.execute(()->{
            String error=null;try{action.run();if(kick&&!MimirJob.kick(this))error="保存済み。バックグラウンド実行登録に失敗したため再度開いてください。";}
            catch(Exception e){Diagnostics.record(this,"mimir_action",e);error=e instanceof IllegalArgumentException||e instanceof IllegalStateException?e.getMessage():"処理に失敗しました";}
            final String message=error;runOnUiThread(()->{busy=false;if(!isDestroyed()){if(message!=null)Toast.makeText(this,message,Toast.LENGTH_LONG).show();refresh();}});
        });
    }
    private void overview(long[] n,ArrayList<String> categories){
        LinearLayout card=ui.card(body);line(card,"THE LIBRARY OF KNOWLEDGE");ui.add(card,ui.txt(String.format(Locale.JAPAN,"%,d",n[0]),44,white,true),-2);line(card,"蓄積知識数  ·  今日 +"+n[1]);
        line(card,"未検証 "+n[2]+"  /  要確認 "+n[3]+"  /  ユーザー確認 "+n[4]+"  /  手動 "+n[5]);
        line(card,"収集待ち "+n[6]+"  ·  過去24時間 "+n[7]+" / 12回");
        ui.add(card,button("調査を命令する",()->research(null)), -2);ui.space(card,8);ui.add(card,button("知識を直接登録",this::manual),-2);
        LinearLayout c=ui.card(body);title(c,"分野別");for(String cat:categories)line(c,cat);if(categories.isEmpty())line(c,"知識はまだありません");
        LinearLayout info=ui.card(body);title(info,"保存と検証");line(info,"DBは端末内。調査命令と許可した同一テーマのAI由来知識のみNEXUSへ送信。手動知識・通知・位置情報は自動送信しません。出典URLの形式確認は事実確認ではありません。");
    }
    private static String status(String s){switch(s){case "USER":return "手動登録";case "UNVERIFIED":return "未検証";case "DISPUTED":return "同名・内容差異";case "REVIEWED":return "ユーザー確認済み";case "queued":return "待機中";case "waiting":return "AI回答待ち";case "completed":return "完了";case "quarantined":return "隔離";case "failed":return "失敗";case "cancelled":return "停止";default:return s;}}
    private static String actor(String s){return "muse".equals(s)?"モガドール":"chatgpt".equals(s)?"ChatGPT":s;}
    private static String date(long t){return t<=0?"—":new java.text.SimpleDateFormat("M/d HH:mm",Locale.JAPAN).format(new Date(t));}
    private void knowledge(ArrayList<MimirStore.Knowledge> rows,boolean review){
        ui.add(body,button(review?"確認待ち一覧を更新":"知識を直接登録",review?this::refresh:this::manual),-2);ui.space(body,10);
        if(rows.isEmpty())line(body,review?"確認待ちの知識なし":"知識なし");
        for(MimirStore.Knowledge k:rows){LinearLayout card=ui.card(body);line(card,k.category+" · "+status(k.status)+" · "+actor(k.author));title(card,k.title);line(card,k.content);line(card,date(k.updated));ui.clickable(card,0x25000000,24,()->detail(k.id));}
        if(rows.size()>=limit&&limit<600)ui.add(body,button("さらに表示",()->{limit+=60;refresh();}),-2);
    }
    private void detail(String id){
        worker.execute(()->{
            try{MimirStore.Knowledge k=MimirStore.get(this).read(id);runOnUiThread(()->{if(!isDestroyed()&&k!=null)showKnowledge(k);});}
            catch(RuntimeException e){Diagnostics.record(this,"mimir_detail",e);}
        });
    }
    private void showKnowledge(MimirStore.Knowledge k){
        Dialog d=new Dialog(this,android.R.style.Theme_Material_NoActionBar);LinearLayout root=ui.column();root.setBackgroundColor(base);
        ui.add(root,PantheonHeader.create(this,"MIMIR · 知識",white,d::dismiss,null,null),56);
        ScrollView scroll=new ScrollView(this);LinearLayout c=ui.column();c.setPadding(dp(20),dp(12),dp(20),dp(24));scroll.addView(c);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        title(c,k.title);line(c,k.category+" / "+k.topic+" / "+k.type+" / "+actor(k.author));line(c,status(k.status)+" · "+date(k.updated));
        TextView text=ui.txt(k.content,16,white,false);text.setTextIsSelectable(true);ui.add(c,text,-2);ui.space(c,15);
        try{JSONArray tags=new JSONArray(k.tags);if(tags.length()>0)line(c,"タグ: "+tags.toString());JSONArray sources=new JSONArray(k.sources);if(sources.length()>0)title(c,"出典（未独立検証）");
            for(int i=0;i<sources.length();i++){JSONObject s=sources.getJSONObject(i);line(c,s.getString("publisher"));TextView u=ui.txt(s.getString("url"),13,accent,false);u.setTextIsSelectable(true);ui.add(c,u,-2);line(c,s.getString("evidence"));}
        }catch(JSONException ignored){}
        if("UNVERIFIED".equals(k.status)||"DISPUTED".equals(k.status))ui.add(c,button("自分で確認済みにする",()->new AlertDialog.Builder(this).setTitle("ユーザー確認").setMessage("自分で出典と内容を確認した場合のみ変更してください。AIによる独立検証済みを意味しません。").setNegativeButton("取消",null).setPositiveButton("確認済み",(x,w)->{d.dismiss();work(()->MimirStore.get(this).review(k.id),false);}).show()),-2);
        ui.space(c,8);ui.add(c,button("知識を削除",()->new AlertDialog.Builder(this).setTitle("知識を削除").setMessage("知識本体を削除します。収集履歴には元のAI回答が残ります。").setNegativeButton("取消",null).setPositiveButton("削除",(x,w)->{d.dismiss();work(()->MimirStore.get(this).deleteKnowledge(k.id),false);}).show()),-2);
        d.setContentView(root);d.show();if(d.getWindow()!=null){d.getWindow().setLayout(-1,-1);d.getWindow().setStatusBarColor(top);d.getWindow().setNavigationBarColor(base);}
    }
    private void topics(ArrayList<MimirStore.Topic> rows){
        ui.add(body,button("収集テーマを追加",()->researchTopic(null)), -2);ui.space(body,10);
        if(rows.isEmpty())line(body,"自動収集テーマなし");
        for(MimirStore.Topic t:rows){LinearLayout c=ui.card(body);title(c,t.name);line(c,t.objective);line(c,actor(t.actor)+" · "+t.max+"件まで · "+t.hours+"時間ごと");line(c,(t.enabled?"自動収集 ON · 次回 "+date(t.next):"自動収集 OFF")+" · 既存知識共有 "+(t.share?"ON":"OFF"));
            ui.add(c,button("今すぐ収集",()->new AlertDialog.Builder(this).setTitle("調査を開始").setMessage("このテーマの命令"+(t.share?"と同一テーマのAI由来知識":"")+"を "+actor(t.actor)+" に送信します。").setNegativeButton("取消",null).setPositiveButton("開始",(d,w)->{tab=3;drawTabs();work(()->MimirStore.get(this).runTopic(t.id),true);}).show()),-2);
            ui.space(c,6);ui.add(c,button("設定を編集",()->researchTopic(t)), -2);ui.space(c,6);ui.add(c,button("テーマを削除",()->new AlertDialog.Builder(this).setTitle("テーマ削除").setMessage("今後の自動収集を停止します。既存知識と送信済み・待機中の実行は残ります。").setNegativeButton("取消",null).setPositiveButton("削除",(d,w)->work(()->MimirStore.get(this).deleteTopic(t.id),false)).show()),-2);
        }
    }
    private void runs(ArrayList<MimirStore.Run> rows){
        ui.add(body,button("調査を命令する",()->research(null)), -2);ui.space(body,8);
        for(MimirStore.Run r:rows){LinearLayout c=ui.card(body);title(c,r.topic);line(c,actor(r.actor)+" · "+status(r.status)+" · "+date(r.queued));
            if(r.error!=null)line(c,r.error);
            if("completed".equals(r.status))line(c,"新規 "+r.added+" / 重複 "+r.duplicates+" / 要確認 "+r.conflicts+"\n次の調査候補: "+r.next);
            if("queued".equals(r.status)||"waiting".equals(r.status))ui.add(c,button("端末側の収集を停止",()->work(()->MimirStore.get(this).cancel(r.id),false)), -2);
            else if("completed".equals(r.status)||"quarantined".equals(r.status))ui.add(c,button("AIの元回答を確認",()->raw(r.id)), -2);
        }
        if(rows.isEmpty())line(body,"実行履歴なし");
        if(rows.size()>=limit&&limit<600)ui.add(body,button("さらに表示",()->{limit+=60;refresh();}),-2);
    }
    private void raw(String id){worker.execute(()->{try{String text=MimirStore.get(this).raw(id);runOnUiThread(()->{if(!isDestroyed())new AlertDialog.Builder(this).setTitle("AI元回答").setMessage(text==null?"記録なし":text).setPositiveButton("閉じる",null).show();});}catch(RuntimeException e){Diagnostics.record(this,"mimir_raw",e);}});}
    private EditText field(LinearLayout c,String hint,String value,int max,boolean multi){EditText e=new EditText(this);e.setHint(hint);e.setText(value);e.setTextColor(white);e.setHintTextColor(muted);e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(max)});e.setSingleLine(!multi);if(multi){e.setMinLines(3);e.setMaxLines(8);e.setGravity(Gravity.TOP);}ui.add(c,e,-2);return e;}
    private Spinner actors(LinearLayout c,String value){Spinner s=new Spinner(this);ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,new String[]{"ChatGPT","モガドール"});a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(a);s.setSelection("muse".equals(value)?1:0);ui.add(c,s,48);return s;}
    private LinearLayout form(){LinearLayout c=ui.column();c.setPadding(dp(20),dp(8),dp(20),dp(12));return c;}
    private void dialog(String title,LinearLayout c,String positive,Runnable submit){ScrollView scroll=new ScrollView(this);scroll.addView(c);AlertDialog d=new AlertDialog.Builder(this).setTitle(title).setView(scroll).setNegativeButton("取消",null).setPositiveButton(positive,(x,w)->submit.run()).create();d.show();}
    private void manual(){LinearLayout c=form();EditText name=field(c,"タイトル","",240,false),category=field(c,"分野","その他",120,false),body=field(c,"覚えてほしいこと","",6000,true);line(c,"手動知識は端末内のみ。AIへ自動送信されません。");dialog("知識を直接登録",c,"保存",()->{String a=name.getText().toString(),b=body.getText().toString(),cat=category.getText().toString();work(()->{if(!MimirStore.get(this).manualKnowledge(a,b,cat))throw new IllegalStateException("同じ知識が登録済みです");},false);});}
    private void research(MimirStore.Topic unused){LinearLayout c=form();EditText name=field(c,"テーマ","",120,false),objective=field(c,"調査内容","",1500,true);Spinner actor=actors(c,"chatgpt");EditText max=field(c,"収集上限（1〜20）","10",2,false);max.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);line(c,"テーマと命令を指定AIへ送信します。個人情報は含めないでください。");dialog("単発調査",c,"送信",()->{String a=name.getText().toString(),b=objective.getText().toString(),who=actor.getSelectedItemPosition()==1?"muse":"chatgpt",n=max.getText().toString();tab=3;drawTabs();work(()->{MimirStore.get(this).manualRun(a,b,who,Integer.parseInt(n));},true);});}
    private void researchTopic(MimirStore.Topic t){
        LinearLayout c=form();EditText name=field(c,"テーマ",t==null?"":t.name,120,false),objective=field(c,"収集目的",t==null?"":t.objective,1500,true);
        Spinner actor=actors(c,t==null?"chatgpt":t.actor);EditText max=field(c,"収集上限（1〜20）",t==null?"10":""+t.max,2,false);max.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        EditText hours=field(c,"収集間隔（1〜168時間）",t==null?"24":""+t.hours,3,false);hours.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        CheckBox enabled=new CheckBox(this);enabled.setText("定期自動収集を有効にする");enabled.setChecked(t!=null&&t.enabled);ui.add(c,enabled,-2);
        CheckBox share=new CheckBox(this);share.setText("同一テーマのAI由来知識を送信して重複を減らす");share.setChecked(t!=null&&t.share);ui.add(c,share,-2);
        line(c,"有効化すると指定AIへ定期的に命令を送信します。手動知識は共有しません。初回は「今すぐ収集」でも実行可能。");
        dialog("収集テーマ",c,"保存",()->{String a=name.getText().toString(),b=objective.getText().toString(),who=actor.getSelectedItemPosition()==1?"muse":"chatgpt",n=max.getText().toString(),h=hours.getText().toString();boolean on=enabled.isChecked(),send=share.isChecked();work(()->MimirStore.get(this).saveTopic(t==null?null:t.id,a,b,who,Integer.parseInt(n),Integer.parseInt(h),on,send),on);});
    }
}
