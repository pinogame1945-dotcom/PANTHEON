package com.pantheon.personal;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.*;
import android.widget.*;

/** Shared home-card primitives; sizes, colors and interactions match the existing home screen. */
final class HomeUi {
    private final Activity activity;
    HomeUi(Activity activity) {
        this.activity=activity;
    }
    private int dp(float v) {
        return PantheonHeader.dp(activity,v);
    }
    GradientDrawable rounded(int color,float r) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }
    void clickable(View v,int color,float radius,Runnable run) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffffff),rounded(color,radius),rounded(0xffffffff,radius)));
        v.setOnClickListener(w->run.run());
        v.setFocusable(true);
    }
    LinearLayout column() {
        LinearLayout l=new LinearLayout(activity);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    LinearLayout row() {
        LinearLayout l=new LinearLayout(activity);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    TextView txt(String s,float size,int color,boolean bold) {
        TextView t=new TextView(activity);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setFontFeatureSettings("kern");
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }
    void add(LinearLayout p,View v,int height) {
        p.addView(v,new LinearLayout.LayoutParams(-1,height<0?height:dp(height)));
    }
    void space(LinearLayout p,int h) {
        add(p,new View(activity),h);
    }
    void weight(LinearLayout p,View v) {
        p.addView(v,new LinearLayout.LayoutParams(0,-2,1));
    }
    LinearLayout card(LinearLayout p) {
        LinearLayout c=column();
        c.setPadding(dp(20),dp(18),dp(20),dp(18));
        c.setBackground(rounded(0x25000000,24));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.bottomMargin=dp(12);
        p.addView(c,lp);
        return c;
    }
}
