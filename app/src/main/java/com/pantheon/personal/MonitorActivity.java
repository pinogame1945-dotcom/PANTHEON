package com.pantheon.personal;

import android.app.Activity;
import android.app.AppOpsManager;
import android.app.usage.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

public final class MonitorActivity extends Activity {
    private int base=0xff102c60,top=0xff4f5de7;
    private final int white=0xfff7f8ff,muted=0xffd2d9ec,accent=0xffa2d5ff;
    private boolean apps=false;
    private int period=0;
    private final int[] days={
        1,7,30,365
    };
    private final String[] periods={
        "今日","7日","30日","1年"
    };
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private LinearLayout body,header,tabRow;
    private TextView deviceTab,appTab;
    private ScrollView scroll;
    private boolean resumed=false,busy=false;
    private int generation=0;
    private long prevRx=-1,prevTx=-1,prevElapsed=-1;
    private PopupWindow popup;
    private final Runnable tick=new Runnable() {
        public void run() {
            if(!resumed)return;
            if(!apps&&popup==null)refresh();
            main.postDelayed(this,5000);
        }
    };
    private int dp(float n) {
        return Math.round(n*getResources().getDisplayMetrics().density);
    }
    private GradientDrawable shape(int c,int r) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(c);
        g.setCornerRadius(dp(r));
        return g;
    }
    private TextView text(String s,float size,int color,boolean bold) {
        TextView t=new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setIncludeFontPadding(false);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        return t;
    }
    private LinearLayout col() {
        LinearLayout p=new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        return p;
    }
    private LinearLayout row() {
        LinearLayout p=new LinearLayout(this);
        p.setGravity(Gravity.CENTER_VERTICAL);
        return p;
    }
    private void add(LinearLayout p,View v,int h) {
        p.addView(v,new LinearLayout.LayoutParams(-1,h<0?h:dp(h)));
    }
    private void gap(LinearLayout p,int h) {
        add(p,new View(this),h);
    }
    private void press(View v,int c,int r,Runnable a) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28ffffff),shape(c,r),shape(0xffffffff,r)));
        v.setOnClickListener(w->a.run());
        v.setFocusable(true);
    }
    private LinearLayout card() {
        LinearLayout c=col();
        c.setPadding(dp(18),dp(16),dp(18),dp(16));
        c.setBackground(shape(0x25000000,24));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.bottomMargin=dp(12);
        body.addView(c,p);
        return c;
    }
    private void heading(LinearLayout c,String name,String subtitle) {
        add(c,text(name,21,white,true),-2);
        if(!subtitle.isEmpty()) {
            gap(c,5);
            add(c,text(subtitle,12,muted,false),-2);
        }
        gap(c,14);
    }
    private void pair(LinearLayout p,String title,String value) {
        LinearLayout r=row();
        TextView label=text(title,14,muted,false);
        r.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        TextView v=text(value,16,white,true);
        v.setGravity(Gravity.RIGHT);
        r.addView(v,new LinearLayout.LayoutParams(-2,-2));
        add(p,r,-2);
        gap(p,11);
    }
    private void progress(LinearLayout c,long used,long total) {
        if(used<0||total<=0)return;
        View track=new View(this) {
            Paint p=new Paint(3);
            protected void onDraw(Canvas cv) {
                float h=getHeight(),w=getWidth();
                p.setColor(0x35ffffff);
                cv.drawRoundRect(0,0,w,h,h/2,h/2,p);
                p.setColor(accent);
                cv.drawRoundRect(0,0,w*Math.max(0,Math.min(1,(float)used/total)),h,h/2,h/2,p);
            }
        };
        add(c,track,7);
        gap(c,12);
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        if(getIntent().getBooleanExtra("dawn",false)) {
            base=0xff343054;
            top=0xff7b80c8;
        }
        if(b!=null) {
            apps=b.getBoolean("apps");
            period=b.getInt("period");
        }
        build();
    }
    @Override protected void onSaveInstanceState(Bundle b) {
        b.putBoolean("apps",apps);
        b.putInt("period",period);
        super.onSaveInstanceState(b);
    }
    @Override protected void onResume() {
        super.onResume();
        resumed=true;
        refresh();
        main.removeCallbacks(tick);
        main.postDelayed(tick,5000);
    }
    @Override protected void onPause() {
        resumed=false;
        generation++;
        busy=false;
        main.removeCallbacks(tick);
        super.onPause();
    }
    @Override protected void onDestroy() {
        worker.shutdownNow();
        if(popup!=null)popup.dismiss();
        super.onDestroy();
    }
    private void build() {
        getWindow().setStatusBarColor(top);
        getWindow().setNavigationBarColor(base);
        getWindow().getDecorView().setSystemUiVisibility(0);
        LinearLayout root=col();
        root.setBackgroundColor(base);
        setContentView(root);
        header=col();
        header.setPadding(dp(24),dp(16),dp(24),dp(14));
        header.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{
            top,base
        }));
        add(root,header,-2);
        add(header,PantheonHeader.create(this,"システム分析",white,this::finish,"⋮",this::menu),48);
        tabRow=row();
        tabRow.setPadding(dp(16),0,dp(16),dp(12));
        deviceTab=text("端末分析",14,white,true);
        appTab=text("アプリ分析",14,white,true);
        for(TextView t:new TextView[]{
            deviceTab,appTab
        }) {
            t.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(42),1);
            if(t==appTab)p.leftMargin=dp(8);
            tabRow.addView(t,p);
        }
        add(root,tabRow,-2);
        scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=col();
        body.setPadding(dp(16),0,dp(16),dp(18));
        scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        tabs();
    }
    private void tabs() {
        press(deviceTab,!apps?0x30ffffff:0x14000000,16,()->switchTab(false));
        press(appTab,apps?0x30ffffff:0x14000000,16,()->switchTab(true));
    }
    private void switchTab(boolean next) {
        if(apps==next)return;
        apps=next;
        generation++;
        busy=false;
        body.removeAllViews();
        scroll.scrollTo(0,0);
        tabs();
        refresh();
    }
    private void menu(View a) {
        if(popup!=null)popup.dismiss();
        boolean enabled=DeviceMonitor.enabled(this);
        popup=PantheonMenu.show(a,base==0xff343054?0xff50436d:0xff253e6d,white,new String[]{
            "更新",enabled?"定期記録を停止":"定期記録を開始","アプリ利用アクセス設定"
        },new String[]{
            "refresh","info","external"
        },i->{
            if(i==0)refresh();
            else if(i==1) {
                DeviceMonitor.schedule(this,!enabled);
                refresh();
            } else usageSettings();
        });
        popup.setOnDismissListener(()->popup=null);
    }
    private void refresh() {
        if(!resumed||busy||isDestroyed())return;
        busy=true;
        final int token=++generation;
        final boolean app=apps;
        final int range=period;
        if(body.getChildCount()==0) {
            LinearLayout c=card();
            add(c,text("取得中…",15,muted,false),-2);
        }
        worker.execute(()->{
            try {
                if(app) {
                    boolean permitted=usageAllowed();
                    UsageResult result=permitted?usage(range):null;
                    main.post(()->{
                        if(token!=generation||!resumed)return;
                        busy=false;
                        showApps(permitted,result);
                    });
                }
                else {
                    DeviceMonitor.Sample s=DeviceMonitor.read(this);
                    DeviceMonitor db=DeviceMonitor.get(this);
                    db.record(s);
                    ArrayList<DeviceMonitor.Sample> history=db.recent(s.time-86400000L);
                    main.post(()->{
                        if(token!=generation||!resumed)return;
                        busy=false;
                        showDevice(s,history);
                    });
                }
            } catch(RuntimeException e) {
                main.post(()->{
                    if(token!=generation||!resumed)return;
                    busy=false;
                    body.removeAllViews();
                    LinearLayout c=card();
                    heading(c,"取得できませんでした","再度更新してください");
                });
            }
        });
    }
    private String bytes(long n) {
        if(n<0)return "取得不可";
        if(n<1024)return n+" B";
        String[] unit={
            "KB","MB","GB","TB"
        };
        double d=n/1024.0;
        int i=0;
        while(d>=1024&&i<unit.length-1) {
            d/=1024;
            i++;
        }
        return String.format(Locale.JAPAN,"%.1f %s",d,unit[i]);
    }
    private String duration(long ms) {
        if(ms<0)return "取得不可";
        long m=ms/60000,h=m/60;
        return h>0?h+"時間"+m%60+"分":m+"分";
    }
    private String temp(int n) {
        return n==Integer.MIN_VALUE?"取得不可":String.format(Locale.JAPAN,"%.1f °C",n/10f);
    }
    private String thermal(int n) {
        switch(n) {
            case 0:return "正常";
            case 1:return "軽度";
            case 2:return "中度";
            case 3:return "重度";
            case 4:return "危険";
            case 5:return "緊急";
            case 6:return "停止レベル";
            default:return "取得不可";
        }
    }
    private String charge(DeviceMonitor.Sample s) {
        if(s.status==BatteryManager.BATTERY_STATUS_FULL)return "満充電";
        if(s.status==BatteryManager.BATTERY_STATUS_CHARGING)return "充電中";
        if(s.plugged>0)return "接続中";
        if(s.plugged==0)return "非充電";
        return "取得不可";
    }
    private void showDevice(DeviceMonitor.Sample s,ArrayList<DeviceMonitor.Sample> history) {
        int y=scroll.getScrollY();
        body.removeAllViews();
        LinearLayout b=card();
        heading(b,"バッテリー",charge(s));
        add(b,text(s.battery<0?"—":s.battery+"%",46,white,false),-2);
        gap(b,10);
        progress(b,s.battery,100);
        pair(b,"温度",temp(s.temp));
        pair(b,"電圧",s.mv<0?"取得不可":String.format(Locale.JAPAN,"%.3f V",s.mv/1000.0));
        pair(b,"瞬間電流",s.current==Integer.MIN_VALUE?"取得不可":String.format(Locale.JAPAN,"%+.0f mA",s.current/1000.0));
        pair(b,"状態（OS判定）",s.health);
        LinearLayout hist=card();
        heading(hist,"バッテリー推移","過去24時間 · 実測点のみ");
        add(hist,new BatteryChart(history,s.time),128);
        gap(hist,6);
        add(hist,text(history.size()+" 回の記録  ·  "+(DeviceMonitor.enabled(this)?"定期記録 ON":"定期記録 OFF"),12,muted,false),-2);
        LinearLayout m=card();
        heading(m,"メモリ","端末全体");
        long used=s.ram>=0&&s.ramTotal>=s.ram?s.ramTotal-s.ram:-1;
        pair(m,"使用中（概算）",bytes(used));
        progress(m,used,s.ramTotal);
        pair(m,"利用可能",bytes(s.ram));
        pair(m,"合計",bytes(s.ramTotal));
        LinearLayout st=card();
        heading(st,"ストレージ","内部データ領域");
        long su=s.free>=0&&s.storage>=s.free?s.storage-s.free:-1;
        pair(st,"使用中",bytes(su));
        progress(st,su,s.storage);
        pair(st,"利用可能",bytes(s.free));
        pair(st,"合計",bytes(s.storage));
        LinearLayout net=card();
        heading(net,"ネットワーク","端末全体 · 起動後の累積値");
        pair(net,"接続",s.network);
        pair(net,"受信",bytes(s.rx));
        pair(net,"送信",bytes(s.tx));
        long elapsed=SystemClock.elapsedRealtime();
        if(prevElapsed>=0&&elapsed>prevElapsed&&s.rx>=prevRx&&s.tx>=prevTx&&prevRx>=0&&prevTx>=0) {
            pair(net,"受信（観測間隔平均）",bytes((long)((s.rx-prevRx)*1000.0/(elapsed-prevElapsed)))+"/s");
            pair(net,"送信（観測間隔平均）",bytes((long)((s.tx-prevTx)*1000.0/(elapsed-prevElapsed)))+"/s");
        }
        prevElapsed=elapsed;
        prevRx=s.rx;
        prevTx=s.tx;
        LinearLayout info=card();
        heading(info,"端末情報","");
        pair(info,"端末",Build.MANUFACTURER+" "+Build.MODEL);
        pair(info,"Android",Build.VERSION.RELEASE);
        pair(info,"稼働時間",duration(s.uptime));
        pair(info,"熱状態",thermal(s.thermal));
        pair(info,"CPUコア数（利用可能）",String.valueOf(Runtime.getRuntime().availableProcessors()));
        add(body,text("定期記録は右上メニューから設定できます。Androidにより間隔は変動します。",12,muted,false),-2);
        scroll.post(()->scroll.scrollTo(0,y));
    }
    private class BatteryChart extends View {
        final ArrayList<DeviceMonitor.Sample> data;
        final long end;
        final Paint p=new Paint(3);
        BatteryChart(ArrayList<DeviceMonitor.Sample> data,long end) {
            super(MonitorActivity.this);
            this.data=data;
            this.end=end;
        }
        @Override protected void onDraw(Canvas c) {
            float l=dp(32),r=getWidth()-dp(8),t=dp(9),b=getHeight()-dp(22);
            if(r<=l||b<=t)return;
            p.setTextSize(dp(10));
            p.setStrokeWidth(dp(1));
            p.setColor(0x38ffffff);
            for(int i=0;i<=4;i++) {
                float y=b-(b-t)*i/4;
                c.drawLine(l,y,r,y,p);
                p.setColor(muted);
                c.drawText((i*25)+"%",0,y+dp(3),p);
                p.setColor(0x38ffffff);
            }
            p.setColor(muted);
            c.drawText("24時間前",l,getHeight()-dp(3),p);
            c.drawText("現在",r-dp(22),getHeight()-dp(3),p);
            DeviceMonitor.Sample prev=null;
            float px=0,py=0;
            for(DeviceMonitor.Sample s:data) {
                if(s.battery<0||s.battery>100)continue;
                float x=l+(r-l)*Math.max(0,Math.min(1,(s.time-(end-86400000L))/86400000f)),y=b-(b-t)*s.battery/100f;
                p.setColor(accent);
                p.setStrokeWidth(dp(2));
                if(prev!=null&&s.time-prev.time<=45*60000L)c.drawLine(px,py,x,y,p);
                c.drawCircle(x,y,dp(2),p);
                prev=s;
                px=x;
                py=y;
            }
        }
    }
    private boolean usageAllowed() {
        try {
            AppOpsManager ops=getSystemService(AppOpsManager.class);
            return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),getPackageName())==AppOpsManager.MODE_ALLOWED;
        } catch(RuntimeException e) {
            return false;
        }
    }
    private void usageSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        } catch(RuntimeException e) {
            PantheonFeedback.show(getWindow(),"設定を開けませんでした",white,base);
        }
    }
    private static final class AppRow {
        String pkg,label;
        long duration,last;
        int events=-1,notices;
        AppRow(String pkg) {
            this.pkg=pkg;
            label=pkg;
        }
    }
    private static final class UsageResult {
        ArrayList<AppRow> rows=new ArrayList<>();
        long total;
        boolean eventsAvailable=false;
    }
    private UsageResult usage(int range) {
        long now=System.currentTimeMillis();
        Calendar cal=Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY,0);
        cal.set(Calendar.MINUTE,0);
        cal.set(Calendar.SECOND,0);
        cal.set(Calendar.MILLISECOND,0);
        cal.add(Calendar.DAY_OF_YEAR,1-days[range]);
        long start=cal.getTimeInMillis();
        UsageStatsManager um=getSystemService(UsageStatsManager.class);
        if(um==null)return null;
        Map<String,UsageStats> stats=um.queryAndAggregateUsageStats(start,now);
        if(stats==null)return null;
        UsageResult result=new UsageResult();
        Map<String,Integer> counts=NotificationStore.get(this).countsSince(start);
        Map<String,Integer> events=new HashMap<>();
        if(range==0) {
            try {
                UsageEvents es=um.queryEvents(start,now);
                if(es!=null) {
                    UsageEvents.Event e=new UsageEvents.Event();
                    boolean any=false;
                    while(es.hasNextEvent()) {
                        es.getNextEvent(e);
                        any=true;
                        if(e.getEventType()==UsageEvents.Event.MOVE_TO_FOREGROUND&&e.getPackageName()!=null) {
                            String p=e.getPackageName();
                            events.put(p,events.getOrDefault(p,0)+1);
                        }
                    }
                    result.eventsAvailable=any;
                }
            } catch(RuntimeException ignored) {}
        }
        for(UsageStats u:stats.values()) {
            if(u==null||u.getTotalTimeInForeground()<=0)continue;
            String pkg=u.getPackageName();
            AppRow a=new AppRow(pkg);
            a.duration=u.getTotalTimeInForeground();
            a.last=u.getLastTimeUsed();
            a.notices=counts.getOrDefault(pkg,0);
            if(result.eventsAvailable)a.events=events.getOrDefault(pkg,0);
            try {
                a.label=getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();
            } catch(Exception ignored) {}
            result.rows.add(a);
            result.total+=a.duration;
        }
        result.rows.sort((a,b)->Long.compare(b.duration,a.duration));
        return result;
    }
    private void appDetails(AppRow a) {
        android.app.Dialog d=new android.app.Dialog(this,android.R.style.Theme_Material_NoActionBar);
        LinearLayout root=col();
        root.setBackgroundColor(base);
        LinearLayout bar=PantheonHeader.create(this,a.label,white,d::dismiss,null,null);
        bar.setPadding(dp(16),0,dp(16),0);
        add(root,bar,56);
        LinearLayout previous=body;
        try {
            body=col();
            body.setPadding(dp(16),dp(12),dp(16),dp(16));
            add(root,body,-2);
            LinearLayout c=card();
            heading(c,"利用情報",periods[period]);
            pair(c,"利用時間（概算）",duration(a.duration));
            pair(c,"前面化回数",a.events<0?"取得対象外":a.events+"回");
            pair(c,"保存された通知",a.notices+"件");
            pair(c,"最終利用",a.last>0?new SimpleDateFormat("MM/dd HH:mm",Locale.JAPAN).format(new Date(a.last)):"取得不可");
            add(c,text(a.pkg,12,muted,false),-2);
        } finally {
            body=previous;
        }
        d.setContentView(root);
        d.show();
        if(d.getWindow()!=null) {
            d.getWindow().setStatusBarColor(top);
            d.getWindow().setNavigationBarColor(base);
            d.getWindow().setLayout(-1,-1);
        }
    }
    private void showApps(boolean permitted,UsageResult result) {
        int y=scroll.getScrollY();
        body.removeAllViews();
        LinearLayout filters=row();
        for(int i=0;i<periods.length;i++) {
            final int index=i;
            TextView t=text(periods[i],13,white,true);
            t.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(38),1);
            if(i>0)p.leftMargin=dp(5);
            filters.addView(t,p);
            press(t,period==i?0x30ffffff:0x14000000,14,()->{
                if(period==index)return;
                period=index;
                generation++;
                busy=false;
                body.removeAllViews();
                scroll.scrollTo(0,0);
                refresh();
            });
        }
        add(body,filters,38);
        gap(body,12);
        if(!permitted) {
            LinearLayout c=card();
            heading(c,"利用状況へのアクセス","初回のみAndroidの設定で許可");
            TextView b=text("アクセスを許可  ›",15,white,true);
            b.setGravity(Gravity.CENTER);
            add(c,b,48);
            press(b,0x28ffffff,16,this::usageSettings);
            return;
        }
        if(result==null) {
            LinearLayout c=card();
            heading(c,"利用データを取得できません","端末のロック解除後に更新してください");
            return;
        }
        LinearLayout sum=card();
        heading(sum,"アプリ利用時間",periods[period]+" · OS集計値（概算）");
        add(sum,text(duration(result.total),36,white,false),-2);
        gap(sum,8);
        add(sum,text(result.rows.size()+" アプリ",13,muted,false),-2);
        LinearLayout rank=card();
        heading(rank,"利用ランキング","フォアグラウンド利用時間順");
        if(result.rows.isEmpty())add(rank,text("利用データがありません。",14,muted,false),-2);
        long max=result.rows.isEmpty()?1:result.rows.get(0).duration;
        int n=0;
        for(AppRow a:result.rows) {
            if(n++>=100)break;
            LinearLayout r=row();
            ImageView icon=new ImageView(this);
            try {
                icon.setImageDrawable(getPackageManager().getApplicationIcon(a.pkg));
            } catch(Exception ignored) {}
            r.addView(icon,new LinearLayout.LayoutParams(dp(34),dp(34)));
            LinearLayout words=col();
            words.setPadding(dp(10),0,dp(8),0);
            TextView title=text(a.label,15,white,true);
            title.setMaxLines(1);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            add(words,title,-2);
            gap(words,4);
            add(words,text((a.events>=0?"前面化 "+a.events+"回 · ":"")+"通知 "+a.notices+"件（保存分）",11,muted,false),-2);
            r.addView(words,new LinearLayout.LayoutParams(0,-2,1));
            r.addView(text(duration(a.duration),14,white,true));
            add(rank,r,-2);
            press(r,0x00000000,12,()->appDetails(a));
            gap(rank,9);
            progress(rank,a.duration,max);
        }
        if(result.rows.size()>100)add(rank,text("上位100アプリを表示",12,muted,false),-2);
        add(body,text("利用時間はAndroidの集計期間に依存します。複数画面などで合計が画面点灯時間を超える場合があります。前面化回数は今日の取得可能なイベントのみ。通知件数はPANTHEONの保存履歴です。",12,muted,false),-2);
        scroll.post(()->scroll.scrollTo(0,y));
    }
}
