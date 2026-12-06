package com.pantheon.personal;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Shared INBOX presentation. No HTML or remote content is executed. */
final class InboxUi {
    final Activity a;
    final int base,top;
    static final int WHITE=0xfff7f8ff,MUTED=0xffbfcce0;
    InboxUi(Activity a) {
        this.a=a;
        boolean dawn=a.getIntent().getBooleanExtra("dawn",false);
        base=dawn?0xff343054:0xff102c60;
        top=dawn?0xff7b80c8:0xff4f5de7;
    }
    int dp(float n) {
        return PantheonHeader.dp(a,n);
    }
    LinearLayout col() {
        LinearLayout l=new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    LinearLayout row() {
        LinearLayout l=new LinearLayout(a);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    void add(LinearLayout l,View v) {
        l.addView(v,new LinearLayout.LayoutParams(-1,-2));
    }
    void space(LinearLayout l,int n) {
        l.addView(new View(a),new LinearLayout.LayoutParams(-1,dp(n)));
    }
    void weight(LinearLayout l,View v) {
        l.addView(v,new LinearLayout.LayoutParams(0,-2,1));
    }
    GradientDrawable shape(int color,int radius) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }
    TextView text(CharSequence s,int size,int color,boolean bold) {
        TextView t=new TextView(a);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        t.setLineSpacing(dp(3),1);
        return t;
    }
    TextView label(String s) {
        return text(s,12,MUTED,true);
    }
    TextView button(String s,Runnable action) {
        TextView t=text(s,14,WHITE,true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(44));
        t.setPadding(dp(12),dp(8),dp(12),dp(8));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffffff),shape(0x20ffffff,14),null));
        t.setOnClickListener(v->action.run());
        return t;
    }
    LinearLayout card(LinearLayout parent) {
        LinearLayout c=col();
        c.setPadding(dp(14),dp(14),dp(14),dp(14));
        c.setBackground(shape(0x24000000,18));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.bottomMargin=dp(10);
        parent.addView(c,lp);
        return c;
    }
    static int accent(String sender) {
        return "モガドール".equals(sender)||"muse".equals(sender)?0xffd9bcff:0xffa5e2c4;
    }
    static String date(long t) {
        return t==0?"—":new java.text.SimpleDateFormat("MM/dd HH:mm",Locale.JAPAN).format(new Date(t));
    }
    static String fullDate(long t) {
        return t==0?"—":new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss",Locale.JAPAN).format(new Date(t));
    }
    static String serverDate(String s) {
        if(s==null)return "—";
        try {
            return date(java.time.Instant.parse(s).toEpochMilli());
        } catch(Exception ex) {
            return s;
        }
    }
    static String serverFullDate(String s) {
        if(s==null)return "—";
        try {
            return fullDate(java.time.Instant.parse(s).toEpochMilli());
        } catch(Exception ex) {
            return s;
        }
    }
    void copy(String s) {
        ((android.content.ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("AI report",s));
        Toast.makeText(a,"コピーしました",Toast.LENGTH_SHORT).show();
    }
    final class Page {
        final Dialog dialog;
        final LinearLayout content;
        Page(String title,String action,java.util.function.Consumer<View> onAction,boolean secure) {
            dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
            if(secure&&dialog.getWindow()!=null)dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            LinearLayout root=col();
            root.setBackgroundColor(base);
            LinearLayout head=col();
            head.setPadding(dp(12),dp(10),dp(12),dp(10));
            head.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{
                top,base
            }));
            add(head,PantheonHeader.create(a,title,WHITE,dialog::dismiss,action,onAction));
            add(root,head);
            ScrollView scroll=new ScrollView(a);
            scroll.setFillViewport(true);
            root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            content=col();
            content.setPadding(dp(18),dp(8),dp(18),dp(24));
            scroll.addView(content);
            dialog.setContentView(root);
            dialog.show();
            Window w=dialog.getWindow();
            if(w!=null) {
                w.setLayout(-1,-1);
                w.setStatusBarColor(top);
                w.setNavigationBarColor(base);
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
        }
        void close() {
            dialog.dismiss();
        }
    }
    Page page(String title,String action,java.util.function.Consumer<View> onAction) {
        return new Page(title,action,onAction,false);
    }
    Page page(String title,String action,java.util.function.Consumer<View> onAction,boolean secure) {
        return new Page(title,action,onAction,secure);
    }
    void menu(View anchor,String[] labels,Runnable[] actions) {
        PantheonMenu.show(anchor,base,WHITE,labels,null,index->actions[index].run());
    }
    void confirm(String title,String message,Runnable yes) {
        PantheonDialog.confirm(this.a,title,message,"取消","削除",yes);
    }
    void fold(LinearLayout parent,String title,String value) {
        LinearLayout c=card(parent);
        TextView body=text(value,13,MUTED,false);
        body.setTextIsSelectable(true);
        body.setVisibility(View.GONE);
        TextView toggle=text("▸  "+title,14,WHITE,true);
        toggle.setMinHeight(dp(36));
        toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setOnClickListener(v->{
            boolean show=body.getVisibility()!=View.VISIBLE;
            body.setVisibility(show?View.VISIBLE:View.GONE);
            toggle.setText((show?"▾  ":"▸  ")+title);
        });
        add(c,toggle);
        add(c,body);
    }
    void markdown(LinearLayout parent,String raw) {
        new ReportMarkdown(this).markdown(parent,raw);
    }
    static String preview(String s) {
        return s==null?"":s.replaceAll("\\[([^\\]\\n]+)\\]\\(https?://[^\\s)]+\\)","$1").replace("**","").replaceAll("\\s+"," ").trim();
    }
}
