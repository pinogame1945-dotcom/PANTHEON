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
    private TextView status,output;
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
        root.addView(PantheonHeader.create(this,"GATE · API実験",0xfff7f8ff,this::finish,null,null),new LinearLayout.LayoutParams(-1,dp(56)));
        ScrollView scroll=new ScrollView(this);LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16),dp(12),dp(16),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        text(body,"旧版から確認した仕様による非公式API接続実験。提供元の許可がある場合のみ利用してください。FIT PLACE APPのアカウントを使用（hacomonoとは別の場合があります）。",14);
        text(body,"接続先: https://api.app.fitplace.jp\n認証情報はこの端末から接続先に直接送信し、保存・ログ出力しません。セッションは画面を閉じると破棄します。",14);
        consent=new CheckBox(this);consent.setText("提供元の利用条件を確認し、許可された自分のアカウントで試す");consent.setTextColor(0xfff7f8ff);body.addView(consent);
        email=field(body,"FIT PLACE APP メール",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        password=field(body,"FIT PLACE APP パスワード",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        login=button(body,"ログインして混雑取得",()->{
            if(!consent.isChecked()||busy)return;
            String e=email.getText().toString().trim(),p=password.getText().toString();
            if(e.isEmpty()||p.isEmpty()){status.setText("メールとパスワードを入力してください");return;}
            email.setText("");password.setText("");latest=null;
            run(()->client.loginAndFetch(e,p),false);
        });
        refresh=button(body,"混雑情報を更新",()->run(()->{client.resetDiagnostics();return client.fetch();},false));
        logout=button(body,"ログアウト",()->run(()->{client.resetDiagnostics();client.logout();return null;},true));
        status=text(body,"未接続",14);
        output=text(body,"取得結果なし",15);
        copy=button(body,"結果JSONをコピー",()->{
            if(latest==null)return;
            android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            c.setPrimaryClip(android.content.ClipData.newPlainText("GATE API 混雑",latest));
            Toast.makeText(this,"混雑データをコピー",Toast.LENGTH_SHORT).show();
        });
        button(body,"診断をコピー（認証情報なし）",()->{
            if(busy)return;
            android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            c.setPrimaryClip(android.content.ClipData.newPlainText("GATE API 診断",status.getText().toString()));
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
    }
    private interface Job{JSONObject run()throws Exception;}
    private void run(Job job,boolean loggingOut){
        if(busy||(!loggingOut&&!consent.isChecked()))return;
        busy=true;latest=null;output.setText("取得結果なし");status.setText("通信中");controls();
        worker.execute(()->{
            JSONObject value=null;String error=null;
            try{value=job.run();}
            catch(FitPlaceClient.Failure e){error=e.getMessage();}
            catch(Exception e){error="通信または応答解析失敗: "+e.getClass().getSimpleName();}
            final JSONObject response=value;final String failure=error,trace=client.diagnostics();final boolean auth=client.authenticated();
            runOnUiThread(()->{
                if(destroyed)return;
                busy=false;session=auth;
                status.setText((failure==null?(loggingOut?"ログアウト完了":"取得完了"):failure)+"\n"+trace);
                if(response!=null){latest=response.toString();try{output.setText(response.toString(2));}catch(Exception e){output.setText(latest);}}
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
