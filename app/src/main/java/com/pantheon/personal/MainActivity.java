package com.pantheon.personal;

import android.app.Activity;
import android.os.Bundle;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.*;
import android.widget.*;

public class MainActivity extends Activity {
    private final String[] names={
        "GORILLA","COLOSSEUM","ECLIPSE","KEIBA","メール","スケジュール","資産管理","メモ"
    };
    private final String[] descriptions={
        "トレーニング・身体管理","AI司令室・共同作業","セキュリティ情報","競馬・予測研究","受信箱・重要な連絡","予定・タスク","収支・固定費","知識・記録"
    };
    private final String[] icons={
        "G","C","E","K","✉","▦","¥","≡"
    };
    private final String[] numbers={
        "90 kg","3","12","8","2","3","¥128,400","5"
    };
    private final String[] labels={
        "ベンチプレス","参加AI","確認対象","注目レース","重要メール","今日の予定","今月の収支（例）","最近のメモ"
    };
    private final int[] accents={
        0xfff2b3a7,0xffe9cb9c,0xffa2caff,0xffa6e6c2,0xffc4cfff,0xffded0ff,0xfff8d4a0,0xffb8dfed
    };
    private boolean dawn=false;
    private int page=0, module=-1;
    private LinearLayout shell,body,nav;
    private AiDashboard aiDashboard;
    private final HomeUi homeUi=new HomeUi(this);
    private final Runnable aiTick=new Runnable() {
        public void run() {
            if(!isFinishing()&&!isDestroyed()&&!weatherPage&&page==0&&module<0&&aiDashboard!=null)aiDashboard.refresh();
            refreshHandler.postDelayed(this,5000);
        }
    };
    private ScrollView scroll;
    private Weather weather;
    private android.content.ClipboardManager localClipboard;
    private android.content.ClipboardManager.OnPrimaryClipChangedListener localClipListener;
    private void openClipboard() {
        openClipboard(false);
    }
    private void openClipboard(boolean notes) {
        android.content.Intent i=new android.content.Intent(this,ClipboardActivity.class);
        i.putExtra("dawn",dawn);
        i.putExtra("notes",notes);
        startActivity(i);
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if(focus)getWindow().getDecorView().postDelayed(()->{
            if(hasWindowFocus()&&!isFinishing()&&!isDestroyed())ClipboardStore.get(this).capture(this);
        },150);
    }
    private boolean weatherPage=false;
    private int weatherDetailPage=0;
    private static final String[] DETAIL_TITLES={
        "詳細情報","風・空の状態","降水量","日の出・日の入り","月の情報","大気質"
    };
    private android.webkit.WebView radarView;
    private String radarLoadedUrl="";
    private boolean radarExpanded=false;
    private LinearLayout weatherHeroHost, weatherForecastHost, weatherDetailHost;
    private String weatherSnapshot="";
    private boolean deferredWeatherChange=false;
    private final Runnable weatherUiUpdate=()->{
        if(!isFinishing()&&!isDestroyed()&&weatherPage&&weatherHeroHost!=null)updateWeatherContent();
    };
    private android.app.Dialog radarDialog;
    private final android.os.Handler refreshHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable periodic=new Runnable() {
        public void run() {
            if(weather!=null)weather.refresh(false);
            refreshHandler.postDelayed(this,300000);
        }
    };
    private void weatherChanged() {
        if(isFinishing()||isDestroyed())return;
        if(activeMenu!=null&&activeMenu.isShowing()) {
            deferredWeatherChange=true;
            return;
        }
        if(weatherPage) {
            refreshHandler.removeCallbacks(weatherUiUpdate);
            refreshHandler.postDelayed(weatherUiUpdate,180);
        } else if(page==0&&module<0) {
            int y=scroll==null?0:scroll.getScrollY();
            render();
            scroll.post(()->scroll.scrollTo(0,y));
        }
    }
    private void openWeather() {
        weatherPage=true;
        render();
        if(weather.allowed())weather.refresh(false);
        else weather.permission();
    }
    @Override protected void onResume() {
        super.onResume();
        localClipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        localClipListener=()->{
            if(hasWindowFocus())ClipboardStore.get(this).capture(this);
        };
        localClipboard.addPrimaryClipChangedListener(localClipListener);
        if(radarView!=null)radarView.onResume();
        weather.resume();
        refreshHandler.postDelayed(periodic,300000);
        refreshHandler.removeCallbacks(aiTick);
        refreshHandler.post(aiTick);
        if(!weather.allowed()&&!getPreferences(MODE_PRIVATE).getBoolean("askedLocation",false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("askedLocation",true).apply();
            weather.permission();
        }
    }
    @Override protected void onPause() {
        refreshHandler.removeCallbacks(periodic);
        refreshHandler.removeCallbacks(aiTick);
        if(radarView!=null)radarView.onPause();
        weather.pause();
        if(localClipboard!=null&&localClipListener!=null) {
            localClipboard.removePrimaryClipChangedListener(localClipListener);
            localClipListener=null;
        }
        super.onPause();
    }
    @Override public void onRequestPermissionsResult(int req,String[] p,int[] grants) {
        super.onRequestPermissionsResult(req,p,grants);
        if(req==Weather.REQUEST) {
            if(weather.allowed())weather.refresh(true);
            else {
                weather.status="位置情報が許可されていません";
                weatherChanged();
            }
        }
    }
    private int base() {
        return page==0&&module<0&&weather!=null?LivingLandscape.themeBase(weather,dawn):dawn?0xff343054:0xff102c60;
    }
    private int top() {
        return page==0&&module<0&&weather!=null?LivingLandscape.themeTop(weather,dawn):dawn?0xff7b80c8:0xff4f5de7;
    }
    private int middle() {
        return dawn?0xffc98ea7:0xff8d87e8;
    }
    private int white=0xfff7f8ff, muted=0xffd2d9ec;
    private int dp(float v) {
        return Math.round(v*getResources().getDisplayMetrics().density);
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        weather=new Weather(this,this::weatherChanged);
        if(b!=null) {
            page=b.getInt("page");
            module=-1;
            weatherPage=b.getBoolean("weatherPage");
            weatherDetailPage=Math.max(0,Math.min(DETAIL_TITLES.length-1,b.getInt("weatherDetailPage")));
        }
        render();
    }
    @Override public void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putBoolean("dawn",dawn);
        b.putInt("page",page);
        b.putInt("module",module);
        b.putBoolean("weatherPage",weatherPage);
        b.putInt("weatherDetailPage",weatherDetailPage);
    }
    @Override public void onBackPressed() {
        if(weatherPage) {
            weatherPage=false;
            render();
        } else if(module>=0) {
            module=-1;
            render();
        } else if(page!=0) {
            page=0;
            render();
        } else super.onBackPressed();
    }
    private GradientDrawable rounded(int color,float r) {
        return homeUi.rounded(color,r);
    }
    private void clickable(View v,int color,float radius,Runnable run) {
        homeUi.clickable(v,color,radius,run);
    }
    private LinearLayout column() {
        return homeUi.column();
    }
    private LinearLayout row() {
        return homeUi.row();
    }
    private TextView txt(String s,float size,int color,boolean bold) {
        return homeUi.txt(s,size,color,bold);
    }
    private void add(LinearLayout p,View v,int height) {
        homeUi.add(p,v,height);
    }
    private void space(LinearLayout p,int h) {
        homeUi.space(p,h);
    }
    private void weight(LinearLayout p,View v) {
        homeUi.weight(p,v);
    }
    private LinearLayout card(LinearLayout p) {
        return homeUi.card(p);
    }
    private void heading(LinearLayout p,String title,String sub) {
        add(p,txt(title,22,white,true),-2);
        if(!sub.isEmpty()) {
            space(p,5);
            add(p,txt(sub,13,muted,false),-2);
        }
        space(p,14);
    }
    private void render() {
        aiDashboard=null;
        if(!weatherPage)releaseRadar();
        if(weatherPage) {
            renderWeather();
            return;
        }
        getWindow().setStatusBarColor(top());
        getWindow().setNavigationBarColor(base());
        getWindow().getDecorView().setSystemUiVisibility(0);
        shell=column();
        shell.setBackgroundColor(base());
        setContentView(shell);
        scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout content=column();
        scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        FrameLayout hero=new FrameLayout(this);
        int h=module>=0?275:page==0?245:220;
        add(content,hero,h);
        hero.addView(page==0&&module<0?new LivingLandscape(this,weather,dawn,top(),base()):new Landscape(this),new FrameLayout.LayoutParams(-1,-1));
        LinearLayout header=column();
        header.setPadding(dp(24),dp(page==0&&module<0?12:24),dp(24),dp(18));
        hero.addView(header,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout bar=row();
        TextView title=txt(module>=0?"‹  PANTHEON":"PANTHEON",18,white,true);
        title.setLetterSpacing(.10f);
        weight(bar,title);
        if(module>=0) {
            title.setOnClickListener(v->{
                module=-1;
                render();
            });
            title.setContentDescription("戻る");
        }
        add(header,bar,page==0&&module<0?38:48);
        space(header,page==0&&module<0?8:24);
        if(module>=0) {
            add(header,txt(descriptions[module],15,white,false),-2);
            space(header,10);
            add(header,txt(numbers[module],module==6?46:64,white,false),-2);
            space(header,10);
            add(header,txt(labels[module],17,white,true),-2);
        }
        else if(page==0) {
            LinearLayout weatherHero=column();
            add(header,weatherHero,-2);
            add(weatherHero,txt("⌖  "+weather.place,15,white,true),-2);
            space(weatherHero,4);
            add(weatherHero,txt(weather.temp(),54,white,false),-2);
            space(weatherHero,3);
            add(weatherHero,txt(weather.condition()+"   ›",18,white,true),-2);
            space(weatherHero,5);
            add(weatherHero,txt(weather.data==null?"タップして現在地の天気を取得":weather.highLow()+"  ·  体感 "+Weather.fmt(weather.current("apparent_temperature"),"°"),14,white,false),-2);
            addHeroWarning(hero);
            weatherHero.setContentDescription("現在地の天気詳細を開く");
            weatherHero.setOnClickListener(v->openWeather());
            weatherHero.setFocusable(true);
        }
        else {
            add(header,txt("すべての機能",34,white,true),-2);
        }
        body=column();
        body.setPadding(dp(16),0,dp(16),dp(18));
        add(content,body,-2);
        if(module>=0)detail();
        else if(page==0) {
            home();
        } else modules();
        navigation();
    }
    private void open(int i) {
        if(i==7) {
            openClipboard(true);
            return;
        }
        module=i;
        render();
    }
    private void home() {
        space(body,8);
        LinearLayout aiHost=column();
        add(body,aiHost,-2);
        aiDashboard=new AiDashboard(this,aiHost,dawn,white,muted);
        aiDashboard.refresh();
        space(body,10);
        heading(body,"マイモジュール","");
        clipboardModule(body);
        notificationModule(body);
        monitorModule(body);
        nexusModule(body);
        inboxModule(body);
    }
    private void nexusModule(LinearLayout parent) {
        LinearLayout c=card(parent),r=row();
        TextView icon=txt("AI",19,0xffa2d5ff,true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(rounded(0x18ffffff,16));
        r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout words=column();
        words.setPadding(dp(14),0,dp(4),0);
        add(words,txt("NEXUS",18,white,true),-2);
        space(words,5);
        add(words,txt("ChatGPT・モガドール・COLOSSEUM",12,muted,false),-2);
        weight(r,words);
        r.addView(txt("›",27,muted,false));
        add(c,r,-2);
        clickable(c,0x25000000,24,()->{
            android.content.Intent i=new android.content.Intent(this,NexusActivity.class);
            i.putExtra("dawn",dawn);
            startActivity(i);
        });
    }
    private void inboxModule(LinearLayout parent) {
        LinearLayout c=card(parent),r=row();
        TextView icon=txt("IN",19,0xffb8dfed,true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(rounded(0x18ffffff,16));
        r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout words=column();
        words.setPadding(dp(14),0,dp(4),0);
        add(words,txt("INBOX",18,white,true),-2);
        space(words,5);
        add(words,txt("AIの自発的な発言・定期タスク",12,muted,false),-2);
        weight(r,words);
        r.addView(txt("›",27,muted,false));
        add(c,r,-2);
        clickable(c,0x25000000,24,()->{
            android.content.Intent i=new android.content.Intent(this,InboxActivity.class);
            i.putExtra("dawn",dawn);
            startActivity(i);
        });
    }
    private void monitorModule(LinearLayout parent) {
        LinearLayout c=card(parent),r=row();
        TextView icon=txt("S",22,0xffa6e6c2,true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(rounded(0x18ffffff,16));
        r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout words=column();
        words.setPadding(dp(14),0,dp(4),0);
        add(words,txt("システム分析",18,white,true),-2);
        space(words,5);
        add(words,txt("端末分析・アプリ利用分析",12,muted,false),-2);
        weight(r,words);
        r.addView(txt("›",27,muted,false));
        add(c,r,-2);
        clickable(c,0x25000000,24,()->{
            android.content.Intent i=new android.content.Intent(this,MonitorActivity.class);
            i.putExtra("dawn",dawn);
            startActivity(i);
        });
    }
    private void openNotifications() {
        android.content.Intent i=new android.content.Intent(this,NotificationActivity.class);
        i.putExtra("dawn",dawn);
        startActivity(i);
    }
    private void notificationModule(LinearLayout parent) {
        LinearLayout c=card(parent),r=row();
        TextView icon=txt("N",22,0xffe9cb9c,true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(rounded(0x18ffffff,16));
        r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout words=column();
        words.setPadding(dp(14),0,dp(4),0);
        add(words,txt("通知管理",18,white,true),-2);
        space(words,5);
        add(words,txt("通知履歴・アプリ別・検索",12,muted,false),-2);
        weight(r,words);
        r.addView(txt("›",27,muted,false));
        add(c,r,-2);
        clickable(c,0x25000000,24,this::openNotifications);
    }
    private void stat(LinearLayout parent,String number,String label) {
        LinearLayout c=column();
        add(c,txt(number,29,white,true),-2);
        space(c,5);
        add(c,txt(label,12,muted,false),-2);
        weight(parent,c);
    }
    private void line(LinearLayout p,String time,String name,String sub) {
        LinearLayout r=row();
        TextView t=txt(time,15,muted,true);
        r.addView(t,new LinearLayout.LayoutParams(dp(65),-2));
        LinearLayout x=column();
        add(x,txt(name,17,white,true),-2);
        space(x,5);
        add(x,txt(sub,13,muted,false),-2);
        weight(r,x);
        add(p,r,-2);
    }
    private void modules() {
        heading(body,"マイモジュール","");
        LinearLayout w=card(body);
        heading(w,"天気","現在地・時間別・10日間予報");
        clickable(w,0x25000000,24,this::openWeather);
        clipboardModule(body);
        notificationModule(body);
        monitorModule(body);
        nexusModule(body);
        inboxModule(body);
    }
    private void clipboardModule(LinearLayout parent) {
        LinearLayout c=card(parent),r=row();
        TextView icon=txt("C",22,0xffb8dfed,true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(rounded(0x18ffffff,16));
        r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout words=column();
        words.setPadding(dp(14),0,dp(4),0);
        add(words,txt("クリップボード",18,white,true),-2);
        space(words,5);
        add(words,txt("コピー履歴・メモ・検索",12,muted,false),-2);
        weight(r,words);
        r.addView(txt("›",27,muted,false));
        add(c,r,-2);
        clickable(c,0x25000000,24,this::openClipboard);
    }
    private void moduleCard(LinearLayout parent,int i) {
        LinearLayout c=card(parent),r=row();
        TextView icon=txt(icons[i],22,accents[i],true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(rounded(0x18ffffff,16));
        r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout words=column();
        words.setPadding(dp(14),0,dp(4),0);
        add(words,txt(names[i],18,white,true),-2);
        space(words,5);
        add(words,txt(descriptions[i],12,muted,false),-2);
        weight(r,words);
        TextView arrow=txt("›",27,muted,false);
        r.addView(arrow);
        add(c,r,-2);
        clickable(c,0x25000000,24,()->open(i));
    }
    private void detail() {
        heading(body,"概要","サンプル画面 · 実データ未接続");
        LinearLayout c=card(body);
        if(module==0) {
            heading(c,"トレーニング推移","直近6回 · デモ");
            add(c,new Graph(this,accents[module]),115);
            space(c,10);
            line(c,"今日","胸・三頭","ベンチプレス／ダンベル");
        }
        else if(module==1) {
            line(c,"AI 01","ChatGPT","待機中");
            space(c,15);
            line(c,"AI 02","モガドール","待機中");
            space(c,15);
            line(c,"AI 03","Claude","待機中");
        }
        else if(module==2) {
            line(c,"重要","脆弱性の確認","未確認 2件");
            space(c,15);
            line(c,"通常","週間レポート","確認対象 10件");
        }
        else if(module==3) {
            line(c,"研究","モデルの予測結果","サンプルレース");
            space(c,15);
            line(c,"分析","期待値・検証","実データ未接続");
        }
        else if(module==4) {
            line(c,"重要","確認が必要なメール","デモメッセージ");
            space(c,15);
            line(c,"通常","受信トレイ","サンプル 2件");
        }
        else if(module==5) {
            line(c,"18:30","トレーニング","予定");
            space(c,15);
            line(c,"20:00","夕食","予定");
            space(c,15);
            line(c,"22:00","開発・研究","予定");
        }
        else if(module==6) {
            heading(c,"月間推移","サンプル");
            add(c,new Graph(this,accents[module]),115);
            space(c,10);
            line(c,"収入","¥280,000","例");
            space(c,12);
            line(c,"支出","¥151,600","例");
        }
        else {
            line(c,"01","開発アイデア","サンプルメモ");
            space(c,15);
            line(c,"02","調査ノート","サンプルメモ");
        }
        TextView back=txt("‹  モジュール一覧へ",15,white,true);
        back.setGravity(Gravity.CENTER);
        add(body,back,52);
        clickable(back,0x19000000,20,()->{
            module=-1;
            page=1;
            render();
        });
    }
    private void navigation() {
        nav=row();
        nav.setPadding(dp(12),dp(5),dp(12),dp(7));
        nav.setBackgroundColor(base());
        add(shell,nav,66);
        tab("⌂","ホーム",0);
        tab("▦","機能一覧",1);
    }
    private void tab(String icon,String name,int index) {
        LinearLayout box=column();
        box.setGravity(Gravity.CENTER);
        TextView a=txt(icon,24,page==index&&module<0?white:muted,true);
        a.setGravity(Gravity.CENTER);
        add(box,a,-2);
        space(box,3);
        TextView b=txt(name,12,page==index&&module<0?white:muted,page==index&&module<0);
        b.setGravity(Gravity.CENTER);
        add(box,b,-2);
        nav.addView(box,new LinearLayout.LayoutParams(0,-1,1));
        clickable(box,page==index&&module<0?0x18000000:0x00000000,20,()->{
            page=index;
            module=-1;
            render();
        });
    }
    private int weatherBase() {
        return LivingLandscape.themeBase(weather,dawn);
    }
    private int weatherTop() {
        return LivingLandscape.themeTop(weather,dawn);
    }
    private void renderWeather() {
        getWindow().setStatusBarColor(weatherTop());
        getWindow().setNavigationBarColor(weatherBase());
        getWindow().getDecorView().setSystemUiVisibility(0);
        shell=column();
        shell.setBackgroundColor(weatherBase());
        setContentView(shell);
        scroll=new WeatherRefreshScroll(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout all=column();
        scroll.addView(all,new ScrollView.LayoutParams(-1,-2));
        weatherHeroHost=column();
        add(all,weatherHeroHost,-2);
        body=column();
        body.setPadding(dp(16),dp(12),dp(16),dp(20));
        add(all,body,-2);
        LinearLayout weatherBody=body;
        weatherForecastHost=column();
        add(weatherBody,weatherForecastHost,-2);
        radarCard();
        weatherDetailHost=column();
        add(weatherBody,weatherDetailHost,-2);
        weatherSnapshot="";
        updateWeatherContent();
    }
    private void updateWeatherContent() {
        if(weatherHeroHost==null||weatherForecastHost==null||weatherDetailHost==null)return;
        String stamp=weather.place+"|"+weather.updated+"|"+weather.timeLabel()+"|"+weather.warnings.summary()+"|"+weather.warnings.complete+"|"+weather.warnings.active.toString()+"|"+weather.busy+"|"+weather.radarUrl()+"|"+System.identityHashCode(weather.data)+"|"+System.identityHashCode(weather.air);
        if(stamp.equals(weatherSnapshot))return;
        weatherSnapshot=stamp;
        getWindow().setStatusBarColor(weatherTop());
        getWindow().setNavigationBarColor(weatherBase());
        shell.setBackgroundColor(weatherBase());
        weatherHeroHost.removeAllViews();
        weatherForecastHost.removeAllViews();
        weatherDetailHost.removeAllViews();
        FrameLayout hero=new FrameLayout(this);
        add(weatherHeroHost,hero,245);
        hero.addView(new LivingLandscape(this,weather,dawn,weatherTop(),weatherBase()),new FrameLayout.LayoutParams(-1,-1));
        LinearLayout head=column();
        head.setPadding(dp(24),dp(12),dp(24),dp(12));
        hero.addView(head,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout bar=PantheonHeader.create(this,"⌖  "+weather.place,white,()->{
            weatherPage=false;
            render();
        },"⋮",this::weatherMenu);
        add(head,bar,44);
        space(head,8);
        add(head,txt(weather.temp(),54,white,false),-2);
        space(head,3);
        add(head,txt(weather.condition(),18,white,true),-2);
        space(head,5);
        add(head,txt(weather.highLow()+"  ·  体感 "+Weather.fmt(weather.current("apparent_temperature"),"°"),14,white,false),-2);
        space(head,6);
        add(head,txt(weather.timeLabel(),12,muted,false),-2);
        addHeroWarning(hero);
        LinearLayout originalBody=body;
        try {
            body=weatherForecastHost;
            if(weather.data==null) {
                LinearLayout c=card(body);
                heading(c,weather.busy?"天気を取得中":"現在地の天気",weather.status);
                TextView b=txt("現在地を取得する",16,white,true);
                b.setGravity(Gravity.CENTER);
                add(c,b,48);
                clickable(b,0x22ffffff,16,()->weather.permission());
            }
            else {
                hourly();
                daily();
                body=weatherDetailHost;
                add(body,new WeatherDetailPager(this),-2);
            }
        } finally {
            body=originalBody;
        }
        updateRadarLocation();
    }
    private void updateRadarLocation() {
        if(radarView==null)return;
        String url=weather.radarUrl();
        if(url.equals(radarLoadedUrl))return;
        radarLoadedUrl=url;
        radarView.loadUrl(url);
    }
    private void addMenuIcon(LinearLayout parent,String description,java.util.function.Consumer<View> callback) {
        TextView more=txt("⋮",28,white,true);
        more.setGravity(Gravity.CENTER);
        parent.addView(more,new LinearLayout.LayoutParams(dp(44),dp(44)));
        more.setContentDescription(description);
        clickable(more,0x14000000,22,()->callback.accept(more));
    }
    private android.widget.PopupWindow activeMenu;
    private void menu(View anchor,String[] labels,String[] icons,java.util.function.IntConsumer selected) {
        if(activeMenu!=null)activeMenu.dismiss();
        int bg=weatherPage?(weather.current("is_day")==0?0xff25365d:0xff294a78):(dawn?0xff50436d:0xff253e6d);
        activeMenu=PantheonMenu.show(anchor,bg,white,labels,icons,selected);
        activeMenu.setOnDismissListener(()->{
            activeMenu=null;
            if(deferredWeatherChange) {
                deferredWeatherChange=false;
                weatherChanged();
            }
        });
    }
    private void refreshWeather() {
        if(weather.busy) {
            Toast.makeText(this,"更新中です",Toast.LENGTH_SHORT).show();
            return;
        }
        weather.permission();
        if(radarView!=null)radarView.reload();
    }
    private void weatherMenu(View anchor) {
        menu(anchor,new String[]{
            "天気を更新","気象警報・注意報","情報提供元"
        },new String[]{
            "refresh","warning","external"
        },i->{
            switch(i) {
                case 0:refreshWeather();
                break;
                case 1:weatherPanel("気象警報・注意報",this::warningCard);
                break;
                case 2:weatherPanel("情報提供元",this::sourceCard);
                break;
            }
        });
    }
    private class WeatherRefreshScroll extends ScrollView {
        float x,y;
        boolean eligible,pulling;
        WeatherRefreshScroll(Context c) {
            super(c);
        }
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            int a=e.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN) {
                x=e.getX();
                y=e.getY();
                eligible=!canScrollVertically(-1);
                pulling=false;
            }
            if(a==MotionEvent.ACTION_POINTER_DOWN) {
                eligible=false;
                if(pulling) {
                    pulling=false;
                    setTranslationY(0);
                    return true;
                }
            }
            if(a==MotionEvent.ACTION_MOVE&&eligible&&!pulling) {
                float dy=e.getY()-y,dx=Math.abs(e.getX()-x);
                if(dy>dp(24)&&dy>dx*1.5f) {
                    MotionEvent cancel=MotionEvent.obtain(e);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    pulling=true;
                }
                else if(dy< -dp(8)||dx>dp(24))eligible=false;
            }
            if(pulling) {
                if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL) {
                    boolean fire=a==MotionEvent.ACTION_UP&&e.getY()-y>=dp(72);
                    pulling=false;
                    eligible=false;
                    if(fire)refreshWeather();
                    return true;
                }
                return true;
            }
            if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)eligible=false;
            return super.dispatchTouchEvent(e);
        }
    }
    private void weatherPanel(String title,Runnable fill) {
        android.app.Dialog dialog=new android.app.Dialog(this,android.R.style.Theme_Material_NoActionBar);
        LinearLayout root=column();
        root.setBackgroundColor(weatherBase());
        LinearLayout close=PantheonHeader.create(this,title,white,dialog::dismiss,null,null);
        close.setPadding(dp(16),0,dp(16),0);
        add(root,close,56);
        ScrollView panel=new ScrollView(this);
        root.addView(panel,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout content=column();
        content.setPadding(dp(16),dp(12),dp(16),dp(16));
        panel.addView(content,new ScrollView.LayoutParams(-1,-2));
        LinearLayout previous=body;
        try {
            body=content;
            fill.run();
        } finally {
            body=previous;
        }
        dialog.setContentView(root);
        dialog.show();
        if(dialog.getWindow()!=null)dialog.getWindow().setLayout(-1,-1);
    }
    /** One native card, six independently measured pages. No horizontal gesture
     * is taken away from the precipitation chart or a vertical parent scroll. */
    private final class WeatherDetailPager extends LinearLayout {
        private final LinearLayout content, indicators;
        private final int slop;
        private final Rect hit=new Rect();
        private float downX,downY;
        private boolean tracking,dragging,vertical,chartGesture;
        private int pointerId=-1;

        WeatherDetailPager(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setPadding(dp(20),dp(18),dp(20),dp(8));
            setBackground(rounded(0x25000000,24));
            setClipChildren(true);
            setClipToPadding(true);
            slop=ViewConfiguration.get(context).getScaledTouchSlop();
            content=column();
            addView(content,new LinearLayout.LayoutParams(-1,-2));
            indicators=row();
            indicators.setGravity(Gravity.CENTER);
            addView(indicators,new LinearLayout.LayoutParams(-1,dp(44)));
            showPage(weatherDetailPage,0);
        }
        private void showPage(int index,int direction) {
            if(index<0||index>=DETAIL_TITLES.length)return;
            weatherDetailPage=index;
            content.animate().cancel();
            content.setTranslationX(0);
            content.setAlpha(1);
            content.removeAllViews();
            // Reuse all existing metric builders; only unwrap their outer card.
            LinearLayout staging=column(), previous=body;
            try {
                body=staging;
                switch(index) {
                    case 0:detailWeather();
                    break;
                    case 1:extraWeather();
                    break;
                    case 2:precipitationCard();
                    break;
                    case 3:sunCard();
                    break;
                    case 4:moonCard();
                    break;
                    case 5:airCard();
                    break;
                }
            } finally {
                body=previous;
            }
            if(staging.getChildCount()>0) {
                View page=staging.getChildAt(0);
                staging.removeView(page);
                page.setBackground(null);
                page.setPadding(0,0,0,0);
                content.addView(page,new LinearLayout.LayoutParams(-1,-2));
            }
            indicators.removeAllViews();
            for(int i=0;i<DETAIL_TITLES.length;i++) {
                final int pageIndex=i;
                FrameLayout touch=new FrameLayout(getContext());
                touch.setContentDescription(DETAIL_TITLES[i]+"、"+(i+1)+"/"+DETAIL_TITLES.length);
                touch.setSelected(i==index);
                View dot=new View(getContext());
                int d=dp(i==index?8:7);
                dot.setBackground(rounded(i==index?white:0x55ffffff,8));
                touch.addView(dot,new FrameLayout.LayoutParams(d,d,Gravity.CENTER));
                indicators.addView(touch,new LinearLayout.LayoutParams(0,-1,1));
                touch.setOnClickListener(v->{
                    if(pageIndex!=weatherDetailPage)showPage(pageIndex,Integer.compare(pageIndex,weatherDetailPage));
                });
                touch.setFocusable(true);
            }
            if(direction!=0) {
                if(android.animation.ValueAnimator.areAnimatorsEnabled()) {
                    content.setTranslationX(dp(18)*direction);
                    content.setAlpha(.65f);
                    content.animate().translationX(0).alpha(1).setDuration(160).start();
                }
                announceForAccessibility(DETAIL_TITLES[index]+"、"+(index+1)+"/"+DETAIL_TITLES.length);
            }
        }
        private boolean onChart(MotionEvent e) {
            View chart=content.findViewWithTag("weather-precipitation-chart");
            return chart!=null&&chart.getGlobalVisibleRect(hit)&&hit.contains((int)e.getRawX(),(int)e.getRawY());
        }
        private void resetGesture() {
            if(dragging&&getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
            tracking=false;
            dragging=false;
            vertical=false;
            chartGesture=false;
            pointerId=-1;
        }
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN) {
                resetGesture();
                downX=e.getX();
                downY=e.getY();
                pointerId=e.getPointerId(0);
                chartGesture=onChart(e);
                tracking=!chartGesture;
                super.dispatchTouchEvent(e);
                return true;
            }
            if(action==MotionEvent.ACTION_POINTER_DOWN) {
                if(dragging) {
                    resetGesture();
                    return true;
                }
                tracking=false;
                vertical=true;
                return super.dispatchTouchEvent(e);
            }
            if(action==MotionEvent.ACTION_MOVE&&tracking&&!vertical) {
                int p=e.findPointerIndex(pointerId);
                if(p<0) {
                    resetGesture();
                    return super.dispatchTouchEvent(e);
                }
                float dx=e.getX(p)-downX,dy=e.getY(p)-downY;
                if(!dragging) {
                    if(Math.abs(dy)>slop&&Math.abs(dy)>Math.abs(dx)*1.2f)vertical=true;
                    else if(Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.35f) {
                        MotionEvent cancel=MotionEvent.obtain(e);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                        dragging=true;
                        if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }
                if(dragging)return true;
            }
            if(action==MotionEvent.ACTION_UP&&dragging) {
                float dx=e.getX()-downX,dy=e.getY()-downY;
                int next=weatherDetailPage;
                if(Math.abs(dx)>=dp(48)&&Math.abs(dx)>Math.abs(dy)*1.15f)next+=dx<0?1:-1;
                resetGesture();
                if(next>=0&&next<DETAIL_TITLES.length&&next!=weatherDetailPage)showPage(next,Integer.compare(next,weatherDetailPage));
                return true;
            }
            if(action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_UP) {
                if(dragging) {
                    resetGesture();
                    return true;
                }
                resetGesture();
            }
            return super.dispatchTouchEvent(e);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            return true;
        }
    }
    private void detailWeather() {
        LinearLayout c=card(body);
        heading(c,"詳細情報","現在の予測値");
        LinearLayout r=row();
        stat(r,Weather.fmt(weather.current("relative_humidity_2m"),"%"),"湿度");
        stat(r,Weather.decimal(weather.current("wind_speed_10m"),"m/s"),"風速");
        add(c,r,-2);
        space(c,20);
        LinearLayout r2=row();
        stat(r2,Weather.fmt(weather.current("surface_pressure"),""),"気圧 hPa");
        stat(r2,Weather.decimal(weather.value("daily","uv_index_max",0),""),"今日の最大UV");
        add(c,r2,-2);
        space(c,20);
        LinearLayout r3=row();
        stat(r3,Weather.decimal(weather.current("precipitation"),"mm"),"降水量");
        stat(r3,Weather.direction(weather.current("wind_direction_10m")),"風向（吹いてくる方角）");
        add(c,r3,-2);
    }
    private void sourceCard() {
        LinearLayout c=card(body);
        heading(c,"情報提供元","");
        add(c,txt("気象データ：Open-Meteo · 数値予報モデル\n大気質：CAMS / Open-Meteo\n雨雲・気象警報：気象庁",14,muted,false),-2);
        space(c,12);
        action(c,"Open-Meteo",()->external("https://open-meteo.com/"));
        space(c,8);
        action(c,"気象庁",()->external("https://www.jma.go.jp/"));
    }
    private void addHeroWarning(FrameLayout hero) {
        JmaWarnings.Result w=weather.warnings;
        if(w.complete&&w.active.isEmpty())return;
        String text=w.active.isEmpty()?"警報未確認":"⚠ "+w.active.get(0)+(w.active.size()>1?"\n他"+(w.active.size()-1)+"件":"");
        TextView badge=txt(text,w.active.isEmpty()?11:14,w.active.isEmpty()?muted:warningColor(w.active.get(0)),true);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(10),dp(8),dp(10),dp(8));
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(130),-2,Gravity.TOP|Gravity.RIGHT);
        lp.topMargin=dp(80);
        lp.rightMargin=dp(24);
        hero.addView(badge,lp);
        clickable(badge,0x800c1731,16,()->weatherPanel("気象警報・注意報",this::warningCard));
        badge.setContentDescription(text+" 詳細を開く");
    }
    private void pair(LinearLayout parent,String a,String av,String b,String bv) {
        LinearLayout r=row();
        stat(r,av,a);
        stat(r,bv,b);
        add(parent,r,-2);
        space(parent,16);
    }
    private void extraWeather() {
        LinearLayout c=card(body);
        heading(c,"風・空の状態","現在のモデル予測値");
        pair(c,"最大瞬間風速",Weather.decimal(weather.current("wind_gusts_10m"),"m/s"),"視程",Weather.decimal(weather.current("visibility")/1000,"km"));
        pair(c,"雲量",Weather.fmt(weather.current("cloud_cover"),"%"),"海面気圧",Weather.fmt(weather.current("pressure_msl"),""));
        pair(c,"下層雲",Weather.fmt(weather.current("cloud_cover_low"),"%"),"中層雲",Weather.fmt(weather.current("cloud_cover_mid"),"%"));
        pair(c,"上層雲",Weather.fmt(weather.current("cloud_cover_high"),"%"),"現在のUV指数",Weather.decimal(weather.current("uv_index"),""));
        pair(c,"露点温度",Weather.decimal(weather.current("dew_point_2m"),"°"),"湿球温度",Weather.decimal(weather.current("wet_bulb_temperature_2m"),"°"));
        pair(c,"積雪深",Weather.decimal(weather.current("snow_depth")*100,"cm"),"今日の降雪量",Weather.decimal(weather.value("daily","snowfall_sum",0),"cm"));
        pair(c,"日照時間（今日）",Weather.duration(weather.value("daily","sunshine_duration",0)),"昼の長さ",Weather.duration(weather.value("daily","daylight_duration",0)));
        pair(c,"日射量 W/m²",Weather.fmt(weather.current("shortwave_radiation"),""),"CAPE J/kg",Weather.fmt(weather.current("cape"),""));
        add(c,txt("CAPEは大気の不安定さの目安。雷雨の発生を保証するものではありません。",12,muted,false),-2);
    }
    private void precipitationCard() {
        LinearLayout c=card(body);
        heading(c,"降水量","今後24時間・1時間ごとの予測量");
        pair(c,"今日の総降水量",Weather.decimal(weather.value("daily","precipitation_sum",0),"mm"),"降水時間",Weather.duration(weather.value("daily","precipitation_hours",0)*3600));
        int start=weather.firstHour(),n=Math.min(24,weather.count("hourly")-start);
        if(n<=0)return;
        HorizontalScrollView hs=new HorizontalScrollView(this);
        hs.setTag("weather-precipitation-chart");
        hs.setHorizontalScrollBarEnabled(false);
        add(c,hs,-2);
        LinearLayout cols=row();
        cols.setGravity(Gravity.BOTTOM);
        hs.addView(cols,new HorizontalScrollView.LayoutParams(-2,-2));
        double max=1;
        for(int i=0;i<n;i++) {
            double v=weather.value("hourly","precipitation",start+i);
            if(Double.isFinite(v))max=Math.max(max,v);
        }
        for(int i=0;i<n;i++) {
            double v=weather.value("hourly","precipitation",start+i);
            LinearLayout col=column();
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            cols.addView(col,new LinearLayout.LayoutParams(dp(48),-2));
            TextView amount=txt(Weather.decimal(v,""),11,muted,false);
            amount.setGravity(Gravity.CENTER);
            add(col,amount,-2);
            FrameLayout slot=new FrameLayout(this);
            add(col,slot,70);
            if(Double.isFinite(v)&&v>0) {
                View bar=new View(this);
                bar.setBackground(rounded(0xff78bdf2,4));
                FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(dp(16),Math.max(dp(2),(int)(dp(66)*v/max)),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
                slot.addView(bar,bp);
            } else if(Double.isFinite(v)) {
                View line=new View(this);
                line.setBackgroundColor(0xff78bdf2);
                slot.addView(line,new FrameLayout.LayoutParams(dp(16),dp(1),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL));
            }
            space(col,6);
            TextView time=txt(Weather.clock(weather.item("hourly","time",start+i)),11,muted,false);
            time.setGravity(Gravity.CENTER);
            add(col,time,-2);
        }
        space(c,10);
        add(c,txt("単位：mm / 時間",12,muted,false),-2);
    }
    private void moonCard() {
        LinearLayout c=card(body);
        heading(c,"月の情報","今日の天文データ");
        pair(c,"月の出",Weather.clock(weather.item("daily","moonrise",0)),"月の入り",Weather.clock(weather.item("daily","moonset",0)));
        double phase=weather.value("daily","moon_phase",0);
        if(Double.isFinite(phase)&&phase>=0&&phase<=1) {
            String[] names={
                "新月","三日月","上弦","十三夜付近","満月","欠けゆく月","下弦","明け方の月"
            };
            int index=(int)Math.round(phase*8)%8;
            add(c,txt(names[index],24,white,true),-2);
            space(c,6);
            add(c,txt("推定月齢 "+Weather.decimal(phase*29.53059,"日")+"（概算）",13,muted,false),-2);
        } else add(c,txt("月相データ未取得",13,muted,false),-2);
    }
    private void airCard() {
        LinearLayout c=card(body);
        heading(c,"大気質",weather.airTime()+" · CAMS予測");
        double aq=weather.airValue("us_aqi");
        if(Double.isFinite(aq)) {
            String level=aq<=50?"良好":aq<=100?"普通":aq<=150?"敏感な人は注意":aq<=200?"健康に良くない":aq<=300?"非常に悪い":"危険";
            add(c,txt(Weather.fmt(aq,"")+"  "+level,25,white,true),-2);
            space(c,7);
            add(c,txt("米国AQI基準・モデル推計",12,muted,false),-2);
            space(c,16);
        }
        pair(c,"PM2.5 µg/m³",Weather.decimal(weather.airValue("pm2_5"),""),"PM10 µg/m³",Weather.decimal(weather.airValue("pm10"),""));
        pair(c,"砂塵 µg/m³",Weather.decimal(weather.airValue("dust"),""),"オゾン µg/m³",Weather.decimal(weather.airValue("ozone"),""));
        pair(c,"二酸化窒素 µg/m³",Weather.decimal(weather.airValue("nitrogen_dioxide"),""),"二酸化硫黄 µg/m³",Weather.decimal(weather.airValue("sulphur_dioxide"),""));
        pair(c,"一酸化炭素 µg/m³",Weather.decimal(weather.airValue("carbon_monoxide"),""),"エアロゾル光学的厚さ",Weather.decimal(weather.airValue("aerosol_optical_depth"),""));
        add(c,txt("砂塵は黄砂の公式観測ではありません。花粉は日本の提供対象外です。",12,muted,false),-2);
    }
    private void external(String url) {
        try {
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(url)));
        } catch(Exception e) {
            Toast.makeText(this,"ブラウザを開けません",Toast.LENGTH_SHORT).show();
        }
    }
    private TextView action(LinearLayout parent,String label,Runnable run) {
        TextView b=txt(label,14,white,true);
        b.setGravity(Gravity.CENTER);
        add(parent,b,48);
        clickable(b,0x22ffffff,16,run);
        return b;
    }
    private android.webkit.WebView jmaWeb(String url,boolean compact) {
        android.webkit.WebView w=new android.webkit.WebView(this);
        w.setBackgroundColor(0xfff1f3f5);
        if(compact)w.setAlpha(0f);
        android.webkit.WebSettings settings=w.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setGeolocationEnabled(false);
        w.setWebViewClient(new android.webkit.WebViewClient() {
            private boolean initialized=false;
            @Override public void onPageStarted(android.webkit.WebView view,String url,Bitmap favicon) {
                super.onPageStarted(view,url,favicon);
                if(compact) {
                    initialized=false;
                    radarInitGeneration++;
                    view.setAlpha(0f);
                    int token=radarInitGeneration;
                    view.postDelayed(()->{
                        if(view==radarView&&token==radarInitGeneration)view.setAlpha(1f);
                    },6000);
                }
            }
            @Override public void onPageFinished(android.webkit.WebView view,String url) {
                super.onPageFinished(view,url);
                if(compact&&!initialized&&url.startsWith("https://www.jma.go.jp/bosai/nowc/")) {
                    initialized=true;
                    applyCompactRadar(view);
                    int token=radarInitGeneration;
                    view.postDelayed(()->{
                        if(view==radarView&&token==radarInitGeneration)nudgeRadarSize(view,token);
                    },1600);
                }
            }
            @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView view,android.webkit.WebResourceRequest request) {
                if(!request.isForMainFrame())return false;
                android.net.Uri u=request.getUrl();
                String host=u.getHost();
                if("https".equals(u.getScheme())&&("www.jma.go.jp".equals(host)||"www.data.jma.go.jp".equals(host)))return false;
                if("https".equals(u.getScheme()))external(u.toString());
                return true;
            }
        });
        w.setOnTouchListener((v,event)->{
            int a=event.getActionMasked();
            if(compact) {
                if(a==MotionEvent.ACTION_DOWN) {
                    v.setTag(new float[]{
                        event.getX(),event.getY()
                    });
                } else if(a==MotionEvent.ACTION_UP) {
                    Object tag=v.getTag();
                    if(tag instanceof float[]) {
                        float[] p=(float[])tag;
                        if(Math.abs(event.getX()-p[0])<dp(12)&&Math.abs(event.getY()-p[1])<dp(12))fullRadar();
                    }
                    v.setTag(null);
                }
                return true;
            }
            if(v.getParent()!=null)v.getParent().requestDisallowInterceptTouchEvent(a!=MotionEvent.ACTION_UP&&a!=MotionEvent.ACTION_CANCEL);
            return false;
        });
        w.loadUrl(url);
        return w;
    }
    private void applyCompactRadar(android.webkit.WebView view) {
        view.evaluateJavascript("(function(){\n if(window.__pantheonCompactV3){return window.__pantheonCompactV3.method;}\n var state={map:null,method:'waiting',size:'',calls:0,tries:0};window.__pantheonCompactV3=state;\n var css=[\n '#header,.jmatile-zoombutton-container,.jmatile-timecontrol-container,[class*=\"jmatile-elembuttons-container\"],[class*=\"jmatile-elembuttons-innercontainer\"],[id^=\"jmatile_popupmenu_open_\"],.jmatile-map-legend-button,.jmatile-location-button,.ad-sp,.jmatile-clear-ad {display:none!important;}',\n '.jmatile-map.leaflet-container {position:absolute!important;top:0!important;left:0!important;right:auto!important;bottom:auto!important;width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;margin:0!important;}',\n '.page__content {overflow:hidden!important;}',\n '.jmatile-map-title,.jmatile-map-title * {visibility:visible!important;}',\n '.jmatile-map-title {max-width:calc(100vw - 24px)!important;font-size:12px!important;padding:4px 6px!important;}',\n '.jmatile-map-title-table {font-size:12px!important;}',\n '.jmatile-map .leaflet-top.leaflet-right {top:auto!important;bottom:0!important;right:0!important;}',\n '.jmatile-map .leaflet-control-attribution,.jmatile-map .leaflet-control-attribution *,.jmatile-map .leaflet-control-scale,.jmatile-map .leaflet-control-scale * {visibility:visible!important;}',\n '.jmatile-map .leaflet-bottom.leaflet-left {bottom:0!important;}'\n ].join('\\n');\n var style=document.createElement('style');style.id='pantheon-radar-compact';style.textContent=css;(document.head||document.documentElement).appendChild(style);\n function target(){return document.querySelector('.jmatile-map.leaflet-container');}\n function match(m){try{return !!m&&m._container===target()&&typeof m.invalidateSize==='function'&&typeof m.getSize==='function';}catch(e){return false;}}\n function find(){if(match(state.map))return state.map;var keys=Object.getOwnPropertyNames(window);for(var i=0;i<keys.length;i++){if(!/map|jmatile|leaflet/i.test(keys[i]))continue;try{var d=Object.getOwnPropertyDescriptor(window,keys[i]);var v=d&&d.value;if(match(v))return v;if(v&&typeof v==='object'){var names=Object.keys(v).slice(0,80);for(var j=0;j<names.length;j++){if(!/map|leaflet|instance/i.test(names[j]))continue;var p=Object.getOwnPropertyDescriptor(v,names[j]);if(p&&match(p.value))return p.value;}}}catch(e){}}return null;}\n var hooked=null,original=null,wrapper=null;\n function hook(){try{var proto=window.L&&window.L.Map&&window.L.Map.prototype;if(!proto||hooked||typeof proto.invalidateSize!=='function')return;original=proto.invalidateSize;wrapper=function(){if(match(this)){state.map=this;state.method='resize-hook';}return original.apply(this,arguments);};proto.invalidateSize=wrapper;hooked=proto;}catch(e){}}\n function unhook(){if(hooked&&hooked.invalidateSize===wrapper)hooked.invalidateSize=original;hooked=null;}\n function settle(){\n var el=target();if(!el||!el.clientWidth||!el.clientHeight){if(state.tries++<10){setTimeout(settle,200);}else{state.method='map-not-ready';unhook();}return;}\n hook();var m=find();if(m){state.map=m;try{var before=m.getSize();if(before.x!==el.clientWidth||before.y!==el.clientHeight){m.invalidateSize({animate:false,pan:true,debounceMoveend:true});state.calls++;}var size=m.getSize();state.size=size.x+'x'+size.y;state.method='settled';}catch(e){state.method='native-resize-fallback';}}\n else{state.method='window-resize';window.dispatchEvent(new Event('resize'));}\n setTimeout(unhook,800);\n }\n requestAnimationFrame(function(){requestAnimationFrame(settle);});\n return 'initializing';\n})();",null);
    }
    private int radarInitGeneration=0;
    private void nudgeRadarSize(android.webkit.WebView view,int generation) {
        if(view!=radarView||generation!=radarInitGeneration||view.getParent()==null)return;
        view.evaluateJavascript("(function(){var r=window.__pantheonCompactV3;return r?r.method:'not-ready';})();",result->{
            if(view!=radarView||generation!=radarInitGeneration||view.getParent()==null)return;
            if("\"settled\"".equals(result)) {
                view.setAlpha(1f);
                return;
            }
            android.view.ViewGroup.LayoutParams lp=view.getLayoutParams();
            if(lp==null||lp.height<=0) {
                view.setAlpha(1f);
                return;
            }
            int h=lp.height;
            lp.height=h+dp(2);
            view.setLayoutParams(lp);
            view.postDelayed(()->{
                if(view!=radarView||generation!=radarInitGeneration||view.getParent()==null)return;
                android.view.ViewGroup.LayoutParams p=view.getLayoutParams();
                p.height=h;
                view.setLayoutParams(p);
                view.postDelayed(()->{
                    if(view==radarView&&generation==radarInitGeneration)view.setAlpha(1f);
                },350);
            },120);
        });
    }
    private void copyRadarDom() {
        if(radarView==null)return;
        radarView.evaluateJavascript("(function(){var out=[];var els=document.querySelectorAll('body *');for(var i=0;i<els.length&&out.length<220;i++){var e=els[i],r=e.getBoundingClientRect(),st=getComputedStyle(e);if(r.width<12||r.height<10||r.bottom<0||r.top>innerHeight||st.display==='none')continue;if(e.tagName==='IMG'&&(!e.id&&!e.className))continue;if(e.id||e.className||e.matches('button,a,input,[role]')){var cl=typeof e.className==='string'?e.className:e.className.baseVal||'';out.push(e.tagName+' #'+e.id+' .'+cl+' '+Math.round(r.x)+','+Math.round(r.y)+' '+Math.round(r.width)+'x'+Math.round(r.height)+' '+st.visibility+' '+(e.getAttribute('aria-label')||e.getAttribute('title')||'').slice(0,100));}}var m=document.querySelector('.jmatile-map.leaflet-container');var r=window.__pantheonCompactV3;return 'JMA DOM '+innerWidth+'x'+innerHeight+' MAP '+(m?m.clientWidth+'x'+m.clientHeight:'not found')+' LEAFLET '+(r?r.method+' '+r.size+' calls='+r.calls:'unavailable')+'\\n'+out.join('\\n');})();",raw->{
            try {
                String value=new org.json.JSONArray("["+raw+"]").getString(0);
                android.content.ClipboardManager cb=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                cb.setPrimaryClip(android.content.ClipData.newPlainText("JMA DOM",value));
                Toast.makeText(this,"表示構造をコピーしました",Toast.LENGTH_SHORT).show();
            } catch(Exception e) {
                Toast.makeText(this,"解析結果を取得できません",Toast.LENGTH_SHORT).show();
            }
        });
    }
    private void releaseRadar() {
        refreshHandler.removeCallbacks(weatherUiUpdate);
        weatherHeroHost=null;
        weatherForecastHost=null;
        weatherDetailHost=null;
        weatherSnapshot="";
        radarInitGeneration++;
        if(radarView!=null) {
            android.view.ViewParent parent=radarView.getParent();
            if(parent instanceof android.view.ViewGroup)((android.view.ViewGroup)parent).removeView(radarView);
            radarView.stopLoading();
            radarView.destroy();
            radarView=null;
        }
        radarLoadedUrl="";
        radarExpanded=false;
    }
    @Override protected void onDestroy() {
        if(activeMenu!=null)activeMenu.dismiss();
        if(radarDialog!=null)radarDialog.dismiss();
        releaseRadar();
        super.onDestroy();
    }
    private void radarCard() {
        LinearLayout c=card(body);
        LinearLayout bar=row();
        LinearLayout labels=column();
        add(labels,txt("雨雲の動き",22,white,true),-2);
        space(labels,5);
        add(labels,txt("気象庁・高解像度降水ナウキャスト",13,muted,false),-2);
        weight(bar,labels);
        addMenuIcon(bar,"雨雲レーダーの操作",anchor->menu(anchor,new String[]{
            "全画面で表示","気象庁公式サイトを開く","表示構造をコピー（調整用）","レーダーを更新"
        },new String[]{
            "fullscreen","external","copy","refresh"
        },i->{
            switch(i) {
                case 0:fullRadar();
                break;
                case 1:external(weather.radarUrl());
                break;
                case 2:copyRadarDom();
                break;
                case 3:if(radarView!=null)radarView.reload();
                break;
            }
        }));
        add(c,bar,-2);
        space(c,12);
        String url=weather.radarUrl();
        radarExpanded=true;
        if(radarView==null) {
            radarView=jmaWeb(url,true);
            radarLoadedUrl=url;
        } else {
            android.view.ViewParent p=radarView.getParent();
            if(p instanceof android.view.ViewGroup)((android.view.ViewGroup)p).removeView(radarView);
            if(!radarLoadedUrl.equals(url)) {
                radarLoadedUrl=url;
                radarView.loadUrl(url);
            }
        }
        add(c,radarView,320);
        space(c,7);
        add(c,txt("出典：気象庁",11,muted,false),-2);
    }
    private void fullRadar() {
        if(radarDialog!=null)return;
        android.app.Dialog dialog=new android.app.Dialog(this,android.R.style.Theme_Material_NoActionBar);
        radarDialog=dialog;
        LinearLayout root=column();
        root.setBackgroundColor(weatherBase());
        LinearLayout close=PantheonHeader.create(this,"雨雲の動き · 気象庁",white,dialog::dismiss,null,null);
        close.setPadding(dp(16),0,dp(16),0);
        add(root,close,56);
        android.webkit.WebView w=jmaWeb(weather.radarUrl(),false);
        root.addView(w,new LinearLayout.LayoutParams(-1,0,1));
        dialog.setContentView(root);
        dialog.setOnDismissListener(d->{
            root.removeView(w);
            w.stopLoading();
            w.destroy();
            radarDialog=null;
        });
        dialog.show();
        if(dialog.getWindow()!=null)dialog.getWindow().setLayout(-1,-1);
    }
    private int warningColor(String name) {
        switch(JmaWarnings.severity(name)) {
            case 4:return 0xffe2dbe9;
            case 3:return 0xffe3adff;
            case 2:return 0xffffa3a3;
            case 1:return 0xffffdf82;
            default:return muted;
        }
    }
    private void homeWarning() {
        JmaWarnings.Result w=weather.warnings;
        LinearLayout c=card(body);
        TextView title=txt(w.summary()+"  ›",16,w.active.isEmpty()?muted:warningColor(w.active.get(0)),true);
        add(c,title,-2);
        if(!w.area.isEmpty()) {
            space(c,5);
            add(c,txt(w.area+" · 気象庁",12,muted,false),-2);
        }
        clickable(c,0x25000000,24,this::openWeather);
    }
    private void warningCard() {
        JmaWarnings.Result w=weather.warnings;
        LinearLayout c=card(body);
        heading(c,"気象警報・注意報",w.area.isEmpty()?"気象庁・現在地":w.area+" · 気象庁");
        if(w.active.isEmpty())add(c,txt(w.summary(),17,muted,true),-2);
        else for(String name:w.active) {
            add(c,txt(name,19,warningColor(name),true),-2);
            space(c,8);
        }
        if(!w.complete&&!w.active.isEmpty()) {
            space(c,6);
            add(c,txt(w.status,12,muted,false),-2);
        }
        if(w.updated>0) {
            space(c,7);
            add(c,txt(new java.text.SimpleDateFormat("MM/dd HH:mm",java.util.Locale.JAPAN).format(new java.util.Date(w.updated))+"確認",12,muted,false),-2);
        }
        space(c,8);
        add(c,txt("河川の氾濫情報は対象外。最新情報は気象庁で確認してください。",12,muted,false),-2);
        space(c,10);
        action(c,"気象庁の発表を見る  ›",()->external(w.url()));
    }
    private void hourly() {
        LinearLayout c=card(body);
        heading(c,"時間別予報","今後24時間");
        HorizontalScrollView hsv=new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        add(c,hsv,-2);
        LinearLayout block=column();
        hsv.addView(block,new HorizontalScrollView.LayoutParams(-2,-2));
        int first=weather.firstHour(),n=Math.min(24,weather.count("hourly")-first);
        if(n<=0)return;
        LinearLayout items=row();
        double[] temps=new double[n];
        for(int j=0;j<n;j++) {
            int i=first+j;
            LinearLayout col=column();
            col.setGravity(Gravity.CENTER);
            items.addView(col,new LinearLayout.LayoutParams(dp(58),-2));
            TextView t=txt(Weather.clock(weather.item("hourly","time",i)),12,muted,false);
            t.setGravity(Gravity.CENTER);
            add(col,t,-2);
            space(col,8);
            add(col,new WeatherGlyph(this,Weather.currentCode(weather.value("hourly","weather_code",i)),weather.value("hourly","is_day",i)==0),30);
            space(col,8);
            temps[j]=weather.value("hourly","temperature_2m",i);
            TextView num=txt(Weather.fmt(temps[j],"°"),19,white,true);
            num.setGravity(Gravity.CENTER);
            add(col,num,-2);
        }
        add(block,items,-2);
        space(block,5);
        block.addView(new TempGraph(this,temps),new LinearLayout.LayoutParams(dp(58*n),dp(52)));
        LinearLayout rain=row();
        for(int j=0;j<n;j++) {
            TextView t=txt("◆ "+Weather.fmt(weather.value("hourly","precipitation_probability",first+j),"%"),12,0xffa7ccee,false);
            t.setGravity(Gravity.CENTER);
            rain.addView(t,new LinearLayout.LayoutParams(dp(58),dp(30)));
        }
        add(block,rain,-2);
    }
    private void daily() {
        LinearLayout c=card(body);
        heading(c,"10日間予報","最低・最高気温／降水確率");
        int n=weather.count("daily");
        double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
        for(int i=0;i<n;i++) {
            double a=weather.value("daily","temperature_2m_min",i),b=weather.value("daily","temperature_2m_max",i);
            if(Double.isFinite(a))min=Math.min(min,a);
            if(Double.isFinite(b))max=Math.max(max,b);
        }
        add(c,txt("気温範囲："+Weather.fmt(min,"°")+" 〜 "+Weather.fmt(max,"°")+"（全日共通）",12,muted,false),-2);
        space(c,8);
        for(int i=0;i<n;i++) {
            LinearLayout r=row();
            String d=weather.item("daily","time",i);
            String label=d.length()>=10?d.substring(5).replace("-","/"):"—";
            if(i==0)label="今日";
            else if(i==1)label="明日";
            else try {
                label+=" "+java.time.LocalDate.parse(d).getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT,java.util.Locale.JAPAN);
            } catch(Exception ignored) {}
            r.addView(txt(label,13,white,true),new LinearLayout.LayoutParams(dp(66),-2));
            r.addView(new WeatherGlyph(this,Weather.currentCode(weather.value("daily","weather_code",i)),false),new LinearLayout.LayoutParams(dp(29),dp(29)));
            TextView rain=txt(Weather.fmt(weather.value("daily","precipitation_probability_max",i),"%"),12,0xffa7ccee,false);
            rain.setGravity(Gravity.CENTER);
            r.addView(rain,new LinearLayout.LayoutParams(dp(43),-2));
            double low=weather.value("daily","temperature_2m_min",i),high=weather.value("daily","temperature_2m_max",i);
            TextView lo=txt(Weather.fmt(low,"°"),14,0xffa7d7ff,true);
            lo.setGravity(Gravity.END);
            r.addView(lo,new LinearLayout.LayoutParams(dp(31),-2));
            r.addView(new RangeBar(this,low,high,min,max),new LinearLayout.LayoutParams(0,dp(18),1));
            TextView hi=txt(Weather.fmt(high,"°"),14,white,true);
            hi.setGravity(Gravity.END);
            r.addView(hi,new LinearLayout.LayoutParams(dp(32),-2));
            add(c,r,46);
            if(i<n-1) {
                View sep=new View(this);
                sep.setBackgroundColor(0x16ffffff);
                add(c,sep,1);
            }
        }
    }
    private void sunCard() {
        LinearLayout c=card(body);
        heading(c,"日の出・日の入り","今日");
        LinearLayout r=row();
        LinearLayout labels=column();
        add(labels,txt("日の出  "+Weather.clock(weather.item("daily","sunrise",0)),16,white,true),-2);
        space(labels,9);
        add(labels,txt("日の入  "+Weather.clock(weather.item("daily","sunset",0)),16,white,true),-2);
        weight(r,labels);
        r.addView(new SunArc(this),new LinearLayout.LayoutParams(dp(120),dp(64)));
        add(c,r,-2);
    }
    private class WeatherGlyph extends View {
        Paint p=new Paint(3);
        int code;
        boolean night;
        WeatherGlyph(Context c,int code,boolean night) {
            super(c);
            this.code=code;
            this.night=night;
        }
        protected void onDraw(Canvas c) {
            float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(getWidth(),getHeight())*.25f;
            p.setColor(0xffffe4a3);
            if(code<0) {
                p.setColor(0xffaab8d4);
                c.drawCircle(x,y,r*.35f,p);
                return;
            }
            if(code<=1) {
                if(night) {
                    p.setColor(0xffdce8ff);
                    Path path=new Path();
                    path.addCircle(x,y,r*1.2f,Path.Direction.CW);
                    Path hole=new Path();
                    hole.addCircle(x+r*.55f,y-r*.45f,r,Path.Direction.CW);
                    path.op(hole,Path.Op.DIFFERENCE);
                    c.drawPath(path,p);
                } else {
                    c.drawCircle(x,y,r,p);
                    p.setStrokeWidth(dp(1.4f));
                    for(int i=0;i<8;i++) {
                        double a=i*Math.PI/4;
                        c.drawLine(x+(float)Math.cos(a)*r*1.3f,y+(float)Math.sin(a)*r*1.3f,x+(float)Math.cos(a)*r*1.65f,y+(float)Math.sin(a)*r*1.65f,p);
                    }
                }
                return;
            }
            if(code==2)c.drawCircle(x+r*.5f,y-r*.6f,r*.8f,p);
            p.setColor(0xffd9e4f4);
            c.drawCircle(x-r*.65f,y,r*.65f,p);
            c.drawCircle(x,y-r*.42f,r*.9f,p);
            c.drawCircle(x+r*.72f,y,r*.65f,p);
            c.drawRoundRect(x-r*1.3f,y-r*.1f,x+r*1.35f,y+r*.65f,r*.4f,r*.4f,p);
            if(code>=51) {
                p.setColor(code>=71&&code<=77?0xffffffff:0xff8dc9ff);
                p.setStrokeWidth(dp(1.5f));
                for(int j=-1;j<=1;j++)c.drawLine(x+j*r*.7f,y+r*.9f,x+j*r*.7f-r*.16f,y+r*1.55f,p);
            }
        }
    }
    private class TempGraph extends View {
        Paint p=new Paint(3);
        double[] t;
        TempGraph(Context c,double[] t) {
            super(c);
            this.t=t;
        }
        protected void onDraw(Canvas c) {
            double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
            for(double v:t)if(Double.isFinite(v)) {
                min=Math.min(min,v);
                max=Math.max(max,v);
            }
            if(!Double.isFinite(min))return;
            double span=Math.max(2,max-min);
            float step=dp(58),h=getHeight();
            Path path=new Path();
            boolean started=false;
            float[] ys=new float[t.length];
            for(int i=0;i<t.length;i++) {
                if(!Double.isFinite(t[i])) {
                    started=false;
                    ys[i]=Float.NaN;
                    continue;
                }
                float x=step*(i+.5f),y=(float)(h*.82-(t[i]-min)/span*h*.64);
                ys[i]=y;
                if(started)path.lineTo(x,y);
                else {
                    path.moveTo(x,y);
                    started=true;
                }
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1.5f));
            p.setColor(0xffe4dbb4);
            c.drawPath(path,p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(white);
            for(int i=0;i<t.length;i++)if(Float.isFinite(ys[i]))c.drawCircle(step*(i+.5f),ys[i],dp(3),p);
        }
    }
    private class RangeBar extends View {
        Paint p=new Paint(3);
        double a,b,min,max;
        RangeBar(Context c,double a,double b,double min,double max) {
            super(c);
            this.a=a;
            this.b=b;
            this.min=min;
            this.max=max;
        }
        protected void onDraw(Canvas c) {
            float l=dp(5),r=getWidth()-dp(5),y=getHeight()/2f;
            p.setColor(0x30ffffff);
            p.setStrokeWidth(dp(6));
            p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(l,y,r,y,p);
            if(!Double.isFinite(a)||!Double.isFinite(b)||!Double.isFinite(min)||!Double.isFinite(max))return;
            double range=Math.max(1,max-min);
            float x=l+(float)((a-min)/range)*(r-l),z=l+(float)((b-min)/range)*(r-l);
            p.setColor(0xffffffff);
            p.setAlpha(255);
            p.setShader(new LinearGradient(l,0,Math.max(l+1,r),0,0xff85c9ff,0xffffd18f,Shader.TileMode.CLAMP));
            c.drawLine(x,y,z,y,p);
            p.setShader(null);
        }
    }
    private class SunArc extends View {
        Paint p=new Paint(3);
        SunArc(Context c) {
            super(c);
        }
        protected void onDraw(Canvas c) {
            float w=getWidth(),h=getHeight();
            p.setColor(0x55ffffff);
            p.setStrokeWidth(dp(1));
            c.drawLine(0,h*.8f,w,h*.8f,p);
            p.setColor(white);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            c.drawArc(new RectF(w*.07f,h*.1f,w*.93f,h*1.5f),180,180,false,p);
            p.setStyle(Paint.Style.FILL);
            String sr=weather.item("daily","sunrise",0),ss=weather.item("daily","sunset",0),now=weather.text("time");
            try {
                java.time.LocalDateTime a=java.time.LocalDateTime.parse(sr),b=java.time.LocalDateTime.parse(ss),t=java.time.LocalDateTime.parse(now);
                double fraction=Math.max(0,Math.min(1,(double)java.time.Duration.between(a,t).toMinutes()/Math.max(1,java.time.Duration.between(a,b).toMinutes())));
                double angle=Math.PI*(1-fraction);
                p.setColor(0xffffdf9e);
                c.drawCircle(w*.5f+(float)Math.cos(angle)*w*.43f,h*.8f-(float)Math.sin(angle)*h*.7f,dp(4),p);
            } catch(Exception ignored) {}
        }
    }
    private class WeatherSky extends View {
        Paint p=new Paint(3);
        WeatherSky(Context c) {
            super(c);
        }
        protected void onDraw(Canvas c) {
            float w=getWidth(),h=getHeight();
            int code=weather.code();
            boolean night=weather.current("is_day")==0;
            int mid=night?0xff50578b:code>=51?0xff62758d:code>=3?0xff91a1b3:0xff8f9de4;
            p.setShader(new LinearGradient(0,0,0,h,new int[]{
                weatherTop(),mid,weatherBase()
            },new float[]{
                0,.56f,1
            },Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,h,p);
            p.setShader(null);
            float x=w*.78f,y=h*.47f;
            if(code>=0&&code<=2) {
                p.setShader(new RadialGradient(x,y,w*.24f,new int[]{
                    0x77fff3d7,0x00fff3d7
                },null,Shader.TileMode.CLAMP));
                c.drawCircle(x,y,w*.24f,p);
                p.setShader(null);
                p.setColor(night?0xffdbe5fa:0xffffe4b1);
                c.drawCircle(x,y,w*.065f,p);
            }
            if(code>=2) {
                p.setColor(0x35e6edf9);
                for(int i=0;i<3;i++)c.drawOval(w*(.48f+i*.14f),h*(.43f-i*.055f),w*(.79f+i*.13f),h*(.55f-i*.055f),p);
            }
            Path a=new Path();
            a.moveTo(0,h*.8f);
            a.lineTo(w*.2f,h*.73f);
            a.lineTo(w*.43f,h*.79f);
            a.lineTo(w*.65f,h*.7f);
            a.lineTo(w,h*.78f);
            a.lineTo(w,h);
            a.lineTo(0,h);
            a.close();
            p.setColor(0x8832436c);
            c.drawPath(a,p);
            p.setShader(new LinearGradient(0,h*.77f,0,h,weatherBase()&0x00ffffff,weatherBase(),Shader.TileMode.CLAMP));
            c.drawRect(0,h*.77f,w,h,p);
            p.setShader(null);
        }
    }
    private class Graph extends View {
        Paint p=new Paint(3);
        int accent;
        Graph(Context c,int color) {
            super(c);
            accent=color;
        }
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w=getWidth(),h=getHeight(),pad=dp(8);
            p.setColor(0x26ffffff);
            p.setStrokeWidth(dp(1));
            for(int i=1;i<=3;i++)c.drawLine(pad,h*i/4,w-pad,h*i/4,p);
            float[] values={
                .72f,.62f,.68f,.45f,.34f,.22f
            };
            Path path=new Path();
            p.setColor(accent);
            p.setStrokeWidth(dp(2));
            p.setStyle(Paint.Style.STROKE);
            for(int i=0;i<values.length;i++) {
                float x=pad+(w-2*pad)*i/(values.length-1),y=h*values[i];
                if(i==0)path.moveTo(x,y);
                else path.lineTo(x,y);
            }
            c.drawPath(path,p);
            p.setStyle(Paint.Style.FILL);
            for(int i=0;i<values.length;i++)c.drawCircle(pad+(w-2*pad)*i/(values.length-1),h*values[i],dp(3),p);
        }
    }
    private class Landscape extends View {
        Paint p=new Paint(3);
        Landscape(Context c) {
            super(c);
        }
        void fill(Canvas c,int col,float... xy) {
            p.setShader(null);
            p.setColor(col);
            Path path=new Path();
            path.moveTo(xy[0],xy[1]);
            for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);
            path.close();
            c.drawPath(path,p);
        }
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w=getWidth(),h=getHeight();
            p.setShader(new LinearGradient(0,0,0,h,new int[]{
                top(),middle(),base()
            },new float[]{
                0,.64f,1
            },Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,h,p);
            p.setShader(null);
            float sx=w*.79f,sy=h*.58f,r=w*.20f;
            p.setShader(new RadialGradient(sx,sy,r,new int[]{
                0x99fff5cf,0x38ffddc8,0x00ffddc8
            },new float[]{
                0,.28f,1
            },Shader.TileMode.CLAMP));
            c.drawCircle(sx,sy,r,p);
            p.setShader(null);
            p.setColor(0xfff8e6c5);
            c.drawCircle(sx,sy,w*.047f,p);
            fill(c,dawn?0xff67617f:0xff485995,0,h*.78f,w*.12f,h*.72f,w*.25f,h*.76f,w*.42f,h*.67f,w*.55f,h*.74f,w*.72f,h*.69f,w*.91f,h*.75f,w,h*.70f,w,h,0,h);
            fill(c,dawn?0xff454263:0xff2a427a,0,h*.84f,w*.18f,h*.80f,w*.35f,h*.83f,w*.50f,h*.78f,w*.69f,h*.82f,w*.89f,h*.77f,w,h*.80f,w,h,0,h);
            // A small, original temple silhouette at the horizon, not a Samsung asset.
            float x=w*.77f,y=h*.80f,t=w*.16f,k=t*.56f;
            fill(c,dawn?0xff38354f:0xff21396d,x-t*.5f,y-k,x,y-k-t*.22f,x+t*.5f,y-k,x+t*.5f,y-k+t*.06f,x-t*.5f,y-k+t*.06f);
            p.setColor(dawn?0xff38354f:0xff21396d);
            for(int i=0;i<4;i++)c.drawRect(x-t*.38f+i*t*.23f,y-k+t*.08f,x-t*.30f+i*t*.23f,y,p);
            c.drawRect(x-t*.52f,y,x+t*.52f,y+t*.06f,p);
            p.setShader(new LinearGradient(0,h*.77f,0,h,new int[]{
                base()&0x00ffffff,base()
            },null,Shader.TileMode.CLAMP));
            c.drawRect(0,h*.77f,w,h,p);
            p.setShader(null);
        }
    }
}
