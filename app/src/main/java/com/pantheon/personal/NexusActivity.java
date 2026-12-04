package com.pantheon.personal;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Foreground polling reads results only; POST is the sole job creation trigger. */
public final class NexusActivity extends Activity {
    private static final ExecutorService WORKER=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final int white=0xfff7f8ff,muted=0xffd2d9ec,accent=0xffa2d5ff;
    private int base=0xff102c60,top=0xff4f5de7,limit=100;
    private NexusStore store;
    private NexusCredentials credentials;
    private LinearLayout body;
    private ScrollView scroll;
    private EditText input;
    private TextView send,status;
    private boolean resumed,busy,destroyed;
    private String signature="";
    private final Runnable tick=()->refresh(false);
    private int dp(float n){return PantheonHeader.dp(this,n);}
    private GradientDrawable shape(int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;}
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));return t;}
    private void add(LinearLayout p,View v,int h){p.addView(v,new LinearLayout.LayoutParams(-1,h<0?h:dp(h)));}
    private TextView button(String title,Runnable click){
        TextView t=text(title,14,white,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(10),dp(8),dp(10),dp(8));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30ffffff),shape(0x30ffffff,14),shape(0xffffffff,14)));
        t.setOnClickListener(v->click.run());t.setFocusable(true);t.setMinHeight(dp(44));return t;
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);if(getIntent().getBooleanExtra("dawn",false)){base=0xff343054;top=0xff7b80c8;}
        store=NexusStore.get(this);credentials=new NexusCredentials(this);
        getWindow().setStatusBarColor(top);getWindow().setNavigationBarColor(base);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        LinearLayout root=col();root.setBackgroundColor(base);setContentView(root);
        LinearLayout header=col();header.setPadding(dp(16),dp(12),dp(16),dp(8));
        header.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,base}));add(root,header,-2);
        add(header,PantheonHeader.create(this,"NEXUS",white,this::finish,"⋮",a->PantheonMenu.show(a,base,white,
                new String[]{"認証設定","回答を更新"},new String[]{"edit","refresh"},i->{if(i==0)settings();else refresh(true);})),48);
        status=text("ChatGPT連携",12,muted,false);add(header,status,-2);
        scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=col();body.setPadding(dp(16),dp(8),dp(16),dp(8));scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        LinearLayout composer=col();composer.setPadding(dp(16),dp(8),dp(16),dp(12));add(root,composer,-2);
        input=new EditText(this);input.setTextColor(white);input.setHintTextColor(muted);input.setHint("ChatGPTへの質問・命令");
        input.setTextSize(16);input.setGravity(Gravity.TOP|Gravity.START);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16000)});input.setMinLines(2);input.setMaxLines(5);input.setPadding(dp(12),dp(10),dp(12),dp(10));input.setBackground(shape(0x25000000,16));
        add(composer,input,-2);if(b!=null)input.setText(b.getString("draft",""));
        send=button("送信",this::send);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,dp(46));sp.topMargin=dp(6);composer.addView(send,sp);
        if(!credentials.configured())main.post(this::settings);
    }
    @Override protected void onSaveInstanceState(Bundle b){b.putString("draft",input.getText().toString());super.onSaveInstanceState(b);}
    @Override protected void onResume(){super.onResume();resumed=true;refresh(false);}
    @Override protected void onPause(){resumed=false;main.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){destroyed=true;main.removeCallbacks(tick);super.onDestroy();}
    private void settings(){
        if(destroyed||isFinishing())return;
        LinearLayout form=col();form.setPadding(dp(20),dp(8),dp(20),dp(8));
        TextView hint=new TextView(this);hint.setText("NEXUS APIトークンとSitesサービストークンを登録します。既存の値は表示しません。");add(form,hint,-2);
        EditText api=secret("NEXUS API token"),sites=secret("Sites service token");add(form,api,-2);add(form,sites,-2);
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle("NEXUS 認証設定").setView(form)
                .setNegativeButton("閉じる",null).setPositiveButton("保存",null).create();
        dlg.setOnShowListener(v->{
            if(dlg.getWindow()!=null)dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
                String a=api.getText().toString().trim(),s=sites.getText().toString().trim();
                if(a.isEmpty()||s.isEmpty()){api.setError("両方のトークンを入力");return;}
                try{credentials.save(a,s);api.setText("");sites.setText("");dlg.dismiss();signature="";refresh(true);}
                catch(Exception e){api.setError("認証情報を保存できませんでした");}
            });
        });dlg.show();
    }
    private EditText secret(String hint){
        EditText e=new EditText(this);e.setHint(hint);e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);e.setSaveEnabled(false);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16384)});return e;
    }
    private void send(){
        if(busy){status.setText("通信中です。少し後に送信してください");return;}
        if(!credentials.configured()){settings();return;}
        String p=input.getText().toString();if(p.trim().isEmpty()){input.setError("質問を入力してください");return;}
        if(p.length()>16000){input.setError("最大16,000文字");return;}
        input.setText("");
        execute(()->{
            String id=null;
            try{id=store.enqueue(p);post(id);}
            catch(Exception e){
                if(id!=null)store.error(id,NexusClient.errorMessage(e));
                else main.post(()->{if(!destroyed){if(input.getText().length()==0)input.setText(p);status.setText("依頼の端末保存に失敗");}});
            }
        },true);
    }
    private void post(String requestId){
        NexusStore.Row row=store.find(requestId);if(row==null||row.jobId!=null)return;
        NexusCredentials.Tokens tokens;
        try{tokens=credentials.load();}catch(Exception e){store.error(requestId,"認証情報を再設定してください");return;}
        try{NexusClient.Job job=new NexusClient(tokens).create(row.requestId,row.prompt);store.save(row.requestId,job);}
        catch(Exception e){store.error(row.requestId,NexusClient.errorMessage(e));}
    }
    private void retry(NexusStore.Row row){
        if(busy)return;
        if(!credentials.configured()){settings();return;}
        execute(()->post(row.requestId),false);
    }
    private void refresh(boolean manual){
        if(destroyed||!resumed)return;
        if(busy)return;
        execute(()->{
            if(!credentials.configured())return;
            NexusClient client;
            try{client=new NexusClient(credentials.load());}
            catch(Exception e){main.post(()->{if(!destroyed)status.setText("認証情報を再設定してください");});return;}
            for(NexusStore.Row r:store.pending()){
                try{NexusClient.Job j=client.get(r.jobId);
                    if(!r.requestId.equals(j.requestId))throw new java.io.IOException("Request mismatch");
                    store.save(r.requestId,j);
                }catch(Exception e){
                    store.error(r.requestId,NexusClient.errorMessage(e));
                    if(e instanceof NexusClient.ApiException&&(((NexusClient.ApiException)e).http==401||((NexusClient.ApiException)e).http==403))break;
                }
            }
        },false);
    }
    private void execute(Runnable operation,boolean jump){
        if(busy||destroyed)return;
        busy=true;main.removeCallbacks(tick);
        send.setAlpha(.6f);status.setText(credentials.configured()?"通信中…":"認証情報を設定してください");
        final int currentLimit=limit;
        WORKER.execute(()->{
            ArrayList<NexusStore.Row> list=null;String failure=null;
            try{operation.run();list=store.recent(currentLimit);}
            catch(Exception e){failure="端末の依頼データを読み取れませんでした";}
            final ArrayList<NexusStore.Row> data=list;final String error=failure;
            main.post(()->{
                if(destroyed)return;
                busy=false;send.setAlpha(1f);
                if(error!=null)status.setText(error);
                else if(data!=null)render(data,jump);
                if(resumed)main.postDelayed(tick,3000);
            });
        });
    }
    private void render(ArrayList<NexusStore.Row> data,boolean jump){
        int waiting=0,unsent=0;
        StringBuilder key=new StringBuilder();
        for(NexusStore.Row r:data){
            if("pending".equals(r.status))waiting++;else if("unsent".equals(r.status))unsent++;
            key.append(Arrays.asList(r.requestId,r.jobId,r.status,r.answer,r.delivery,r.error,r.completedAt).toString()).append('\n');
        }
        status.setText(!credentials.configured()?"認証情報を設定してください":
                "NEXUS接続設定済み · 回答待ち "+waiting+"件"+(unsent>0?" · 送信未確認 "+unsent+"件":""));
        String next=key.toString();if(next.equals(signature)&&!jump&&body.getChildCount()>0)return;
        signature=next;int y=scroll.getScrollY();body.removeAllViews();
        if(data.isEmpty()){TextView empty=text("質問を送ると、ここに回答が表示されます。",15,muted,false);empty.setPadding(dp(4),dp(24),dp(4),0);add(body,empty,-2);}
        SimpleDateFormat format=new SimpleDateFormat("yyyy/MM/dd HH:mm:ss",Locale.JAPAN);
        for(NexusStore.Row r:data){
            LinearLayout card=col();card.setBackground(shape(0x25000000,20));card.setPadding(dp(16),dp(12),dp(16),dp(12));
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.bottomMargin=dp(10);body.addView(card,cp);
            String state="completed".equals(r.status)?"完了":"pending".equals(r.status)?"回答待ち":"送信未確認";
            TextView meta=text(state+"  ·  "+format.format(new Date(r.createdLocal)),12,"completed".equals(r.status)?0xffa6e6c2:muted,true);add(card,meta,-2);
            TextView q=text("YOU\n"+r.prompt,16,white,false);q.setTextIsSelectable(true);q.setPadding(0,dp(8),0,dp(8));add(card,q,-2);
            if("completed".equals(r.status)){
                TextView a=text("ChatGPT\n"+(r.answer==null?"":r.answer),16,accent,false);a.setTextIsSelectable(true);a.setPadding(0,dp(6),0,dp(8));add(card,a,-2);
            }
            if(r.delivery!=null)add(card,text(r.delivery,12,muted,false),-2);
            if(r.error!=null)add(card,text(r.error,13,0xffffc2af,false),-2);
            if(r.jobId==null)add(card,button("同じ依頼IDで再送",()->retry(r)),44);
        }
        if(data.size()>=limit)add(body,button("さらに履歴を表示",()->{limit+=100;signature="";refresh(true);}),44);
        scroll.post(()->scroll.scrollTo(0,jump?0:y));
    }
}
