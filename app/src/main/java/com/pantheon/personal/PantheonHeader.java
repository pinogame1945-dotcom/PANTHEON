package com.pantheon.personal;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.Consumer;

/** Shared header with aligned monochrome navigation icons. */
final class PantheonHeader {
    static int dp(Context c,float n) {
        return Math.round(n*c.getResources().getDisplayMetrics().density);
    }
    private static GradientDrawable shape(int color,int radius) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }
    private static void touch(View v,Runnable click) {
        Context c=v.getContext();
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28ffffff),shape(0x14000000,dp(c,22)),shape(0xffffffff,dp(c,22))));
        v.setFocusable(true);
        v.setOnClickListener(w->click.run());
    }
    static LinearLayout create(Context c,String title,int color,Runnable back,String action,Consumer<View> onAction) {
        LinearLayout bar=new LinearLayout(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        View b=new Icon(c,false,color);
        bar.addView(b,new LinearLayout.LayoutParams(dp(c,44),dp(c,44)));
        b.setContentDescription("戻る");
        touch(b,back);
        TextView t=new TextView(c);
        t.setText(title);
        t.setTextColor(color);
        t.setTextSize(21);
        t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
        lp.leftMargin=dp(c,12);
        lp.rightMargin=dp(c,8);
        bar.addView(t,lp);
        if(onAction!=null) {
            View v;
            if(action==null||action.equals("⋮")) {
                v=new Icon(c,true,color);
                bar.addView(v,new LinearLayout.LayoutParams(dp(c,44),dp(c,44)));
                v.setContentDescription("その他の操作");
            }
            else {
                TextView a=new TextView(c);
                a.setText(action);
                a.setTextSize(14);
                a.setTextColor(color);
                a.setGravity(Gravity.CENTER);
                a.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
                v=a;
                bar.addView(v,new LinearLayout.LayoutParams(dp(c,68),dp(c,44)));
            }
            touch(v,()->onAction.accept(v));
        }
        return bar;
    }
    private static final class Icon extends View {
        final boolean menu;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Icon(Context c,boolean menu,int color) {
            super(c);
            this.menu=menu;
            paint.setColor(color);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float x=getWidth()/2f,y=getHeight()/2f;
            float d=getResources().getDisplayMetrics().density;
            c.save();
            c.translate(x,y);
            c.scale(d,d);
            if(menu) {
                paint.setStyle(Paint.Style.FILL);
                for(int i=-1;i<=1;i++)c.drawCircle(0,i*6,1.8f,paint);
            }
            else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.2f);
                Path p=new Path();
                p.moveTo(3.5f,-6);
                p.lineTo(-2.5f,0);
                p.lineTo(3.5f,6);
                c.drawPath(p,paint);
            }
            c.restore();
        }
    }
}
