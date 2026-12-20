package com.pantheon.personal;

import android.app.Activity;
import android.os.Bundle;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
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
    private WeatherScreen weatherScreen;
    private final android.os.Handler refreshHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable periodic=new Runnable() {
        public void run() {
            if(weather!=null)weather.refresh(false);
            refreshHandler.postDelayed(this,300000);
        }
    };
    private void weatherChanged() {
        if(isFinishing()||isDestroyed())return;
        if(weatherScreen!=null&&weatherScreen.deferIfMenuOpen())return;
        if(weatherPage) {
            weatherScreen.requestUpdate();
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
        weatherScreen.resumeRadar();
        weather.resume();
        RainAlertJob.schedule(this);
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
        weatherScreen.pauseRadar();
        weather.pause();
        if(localClipboard!=null&&localClipListener!=null) {
            localClipboard.removePrimaryClipChangedListener(localClipListener);
            localClipListener=null;
        }
        super.onPause();
    }
    @Override public void onRequestPermissionsResult(int req,String[] p,int[] grants) {
        super.onRequestPermissionsResult(req,p,grants);
        if(RainAlertJob.permissionResult(req)) {
            RainAlertJob.schedule(this);
            if(weather.allowed())weather.refresh(true);
        }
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
        weatherScreen=new WeatherScreen(this,weather,dawn,white,muted,refreshHandler,()->weatherPage,()->{weatherPage=false;render();},this::openWeather,this::weatherChanged);
        if(b!=null) {
            page=b.getInt("page");
            module=-1;
            weatherPage=b.getBoolean("weatherPage");
            weatherScreen.restorePage(b.getInt("weatherDetailPage"));
        }
        if("com.pantheon.personal.WIDGET_WEATHER".equals(getIntent().getAction())) {
            page=0;
            module=-1;
            weatherPage=true;
        }
        render();
        if(b==null && android.content.Intent.ACTION_MAIN.equals(getIntent().getAction())
                && getSharedPreferences("mogador",MODE_PRIVATE).getBoolean("terminal",false))
            startActivity(new android.content.Intent(this,MogadorActivity.class));
    }
    @Override protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if("com.pantheon.personal.WIDGET_WEATHER".equals(intent.getAction())) {
            page=0;
            module=-1;
            openWeather();
        }
    }
    @Override public void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putBoolean("dawn",dawn);
        b.putInt("page",page);
        b.putInt("module",module);
        b.putBoolean("weatherPage",weatherPage);
        b.putInt("weatherDetailPage",weatherScreen.selectedPage());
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
        if(!weatherPage)weatherScreen.releaseRadar();
        if(weatherPage) {
            shell=null;
            body=null;
            nav=null;
            scroll=null;
            weatherScreen.renderWeather();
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
        if(module<0){
            TextView shortcut=txt("＋ アイコン",13,white,true);
            shortcut.setGravity(Gravity.CENTER);
            shortcut.setContentDescription("ホーム画面にモジュールアイコンを追加");
            shortcut.setOnClickListener(v->ModuleShortcuts.show(this,dawn));
            bar.addView(shortcut,new LinearLayout.LayoutParams(dp(90),-1));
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
            weatherScreen.addHeroWarning(hero);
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
        memoriaModule(body);
        mimirModule(body);
        clipboardModule(body);
        notificationModule(body);
        monitorModule(body);
        chronosModule(body);
        atlasModule(body);
        gateModule(body);
        argusModule(body);
        mogadorModule(body);
        nexusModule(body);
        inboxModule(body);
    }
    private void mogadorModule(LinearLayout parent) {
        LinearLayout c=card(parent),r=row();
        TextView icon=txt("MO",19,0xffa2d5ff,true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(rounded(0x18ffffff,16));
        r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout words=column();
        words.setPadding(dp(14),0,dp(4),0);
        add(words,txt("MOGADOR",18,white,true),-2);
        space(words,5);
        add(words,txt("音声端末・予定・家電操作",12,muted,false),-2);
        weight(r,words);
        r.addView(txt("›",27,muted,false));
        add(c,r,-2);
        clickable(c,0x25000000,24,()->{
            android.content.Intent i=new android.content.Intent(this,MogadorActivity.class);
            i.putExtra("dawn",dawn);
            startActivity(i);
        });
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
    private void mimirModule(LinearLayout parent) {
        LinearLayout c=card(parent),r=row();
        TextView icon=txt("MI",19,0xffc8dfff,true);
        icon.setGravity(Gravity.CENTER);icon.setBackground(rounded(0x18ffffff,16));
        r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout words=column();words.setPadding(dp(14),0,dp(4),0);
        add(words,txt("MIMIR",18,white,true),-2);space(words,5);
        add(words,txt("AI知識収集・個人図書館",12,muted,false),-2);
        weight(r,words);r.addView(txt("›",27,muted,false));add(c,r,-2);
        clickable(c,0x25000000,24,()->{
            android.content.Intent i=new android.content.Intent(this,MimirActivity.class);
            i.putExtra("dawn",dawn);startActivity(i);
        });
    }
    private void memoriaModule(LinearLayout parent) {
        LinearLayout c=card(parent),r=row();
        TextView icon=txt("⌕",26,0xffc8dfff,true);
        icon.setGravity(Gravity.CENTER);icon.setBackground(rounded(0x18ffffff,16));
        r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout words=column();words.setPadding(dp(14),0,dp(4),0);
        add(words,txt("MEMORIA",18,white,true),-2);space(words,5);
        add(words,txt("通知・メモ・AI・行動を横断検索",12,muted,false),-2);
        weight(r,words);r.addView(txt("›",27,muted,false));add(c,r,-2);
        clickable(c,0x25000000,24,()->{
            android.content.Intent i=new android.content.Intent(this,MemoriaActivity.class);
            i.putExtra("dawn",dawn);startActivity(i);
        });
    }
    private void argusModule(LinearLayout parent) {
        LinearLayout c=card(parent),r=row();
        TextView icon=txt("AR",19,0xffa5e8d3,true);
        icon.setGravity(Gravity.CENTER);
        r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout words=column();words.setPadding(dp(14),0,dp(4),0);
        add(words,txt("ARGUS",18,white,true),-2);space(words,5);
        add(words,txt("X · 情報監視・保存",12,muted,false),-2);
        weight(r,words);r.addView(txt("›",27,muted,false));add(c,r,-2);
        clickable(c,0x25000000,24,()->{
            android.content.Intent i=new android.content.Intent(this,ArgusActivity.class);
            i.putExtra("dawn",dawn);startActivity(i);
        });
    }
    private void gateModule(LinearLayout parent) {
        LinearLayout c=card(parent),r=row();
        TextView icon=txt("GT",19,0xffa5e8d3,true);
        icon.setGravity(Gravity.CENTER);icon.setBackground(rounded(0x18ffffff,16));
        r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout words=column();words.setPadding(dp(14),0,dp(4),0);
        add(words,txt("GATE",18,white,true),-2);space(words,5);
        add(words,txt("FIT PLACE · 入退館・混雑状況",12,muted,false),-2);
        weight(r,words);r.addView(txt("›",27,muted,false));add(c,r,-2);
        clickable(c,0x25000000,24,()->{
            android.content.Intent i=new android.content.Intent(this,GateActivity.class);
            i.putExtra("dawn",dawn);startActivity(i);
        });
    }
    private void atlasModule(LinearLayout parent) {
        LinearLayout c=card(parent),r=row();
        TextView icon=txt("AT",19,0xffa5e8d3,true);
        icon.setGravity(Gravity.CENTER);icon.setBackground(rounded(0x18ffffff,16));
        r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout words=column();words.setPadding(dp(14),0,dp(4),0);
        add(words,txt("ATLAS",18,white,true),-2);space(words,5);
        add(words,txt("受動測位・移動状態の実験",12,muted,false),-2);
        weight(r,words);r.addView(txt("›",27,muted,false));add(c,r,-2);
        clickable(c,0x25000000,24,()->{
            android.content.Intent i=new android.content.Intent(this,AtlasActivity.class);
            i.putExtra("dawn",dawn);startActivity(i);
        });
    }
    private void chronosModule(LinearLayout parent) {
        LinearLayout c=card(parent),r=row();
        TextView icon=txt("CH",19,0xffa5e8d3,true);
        icon.setGravity(Gravity.CENTER);icon.setBackground(rounded(0x18ffffff,16));
        r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout words=column();words.setPadding(dp(14),0,dp(4),0);
        add(words,txt("CHRONOS",18,white,true),-2);space(words,5);
        add(words,txt("一日のスマホ行動・タイムライン",12,muted,false),-2);
        weight(r,words);r.addView(txt("›",27,muted,false));add(c,r,-2);
        clickable(c,0x25000000,24,()->{
            android.content.Intent i=new android.content.Intent(this,ChronosActivity.class);
            i.putExtra("dawn",dawn);startActivity(i);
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
        memoriaModule(body);
        mimirModule(body);
        LinearLayout w=card(body);
        heading(w,"天気","現在地・時間別・10日間予報");
        clickable(w,0x25000000,24,this::openWeather);
        clipboardModule(body);
        notificationModule(body);
        monitorModule(body);
        chronosModule(body);
        atlasModule(body);
        gateModule(body);
        argusModule(body);
        mogadorModule(body);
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
    @Override protected void onDestroy(){
        if(weatherScreen!=null)weatherScreen.destroy();
        super.onDestroy();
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
