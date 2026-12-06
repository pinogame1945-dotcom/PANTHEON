package com.pantheon.personal;

import android.Manifest;
import android.app.*;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.*;
import android.widget.*;
import java.text.DateFormat;
import java.util.*;

final class RoutinePanel {
    private final Activity a;private final Runnable refresh;private final RoutineStore store;
    private static final String[] DAYS={"月","火","水","木","金","土","日"};
    RoutinePanel(Activity a,Runnable refresh){this.a=a;this.refresh=refresh;store=RoutineStore.get(a);}
    private int dp(float x){return PantheonHeader.dp(a,x);}
    private LinearLayout col(){LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String s,int size,boolean bold){TextView v=new TextView(a);v.setText(s);v.setTextSize(size);v.setTextColor(0xfff7f8ff);if(bold)v.setTypeface(null,Typeface.BOLD);return v;}
    private void add(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private TextView button(String s,Runnable action){TextView v=text(s,14,true);v.setPadding(dp(10),dp(10),dp(10),dp(10));v.setGravity(Gravity.CENTER);GradientDrawable g=new GradientDrawable();g.setColor(0x30ffffff);g.setCornerRadius(dp(12));v.setBackground(g);v.setOnClickListener(x->action.run());return v;}
    private String date(long t){return t==0?"—":DateFormat.getDateTimeInstance().format(new Date(t));}
    private String status(RoutineStore.Run r){switch(r.status){case "queued":return "送信待ち";case "waiting":return "回答待ち";case "completed":return "完了";case "failed":return "失敗";default:return r.status;}}
    private String schedule(RoutineStore.Task t){
        if("interval".equals(t.mode))return t.interval+"分間隔";
        String time=String.format(Locale.ROOT,"%02d:%02d",t.minute/60,t.minute%60);
        if("daily".equals(t.mode))return "毎日 "+time;
        StringBuilder b=new StringBuilder();for(int i=0;i<7;i++)if((t.days&(1<<i))!=0)b.append(DAYS[i]);return "毎週 "+b+" "+time;
    }
    String signature(){StringBuilder s=new StringBuilder();for(RoutineStore.Task t:store.tasks()){
        s.append(t.id).append(t.name).append(t.prompt).append(t.actor).append(t.mode).append(t.minute).append(t.days).append(t.interval).append(t.enabled).append(t.notify).append(t.next).append(t.archived);
        ArrayList<RoutineStore.Run> h=store.history(t.id,1);if(!h.isEmpty()){RoutineStore.Run r=h.get(0);s.append(r.id).append(r.status).append(r.error).append(r.finished);}
    }return s.toString();}
    void render(LinearLayout body){
        add(body,button("＋ 定期タスクを追加",()->edit(null)));
        add(body,text("登録タスク · 端末のOSが実行（時刻は目安）",12,false));
        if(store.tasks().isEmpty())add(body,text("タスクはまだありません。追加して設定してください。",14,false));
        for(RoutineStore.Task t:store.tasks()){
            LinearLayout card=col();card.setPadding(dp(12),dp(12),dp(12),dp(12));GradientDrawable g=new GradientDrawable();g.setColor(0x25ffffff);g.setCornerRadius(dp(16));card.setBackground(g);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.topMargin=dp(10);body.addView(card,cp);
            add(card,text(t.name+" · "+(t.archived?"削除済み":t.enabled?"ON":"OFF"),17,true));
            add(card,text(InboxClient.sender(t.actor)+" · "+schedule(t)+"\n次回："+date(t.next),13,false));
            ArrayList<RoutineStore.Run> h=store.history(t.id,1);
            if(!h.isEmpty()){RoutineStore.Run r=h.get(0);TextView recent=text("最終実行："+date(r.queued)+" · "+status(r)+(r.answer==null?(r.error==null?"":"\n"+r.error):"\n"+r.answer),13,false);recent.setMaxLines(5);recent.setEllipsize(android.text.TextUtils.TruncateAt.END);recent.setOnClickListener(v->detail(r.id));add(card,recent);}
            if(!t.archived){
                LinearLayout actions=new LinearLayout(a);add(card,actions);
                actions.addView(button("今すぐ実行",()->manual(t)),new LinearLayout.LayoutParams(0,-2,1));
                actions.addView(button(t.enabled?"停止":"開始",()->{if(!t.enabled&&!new NexusCredentials(a).ready(t.actor)){Toast.makeText(a,"対象AIの認証をNEXUSで設定してください",Toast.LENGTH_LONG).show();return;}store.toggle(t.id);changed();}),new LinearLayout.LayoutParams(0,-2,1));
                actions.addView(button("編集",()->edit(t)),new LinearLayout.LayoutParams(0,-2,1));
            }
            LinearLayout rest=new LinearLayout(a);add(card,rest);
            rest.addView(button("実行履歴",()->history(t,100)),new LinearLayout.LayoutParams(0,-2,1));
            if(!t.archived)rest.addView(button("削除",()->new AlertDialog.Builder(a).setTitle("タスクを削除").setMessage("今後の定期実行を停止します。既に登録した実行と履歴は保持します。").setNegativeButton("取消",null).setPositiveButton("削除",(d,w)->{store.archive(t.id);changed();}).show()),new LinearLayout.LayoutParams(0,-2,1));
        }
    }
    private void changed(){boolean ok=RoutineJob.kick(a);refresh.run();if(!ok)Toast.makeText(a,"保存済みですがOSへの実行予約に失敗。再度画面を開いてください",Toast.LENGTH_LONG).show();}
    private void manual(RoutineStore.Task t){
        if(!new NexusCredentials(a).ready(t.actor)){Toast.makeText(a,"対象AIの認証をNEXUSで設定してください",Toast.LENGTH_LONG).show();return;}
        if(store.manual(t.id)==null){Toast.makeText(a,"既に実行待ちまたは削除済みです",Toast.LENGTH_SHORT).show();return;}
        changed();
    }
    private EditText field(LinearLayout l,String label,String value,int max,boolean multi){
        add(l,text(label,13,true));EditText e=new EditText(a);e.setSingleLine(!multi);if(multi)e.setMinLines(3);e.setText(value);e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(max)});add(l,e);return e;
    }
    private Spinner spinner(LinearLayout l,String label,String[] items,int selected){add(l,text(label,13,true));Spinner s=new Spinner(a);ArrayAdapter<String> adapter=new ArrayAdapter<>(a,android.R.layout.simple_spinner_item,items);adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(adapter);s.setSelection(selected);add(l,s);return s;}
    private void edit(RoutineStore.Task old){
        ScrollView scroll=new ScrollView(a);LinearLayout l=col();l.setPadding(dp(20),dp(12),dp(20),dp(12));scroll.addView(l);
        EditText name=field(l,"タスク名",old==null?"":old.name,256,false);
        EditText prompt=field(l,"依頼内容",old==null?"":old.prompt,8000,true);
        Spinner actor=spinner(l,"担当AI",new String[]{"モガドール","ChatGPT"},old!=null&&"chatgpt".equals(old.actor)?1:0);
        Spinner mode=spinner(l,"周期",new String[]{"毎日","毎週","分間隔"},old==null?0:"weekly".equals(old.mode)?1:"interval".equals(old.mode)?2:0);
        LinearLayout timeBox=col();add(l,timeBox);int minute=old==null?480:old.minute;
        EditText time=field(timeBox,"時刻（HH:mm、端末時刻）",String.format(Locale.ROOT,"%02d:%02d",minute/60,minute%60),5,false);
        LinearLayout dayBox=col();add(l,dayBox);add(dayBox,text("曜日",13,true));CheckBox[] days=new CheckBox[7];LinearLayout dayRow=new LinearLayout(a);add(dayBox,dayRow);
        for(int i=0;i<7;i++){days[i]=new CheckBox(a);days[i].setText(DAYS[i]);days[i].setChecked(((old==null?1:old.days)&(1<<i))!=0);dayRow.addView(days[i],new LinearLayout.LayoutParams(0,-2,1));}
        LinearLayout intervalBox=col();add(l,intervalBox);EditText interval=field(intervalBox,"間隔（15〜10080分）",Integer.toString(old==null?60:old.interval),5,false);interval.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        mode.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int pos,long id){timeBox.setVisibility(pos==2?View.GONE:View.VISIBLE);dayBox.setVisibility(pos==1?View.VISIBLE:View.GONE);intervalBox.setVisibility(pos==2?View.VISIBLE:View.GONE);}public void onNothingSelected(AdapterView<?> p){}});
        CheckBox enabled=new CheckBox(a);enabled.setText("定期実行を有効化");enabled.setChecked(old!=null&&old.enabled);add(l,enabled);
        CheckBox notify=new CheckBox(a);notify.setText("完了・失敗時に通知");notify.setChecked(old==null||old.notify);add(l,notify);
        add(l,text("停止・編集は今後の実行に反映します。送信済みの命令は取り消しません。",12,false));
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(old==null?"定期タスク追加":"定期タスク編集").setView(scroll).setNegativeButton("取消",null).setPositiveButton("保存",null).create();dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                int m=mode.getSelectedItemPosition(),min=480,mask=0,period=60;
                if(m!=2){String t=time.getText().toString();if(!t.matches("([01][0-9]|2[0-3]):[0-5][0-9]")){time.setError("HH:mmで入力");return;}min=Integer.parseInt(t.substring(0,2))*60+Integer.parseInt(t.substring(3));}
                for(int i=0;i<7;i++)if(days[i].isChecked())mask|=1<<i;
                if(m==1&&mask==0){Toast.makeText(a,"曜日を選択してください",Toast.LENGTH_SHORT).show();return;}
                if(m==2){period=Integer.parseInt(interval.getText().toString());if(period<15||period>10080){interval.setError("15〜10080分");return;}}
                String target=actor.getSelectedItemPosition()==0?"muse":"chatgpt";
                if(enabled.isChecked()&&!new NexusCredentials(a).ready(target)){Toast.makeText(a,"対象AIの認証をNEXUSで設定してください",Toast.LENGTH_LONG).show();return;}
                store.save(old==null?null:old.id,name.getText().toString().trim(),prompt.getText().toString(),target,new String[]{"daily","weekly","interval"}[m],min,mask==0?1:mask,period,enabled.isChecked(),notify.isChecked());
                dialog.dismiss();changed();
                if(notify.isChecked()&&Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},4931);
            }catch(Exception ex){Toast.makeText(a,"入力内容を確認してください",Toast.LENGTH_LONG).show();}
        });
    }
    private void history(RoutineStore.Task t,int limit){
        ArrayList<RoutineStore.Run> rows=store.history(t.id,limit);if(rows.isEmpty()){new AlertDialog.Builder(a).setTitle(t.name).setMessage("実行履歴はまだありません。").setPositiveButton("閉じる",null).show();return;}
        String[] labels=new String[rows.size()];for(int i=0;i<rows.size();i++){RoutineStore.Run r=rows.get(i);labels[i]=date(r.queued)+" · "+status(r);}
        AlertDialog.Builder d=new AlertDialog.Builder(a).setTitle(t.name+" · 実行履歴").setItems(labels,(x,i)->detail(rows.get(i).id)).setNegativeButton("閉じる",null);
        if(rows.size()==limit)d.setNeutralButton("さらに表示",(x,w)->history(t,limit+100));d.show();
    }
    void detail(String id){RoutineStore.Run r=store.run(id);if(r==null)return;a.getSystemService(NotificationManager.class).cancel("routine:"+id,1);
        ScrollView scroll=new ScrollView(a);TextView v=text((r.answer==null?(r.error==null?"回答待ち":r.error):r.answer)+"\n\n担当："+InboxClient.sender(r.actor)+"\n状態："+status(r)+"\n予約時刻："+(r.scheduled==0?"手動":date(r.scheduled))+"\n実行登録："+date(r.queued)+"\n終了："+date(r.finished)+"\nタスクID："+r.taskId+"\n実行ID："+r.id+"\nジョブID："+(r.job==null?"—":r.job)+"\n\n依頼内容：\n"+r.prompt,14,false);
        v.setTextIsSelectable(true);v.setPadding(dp(20),dp(12),dp(20),dp(12));scroll.addView(v);new AlertDialog.Builder(a).setTitle(r.name).setView(scroll).setPositiveButton("閉じる",null).show();
    }
}
