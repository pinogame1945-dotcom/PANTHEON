package com.pantheon.personal;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.function.IntConsumer;

/** Shared anchored menu, independent of the weather module. */
final class PantheonMenu {
    private static int dp(Context c,float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    private static GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;}
    static PopupWindow show(View anchor,int background,int foreground,String[] labels,String[] icons,IntConsumer onSelect){
        Context c=anchor.getContext();Rect visible=new Rect();anchor.getWindowVisibleDisplayFrame(visible);
        int margin=dp(c,12), width=Math.min(dp(c,280),Math.max(dp(c,120),visible.width()-2*margin));
        int[] pos=new int[2];anchor.getLocationOnScreen(pos);
        int below=visible.bottom-(pos[1]+anchor.getHeight())-margin,above=pos[1]-visible.top-margin;
        int desired=dp(c,12+48*labels.length),height=Math.min(desired,Math.max(dp(c,60),Math.max(below,above)));
        ScrollView sc=new ScrollView(c);sc.setVerticalScrollBarEnabled(false);
        sc.setBackground(shape(background,dp(c,20)));sc.setClipToOutline(true);
        LinearLayout list=new LinearLayout(c);list.setOrientation(LinearLayout.VERTICAL);list.setPadding(dp(c,6),dp(c,6),dp(c,6),dp(c,6));sc.addView(list,new ScrollView.LayoutParams(-1,-2));
        PopupWindow popup=new PopupWindow(sc,width,height,true);popup.setBackgroundDrawable(shape(background,dp(c,20)));popup.setElevation(dp(c,10));popup.setOutsideTouchable(true);popup.setClippingEnabled(true);popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        for(int i=0;i<labels.length;i++){
            final int index=i;LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(c,12),0,dp(c,12),0);list.addView(row,new LinearLayout.LayoutParams(-1,dp(c,48)));
            if(icons!=null&&i<icons.length){TextView icon=new TextView(c);icon.setText(icons[i]);icon.setTextSize(19);icon.setTextColor(foreground);icon.setGravity(Gravity.CENTER);row.addView(icon,new LinearLayout.LayoutParams(dp(c,28),-1));}
            TextView label=new TextView(c);label.setText(labels[i]);label.setTextSize(15);label.setTextColor(foreground);label.setGravity(Gravity.CENTER_VERTICAL);label.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));row.addView(label,new LinearLayout.LayoutParams(0,-1,1));
            row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30ffffff),shape(Color.TRANSPARENT,dp(c,12)),shape(Color.WHITE,dp(c,12))));row.setFocusable(true);row.setOnClickListener(v->{popup.dismiss();onSelect.accept(index);});
        }
        int x=Math.max(visible.left+margin,Math.min(pos[0]+anchor.getWidth()-width,visible.right-margin-width));
        int y=below>=height?pos[1]+anchor.getHeight()+dp(c,4):Math.max(visible.top+margin,pos[1]-height-dp(c,4));
        popup.showAtLocation(anchor.getRootView(),Gravity.TOP|Gravity.LEFT,x,y);
        return popup;
    }
}
