package com.pantheon.personal;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import org.json.JSONObject;
import java.util.concurrent.*;

/** Manual, foreground-only API experiment. No persisted credentials or session. */
public final class GateApiActivity extends Activity {
    private final FitPlaceClient client=new FitPlaceClient();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private EditText email,password;
    private TextView status;
    private LinearLayout cards, authPanel, diagnostics;
    private TextView traceView;
    private Button diagnosticsToggle;
    private Button login,refresh,logout,copy;
    private CheckBox consent;
    private boolean busy,session;
    private String latest;
    private volatile boolean destroyed;
    private int dp(float n){return PantheonHeader.dp(this,n);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(0xff102c60);getWindow().setNavigationBarColor(0xff102c60);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xff102c60);
        root.addView(PantheonHeader.create(this,"GATE · 混雑状況",0xfff7f8ff,this::finish,null,null),new LinearLayout.LayoutParams(-1,dp(56)));
        ScrollView scroll=new ScrollView(this);LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16),dp(12),dp(16),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        authPanel=new LinearLayout(this);authPanel.setOrientation(LinearLayout.VERTICAL);body.addView(authPanel);
        text(authPanel,"FIT PLACE APPのアカウントで接続します。非公開APIのため、提供元から許可された利用に限ります。",14);
        text(authPanel,"接続先: https://api.app.fitplace.jp\n認証情報はこの端末から接続先に直接送信し、保存・ログ出力しません。セッションは画面を閉じると破棄します。",14);
        consent=new CheckBox(this);consent.setText("提供元の利用条件を確認し、許可された自分のアカウントで試す");consent.setTextColor(0xfff7f8ff);authPanel.addView(consent);
        email=field(authPanel,"FIT PLACE APP メール",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        password=field(authPanel,"FIT PLACE APP パスワード",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        login=button(authPanel,"ログインして混雑取得",()->{
            if(!consent.isChecked()||busy)return;
            String e=email.getText().toString().trim(),p=password.getText().toString();
            if(e.isEmpty()||p.isEmpty()){status.setText("メールとパスワードを入力してください");return;}
            email.setText("");password.setText("");latest=null;
            run(()->client.loginAndFetch(e,p),false);
        });
        status=text(body,"未接続",14);
        refresh=button(body,"混雑情報を更新",()->run(()->{client.resetDiagnostics();return client.fetch();},false));
        cards=new LinearLayout(this);cards.setOrientation(LinearLayout.VERTICAL);body.addView(cards);
        emptyCards("ログインすると店舗別の混雑状況を表示します。");
        logout=button(body,"ログアウト",()->run(()->{client.resetDiagnostics();client.logout();return null;},true));
        diagnosticsToggle=button(body,"詳細・診断を開く",()->{
            boolean show=diagnostics.getVisibility()!=View.VISIBLE;
            diagnostics.setVisibility(show?View.VISIBLE:View.GONE);
            diagnosticsToggle.setText(show?"詳細・診断を閉じる":"詳細・診断を開く");
        });
        diagnostics=new LinearLayout(this);diagnostics.setOrientation(LinearLayout.VERTICAL);
        diagnostics.setVisibility(View.GONE);body.addView(diagnostics);
        traceView=text(diagnostics,"通信診断なし",12);
        copy=button(diagnostics,"結果JSONをコピー",()->{
            if(latest==null)return;
            android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            c.setPrimaryClip(android.content.ClipData.newPlainText("GATE API 混雑",latest));
            Toast.makeText(this,"混雑データをコピー",Toast.LENGTH_SHORT).show();
        });
        button(diagnostics,"診断をコピー（認証情報なし）",()->{
            if(busy)return;
            android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            c.setPrimaryClip(android.content.ClipData.newPlainText("GATE API 診断",traceView.getText().toString()));
            Toast.makeText(this,"診断をコピー",Toast.LENGTH_SHORT).show();
        });
        consent.setOnCheckedChangeListener((b,v)->controls());
        setContentView(root);controls();
    }
    private EditText field(LinearLayout parent,String hint,int type){
        EditText v=new EditText(this);v.setSingleLine(true);v.setInputType(type);v.setHint(hint);
        v.setTextColor(0xfff7f8ff);v.setHintTextColor(0xffc6cde0);v.setSaveEnabled(false);
        v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        parent.addView(v,new LinearLayout.LayoutParams(-1,-2));return v;
    }
    private TextView text(LinearLayout p,String value,int size){
        TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(0xfff7f8ff);v.setPadding(0,dp(8),0,dp(8));p.addView(v);return v;
    }
    private Button button(LinearLayout p,String title,Runnable action){
        Button v=new Button(this);v.setText(title);v.setOnClickListener(w->action.run());p.addView(v,new LinearLayout.LayoutParams(-1,-2));return v;
    }
    private void controls(){
        boolean allowed=consent.isChecked()&&!busy;
        login.setEnabled(allowed&&!session);refresh.setEnabled(allowed&&session);logout.setEnabled(!busy&&session);
        email.setEnabled(!busy&&!session);password.setEnabled(!busy&&!session);copy.setEnabled(!busy&&latest!=null);
        consent.setEnabled(!busy&&!session);
        authPanel.setVisibility(session?View.GONE:View.VISIBLE);
        refresh.setVisibility(session?View.VISIBLE:View.GONE);
        logout.setVisibility(session?View.VISIBLE:View.GONE);
    }
    private android.graphics.drawable.GradientDrawable surface(int color,int radius){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();
        d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private TextView cardText(LinearLayout parent,String value,int size,int color){
        TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(color);
        parent.addView(v,new LinearLayout.LayoutParams(-1,-2));return v;
    }
    private void emptyCards(String message){
        cards.removeAllViews();text(cards,message,14);
    }
    private static int level(String condition){
        switch(condition){
            case "空いています":return 0;
            case "やや空いています":return 1;
            case "やや混んでいます":return 2;
            case "混んでいます":return 3;
            default:return -1;
        }
    }
    private void renderCards(JSONObject response){
        cards.removeAllViews();
        org.json.JSONArray rows=response.optJSONArray("stores");
        if(rows==null||rows.length()==0){emptyCards("表示できる混雑データがありません。");return;}
        long captured=response.optLong("captured_at_ms",0);
        if(captured>0)text(cards,"取得時刻 "+new java.text.SimpleDateFormat("MM/dd HH:mm:ss",java.util.Locale.JAPAN).format(new java.util.Date(captured)),12);
        int[] colors={0xff43c997,0xff8fd16a,0xffffbd64,0xffff7979};
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);if(row==null)continue;
            LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(18),dp(16),dp(18),dp(16));card.setBackground(surface(0xff1a3768,18));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(6),0,dp(8));cards.addView(card,lp);
            TextView title=cardText(card,row.optString("store","店舗名不明"),20,0xfff7f8ff);
            title.setTypeface(null,android.graphics.Typeface.BOLD);
            String condition=row.optString("condition","不明");int level=level(condition);
            int accent=level<0?0xffb5c4de:colors[level];
            String count=row.isNull("count")?"—":row.optString("count","—");
            LinearLayout metric=new LinearLayout(this);metric.setOrientation(LinearLayout.HORIZONTAL);metric.setGravity(android.view.Gravity.CENTER_VERTICAL);
            TextView number=new TextView(this);number.setText(count+" 人");number.setTextSize(35);number.setTextColor(0xfff7f8ff);number.setTypeface(null,android.graphics.Typeface.BOLD);
            metric.addView(number,new LinearLayout.LayoutParams(0,-2,1));
            TextView label=new TextView(this);label.setText(condition);label.setTextColor(accent);label.setTextSize(15);
            metric.addView(label,new LinearLayout.LayoutParams(-2,-2));card.addView(metric);
            LinearLayout scale=new LinearLayout(this);scale.setOrientation(LinearLayout.HORIZONTAL);
            for(int k=0;k<4;k++){
                View segment=new View(this);segment.setBackground(surface(k==level?accent:0xff41577c,5));
                LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,dp(8),1);sp.setMargins(k==0?0:dp(3),dp(10),0,dp(5));scale.addView(segment,sp);
            }
            card.addView(scale,new LinearLayout.LayoutParams(-1,-2));
            cardText(card,"空き  ←  混雑度（4段階）  →  混雑",11,0xffc6d2e7);
            cardText(card,"公式更新: "+(row.isNull("sync_at")?"不明":row.optString("sync_at","不明")),12,0xffc6d2e7);
        }
    }
    private interface Job{JSONObject run()throws Exception;}
    private void run(Job job,boolean loggingOut){
        if(busy||(!loggingOut&&!consent.isChecked()))return;
        busy=true;latest=null;emptyCards("取得中…");status.setText("通信中");controls();
        worker.execute(()->{
            JSONObject value=null;String error=null;
            try{value=job.run();}
            catch(FitPlaceClient.Failure e){error=e.getMessage();}
            catch(Exception e){error="通信または応答解析失敗: "+e.getClass().getSimpleName();}
            final JSONObject response=value;final String failure=error,trace=client.diagnostics();final boolean auth=client.authenticated();
            runOnUiThread(()->{
                if(destroyed)return;
                busy=false;session=auth;
                String headline=failure==null?(loggingOut?"ログアウト完了":"取得完了"):failure;
                status.setText(headline);
                traceView.setText(headline+"\n"+trace);
                if(response!=null){latest=response.toString();renderCards(response);}
                else emptyCards(loggingOut?"ログアウトしました。":failure==null?"取得結果なし":"取得できませんでした。詳細・診断をご確認ください。");
                controls();
            });
        });
    }
    @Override protected void onDestroy(){
        destroyed=true;client.close();worker.shutdownNow();latest=null;
        if(email!=null)email.setText("");if(password!=null)password.setText("");
        super.onDestroy();
    }
}
