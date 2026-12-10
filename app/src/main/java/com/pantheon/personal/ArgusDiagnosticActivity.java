package com.pantheon.personal;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.widget.*;

public final class ArgusDiagnosticActivity extends Activity {
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        int base=getIntent().getBooleanExtra("dawn",false)?0xff343054:0xff102c60;
        int white=0xfff7f8ff;
        getWindow().setStatusBarColor(base);getWindow().setNavigationBarColor(base);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(base);setContentView(root);
        root.addView(PantheonHeader.create(this,"ARGUS · 通信診断",white,this::finish,null,null),new LinearLayout.LayoutParams(-1,dp(48)));
        String report=getIntent().getStringExtra("report");if(report==null)report="診断結果なし";
        final String share=report;
        ScrollView scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        TextView text=new TextView(this);text.setTextColor(white);text.setTextSize(16);text.setTextIsSelectable(true);
        text.setPadding(dp(16),dp(18),dp(16),dp(18));text.setText(share);scroll.addView(text);
        Button copy=new Button(this);copy.setText("診断結果をコピー");copy.setAllCaps(false);
        copy.setOnClickListener(v->{ClipboardManager cm=getSystemService(ClipboardManager.class);if(cm!=null){cm.setPrimaryClip(ClipData.newPlainText("ARGUS diagnostic",share));Toast.makeText(this,"診断結果をコピーしました",Toast.LENGTH_SHORT).show();}});
        root.addView(copy,new LinearLayout.LayoutParams(-1,dp(52)));
        Button back=new Button(this);back.setText("戻る");back.setOnClickListener(v->finish());root.addView(back,new LinearLayout.LayoutParams(-1,dp(48)));
    }
    private int dp(float n){return PantheonHeader.dp(this,n);}
}
