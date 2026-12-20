package com.pantheon.personal;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.WebResourceRequest;
import android.widget.Toast;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Temporary diagnostic for the Weathernews rain/snow radar.
 * Records which weathernews.jp resources the page requests (observe only; the page is not modified),
 * re-downloads the candidate tiles / JSON / scripts once, and saves everything as one ZIP in Downloads.
 * Purpose: identify the precipitation-type layer's URL scheme and exact RGBA palette from real data.
 * Remove after the tile scheme is verified.
 */
final class RadarCapture {
    private static final long WINDOW=30*60*1000L;      // at most one capture per 30 minutes
    private static final long SETTLE=20*1000L;         // wait for MapLibre to request tiles
    private static final int MAX_FILES=80;
    private static final int MAX_FILE=3*1024*1024;
    private static final long MAX_TOTAL=25L*1024*1024;
    private static final Set<String> HEADERS=new HashSet<>(Arrays.asList("referer","origin","user-agent","accept","accept-language"));

    private static final Object LOCK=new Object();
    private static long started=0,lastCapture=0;
    private static boolean finishing=false;
    private static final LinkedHashMap<String,JSONObject> requests=new LinkedHashMap<>();
    private static String pageUrl="";

    private RadarCapture(){}

    static boolean isRainSnowPage(String url){
        return url!=null&&(url.startsWith("https://weathernews.jp/onebox/rainsnow/")||url.startsWith("https://www.weathernews.jp/onebox/rainsnow/"));
    }

    /** Called from shouldInterceptRequest (background thread). Never blocks or alters the request. */
    static void observe(WebResourceRequest request){
        try{
            Uri u=request.getUrl();
            String host=u.getHost();
            if(!"https".equals(u.getScheme())||host==null||!(host.equals("weathernews.jp")||host.endsWith(".weathernews.jp")))return;
            String url=u.toString();
            synchronized(LOCK){
                if(started==0||finishing)return;
                if(requests.containsKey(url)||requests.size()>=1500)return;
                JSONObject h=new JSONObject();
                for(Map.Entry<String,String> e:request.getRequestHeaders().entrySet())
                    if(e.getKey()!=null&&HEADERS.contains(e.getKey().toLowerCase(Locale.ROOT)))h.put(e.getKey(),e.getValue());
                requests.put(url,new JSONObject().put("url",url).put("method",request.getMethod())
                    .put("t_ms",System.currentTimeMillis()-started).put("main_frame",request.isForMainFrame()).put("headers",h));
            }
        }catch(Exception ignored){}
    }

    /** Called when the rain/snow page starts loading. */
    static void begin(String url){
        synchronized(LOCK){
            long now=System.currentTimeMillis();
            if(started!=0&&!finishing&&now-started>120000)started=0; // stale (page never finished)
            if(finishing||started!=0||now-lastCapture<WINDOW)return;
            started=now;pageUrl=url;requests.clear();
        }
    }

    /** Called after the page finished; saves the capture once tiles have had time to load. */
    static void scheduleFinish(android.webkit.WebView view){
        Context app=view.getContext().getApplicationContext();
        view.postDelayed(()->{
            synchronized(LOCK){
                if(started==0||finishing)return;
                finishing=true;
            }
            new Thread(()->{
                String result;
                try{result=save(app);}catch(Exception e){Diagnostics.record(app,"radar_capture",e);result=null;}
                String msg=result==null?"レーダー診断の保存に失敗しました":"レーダー診断を保存しました：ダウンロード/"+result;
                new android.os.Handler(android.os.Looper.getMainLooper()).post(()->Toast.makeText(app,msg,Toast.LENGTH_LONG).show());
                synchronized(LOCK){lastCapture=System.currentTimeMillis();started=0;finishing=false;requests.clear();}
            },"radar-capture").start();
        },SETTLE);
    }

    private static boolean candidate(String url){
        String p=Uri.parse(url).getPath();
        if(p==null)return false;
        p=p.toLowerCase(Locale.ROOT);
        return p.endsWith(".png")||p.endsWith(".webp")||p.endsWith(".jpg")||p.endsWith(".pbf")||p.endsWith(".mvt")
            ||p.endsWith(".json")||p.endsWith(".js")||p.contains("tile")||p.contains("radar")||p.contains("api");
    }

    private static String save(Context app)throws Exception{
        ArrayList<JSONObject> list;String page;long t0;
        synchronized(LOCK){list=new ArrayList<>(requests.values());page=pageUrl;t0=started;}
        SimpleDateFormat stamp=new SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US);
        String name="PANTHEON_radar_"+stamp.format(new Date(t0))+".zip";
        ByteArrayOutputStream zipBytes=new ByteArrayOutputStream();
        JSONArray manifest=new JSONArray();
        long total=0;int saved=0;
        try(ZipOutputStream zip=new ZipOutputStream(zipBytes)){
            for(JSONObject r:list){
                String url=r.getString("url");
                if(saved<MAX_FILES&&total<MAX_TOTAL&&"GET".equals(r.optString("method"))&&candidate(url)){
                    try{
                        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
                        try{
                            c.setConnectTimeout(6000);c.setReadTimeout(8000);
                            JSONObject h=r.optJSONObject("headers");
                            if(h!=null)for(Iterator<String> k=h.keys();k.hasNext();){String key=k.next();c.setRequestProperty(key,h.getString(key));}
                            int code=c.getResponseCode();
                            r.put("status",code).put("content_type",String.valueOf(c.getContentType()));
                            String lm=c.getHeaderField("Last-Modified");if(lm!=null)r.put("last_modified",lm);
                            if(code==200){
                                byte[] body=read(c.getInputStream());
                                if(body!=null){
                                    String file=String.format(Locale.US,"files/%03d_%s",saved,fileName(url));
                                    zip.putNextEntry(new ZipEntry(file));zip.write(body);zip.closeEntry();
                                    r.put("file",file).put("bytes",body.length);
                                    total+=body.length;saved++;
                                }else r.put("skipped","oversized");
                            }
                        }finally{c.disconnect();}
                    }catch(Exception e){r.put("error",e.getClass().getSimpleName()+": "+e.getMessage());}
                }
                manifest.put(r);
            }
            JSONObject meta=new JSONObject().put("page",page).put("captured_at",t0)
                .put("device",Build.MANUFACTURER+" "+Build.MODEL).put("sdk",Build.VERSION.SDK_INT)
                .put("note","Observed weathernews.jp requests while the PANTHEON rain/snow radar loaded. Cookies are not recorded.")
                .put("requests",manifest);
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(meta.toString(2).getBytes("UTF-8"));zip.closeEntry();
        }
        return write(app,name,zipBytes.toByteArray());
    }

    private static byte[] read(InputStream in)throws IOException{
        try(InputStream s=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[16384];int n;
            while((n=s.read(b))!=-1){out.write(b,0,n);if(out.size()>MAX_FILE)return null;}
            return out.toByteArray();
        }
    }

    private static String fileName(String url){
        Uri u=Uri.parse(url);
        String s=(u.getHost()+u.getPath()).replaceAll("[^A-Za-z0-9._-]","_");
        if(s.length()>120)s=s.substring(s.length()-120);
        return s;
    }

    private static String write(Context app,String name,byte[] data)throws IOException{
        if(Build.VERSION.SDK_INT>=29){
            ContentValues v=new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
            v.put(MediaStore.MediaColumns.MIME_TYPE,"application/zip");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS);
            Uri uri=app.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
            if(uri==null)throw new IOException("MediaStore insert failed");
            try(OutputStream out=app.getContentResolver().openOutputStream(uri)){
                if(out==null)throw new IOException("MediaStore open failed");
                out.write(data);
            }
            return name;
        }
        File dir=app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if(dir==null||(!dir.isDirectory()&&!dir.mkdirs()))throw new IOException("No download dir");
        try(FileOutputStream out=new FileOutputStream(new File(dir,name))){out.write(data);}
        return name;
    }
}
