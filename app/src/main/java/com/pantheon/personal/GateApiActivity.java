package com.pantheon.personal;
import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;

/** Account and collection settings, separate from the normal dashboard. */
public final class GateApiActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private EditText email,password;
    private TextView status,trace;
    private Button login,logout;
    private CheckBox consent,collection;
    private boolean busy,updating,destroyed;
    private int dp(float n){return PantheonHeader.dp(this,n);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(0xff102c60);
        root.addView(PantheonHeader.create(this,"GATE · 混雑情報設定",0xfff7f8ff,this::finish,null,null),new LinearLayout.LayoutParams(-1,dp(56)));
        ScrollView scroll=new ScrollView(this);LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(16),dp(12),dp(16),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        text(body,"FIT PLACE APPの認証（会員サイトとは別）。提供元の許可がある場合のみ利用してください。パスワードは保存せず、認証Cookieを端末内で暗号化保存します。",14);
        consent=new CheckBox(this);consent.setText("提供元の利用条件を確認し、自分のアカウントで許可された利用を行う");consent.setTextColor(0xfff7f8ff);body.addView(consent);
        email=field(body,"FIT PLACE APP メール",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        password=field(body,"FIT PLACE APP パスワード",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        login=button(body,"ログイン",()->{
            if(busy||!consent.isChecked())return;
            String e=email.getText().toString().trim(),p=password.getText().toString();
            if(e.isEmpty()||p.isEmpty()){status.setText("メールとパスワードを入力してください");return;}
            email.setText("");password.setText("");run(()->GateRepository.login(getApplicationContext(),e,p));
        });
        logout=button(body,"ログアウト",()->run(()->GateRepository.logout(getApplicationContext())));
        status=text(body,"",14);
        collection=new CheckBox(this);collection.setText("混雑履歴を定期取得（約15分・提供元が許容する場合のみ）");collection.setTextColor(0xfff7f8ff);body.addView(collection);
        text(body,"バックグラウンドの取得間隔はAndroidの制限により変動します。手動更新の結果も履歴に保存します。",12);
        trace=text(body,"",12);
        button(body,"診断をコピー（認証情報なし）",()->{
            if(busy)return;
            android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            c.setPrimaryClip(android.content.ClipData.newPlainText("GATE 診断",trace.getText()));
        });
        consent.setOnCheckedChangeListener((b,v)->controls());
        collection.setOnCheckedChangeListener((b,v)->{
            if(updating||busy)return;
            busy=true;controls();worker.execute(()->{
                boolean ok=GateRepository.setCollecting(getApplicationContext(),v);
                runOnUiThread(()->{if(destroyed)return;busy=false;status.setText(ok?(v?"定期取得を有効化":"定期取得を停止"):"定期取得の設定に失敗");controls();});
            });
        });
        setContentView(root);status.setText(GateRepository.saved(this)?"認証情報を保存済み（有効性は次回取得時に確認）":"未ログイン");controls();
    }
    private EditText field(LinearLayout parent,String hint,int type){
        EditText v=new EditText(this);v.setSingleLine(true);v.setInputType(type);v.setHint(hint);v.setTextColor(0xfff7f8ff);v.setHintTextColor(0xffc6cde0);v.setSaveEnabled(false);
        v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);parent.addView(v);return v;
    }
    private TextView text(LinearLayout p,String value,int size){TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(0xfff7f8ff);v.setPadding(0,dp(8),0,dp(8));p.addView(v);return v;}
    private Button button(LinearLayout p,String title,Runnable action){Button v=new Button(this);v.setText(title);v.setOnClickListener(w->action.run());p.addView(v);return v;}
    private void controls(){
        boolean saved=GateRepository.saved(this);
        login.setEnabled(!busy&&consent.isChecked());logout.setEnabled(!busy&&saved);
        email.setEnabled(!busy);password.setEnabled(!busy);consent.setEnabled(!busy);
        updating=true;collection.setChecked(GateRepository.collecting(this));updating=false;
        collection.setEnabled(!busy&&saved);
    }
    private interface Job{GateRepository.Result run();}
    private void run(Job job){
        if(busy)return;busy=true;status.setText("通信中");controls();
        worker.execute(()->{GateRepository.Result r=job.run();runOnUiThread(()->{
            if(destroyed)return;busy=false;status.setText(r.message+(r.saved?" · 保存済み":""));trace.setText(r.message+"\n"+r.trace);controls();
        });});
    }
    @Override protected void onDestroy(){destroyed=true;worker.shutdown();if(email!=null)email.setText("");if(password!=null)password.setText("");super.onDestroy();}
}
