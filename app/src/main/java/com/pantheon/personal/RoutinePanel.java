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
    private final Activity a;
    private final Runnable refresh;
    private final RoutineStore store;
    private final InboxUi ui;
    private static final String[] DAYS={
        "月","火","水","木","金","土","日"
    };
    RoutinePanel(Activity a,Runnable refresh) {
        this.a=a;
        this.refresh=refresh;
        store=RoutineStore.get(a);
        ui=new InboxUi(a);
    }
    private int dp(float x) {
        return PantheonHeader.dp(a,x);
    }
    private LinearLayout col() {
        LinearLayout l=new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    private TextView text(String s,int size,boolean bold) {
        TextView v=new TextView(a);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(0xfff7f8ff);
        if(bold)v.setTypeface(null,Typeface.BOLD);
        return v;
    }
    private void add(LinearLayout l,View v) {
        l.addView(v,new LinearLayout.LayoutParams(-1,-2));
    }
    private TextView button(String s,Runnable action) {
        TextView v=text(s,14,true);
        v.setPadding(dp(10),dp(10),dp(10),dp(10));
        v.setGravity(Gravity.CENTER);
        GradientDrawable g=new GradientDrawable();
        g.setColor(0x30ffffff);
        g.setCornerRadius(dp(12));
        v.setBackground(g);
        v.setOnClickListener(x->action.run());
        return v;
    }
    private String date(long t) {
        return InboxUi.date(t);
    }
    private String status(RoutineStore.Run r) {
        switch(r.status) {
            case "queued":return "送信待ち";
            case "waiting":return "回答待ち";
            case "completed":return "完了";
            case "failed":return "失敗";
            default:return r.status;
        }
    }
    private String schedule(RoutineStore.Task t) {
        if("interval".equals(t.mode))return t.interval+"分間隔";
        String time=String.format(Locale.ROOT,"%02d:%02d",t.minute/60,t.minute%60);
        if("daily".equals(t.mode))return "毎日 "+time;
        StringBuilder b=new StringBuilder();
        for(int i=0;i<7;i++)if((t.days&(1<<i))!=0)b.append(DAYS[i]);
        return "毎週 "+b+" "+time;
    }
    String signature() {
        StringBuilder s=new StringBuilder();
        for(RoutineStore.Task t:store.visibleTasks()) {
            s.append(t.id).append(t.name).append(t.prompt).append(t.actor).append(t.mode).append(t.minute).append(t.days).append(t.interval).append(t.enabled).append(t.notify).append(t.next).append(t.archived);
            ArrayList<RoutineStore.Run> h=store.history(t.id,1);
            if(!h.isEmpty()) {
                RoutineStore.Run r=h.get(0);
                s.append(r.id).append(r.status).append(r.error).append(r.finished);
            }
        }
        return s.toString();
    }
    void create() {
        edit(null);
    }
    void render(LinearLayout body) {
        LinearLayout title=ui.row();
        ui.weight(title,ui.text("定期タスク",16,InboxUi.WHITE,true));
        title.addView(ui.button("＋",this::create),new LinearLayout.LayoutParams(dp(48),-2));
        add(body,title);
        add(body,ui.text("実行時刻は端末の状態により前後します",12,InboxUi.MUTED,false));
        ui.space(body,10);
        renderTasks(body,store.visibleTasks(),"タスクはまだありません。");
    }
    void archivedHistory() {
        InboxUi.Page page=ui.page("削除済みタスクの履歴",null,null);
        renderTasks(page.content,store.archivedTasks(),"削除済みタスクはありません。");
    }
    private void renderTasks(LinearLayout body,ArrayList<RoutineStore.Task> tasks,String emptyMessage) {
        if(tasks.isEmpty())add(body,text(emptyMessage,14,false));
        for(RoutineStore.Task t:tasks) {
            LinearLayout card=ui.card(body),top=ui.row();
            TextView name=ui.text(t.name,18,InboxUi.WHITE,true);
            name.setMaxLines(2);
            ui.weight(top,name);
            if(!t.archived) {
                Switch toggle=new Switch(a);
                toggle.setChecked(t.enabled);
                toggle.setContentDescription(t.name+" 自動実行");
                toggle.setThumbTintList(android.content.res.ColorStateList.valueOf(t.enabled?0xffa5e2c4:0xffa1aec5));
                toggle.setOnCheckedChangeListener((v,on)->{
                    if(on!=t.enabled)toggleTask(t);
                });
                top.addView(toggle);
                TextView more=ui.button("⋮",()->{});
                more.setContentDescription("タスク操作");
                more.setOnClickListener(v->menu(v,t));
                top.addView(more,new LinearLayout.LayoutParams(dp(44),-2));
            } else top.addView(ui.label("削除済み"));
            add(card,top);
            add(card,ui.text(InboxClient.sender(t.actor)+"  ·  "+schedule(t),13,InboxUi.accent(t.actor),true));
            add(card,ui.text("次回  "+date(t.next)+(t.archived?"":"  ·  "+(t.enabled?"ON":"OFF")),12,InboxUi.MUTED,false));
            ui.space(card,10);
            ArrayList<RoutineStore.Run> rows=store.history(t.id,1);
            if(!rows.isEmpty()) {
                RoutineStore.Run run=rows.get(0);
                add(card,ui.label("最新  "+date(run.queued)+"  ·  "+status(run)));
                TextView preview=ui.text(InboxUi.preview(run.answer==null?run.error:run.answer),15,InboxUi.WHITE,false);
                preview.setMaxLines(3);
                preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
                add(card,preview);
            } else add(card,ui.label("まだ実行されていません"));
            ui.space(card,6);
            add(card,ui.text("実行履歴  ›",12,InboxUi.MUTED,true));
            card.setOnClickListener(v->history(t,50));
        }
    }
    private void toggleTask(RoutineStore.Task t) {
        if(!t.enabled&&!new NexusCredentials(a).ready(t.actor)) {
            Toast.makeText(a,"対象AIの認証をNEXUSで設定してください",Toast.LENGTH_LONG).show();
            refresh.run();
            return;
        }
        store.toggle(t.id);
        changed();
    }
    private void menu(View v,RoutineStore.Task t) {
        ui.menu(v,new String[]{
            "今すぐ実行","編集",t.enabled?"停止":"開始","削除"
        },new Runnable[]{
            ()->manual(t),()->edit(t),()->toggleTask(t),()->ui.confirm("タスクを削除","一覧から削除し、今後の定期実行を停止します。登録済みの実行と履歴は保持し、右上メニューから確認できます。",()->{
                store.archive(t.id);
                changed();
            })
        });
    }
    private void changed() {
        boolean ok=RoutineJob.kick(a);
        refresh.run();
        if(!ok)Toast.makeText(a,"保存済みですがOSへの実行予約に失敗。再度画面を開いてください",Toast.LENGTH_LONG).show();
    }
    private void manual(RoutineStore.Task t) {
        if(!new NexusCredentials(a).ready(t.actor)) {
            Toast.makeText(a,"対象AIの認証をNEXUSで設定してください",Toast.LENGTH_LONG).show();
            return;
        }
        if(store.manual(t.id)==null) {
            Toast.makeText(a,"既に実行待ちまたは削除済みです",Toast.LENGTH_SHORT).show();
            return;
        }
        changed();
    }
    private EditText field(LinearLayout l,String label,String value,int max,boolean multi) {
        ui.space(l,12);
        add(l,text(label,13,true));
        EditText e=new EditText(a);
        e.setTextColor(InboxUi.WHITE);
        e.setBackground(ui.shape(0x20ffffff,12));
        e.setPadding(dp(12),dp(12),dp(12),dp(12));
        e.setSingleLine(!multi);
        if(multi)e.setMinLines(3);
        e.setText(value);
        e.setFilters(new android.text.InputFilter[]{
            new android.text.InputFilter.LengthFilter(max)
        });
        add(l,e);
        return e;
    }
    private final class Choice {
        final TextView view;
        final String[] items;
        int selected;
        Runnable changed=()->{};
        Choice(LinearLayout l,String label,String[] items,int selected) {
            this.items=items;
            this.selected=selected;
            ui.space(l,12);
            add(l,text(label,13,true));
            view=ui.button(items[selected]+"  ▾",()->{});
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setOnClickListener(v->ui.menu(v,items,actions()));
            add(l,view);
        }
        Runnable[] actions() {
            Runnable[] actions=new Runnable[items.length];
            for(int j=0;j<items.length;j++) {
                final int pos=j;
                actions[j]=()->{
                    selected=pos;
                    view.setText(items[pos]+"  ▾");
                    changed.run();
                };
            }
            return actions;
        }
        int getSelectedItemPosition() {
            return selected;
        }
        void onChange(Runnable r) {
            changed=r;
            r.run();
        }
    }
    private Choice spinner(LinearLayout l,String label,String[] items,int selected) {
        return new Choice(l,label,items,selected);
    }
    private void edit(RoutineStore.Task old) {
        InboxUi.Page page=ui.page(old==null?"定期タスク追加":"定期タスク編集",null,null);
        LinearLayout l=page.content;
        EditText name=field(l,"タスク名",old==null?"":old.name,256,false);
        EditText prompt=field(l,"依頼内容",old==null?"":old.prompt,8000,true);
        Choice actor=spinner(l,"担当AI",new String[]{
            "モガドール","ChatGPT"
        },old!=null&&"chatgpt".equals(old.actor)?1:0);
        Choice mode=spinner(l,"周期",new String[]{
            "毎日","毎週","分間隔"
        },old==null?0:"weekly".equals(old.mode)?1:"interval".equals(old.mode)?2:0);
        LinearLayout timeBox=col();
        add(l,timeBox);
        int minute=old==null?480:old.minute;
        EditText time=field(timeBox,"時刻（HH:mm、端末時刻）",String.format(Locale.ROOT,"%02d:%02d",minute/60,minute%60),5,false);
        LinearLayout dayBox=col();
        add(l,dayBox);
        add(dayBox,text("曜日",13,true));
        CheckBox[] days=new CheckBox[7];
        LinearLayout dayRow=new LinearLayout(a);
        add(dayBox,dayRow);
        for(int i=0;i<7;i++) {
            days[i]=new CheckBox(a);
            days[i].setText(DAYS[i]);
            days[i].setChecked(((old==null?1:old.days)&(1<<i))!=0);
            LinearLayout.LayoutParams dayLp=new LinearLayout.LayoutParams(0,-2,1);
            if(i>0)dayLp.leftMargin=dp(3);
            dayRow.addView(days[i],dayLp);
        }
        LinearLayout intervalBox=col();
        add(l,intervalBox);
        EditText interval=field(intervalBox,"間隔（15〜10080分）",Integer.toString(old==null?60:old.interval),5,false);
        interval.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        mode.onChange(()->{
            int pos=mode.getSelectedItemPosition();
            timeBox.setVisibility(pos==2?View.GONE:View.VISIBLE);
            dayBox.setVisibility(pos==1?View.VISIBLE:View.GONE);
            intervalBox.setVisibility(pos==2?View.VISIBLE:View.GONE);
        });
        CheckBox enabled=new CheckBox(a);
        enabled.setText("定期実行を有効化");
        enabled.setChecked(old!=null&&old.enabled);
        add(l,enabled);
        CheckBox notify=new CheckBox(a);
        notify.setText("完了・失敗時に通知");
        notify.setChecked(old==null||old.notify);
        add(l,notify);
        add(l,text("停止・編集は今後の実行に反映します。送信済みの命令は取り消しません。",12,false));
        ui.space(l,16);
        add(l,ui.button("保存",()->{
            try {
                int m=mode.getSelectedItemPosition(),min=480,mask=0,period=60;
                if(m!=2) {
                    String t=time.getText().toString();
                    if(!t.matches("([01][0-9]|2[0-3]):[0-5][0-9]")) {
                        time.setError("HH:mmで入力");
                        return;
                    }
                    min=Integer.parseInt(t.substring(0,2))*60+Integer.parseInt(t.substring(3));
                }
                for(int i=0;i<7;i++)if(days[i].isChecked())mask|=1<<i;
                if(m==1&&mask==0) {
                    Toast.makeText(a,"曜日を選択してください",Toast.LENGTH_SHORT).show();
                    return;
                }
                if(m==2) {
                    period=Integer.parseInt(interval.getText().toString());
                    if(period<15||period>10080) {
                        interval.setError("15〜10080分");
                        return;
                    }
                }
                String target=actor.getSelectedItemPosition()==0?"muse":"chatgpt";
                if(enabled.isChecked()&&!new NexusCredentials(a).ready(target)) {
                    Toast.makeText(a,"対象AIの認証をNEXUSで設定してください",Toast.LENGTH_LONG).show();
                    return;
                }
                store.save(old==null?null:old.id,name.getText().toString().trim(),prompt.getText().toString(),target,new String[]{
                    "daily","weekly","interval"
                }
                [m],min,mask==0?1:mask,period,enabled.isChecked(),notify.isChecked());
                page.close();
                changed();
                if(notify.isChecked()&&Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)a.requestPermissions(new String[]{
                    Manifest.permission.POST_NOTIFICATIONS
                },4931);
            } catch(Exception ex) {
                Toast.makeText(a,"入力内容を確認してください",Toast.LENGTH_LONG).show();
            }
        }));
    }
    private void history(RoutineStore.Task t,int limit) {
        InboxUi.Page page=ui.page(t.name,null,null);
        LinearLayout l=page.content;
        LinearLayout info=ui.card(l);
        add(info,ui.text(InboxClient.sender(t.actor)+"  ·  "+schedule(t),15,InboxUi.accent(t.actor),true));
        add(info,ui.label("次回  "+date(t.next)+"  ·  "+(t.archived?"削除済み":t.enabled?"ON":"OFF")));
        ui.fold(info,"依頼内容",t.prompt);
        ArrayList<RoutineStore.Run> rows=store.history(t.id,limit);
        add(l,ui.text("実行履歴",18,InboxUi.WHITE,true));
        ui.space(l,10);
        if(rows.isEmpty()) {
            add(l,ui.label("実行履歴はまだありません"));
            return;
        }
        for(RoutineStore.Run run:rows) {
            LinearLayout card=ui.card(l);
            LinearLayout top=ui.row();
            ui.weight(top,ui.text(date(run.queued),16,InboxUi.WHITE,true));
            top.addView(ui.text(status(run)+"  ›",13,"failed".equals(run.status)?0xffffb1a8:InboxUi.MUTED,true));
            add(card,top);
            TextView preview=ui.text(InboxUi.preview(run.answer==null?run.error:run.answer),14,InboxUi.WHITE,false);
            preview.setMaxLines(2);
            preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
            add(card,preview);
            card.setOnClickListener(v->detail(run.id));
        }
        if(rows.size()>=limit)add(l,ui.button("以前の履歴を表示",()->{
            page.close();
            history(t,limit+50);
        }));
    }
    void detail(String id) {
        RoutineStore.Run run=store.run(id);
        if(run==null)return;
        a.getSystemService(NotificationManager.class).cancel("routine:"+id,1);
        String answer=run.answer==null?(run.error==null?"回答待ち":run.error):run.answer;
        InboxUi.Page page=ui.page(run.name,"コピー",v->ui.copy(answer));
        LinearLayout l=page.content;
        add(l,ui.text(InboxClient.sender(run.actor)+"  ·  "+date(run.queued)+"  ·  "+status(run),13,InboxUi.accent(run.actor),true));
        ui.space(l,18);
        ui.markdown(l,answer);
        ui.space(l,12);
        ui.fold(l,"依頼内容",run.prompt);
        ui.fold(l,"実行情報","予約時刻："+(run.scheduled==0?"手動":InboxUi.fullDate(run.scheduled))+"\n実行登録："+InboxUi.fullDate(run.queued)+"\n終了："+InboxUi.fullDate(run.finished));
        ui.fold(l,"開発情報","タスクID："+run.taskId+"\n実行ID："+run.id+"\nジョブID："+(run.job==null?"—":run.job));
    }
}
