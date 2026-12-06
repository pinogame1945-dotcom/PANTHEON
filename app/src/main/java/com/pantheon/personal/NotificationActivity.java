package com.pantheon.personal;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

public final class NotificationActivity extends Activity {
    private int base=0xff102c60,top=0xff4f5de7;
    private final int white=0xfff7f8ff,muted=0xffd2d9ec,accent=0xff9ed5ff;
    private NotificationStore store;
    private boolean chronological=false,unreadOnly=false,ongoingMode=false;
    private String pkg=null,appName="",query="";
    private int limit=100;
    private TextView count,countLabel,status,permission,byApp,byTime,empty,more;
    private LinearLayout tabs;
    private LinearLayout headerBar;
    private ListView list;
    private BaseAdapter adapter;
    private PopupWindow popup;
    private final ArrayList<Object> rows=new ArrayList<>();
    private final Handler main=new Handler(Looper.getMainLooper());
    private long seen=-1;
    private boolean lastAllowed,lastConnected;
    private final Runnable tick=new Runnable() {
        public void run() {
            if(isFinishing()||isDestroyed())return;
            if(popup==null&&(seen!=NotificationStore.revision.get()||lastAllowed!=PantheonNotificationListener.allowed(NotificationActivity.this)||lastConnected!=PantheonNotificationListener.connected()))reload();
            main.postDelayed(this,1500);
        }
    };
    private int dp(float n) {
        return Math.round(n*getResources().getDisplayMetrics().density);
    }
    private GradientDrawable shape(int color,int r) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }
    private TextView text(String s,float sp,int color,boolean bold) {
        TextView t=new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        return t;
    }
    private LinearLayout col() {
        LinearLayout x=new LinearLayout(this);
        x.setOrientation(LinearLayout.VERTICAL);
        return x;
    }
    private LinearLayout row() {
        LinearLayout x=new LinearLayout(this);
        x.setGravity(Gravity.CENTER_VERTICAL);
        return x;
    }
    private void add(LinearLayout p,View v,int h) {
        p.addView(v,new LinearLayout.LayoutParams(-1,h<0?h:dp(h)));
    }
    private void gap(LinearLayout p,int h) {
        add(p,new View(this),h);
    }
    private void press(View v,int color,int r,Runnable action) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28ffffff),shape(color,r),shape(0xffffffff,r)));
        v.setOnClickListener(w->action.run());
        v.setFocusable(true);
    }
    private void feedback(String s) {
        PantheonFeedback.show(getWindow(),s,white,base==0xff343054?0xff50436d:0xff253e6d);
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        if(getIntent().getBooleanExtra("dawn",false)) {
            base=0xff343054;
            top=0xff7b80c8;
        }
        store=NotificationStore.get(this);
        if(b!=null) {
            pkg=b.getString("pkg");
            appName=b.getString("app","");
            query=b.getString("query","");
            chronological=b.getBoolean("chrono");
            unreadOnly=b.getBoolean("unread");
            ongoingMode=b.getBoolean("ongoing");
        }
        build();
    }
    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putString("pkg",pkg);
        b.putString("app",appName);
        b.putString("query",query);
        b.putBoolean("chrono",chronological);
        b.putBoolean("unread",unreadOnly);
        b.putBoolean("ongoing",ongoingMode);
    }
    @Override protected void onResume() {
        super.onResume();
        try {
            store.prune(false);
        } catch(RuntimeException error) {
            Diagnostics.record(this,"notification_retention",error);
        }
        reload();
        main.removeCallbacks(tick);
        main.postDelayed(tick,1500);
    }
    @Override protected void onPause() {
        main.removeCallbacks(tick);
        super.onPause();
    }
    @Override protected void onDestroy() {
        main.removeCallbacks(tick);
        if(popup!=null)popup.dismiss();
        super.onDestroy();
    }
    @Override public void onBackPressed() {
        if(ongoingMode) {
            ongoingMode=false;
            updateHeader();
            reload();
            list.setSelection(0);
        } else if(pkg!=null) {
            pkg=null;
            appName="";
            limit=100;
            updateHeader();
            reload();
            list.setSelection(0);
        } else super.onBackPressed();
    }
    private void updateHeader() {
        headerBar.removeAllViews();
        add(headerBar,PantheonHeader.create(this,ongoingMode?"常駐通知":pkg==null?"通知管理":appName,white,this::onBackPressed,"⋮",this::mainMenu),48);
    }
    private void build() {
        getWindow().setStatusBarColor(top);
        getWindow().setNavigationBarColor(base);
        getWindow().getDecorView().setSystemUiVisibility(0);
        LinearLayout root=col();
        root.setBackgroundColor(base);
        root.setFocusableInTouchMode(true);
        setContentView(root);
        LinearLayout header=col();
        header.setPadding(dp(24),dp(16),dp(24),dp(18));
        header.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{
            top,base
        }));
        add(root,header,-2);
        headerBar=col();
        add(header,headerBar,-2);
        updateHeader();
        gap(header,12);
        count=text("0 件",43,white,false);
        add(header,count,-2);
        gap(header,6);
        countLabel=text("未確認の通知",14,muted,false);
        add(header,countLabel,-2);
        LinearLayout controls=col();
        controls.setPadding(dp(16),0,dp(16),dp(10));
        add(root,controls,-2);
        status=text("",12,muted,false);
        add(controls,status,-2);
        gap(controls,8);
        permission=text("通知へのアクセスを許可  ›",15,white,true);
        permission.setGravity(Gravity.CENTER);
        add(controls,permission,48);
        press(permission,0x28ffffff,18,this::settings);
        gap(controls,8);
        EditText search=new EditText(this);
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setTextColor(white);
        search.setHintTextColor(muted);
        search.setHint("通知を検索");
        search.setPadding(dp(18),0,dp(18),0);
        search.setBackground(shape(0x25000000,18));
        search.setText(query);
        add(controls,search,48);
        gap(controls,10);
        tabs=row();
        byApp=text("アプリ別",14,white,true);
        byTime=text("時系列",14,white,true);
        for(TextView v:new TextView[]{
            byApp,byTime
        }) {
            v.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(40),1);
            if(v==byTime)p.leftMargin=dp(8);
            tabs.addView(v,p);
        }
        add(controls,tabs,40);
        FrameLayout area=new FrameLayout(this);
        root.addView(area,new LinearLayout.LayoutParams(-1,0,1));
        list=new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setCacheColorHint(0);
        list.setPadding(dp(16),dp(2),dp(16),dp(12));
        list.setClipToPadding(false);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        area.addView(list,new FrameLayout.LayoutParams(-1,-1));
        empty=text("通知がありません。",14,muted,false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(24),0,dp(24),0);
        area.addView(empty,new FrameLayout.LayoutParams(-1,-1));
        list.setEmptyView(empty);
        more=text("さらに表示",14,white,true);
        more.setGravity(Gravity.CENTER);
        more.setPadding(0,dp(14),0,dp(14));
        more.setOnClickListener(v->{
            limit+=100;
            reload();
        });
        list.addFooterView(more,null,true);
        adapter=new BaseAdapter() {
            public int getCount() {
                return rows.size();
            }
            public Object getItem(int i) {
                return rows.get(i);
            }
            public long getItemId(int i) {
                return i;
            }
            public View getView(int i,View recycled,ViewGroup parent) {
                Object item=rows.get(i);
                return item instanceof NotificationStore.Group?groupView((NotificationStore.Group)item):entryView((NotificationStore.Entry)item);
            }
        };
        list.setAdapter(adapter);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int a,int c,int f) {}
            public void onTextChanged(CharSequence s,int a,int b,int c) {
                query=s.toString();
                limit=100;
                reload();
                list.setSelection(0);
            }
            public void afterTextChanged(Editable e) {}
        });
        root.requestFocus();
        reload();
    }
    private void settings() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        } catch(RuntimeException e) {
            feedback("設定を開けませんでした");
        }
    }
    private void reload() {
        if(adapter==null)return;
        seen=NotificationStore.revision.get();
        lastAllowed=PantheonNotificationListener.allowed(this);
        lastConnected=PantheonNotificationListener.connected();
        status.setText((!lastAllowed?"通知アクセス：未許可":lastConnected?"通知アクセス：取得中":"通知アクセス：接続待ち")+(unreadOnly?"  ·  未確認のみ":""));
        permission.setVisibility(lastAllowed?View.GONE:View.VISIBLE);
        tabs.setVisibility(ongoingMode?View.GONE:View.VISIBLE);
        countLabel.setText(ongoingMode?"現在の常駐通知":"未確認の通知");
        count.setText((ongoingMode?PantheonNotificationListener.ongoingList().size():store.unread(pkg))+" 件");
        press(byApp,!chronological?0x30ffffff:0x14000000,16,()->{
            chronological=false;
            pkg=null;
            appName="";
            limit=100;
            updateHeader();
            reload();
            list.setSelection(0);
        });
        press(byTime,chronological?0x30ffffff:0x14000000,16,()->{
            chronological=true;
            pkg=null;
            appName="";
            limit=100;
            updateHeader();
            reload();
            list.setSelection(0);
        });
        boolean groups=!ongoingMode&&pkg==null&&!chronological;
        rows.clear();
        if(ongoingMode) {
            String q=query.toLowerCase(Locale.ROOT);
            for(NotificationStore.Entry e:PantheonNotificationListener.ongoingList())if((e.app+"\n"+e.title+"\n"+e.body+"\n"+e.details).toLowerCase(Locale.ROOT).contains(q))rows.add(e);
        } else if(groups)rows.addAll(store.groups(query,unreadOnly));
        else rows.addAll(store.list(pkg,query,unreadOnly,limit));
        more.setVisibility(!ongoingMode&&!groups&&rows.size()>=limit?View.VISIBLE:View.GONE);
        empty.setText(!query.isEmpty()?"一致する通知がありません。":!lastAllowed?"通知アクセスを許可すると、通知を記録できます。":ongoingMode?(lastConnected?"常駐通知はありません。":"通知アクセスの接続を確認してください。"):unreadOnly?"未確認の通知はありません。":"通知がありません。");
        adapter.notifyDataSetChanged();
        empty.setVisibility(rows.isEmpty()?View.VISIBLE:View.GONE);
        list.setVisibility(rows.isEmpty()?View.GONE:View.VISIBLE);
    }
    private String time(long t) {
        return new SimpleDateFormat("MM/dd HH:mm",Locale.JAPAN).format(new Date(t));
    }
    private View icon(String pkg,String app) {
        ImageView i=new ImageView(this);
        try {
            i.setImageDrawable(getPackageManager().getApplicationIcon(pkg));
            i.setScaleType(ImageView.ScaleType.FIT_CENTER);
            i.setContentDescription(app);
            return i;
        } catch(Exception e) {
            TextView t=text(app.isEmpty()?"?":app.substring(0,app.offsetByCodePoints(0,1)),20,accent,true);
            t.setGravity(Gravity.CENTER);
            t.setBackground(shape(0x18ffffff,14));
            return t;
        }
    }
    private LinearLayout outer() {
        LinearLayout p=col();
        p.setPadding(0,0,0,dp(10));
        return p;
    }
    private View groupView(NotificationStore.Group g) {
        LinearLayout p=outer(),c=row();
        c.setPadding(dp(16),dp(16),dp(16),dp(16));
        add(p,c,-2);
        c.addView(icon(g.pkg,g.app),new LinearLayout.LayoutParams(dp(44),dp(44)));
        LinearLayout words=col();
        words.setPadding(dp(14),0,dp(8),0);
        TextView title=text(g.app,17,white,true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        add(words,title,-2);
        gap(words,6);
        add(words,text(g.total+"件  ·  "+time(g.latest),12,muted,false),-2);
        c.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        if(g.unread>0) {
            TextView badge=text(g.unread+"件",13,accent,true);
            badge.setPadding(dp(10),dp(7),dp(10),dp(7));
            badge.setBackground(shape(0x25ffffff,16));
            c.addView(badge);
        }
        TextView arrow=text("›",25,muted,false);
        arrow.setPadding(dp(8),0,0,0);
        c.addView(arrow);
        press(c,0x25000000,24,()->{
            pkg=g.pkg;
            appName=g.app;
            limit=100;
            updateHeader();
            reload();
            list.setSelection(0);
        });
        return p;
    }
    private View entryView(NotificationStore.Entry e) {
        LinearLayout p=outer(),c=col();
        c.setPadding(dp(16),dp(12),dp(12),dp(14));
        add(p,c,-2);
        LinearLayout r=row();
        r.addView(icon(e.pkg,e.app),new LinearLayout.LayoutParams(dp(30),dp(30)));
        LinearLayout meta=col();
        meta.setPadding(dp(10),0,0,0);
        add(meta,text(e.app,13,white,true),-2);
        gap(meta,4);
        add(meta,text((e.id<0?"常駐  ·  ":e.unread?"未確認  ·  ":"")+time(e.time),11,e.unread?accent:muted,false),-2);
        r.addView(meta,new LinearLayout.LayoutParams(0,-2,1));
        TextView m=text("⋮",24,white,true);
        m.setGravity(Gravity.CENTER);
        r.addView(m,new LinearLayout.LayoutParams(dp(44),dp(40)));
        press(m,0x14000000,20,()->entryMenu(m,e));
        m.setContentDescription("通知の操作");
        add(c,r,40);
        gap(c,10);
        if(!e.title.isEmpty()) {
            TextView title=text(e.title,16,white,true);
            title.setMaxLines(1);
            title.setEllipsize(TextUtils.TruncateAt.END);
            add(c,title,-2);
            gap(c,5);
        }
        if(!e.body.isEmpty()) {
            TextView body=text(e.body,14,muted,false);
            body.setMaxLines(2);
            body.setEllipsize(TextUtils.TruncateAt.END);
            add(c,body,-2);
        }
        press(c,0x25000000,24,()->detail(e));
        return p;
    }
    private void menu(View anchor,String[] names,String[] icons,java.util.function.IntConsumer action) {
        if(popup!=null)popup.dismiss();
        popup=PantheonMenu.show(anchor,base==0xff343054?0xff50436d:0xff253e6d,white,names,icons,action);
        popup.setOnDismissListener(()->popup=null);
    }
    private void mainMenu(View a) {
        if(ongoingMode) {
            menu(a,new String[]{
                "通知アクセス設定","診断情報"
            },new String[]{
                "external","info"
            },j->{
                if(j==0)settings();
                else Diagnostics.show(this);
            });
            return;
        }
        menu(a,new String[]{
            "常駐通知",unreadOnly?"すべて表示":"未確認のみ表示","すべて確認済みにする","通知アクセス設定","履歴の保存期間","診断情報"
        },new String[]{
            "info","info","check","external","edit","info"
        },j->{
            if(j==0) {
                ongoingMode=true;
                updateHeader();
                reload();
                list.setSelection(0);
            }
            else if(j==1) {
                unreadOnly=!unreadOnly;
                reload();
            }
            else if(j==2) {
                store.markAll(pkg);
                reload();
            }
            else if(j==3)settings();
            else if(j==4)retentionSettings();
            else Diagnostics.show(this);
        });
    }
    private void retentionSettings() {
        int[] values={
            0,7,30,90,365
        };
        String[] labels={
            "無期限（現在の履歴を保持）","7日","30日","90日","365日"
        };
        int selected=0;
        for(int j=0;j<values.length;j++)if(values[j]==store.retentionDays())selected=j;
        PantheonDialog.choose(this,"通知履歴の保存期間",labels,selected,index->{
            Runnable save=()->{
                try {
                    store.setRetention(values[index]);
                    reload();
                    feedback("保存期間を設定しました");
                } catch(RuntimeException e) {
                    Diagnostics.record(this,"notification_retention",e);
                    feedback("保存期間の設定・整理に失敗しました");
                }
            };
            if(values[index]==0)save.run();
            else PantheonDialog.confirm(this,"保存期間を変更","指定期間より古い通知履歴を削除します。削除した履歴は復元できません。","取消","変更",save);
        });
    }
    private void entryMenu(View a,NotificationStore.Entry e) {
        if(e.id<0) {
            menu(a,new String[]{
                "全文を表示","アプリを開く"
            },new String[]{
                "info","external"
            },i->{
                if(i==0)detail(e);
                else openApp(e.pkg);
            });
            return;
        }
        menu(a,new String[]{
            e.unread?"確認済みにする":"未確認に戻す","アプリを開く","通知バーから消去","履歴を削除"
        },new String[]{
            "check","external","trash","trash"
        },i->{
            switch(i) {
                case 0:store.mark(e.id,!e.unread);
                reload();
                break;
                case 1:openApp(e.pkg);
                break;
                case 2:feedback(PantheonNotificationListener.dismiss(e.key,e.sourceTime)?"消去を要求しました":"現在の通知バーにはないか、消去できません");
                break;
                case 3:PantheonDialog.confirm(this,"履歴を削除","通知バーの通知は消しません。","取消","削除",()->{
                    store.delete(e.id);
                    reload();
                });
                break;
            }
        });
    }
    private void openApp(String pkg) {
        try {
            Intent i=getPackageManager().getLaunchIntentForPackage(pkg);
            if(i!=null) {
                startActivity(i);
                return;
            }
        } catch(RuntimeException ignored) {}
        feedback("アプリを開けませんでした");
    }
    private void detail(NotificationStore.Entry e) {
        NotificationStore.Entry full=e.id<0?e:store.read(e.id);
        if(full==null)return;
        if(e.id>=0) {
            store.mark(e.id,false);
            reload();
        }
        Dialog d=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
        LinearLayout root=col();
        root.setBackgroundColor(base);
        LinearLayout bar=PantheonHeader.create(this,full.app,white,d::dismiss,"開く",v->openApp(full.pkg));
        bar.setPadding(dp(16),0,dp(16),0);
        add(root,bar,56);
        ScrollView sc=new ScrollView(this);
        root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout content=col();
        content.setPadding(dp(24),dp(20),dp(24),dp(24));
        sc.addView(content);
        add(content,text(time(full.time),13,muted,false),-2);
        gap(content,16);
        if(!full.title.isEmpty()) {
            add(content,text(full.title,22,white,true),-2);
            gap(content,14);
        }
        TextView body=text(full.body,16,white,false);
        body.setTextIsSelectable(true);
        add(content,body,-2);
        if(!full.details.isEmpty()) {
            gap(content,20);
            TextView extra=text("追加データを見る  ›",14,muted,true);
            extra.setGravity(Gravity.CENTER_VERTICAL);
            add(content,extra,48);
            TextView raw=text(full.details,12,muted,false);
            raw.setTextIsSelectable(true);
            raw.setVisibility(View.GONE);
            add(content,raw,-2);
            press(extra,0x14000000,14,()->{
                boolean show=raw.getVisibility()!=View.VISIBLE;
                raw.setVisibility(show?View.VISIBLE:View.GONE);
                extra.setText(show?"追加データを閉じる":"追加データを見る  ›");
            });
        }
        d.setContentView(root);
        d.show();
        if(d.getWindow()!=null) {
            d.getWindow().setStatusBarColor(top);
            d.getWindow().setNavigationBarColor(base);
            d.getWindow().setLayout(-1,-1);
        }
    }
}
