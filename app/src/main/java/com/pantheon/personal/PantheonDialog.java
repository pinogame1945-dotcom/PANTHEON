package com.pantheon.personal;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/** App-owned dialogs. All confirmations share spacing and destructive-action colors. */
final class PantheonDialog {
    private static final int DANGER=0xffa04c60;
    private static final class Sheet {
        final InboxUi ui;
        final Dialog dialog;
        final LinearLayout root,content,actions;
        Sheet(Activity a,String title) {
            ui=new InboxUi(a);
            dialog=new Dialog(a);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            root=ui.col();
            root.setPadding(ui.dp(20),ui.dp(18),ui.dp(20),ui.dp(18));
            root.setBackground(ui.shape(ui.base,22));
            ui.add(root,ui.text(title,20,InboxUi.WHITE,true));
            ui.space(root,12);
            ScrollView scroll=new ScrollView(a) {
                @Override protected void onMeasure(int width,int height) {
                    int max=(int)(a.getResources().getDisplayMetrics().heightPixels*.52f);
                    super.onMeasure(width,MeasureSpec.makeMeasureSpec(Math.min(max,MeasureSpec.getMode(height)==MeasureSpec.UNSPECIFIED?max:MeasureSpec.getSize(height)),MeasureSpec.AT_MOST));
                }
            };
            content=ui.col();
            scroll.addView(content);
            ui.add(root,scroll);
            ui.space(root,18);
            actions=ui.row();
            ui.add(root,actions);
        }
        void action(String label,boolean danger,Runnable callback) {
            TextView t=ui.button(label,callback);
            if(danger)t.setBackground(ui.shape(DANGER,14));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);
            if(actions.getChildCount()>0)p.leftMargin=ui.dp(10);
            actions.addView(t,p);
        }
        void show() {
            dialog.setContentView(root);
            Window win=dialog.getWindow();
            if(win!=null) {
                win.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
                win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                win.setDimAmount(.60f);
            }
            dialog.show();
            if(win!=null) {
                int width=Math.min(ui.a.getResources().getDisplayMetrics().widthPixels-ui.dp(32),ui.dp(420));
                win.setLayout(Math.max(ui.dp(200),width),-2);
            }
        }
        void message(String s) {
            if(s!=null&&!s.isEmpty())ui.add(content,ui.text(s,15,InboxUi.MUTED,false));
        }
    }
    static void confirm(Activity a,String title,String message,String cancel,String accept,Runnable yes) {
        Sheet s=new Sheet(a,title);
        s.message(message);
        s.action(cancel,false,s.dialog::dismiss);
        s.action(accept,true,()->{
            s.dialog.dismiss();
            yes.run();
        });
        s.show();
    }
    static void info(Activity a,String title,String message) {
        Sheet s=new Sheet(a,title);
        s.message(message);
        s.action("閉じる",false,s.dialog::dismiss);
        s.show();
    }
    static void infoAction(Activity a,String title,String message,String label,Runnable action) {
        Sheet s=new Sheet(a,title);
        s.message(message);
        s.action("閉じる",false,s.dialog::dismiss);
        s.action(label,false,()->{
            s.dialog.dismiss();
            action.run();
        });
        s.show();
    }
    static void choose(Activity a,String title,String[] labels,int selected,IntConsumer action) {
        Sheet s=new Sheet(a,title);
        for(int i=0;i<labels.length;i++) {
            final int index=i;
            TextView v=s.ui.button((i==selected?"✓  ":"")+labels[i],()->{
                s.dialog.dismiss();
                action.accept(index);
            });
            v.setGravity(Gravity.CENTER_VERTICAL);
            if(i==selected)v.setBackground(s.ui.shape(0x607b80db,14));
            s.ui.add(s.content,v);
            if(i+1<labels.length)s.ui.space(s.content,8);
        }
        s.action("閉じる",false,s.dialog::dismiss);
        s.show();
    }
    static void form(Activity a,String title,View fields,boolean secure,BooleanSupplier save) {
        InboxUi ui=new InboxUi(a);
        InboxUi.Page page=ui.page(title,null,null,secure);
        ui.add(page.content,fields);
        ui.space(page.content,16);
        LinearLayout row=ui.row();
        ui.weight(row,ui.button("取消",page::close));
        TextView submit=ui.button("保存",()->{
            if(save.getAsBoolean())page.close();
        });
        submit.setBackground(ui.shape(0x607b80db,14));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);
        p.leftMargin=ui.dp(10);
        row.addView(submit,p);
        ui.add(page.content,row);
    }
}
