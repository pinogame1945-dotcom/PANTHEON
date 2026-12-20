package com.pantheon.personal;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.function.BooleanSupplier;

/** Weather detail screen and radar lifecycle, hosted by MainActivity to retain location and navigation state. */
final class WeatherScreen {
    private final Activity activity;
    private final Weather weather;
    private final boolean dawn;
    private final int white,muted;
    private final HomeUi homeUi;
    private final android.os.Handler refreshHandler;
    private final BooleanSupplier isOpen;
    private final Runnable closeScreen,openScreen,onWeatherChanged;
    private LinearLayout shell,body;
    private ScrollView scroll;

    WeatherScreen(Activity activity,Weather weather,boolean dawn,int white,int muted,android.os.Handler handler,BooleanSupplier isOpen,Runnable closeScreen,Runnable openScreen,Runnable onWeatherChanged){
        this.activity=activity;this.weather=weather;this.dawn=dawn;this.white=white;this.muted=muted;
        this.homeUi=new HomeUi(activity);this.refreshHandler=handler;this.isOpen=isOpen;
        this.closeScreen=closeScreen;this.openScreen=openScreen;this.onWeatherChanged=onWeatherChanged;
    }
    private int weatherDetailPage=0;
    private static final String[] DETAIL_TITLES={
        "詳細情報","風・空の状態","降水量","日の出・日の入り","月の情報","大気質"
    };
    private android.webkit.WebView radarView;
    private String radarLoadedUrl="";
    private static final String RAIN_SNOW_URL="https://weathernews.jp/onebox/rainsnow/";
    private boolean rainSnowRadar=false;
    private TextView radarSourceLabel,radarAttribution;
    private android.webkit.WebView fullRainSnow;
    private String selectedRadarUrl(){
        if(!rainSnowRadar)return weather.radarUrl();
        // The radar reads both query fields on mount, bypassing its nationwide bounds.
        // Keep the same three-decimal precision as the existing weather point.
        double lat=weather.latitude,lon=weather.longitude;
        if(!weather.allowed()||!Double.isFinite(lat)||!Double.isFinite(lon)
                ||Math.abs(lat)>90||Math.abs(lon)>180)return RAIN_SNOW_URL;
        return RAIN_SNOW_URL+String.format(java.util.Locale.US,"?lat=%.3f&lon=%.3f&gps=1",lat,lon);
    }
    private void switchRadar(){
        rainSnowRadar=!rainSnowRadar;
        if(radarSourceLabel!=null)radarSourceLabel.setText(rainSnowRadar?"ウェザーニュース・雨雪レーダー":"気象庁・高解像度降水ナウキャスト");
        if(radarAttribution!=null)radarAttribution.setText(rainSnowRadar?"出典：ウェザーニュース":"出典：気象庁");
        updateRadarLocation();
    }
    private boolean radarExpanded=false;
    private LinearLayout weatherHeroHost, weatherForecastHost, weatherDetailHost;
    private String weatherSnapshot="";
    private boolean deferredWeatherChange=false;
    private final Runnable weatherUiUpdate=this::updateIfVisible;
    private void updateIfVisible(){
        if(!activity.isFinishing()&&!activity.isDestroyed()&&isOpen.getAsBoolean()&&weatherHeroHost!=null)updateWeatherContent();
    }
    private android.app.Dialog radarDialog;

    void restorePage(int index){weatherDetailPage=Math.max(0,Math.min(DETAIL_TITLES.length-1,index));}
    int selectedPage(){return weatherDetailPage;}
    boolean deferIfMenuOpen(){
        if(activeMenu!=null&&activeMenu.isShowing()){deferredWeatherChange=true;return true;}
        return false;
    }
    void requestUpdate(){refreshHandler.removeCallbacks(weatherUiUpdate);refreshHandler.postDelayed(weatherUiUpdate,180);}
    void resumeRadar(){if(radarView!=null)radarView.onResume();}
    void pauseRadar(){if(radarView!=null)radarView.onPause();}
    private int dp(float n){return PantheonHeader.dp(activity,n);}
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
    private void stat(LinearLayout parent,String number,String label) {
        LinearLayout c=column();
        add(c,txt(number,29,white,true),-2);
        space(c,5);
        add(c,txt(label,12,muted,false),-2);
        weight(parent,c);
    }
    private int weatherBase() {
        return LivingLandscape.themeBase(weather,dawn);
    }
    private int weatherTop() {
        return LivingLandscape.themeTop(weather,dawn);
    }
    void renderWeather() {
        activity.getWindow().setStatusBarColor(weatherTop());
        activity.getWindow().setNavigationBarColor(weatherBase());
        activity.getWindow().getDecorView().setSystemUiVisibility(0);
        shell=column();
        shell.setBackgroundColor(weatherBase());
        activity.setContentView(shell);
        scroll=new WeatherRefreshScroll(activity);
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
        String stamp=weather.place+"|"+weather.updated+"|"+weather.timeLabel()+"|"+weather.warnings.summary()+"|"+weather.warnings.complete+"|"+weather.warnings.active.toString()+"|"+weather.busy+"|"+weather.radarUrl()+"|"+weather.nowcastSummary()+"|"+System.identityHashCode(weather.data)+"|"+System.identityHashCode(weather.air);
        if(stamp.equals(weatherSnapshot))return;
        weatherSnapshot=stamp;
        activity.getWindow().setStatusBarColor(weatherTop());
        activity.getWindow().setNavigationBarColor(weatherBase());
        shell.setBackgroundColor(weatherBase());
        weatherHeroHost.removeAllViews();
        weatherForecastHost.removeAllViews();
        weatherDetailHost.removeAllViews();
        FrameLayout hero=new FrameLayout(activity);
        add(weatherHeroHost,hero,245);
        hero.addView(new LivingLandscape(activity,weather,dawn,weatherTop(),weatherBase()),new FrameLayout.LayoutParams(-1,-1));
        LinearLayout head=column();
        head.setPadding(dp(24),dp(12),dp(24),dp(12));
        hero.addView(head,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout bar=PantheonHeader.create(activity,"⌖  "+weather.place,white,()->{
            closeScreen.run();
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
                add(body,new WeatherDetailPager(activity),-2);
            }
        } finally {
            body=originalBody;
        }
        updateRadarLocation();
    }
    private void updateRadarLocation() {
        if(radarView==null)return;
        String url=selectedRadarUrl();
        if(url.equals(radarLoadedUrl))return;
        radarLoadedUrl=url;
        radarView.loadUrl(url);
        if(fullRainSnow!=null&&rainSnowRadar)fullRainSnow.loadUrl(url);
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
        int bg=isOpen.getAsBoolean()?(weather.current("is_day")==0?0xff25365d:0xff294a78):(dawn?0xff50436d:0xff253e6d);
        activeMenu=PantheonMenu.show(anchor,bg,white,labels,icons,selected);
        activeMenu.setOnDismissListener(()->{
            activeMenu=null;
            if(deferredWeatherChange) {
                deferredWeatherChange=false;
                onWeatherChanged.run();
            }
        });
    }
    private void refreshWeather() {
        if(weather.busy) {
            Toast.makeText(activity,"更新中です",Toast.LENGTH_SHORT).show();
            return;
        }
        weather.permission();
        if(radarView!=null)radarView.reload();
    }
    private void weatherMenu(View anchor) {
        menu(anchor,new String[]{
            "天気を更新","気象警報・注意報","情報提供元","降雨接近通知"
        },new String[]{
            "refresh","warning","external","warning"
        },i->{
            switch(i) {
                case 0:refreshWeather();
                break;
                case 1:weatherPanel("気象警報・注意報",this::warningCard);
                break;
                case 2:weatherPanel("情報提供元",this::sourceCard);
                break;
                case 3:RainAlertJob.settings(activity,()->weather.refresh(true));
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
        android.app.Dialog dialog=new android.app.Dialog(activity,android.R.style.Theme_Material_NoActionBar);
        LinearLayout root=column();
        root.setBackgroundColor(weatherBase());
        LinearLayout close=PantheonHeader.create(activity,title,white,dialog::dismiss,null,null);
        close.setPadding(dp(16),0,dp(16),0);
        add(root,close,56);
        ScrollView panel=new ScrollView(activity);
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
        add(c,txt(weather.nowcastSummary(),12,muted,false),-2);
        space(c,8);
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
    void addHeroWarning(FrameLayout hero) {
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
        HorizontalScrollView hs=new HorizontalScrollView(activity);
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
            FrameLayout slot=new FrameLayout(activity);
            add(col,slot,70);
            if(Double.isFinite(v)&&v>0) {
                View bar=new View(activity);
                bar.setBackground(rounded(0xff78bdf2,4));
                FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(dp(16),Math.max(dp(2),(int)(dp(66)*v/max)),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
                slot.addView(bar,bp);
            } else if(Double.isFinite(v)) {
                View line=new View(activity);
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
            activity.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(url)));
        } catch(Exception e) {
            Toast.makeText(activity,"ブラウザを開けません",Toast.LENGTH_SHORT).show();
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
        android.webkit.WebView w=new android.webkit.WebView(activity);
        w.setBackgroundColor(0xfff1f3f5);
        if(compact)w.setAlpha(0f);
        android.webkit.WebSettings settings=w.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setGeolocationEnabled(true);
        w.setWebChromeClient(new android.webkit.WebChromeClient(){
            @Override public void onGeolocationPermissionsShowPrompt(String origin,android.webkit.GeolocationPermissions.Callback callback){
                android.net.Uri u=android.net.Uri.parse(origin);
                boolean trusted="https".equals(u.getScheme())&&("weathernews.jp".equals(u.getHost())||"www.weathernews.jp".equals(u.getHost()))&&(u.getPort()==-1||u.getPort()==443);
                callback.invoke(origin,trusted&&weather.allowed(),false);
            }
        });
        w.setWebViewClient(new android.webkit.WebViewClient() {
            private boolean initialized=false;
            @Override public void onPageStarted(android.webkit.WebView view,String url,Bitmap favicon) {
                super.onPageStarted(view,url,favicon);
                if(RadarCapture.isRainSnowPage(url))RadarCapture.begin(url);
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
                if(RadarCapture.isRainSnowPage(url))RadarCapture.scheduleFinish(view);
                if(compact&&(url.startsWith("https://weathernews.jp/")||url.startsWith("https://www.weathernews.jp/"))){
                    if(!initialized){initialized=true;applyCompactRainSnow(view);}
                }
                if(compact&&!initialized&&url.startsWith("https://www.jma.go.jp/bosai/nowc/")) {
                    initialized=true;
                    applyCompactRadar(view);
                    int token=radarInitGeneration;
                    view.postDelayed(()->{
                        if(view==radarView&&token==radarInitGeneration)nudgeRadarSize(view,token);
                    },1600);
                }
            }
            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(android.webkit.WebView view,android.webkit.WebResourceRequest request) {
                RadarCapture.observe(request); // diagnostic, observe only
                return super.shouldInterceptRequest(view,request);
            }
            @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView view,android.webkit.WebResourceRequest request) {
                if(!request.isForMainFrame())return false;
                android.net.Uri u=request.getUrl();
                String host=u.getHost();
                if("https".equals(u.getScheme())&&("www.jma.go.jp".equals(host)||"www.data.jma.go.jp".equals(host)||"weathernews.jp".equals(host)||"www.weathernews.jp".equals(host)))return false;
                if("https".equals(u.getScheme()))external(u.toString());
                return true;
            }
        });
        w.setOnTouchListener((v,event)->{
            int a=event.getActionMasked();
            if(compact&&!rainSnowRadar) {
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
    private void applyCompactRainSnow(android.webkit.WebView view) {
        view.evaluateJavascript("(function(){var n=0;function fit(){var m=document.querySelector('.zoomMap .map-container.maplibregl-map');if(!m){if(n++<40)setTimeout(fit,250);return;}var p=m.parentElement;var style=document.getElementById('pantheon-rainsnow');if(!style){style=document.createElement('style');style.id='pantheon-rainsnow';style.textContent='html,body{overflow:hidden!important;margin:0!important;} .globalHeader,.map__balloon{display:none!important;} .pantheon-rainsnow-map{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;z-index:2147483000!important;margin:0!important;} .pantheon-rainsnow-map .map-container{width:100%!important;height:100%!important;}';document.head.appendChild(style);}p.classList.add('pantheon-rainsnow-map');window.dispatchEvent(new Event('resize'));setTimeout(function(){window.dispatchEvent(new Event('resize'));},350);}fit();})();",null);
        view.postDelayed(()->{if(view==radarView)view.setAlpha(1f);},1200);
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
        radarView.evaluateJavascript("(function(){var out=[];var els=document.querySelectorAll('body *');for(var i=0;i<els.length&&out.length<220;i++){var e=els[i],r=e.getBoundingClientRect(),st=getComputedStyle(e);if(r.width<12||r.height<10||r.bottom<0||r.top>innerHeight||st.display==='none')continue;if(e.tagName==='IMG'&&(!e.id&&!e.className))continue;if(e.id||e.className||e.matches('button,a,input,[role]')){var cl=typeof e.className==='string'?e.className:e.className.baseVal||'';out.push(e.tagName+' #'+e.id+' .'+cl+' '+Math.round(r.x)+','+Math.round(r.y)+' '+Math.round(r.width)+'x'+Math.round(r.height)+' '+st.visibility+' '+(e.getAttribute('aria-label')||e.getAttribute('title')||'').slice(0,100));}}var wn=document.querySelector('.zoomMap .maplibregl-map');if(wn){var q=new URLSearchParams(location.search),pin=wn.querySelector('.current-marker'),box=wn.getBoundingClientRect(),pt=pin&&pin.getBoundingClientRect();var sample='';try{var c=wn.querySelector('canvas.maplibregl-canvas');if(!c||!pt)throw Error('canvas or marker missing');var b=c.getBoundingClientRect(),x=Math.floor((pt.left+pt.width/2-b.left)*c.width/b.width),y=Math.floor((pt.bottom-b.top)*c.height/b.height);if(x<0||y<0||x>=c.width||y>=c.height)throw Error('point outside canvas');var d=document.createElement('canvas');d.width=5;d.height=5;var ctx=d.getContext('2d');ctx.drawImage(c,x-2,y-2,5,5,0,0,5,5);var v=ctx.getImageData(0,0,5,5).data;var colors=[];for(var k=0;k<25;k++){var i=k*4;colors.push(Array.from(v.slice(i,i+4)).join(','));}sample=' pixel='+x+','+y+' buffer='+c.width+'x'+c.height+' centerRGBA='+colors[12]+' neighborhoodRGBA='+colors.join(';');}catch(e){sample=' pixelError='+e.message;}return 'WNI MapLibre '+wn.clientWidth+'x'+wn.clientHeight+' point='+(q.has('lat')&&q.has('lon'))+' markerOffset='+(pt?Math.round(pt.left+pt.width/2-box.left-box.width/2)+','+Math.round(pt.bottom-box.top-box.height/2):'missing')+sample+'\\n'+out.join('\\n');}var m=document.querySelector('.jmatile-map.leaflet-container');var r=window.__pantheonCompactV3;return 'JMA DOM '+innerWidth+'x'+innerHeight+' MAP '+(m?m.clientWidth+'x'+m.clientHeight:'not found')+' LEAFLET '+(r?r.method+' '+r.size+' calls='+r.calls:'unavailable')+'\\n'+out.join('\\n');})();",raw->{
            try {
                String value=new org.json.JSONArray("["+raw+"]").getString(0);
                if(value.startsWith("WNI MapLibre")&&android.os.Build.VERSION.SDK_INT>=26){copyRadarScreenPixels(value);return;}
                android.content.ClipboardManager cb=(android.content.ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);
                cb.setPrimaryClip(android.content.ClipData.newPlainText("Radar DOM",value));
                Toast.makeText(activity,"表示構造をコピーしました",Toast.LENGTH_SHORT).show();
            } catch(Exception e) {
                Toast.makeText(activity,"解析結果を取得できません",Toast.LENGTH_SHORT).show();
            }
        });
    }
    private void copyRadarScreenPixels(String report) {
        final android.webkit.WebView view=radarView;
        if(view==null)return;
        final String probeUrl=selectedRadarUrl();
        view.evaluateJavascript("(function(){var c=document.querySelector('.zoomMap canvas.maplibregl-canvas'),p=document.querySelector('.zoomMap .current-marker');if(!c||!p)return null;var b=c.getBoundingClientRect(),r=p.getBoundingClientRect();var x=(r.left+r.width/2)/innerWidth,y=r.bottom/innerHeight;var style=document.createElement('style');style.id='pantheon-pixel-probe';style.textContent='.zoomMap .current-marker,.zoomMap [class*=overlay]{visibility:hidden!important}';document.head.appendChild(style);return [x,y];})()",raw->{
            try {
                org.json.JSONArray point=new org.json.JSONArray(raw);
                final double x=point.getDouble(0),y=point.getDouble(1);
                view.postDelayed(()->{
                    try {
                        if(view!=radarView||!view.isShown())throw new IllegalStateException("view unavailable");
                        int[] pos=new int[2];view.getLocationInWindow(pos);
                        int px=pos[0]+(int)Math.round(x*view.getWidth()),py=pos[1]+(int)Math.round(y*view.getHeight());
                        Bitmap bitmap=Bitmap.createBitmap(5,5,Bitmap.Config.ARGB_8888);
                        android.view.PixelCopy.request(activity.getWindow(),new Rect(px-2,py-2,px+3,py+3),bitmap,result->{
                            String extra=" PixelCopy="+result;
                            if(result==android.view.PixelCopy.SUCCESS){
                                StringBuilder colors=new StringBuilder();
                                int snowVotes=0,rainVotes=0;int[] bins=new int[15];
                                for(int j=0;j<5;j++)for(int i=0;i<5;i++){int c=bitmap.getPixel(i,j);int band=JmaNowcast.radarColor(c);if(band>=0){bins[band]++;if(band>=10)snowVotes++;else if(band<5)rainVotes++;}if(colors.length()>0)colors.append(';');colors.append(String.format(java.util.Locale.US,"%08X",c));}
                                extra+=" screenCenterARGB="+String.format(java.util.Locale.US,"%08X",bitmap.getPixel(2,2))+" screenNeighborhoodARGB="+colors+" snowVotes="+snowVotes+"/25 rainVotes="+rainVotes+"/25";
                                if(view==radarView&&probeUrl.equals(selectedRadarUrl())&&probeUrl.equals(radarLoadedUrl)&&probeUrl.contains("?lat=")&&report.contains("point=true")&&report.matches("(?s).*markerOffset=-?[0-2],-?[0-2] .*")){
                                    int center=JmaNowcast.radarColor(bitmap.getPixel(2,2));
                                    int phase=snowVotes>=20&&center>=10?2:rainVotes>=20&&center>=0&&center<5?0:-1;
                                    int strength=1;
                                    if(phase>=0){int best=0;for(int i=0;i<5;i++)if(bins[phase*5+i]>best){best=bins[phase*5+i];strength=i+1;}}
                                    weather.recordRadarPhase(phase,strength);
                                    extra+=" radarPhase="+phase+" radarStrength="+strength;
                                }
                            }
                            bitmap.recycle();finishRadarScreenProbe(view,report,extra);
                        },new android.os.Handler(android.os.Looper.getMainLooper()));
                    }catch(Exception e){finishRadarScreenProbe(view,report," PixelCopyError="+e.getMessage());}
                },250);
            }catch(Exception e){finishRadarScreenProbe(view,report," PixelCopyError="+e.getMessage());}
        });
    }
    private void finishRadarScreenProbe(android.webkit.WebView view,String report,String extra){
        if(view==radarView)view.evaluateJavascript("(function(){var s=document.getElementById('pantheon-pixel-probe');if(s)s.remove();})()",null);
        int line=report.indexOf('\n');
        String value=line<0?report+extra:report.substring(0,line)+extra+report.substring(line);
        android.content.ClipboardManager cb=(android.content.ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);
        cb.setPrimaryClip(android.content.ClipData.newPlainText("Radar DOM",value));
        Toast.makeText(activity,"ピクセル診断をコピーしました",Toast.LENGTH_SHORT).show();
    }
    void releaseRadar() {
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
        shell=null;
        body=null;
        scroll=null;
    }
    void destroy() {
        if(activeMenu!=null)activeMenu.dismiss();
        if(radarDialog!=null)radarDialog.dismiss();
        releaseRadar();
    }
    private void radarCard() {
        LinearLayout c=card(body);
        LinearLayout bar=row();
        LinearLayout labels=column();
        add(labels,txt("雨雲の動き",22,white,true),-2);
        space(labels,5);
        radarSourceLabel=txt(rainSnowRadar?"ウェザーニュース・雨雪レーダー":"気象庁・高解像度降水ナウキャスト",13,muted,false);
        add(labels,radarSourceLabel,-2);
        weight(bar,labels);
        addMenuIcon(bar,"雨雲レーダーの操作",anchor->menu(anchor,new String[]{
            "全画面で表示","公式サイトを開く","表示構造をコピー（調整用）","レーダーを更新","雨雲／雨雪レーダー切替"
        },new String[]{
            "fullscreen","external","copy","refresh","refresh"
        },i->{
            switch(i) {
                case 0:fullRadar();
                break;
                case 1:external(selectedRadarUrl());
                break;
                case 2:copyRadarDom();
                break;
                case 3:if(radarView!=null)radarView.reload();
                break;
                case 4:switchRadar();
                break;
            }
        }));
        add(c,bar,-2);
        space(c,12);
        String url=selectedRadarUrl();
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
        radarAttribution=txt(rainSnowRadar?"出典：ウェザーニュース":"出典：気象庁",11,muted,false);
        add(c,radarAttribution,-2);
    }
    private void fullRadar() {
        if(radarDialog!=null)return;
        android.app.Dialog dialog=new android.app.Dialog(activity,android.R.style.Theme_Material_NoActionBar);
        radarDialog=dialog;
        LinearLayout root=column();
        root.setBackgroundColor(weatherBase());
        LinearLayout close=PantheonHeader.create(activity,rainSnowRadar?"雨雪レーダー · ウェザーニュース":"雨雲の動き · 気象庁",white,dialog::dismiss,null,null);
        close.setPadding(dp(16),0,dp(16),0);
        add(root,close,56);
        android.webkit.WebView w=jmaWeb(selectedRadarUrl(),false);
        if(rainSnowRadar)fullRainSnow=w;
        root.addView(w,new LinearLayout.LayoutParams(-1,0,1));
        dialog.setContentView(root);
        dialog.setOnDismissListener(d->{
            if(fullRainSnow==w)fullRainSnow=null;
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
        clickable(c,0x25000000,24,openScreen);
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
        HorizontalScrollView hsv=new HorizontalScrollView(activity);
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
            add(col,new WeatherGlyph(activity,Weather.currentCode(weather.value("hourly","weather_code",i)),weather.value("hourly","is_day",i)==0),30);
            space(col,8);
            temps[j]=weather.value("hourly","temperature_2m",i);
            TextView num=txt(Weather.fmt(temps[j],"°"),19,white,true);
            num.setGravity(Gravity.CENTER);
            add(col,num,-2);
        }
        add(block,items,-2);
        space(block,5);
        block.addView(new TempGraph(activity,temps),new LinearLayout.LayoutParams(dp(58*n),dp(52)));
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
            r.addView(new WeatherGlyph(activity,Weather.currentCode(weather.value("daily","weather_code",i)),false),new LinearLayout.LayoutParams(dp(29),dp(29)));
            TextView rain=txt(Weather.fmt(weather.value("daily","precipitation_probability_max",i),"%"),12,0xffa7ccee,false);
            rain.setGravity(Gravity.CENTER);
            r.addView(rain,new LinearLayout.LayoutParams(dp(43),-2));
            double low=weather.value("daily","temperature_2m_min",i),high=weather.value("daily","temperature_2m_max",i);
            TextView lo=txt(Weather.fmt(low,"°"),14,0xffa7d7ff,true);
            lo.setGravity(Gravity.END);
            r.addView(lo,new LinearLayout.LayoutParams(dp(31),-2));
            r.addView(new RangeBar(activity,low,high,min,max),new LinearLayout.LayoutParams(0,dp(18),1));
            TextView hi=txt(Weather.fmt(high,"°"),14,white,true);
            hi.setGravity(Gravity.END);
            r.addView(hi,new LinearLayout.LayoutParams(dp(32),-2));
            add(c,r,46);
            if(i<n-1) {
                View sep=new View(activity);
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
        r.addView(new SunArc(activity),new LinearLayout.LayoutParams(dp(120),dp(64)));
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
}
