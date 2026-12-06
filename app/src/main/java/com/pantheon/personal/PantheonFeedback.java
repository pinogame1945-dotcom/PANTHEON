package com.pantheon.personal;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.WeakHashMap;
import java.lang.ref.WeakReference;

/** A short non-queued in-app status banner. */
final class PantheonFeedback {
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static final WeakHashMap<FrameLayout,WeakReference<TextView>> active=new WeakHashMap<>();
    static void show(Window window,String text,int color,int background) {
        if(window==null)return;
        View decor=window.getDecorView();
        if(!(decor instanceof FrameLayout))return;
        FrameLayout host=(FrameLayout)decor;
        Context c=host.getContext();
        WeakReference<TextView> old=active.get(host);
        if(old!=null&&old.get()!=null)host.removeView(old.get());
        TextView label=new TextView(c);
        label.setText(text);
        label.setTextColor(color);
        label.setTextSize(14);
        label.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
        label.setGravity(Gravity.CENTER);
        label.setPadding(PantheonHeader.dp(c,20),PantheonHeader.dp(c,10),PantheonHeader.dp(c,20),PantheonHeader.dp(c,10));
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(background);
        bg.setCornerRadius(PantheonHeader.dp(c,18));
        label.setBackground(bg);
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        p.bottomMargin=PantheonHeader.dp(c,56);
        host.addView(label,p);
        label.setElevation(PantheonHeader.dp(c,8));
        active.put(host,new WeakReference<>(label));
        main.postDelayed(()->{
            if(label.getParent()==host)host.removeView(label);
            WeakReference<TextView> current=active.get(host);
            if(current!=null&&current.get()==label)active.remove(host);
        },700);
    }
}
