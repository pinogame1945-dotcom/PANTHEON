package com.pantheon.personal;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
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
    private static int dp(Context c,float n) {
        return Math.round(n*c.getResources().getDisplayMetrics().density);
    }
    private static GradientDrawable shape(int color,int radius) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }
    static PopupWindow show(View anchor,int background,int foreground,String[] labels,String[] icons,IntConsumer onSelect) {
        Context c=anchor.getContext();
        Rect visible=new Rect();
        anchor.getWindowVisibleDisplayFrame(visible);
        int margin=dp(c,12), width=Math.min(dp(c,280),Math.max(dp(c,120),visible.width()-2*margin));
        int[] pos=new int[2];
        anchor.getLocationOnScreen(pos);
        int below=visible.bottom-(pos[1]+anchor.getHeight())-margin,above=pos[1]-visible.top-margin;
        int desired=dp(c,12+48*labels.length),height=Math.min(desired,Math.max(dp(c,60),Math.max(below,above)));
        ScrollView sc=new ScrollView(c);
        sc.setVerticalScrollBarEnabled(false);
        sc.setBackground(shape(background,dp(c,20)));
        sc.setClipToOutline(true);
        LinearLayout list=new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(c,6),dp(c,6),dp(c,6),dp(c,6));
        sc.addView(list,new ScrollView.LayoutParams(-1,-2));
        PopupWindow popup=new PopupWindow(sc,width,height,true);
        popup.setBackgroundDrawable(shape(background,dp(c,20)));
        popup.setElevation(dp(c,10));
        popup.setOutsideTouchable(true);
        popup.setClippingEnabled(true);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        for(int i=0;i<labels.length;i++) {
            final int index=i;
            LinearLayout row=new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(c,12),0,dp(c,12),0);
            list.addView(row,new LinearLayout.LayoutParams(-1,dp(c,48)));
            if(icons!=null&&i<icons.length) {
                View icon=new LineIcon(c,icons[i],foreground);
                row.addView(icon,new LinearLayout.LayoutParams(dp(c,32),-1));
            }
            TextView label=new TextView(c);
            label.setText(labels[i]);
            label.setTextSize(15);
            label.setTextColor(foreground);
            label.setGravity(Gravity.CENTER_VERTICAL);
            label.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
            row.addView(label,new LinearLayout.LayoutParams(0,-1,1));
            row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30ffffff),shape(Color.TRANSPARENT,dp(c,12)),shape(Color.WHITE,dp(c,12))));
            row.setFocusable(true);
            row.setOnClickListener(v->{
                popup.dismiss();
                onSelect.accept(index);
            });
        }
        int x=Math.max(visible.left+margin,Math.min(pos[0]+anchor.getWidth()-width,visible.right-margin-width));
        int y=below>=height?pos[1]+anchor.getHeight()+dp(c,4):Math.max(visible.top+margin,pos[1]-height-dp(c,4));
        popup.showAtLocation(anchor.getRootView(),Gravity.TOP|Gravity.LEFT,x,y);
        return popup;
    }
    /** 24-unit monochrome strokes, never platform emoji glyphs. */
    private static final class LineIcon extends View {
        final String kind;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        LineIcon(Context c,String kind,int color) {
            super(c);
            this.kind=kind;
            p.setColor(color);
            p.setStrokeWidth(1.65f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }
        private void line(Canvas c,float x,float y,float x2,float y2) {
            c.drawLine(x,y,x2,y2,p);
        }
        private void path(Canvas c,float... xy) {
            Path a=new Path();
            a.moveTo(xy[0],xy[1]);
            for(int i=2;i<xy.length;i+=2)a.lineTo(xy[i],xy[i+1]);
            c.drawPath(a,p);
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float size=Math.min(dp(getContext(),22),Math.min(getWidth(),getHeight()));
            c.save();
            c.translate((getWidth()-size)/2,(getHeight()-size)/2);
            c.scale(size/24,size/24);
            switch(kind) {
                case "refresh":c.drawArc(new RectF(4,4,20,20),-45,305,false,p);
                path(c,20,3,20,9,14,9);
                break;
                case "wind":path(c,3,8,14,8);
                c.drawArc(new RectF(12,4,19,8),180,180,false,p);
                line(c,3,12,21,12);
                path(c,3,16,13,16);
                c.drawArc(new RectF(11,16,18,20),0,180,false,p);
                break;
                case "rain":{
                    Path q=new Path();
                    q.moveTo(12,3);
                    q.cubicTo(10,7,5,12,5,15);
                    q.cubicTo(5,24,19,24,19,15);
                    q.cubicTo(19,12,14,7,12,3);
                    q.close();
                    c.drawPath(q,p);
                    break;
                }
                case "sun":c.drawCircle(12,12,4.4f,p);
                for(int i=0;i<8;i++) {
                    double a=i*Math.PI/4;
                    line(c,12+(float)Math.cos(a)*7,12+(float)Math.sin(a)*7,12+(float)Math.cos(a)*10,12+(float)Math.sin(a)*10);
                }
                break;
                case "moon":{
                    Path q=new Path();
                    q.moveTo(16,3);
                    q.cubicTo(2,0,0,21,14,21);
                    q.cubicTo(17,21,20,19,21,16);
                    q.cubicTo(12,19,7,9,16,3);
                    c.drawPath(q,p);
                    break;
                }
                case "air":c.drawCircle(12,12,9,p);
                c.drawCircle(12,12,4,p);
                break;
                case "warning":path(c,12,3,22,20,2,20,12,3);
                line(c,12,9,12,14);
                c.drawCircle(12,17,0.6f,p);
                break;
                case "external":path(c,13,4,20,4,20,11);
                line(c,20,4,10,14);
                path(c,9,5,4,5,4,20,19,20,19,15);
                break;
                case "fullscreen":path(c,4,9,4,4,9,4);
                path(c,15,4,20,4,20,9);
                path(c,20,15,20,20,15,20);
                path(c,9,20,4,20,4,15);
                break;
                case "copy":c.drawRoundRect(8,7,20,21,2,2,p);
                path(c,15,4,4,4,4,17);
                break;
                case "check":path(c,4,12,9,17,20,6);
                break;
                case "plus":line(c,12,4,12,20);
                line(c,4,12,20,12);
                break;
                case "edit":path(c,4,16,16,4,20,8,8,20,4,20,4,16);
                line(c,14,6,18,10);
                break;
                case "pin":path(c,8,4,16,4,15,10,19,14,19,16,5,16,5,14,9,10,8,4);
                line(c,12,16,12,22);
                break;
                case "trash":line(c,3,6,21,6);
                path(c,6,6,7,21,17,21,18,6);
                path(c,9,6,9,3,15,3,15,6);
                line(c,10,10,10,17);
                line(c,14,10,14,17);
                break;
                default:c.drawCircle(12,12,9,p);
                line(c,12,11,12,17);
                c.drawCircle(12,7,0.6f,p);
                break;
            }
            c.restore();
        }
    }
}
