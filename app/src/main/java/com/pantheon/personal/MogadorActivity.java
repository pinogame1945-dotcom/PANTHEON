package com.pantheon.personal;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.AlarmClock;
import android.view.WindowManager;
import android.webkit.*;
import java.io.*;
import java.util.concurrent.*;
import org.json.*;

public final class MogadorActivity extends Activity {
    private static final String ROOT="https://appassets.androidplatform.net/mogador/";
    private static final ExecutorService HOME=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private WebView page;
    private SharedPreferences prefs;
    private Weather weather;
    private MogadorVoice voice;
    private MogadorLink link;
    private MogadorHome home;
    private boolean active,loaded;
    private long lastSync;
    private boolean historyRunning;
    private static final ExecutorService HISTORY=Executors.newSingleThreadExecutor();
    private final Runnable tick=new Runnable(){
        public void run(){
            if(!active||!loaded)return;
            weather.refresh(false);
            displayWeather();
            long now=System.currentTimeMillis();
            if(!historyRunning&&now-lastSync>=5000){
                lastSync=now;historyRunning=true;
                HISTORY.execute(()->{
                    java.util.ArrayList<String> bodies=new java.util.ArrayList<>();
                    try{
                        NexusCredentials credentials=new NexusCredentials(getApplicationContext());
                        if(credentials.ready("muse")){
                            JSONArray rows=new InboxClient(credentials.loadFor("muse"),"muse").history();
                            java.util.ArrayList<InboxClient.Message> messages=new java.util.ArrayList<>();
                            for(int i=0;i<rows.length();i++){
                                try{
                                    InboxClient.Message m=new InboxClient.Message(rows.getJSONObject(i),"muse");
                                    if(m.title.equals("MOGADOR/1")&&m.category.equals("spontaneous")&&m.body.length()<64000)messages.add(m);
                                }catch(Exception ignored){}
                            }
                            messages.sort(java.util.Comparator.comparing(m->m.created));
                            for(InboxClient.Message m:messages)bodies.add(m.body);
                        }
                    }catch(Exception e){Diagnostics.record(getApplicationContext(),"mogador_history",e);}
                    ui.post(()->{historyRunning=false;if(active&&loaded)for(String body:bodies)emit("inbox",body);});
                });
            }
            ui.postDelayed(this,5000);
        }
    };

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        prefs=getSharedPreferences("mogador",MODE_PRIVATE);
        home=new MogadorHome(this);
        weather=new Weather(this,this::displayWeather);
        voice=new MogadorVoice(this,this::emit);
        link=new MogadorLink(this,this::emit);
        page=new WebView(this);
        setContentView(page);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WebSettings settings=page.getSettings();
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
        settings.setJavaScriptEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        page.setWebChromeClient(new WebChromeClient());
        page.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){
                String url=req.getUrl().toString();
                try{
                    if(url.equals(ROOT+"index.html"))return asset("index.html","text/html");
                    if(url.equals(ROOT+"panel.js"))return asset("panel.js","application/javascript");
                    if(url.equals(ROOT+"default.mp4"))return asset("default.mp4","video/mp4");
                    if(url.equals(ROOT+"portrait.jpg"))return asset("portrait.jpg","image/jpeg");
                }catch(IOException ignored){}
                return new WebResourceResponse("text/plain","UTF-8",null);
            }
            private WebResourceResponse asset(String name,String mime)throws IOException{
                return new WebResourceResponse(mime,(mime.startsWith("image")||mime.startsWith("video"))?null:"UTF-8",getAssets().open("mogador/"+name));
            }
        });
        page.addJavascriptInterface(new Panel(),"Panel");
        page.loadUrl(ROOT+"index.html");
    }
    private final class Panel {
        @JavascriptInterface public void post(String data){
            if(data!=null&&data.length()<180000)ui.post(()->{
                if(isDestroyed()||!ROOT.concat("index.html").equals(page.getUrl()))return;
                try{command(new JSONObject(data));}catch(Exception e){emit("error","操作に失敗しました");}
            });
        }
    }
    private void command(JSONObject j)throws Exception{
        String type=j.getString("type"),v=j.optString("value");
        if(type.equals("ready")){
            loaded=true;movie();
            emit("restore",prefs.getString("display","{}"));
            emit("terminal",String.valueOf(prefs.getBoolean("terminal",false)));
            if(active)startPanel();
            return;
        }
        if(type.equals("save")){prefs.edit().putString("display",v).apply();return;}
        if(!active||!loaded)return;
        switch(type){
            case "terminal":prefs.edit().putBoolean("terminal",v.equals("true")).apply();break;
            case "back":finish();break;
            case "start":voice.start(false);break;
            case "repeat":voice.start(true);break;
            case "stop":voice.stop();break;
            case "speak":if(v.length()<=4000)voice.speak(v);break;
            case "ask":link.ask(j.getString("actor"),v,j.optString("context"));break;
            case "refresh":link.refresh(v);break;
            case "notice":link.notice(v);break;
            case "periodicSpeech":link.periodicSpeech(v);break;
            case "weather":weather.permission();break;
            case "nexus":startActivity(new Intent(this,NexusActivity.class));break;
            case "inbox":startActivity(new Intent(this,InboxActivity.class));break;
            case "settings":home.settings(this);break;
            case "device":
                String arg=j.getString("arg");
                HOME.execute(()->{
                    String result;
                    try{result=home.execute(v,arg);}catch(Exception e){result="受付を確認できません。設定と通信を確認してください";}
                    String msg=result;ui.post(()->{if(active)emit("device",msg);});
                });
                break;
            case "alarm":
                if(v.matches("([01][0-9]|2[0-3]):[0-5][0-9]")){
                    startActivity(new Intent(AlarmClock.ACTION_SET_ALARM)
                        .putExtra(AlarmClock.EXTRA_HOUR,Integer.parseInt(v.substring(0,2)))
                        .putExtra(AlarmClock.EXTRA_MINUTES,Integer.parseInt(v.substring(3)))
                        .putExtra(AlarmClock.EXTRA_MESSAGE,"MOGADOR").putExtra(AlarmClock.EXTRA_SKIP_UI,false));
                }
                break;
            case "video":
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("video/mp4")
                    .addCategory(Intent.CATEGORY_OPENABLE),913);
                break;
            case "resetVideo":prefs.edit().remove("movie").apply();movie();break;
        }
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        if(req!=913||result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        try{
            if(!"content".equals(uri.getScheme()))return;
            getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            prefs.edit().putString("movie",uri.toString()).apply();
            movie();
        }catch(Exception e){emit("error","動画を開けません");}
    }
    private void movie(){
        String uri=prefs.getString("movie","");
        if(uri.isEmpty()){emit("movie","");return;}
        HOME.execute(()->{
            try(InputStream in=getContentResolver().openInputStream(Uri.parse(uri))){
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                byte[] buffer=new byte[32768];
                for(int n;(n=in.read(buffer))!=-1;){
                    if(data.size()+n>12*1024*1024)throw new IOException();
                    data.write(buffer,0,n);
                }
                if(uri.equals(prefs.getString("movie",""))){
                    ui.post(()->emit("movie",""));
                    byte[] bytes=data.toByteArray();
                    for(int i=0;i<bytes.length;i+=49152){
                        String part=android.util.Base64.encodeToString(bytes,i,Math.min(49152,bytes.length-i),android.util.Base64.NO_WRAP);
                        ui.post(()->emit("chunk",part));
                    }
                    ui.post(()->emit("play",""));
                }
            }catch(Exception e){ui.post(()->emit("error","動画は12MB以下のMP4を指定してください"));}
        });
    }
    private void emit(String event,String value){
        if(!loaded||isDestroyed())return;
        page.evaluateJavascript("receive("+JSONObject.quote(event)+","+JSONObject.quote(value)+")",null);
    }
    private void displayWeather(){
        if(!active||!loaded)return;
        if(weather.data==null){emit("weather",weather.status);return;}
        double rain=weather.value("daily","precipitation_probability_max",0);
        emit("weather",weather.place+" · "+weather.temp()+" "+weather.condition()+" "+weather.highLow()+" "+weather.timeLabel());
        emit("laundry",Double.isNaN(rain)?"降水確率不明":"降水 "+(int)rain+"% · "+(rain>=40?"室内干し推奨":"外干し候補"));
    }
    private void startPanel(){
        ui.removeCallbacks(tick);ui.post(tick);
        link.resume();emit("visible","yes");
    }
    @Override protected void onResume(){
        super.onResume();active=true;page.onResume();weather.resume();voice.resume();
        if(loaded)startPanel();
    }
    @Override protected void onPause(){
        active=false;ui.removeCallbacks(tick);voice.pause();weather.pause();link.pause();
        emit("visible","no");page.onPause();super.onPause();
    }
    @Override public void onRequestPermissionsResult(int req,String[] permissions,int[] results){
        super.onRequestPermissionsResult(req,permissions,results);
        if(req==MogadorVoice.MIC)voice.permission(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED);
        if(req==Weather.REQUEST&&weather.allowed())weather.refresh(true);
    }
    @Override protected void onDestroy(){
        loaded=false;voice.close();ui.removeCallbacksAndMessages(null);
        page.removeJavascriptInterface("Panel");page.destroy();super.onDestroy();
    }
}
