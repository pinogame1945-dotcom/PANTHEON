package com.pantheon.personal;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.util.LruCache;
import android.view.View;
import android.view.ViewTreeObserver;
import java.time.*;
import java.io.*;
import android.util.AtomicFile;
import java.util.Random;
import java.util.concurrent.*;

final class LivingLandscape extends View {
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        },"pantheon-landscape");
        t.setDaemon(true);
        return t;
    });
    // Generated bitmaps only; no bundled background assets. Cache is bounded by bytes.
    private static final LruCache<String,Bitmap> CACHE=new LruCache<String,Bitmap>(10*1024*1024) {
        @Override protected int sizeOf(String key,Bitmap b) {
            return b.getAllocationByteCount();
        }
    };
    private static volatile LastFrame lastFrame;
    private static final class LastFrame {
        final int top,base;
        final Bitmap bitmap;
        LastFrame(int top,int base,Bitmap bitmap) {
            this.top=top;
            this.base=base;
            this.bitmap=bitmap;
        }
        boolean matches(int t,int b) {
            return top==t&&base==b;
        }
    }
    private final Weather weather;
    private final int top,base;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Rect visible=new Rect();
    private final RectF target=new RectF();
    private LinearGradient bottomBlend;
    private float bottomBlendHeight;
    private final float[] particles=new float[1200];
    private final Path bolt=new Path();
    private final ViewTreeObserver.OnScrollChangedListener scroll=this::wake;
    private final Runnable tick=this::invalidate;
    private Bitmap scene, fadeFrom;
    private long fadeStart;
    private final AtomicFile disk;
    private boolean diskChecked;
    private final Path placeholder=new Path();
    private String sceneKey="",pendingKey="",failedKey="";
    private Future<?> job;
    private long nextCheck;
    private final int kind,particleCount;
    private final boolean sleet;
    private float cloud,wind,drift;
    private final long start=SystemClock.uptimeMillis();

    LivingLandscape(Context c,Weather weather,boolean dawn,int top,int base) {
        super(c);
        this.weather=weather;
        long now=System.currentTimeMillis();
        int code=JmaNowcast.displayCode(weather.data,now);
        sleet=code==68;
        kind=ProceduralWeather.kind(code);
        particleCount=JmaNowcast.particleCount(code,JmaNowcast.level(weather.data,now),weather.current("precipitation"));
        this.top=top;
        this.base=base;
        disk=new AtomicFile(new File(c.getCacheDir(),"procedural-last-v4.cache"));
        LastFrame f=lastFrame;
        if(f!=null&&f.matches(top,base))scene=f.bitmap;
        Random random=new Random(934);
        for(int i=0;i<particles.length;i++)particles[i]=random.nextFloat();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    static LocalDateTime now(Weather w) {
        try {
            return LocalDateTime.now(ZoneId.of(w.data.optString("timezone")));
        } catch(Exception ignored) {
            return LocalDateTime.now();
        }
    }
    static float daylight(Weather w,LocalDateTime now) {
        LocalDateTime rise=now.toLocalDate().atTime(6,0),set=now.toLocalDate().atTime(18,0);
        try {
            LocalDateTime a=LocalDateTime.parse(w.item("daily","sunrise",0)),b=LocalDateTime.parse(w.item("daily","sunset",0));
            if(a.toLocalDate().equals(now.toLocalDate())&&b.isAfter(a)) {
                rise=a;
                set=b;
            }
        } catch(Exception ignored) {}
        return (float)((double)Duration.between(rise,now).toSeconds()/Math.max(1,Duration.between(rise,set).toSeconds()));
    }
    static int phase(float d) {
        if(d>=-.065f&&d<.075f)return ProceduralWeather.DAWN;
        if(d>.925f&&d<=1.065f)return ProceduralWeather.DUSK;
        return d<0||d>1?ProceduralWeather.NIGHT:ProceduralWeather.DAY;
    }
    static int themeTop(Weather w,boolean alternate) {
        int phase=phase(daylight(w,now(w))),kind=ProceduralWeather.kind(w.code());
        int c=(kind>=ProceduralWeather.CLOUDY?(phase==ProceduralWeather.NIGHT?ProceduralWeather.HEAVY_NIGHT:ProceduralWeather.HEAVY_DAY):ProceduralWeather.SKY[phase])[0];
        if(kind==ProceduralWeather.THUNDER)c=ProceduralWeather.shade(c,.68f);
        return alternate?ProceduralWeather.blend(c,0xff7b80c8,.18f):c;
    }
    static int themeBase(Weather w,boolean alternate) {
        int phase=phase(daylight(w,now(w))),kind=ProceduralWeather.kind(w.code());
        int c=new int[]{
            0xff101f3e,0xff0f2a4b,0xff0c1935,0xff070f24
        }
        [phase];
        if(kind>=ProceduralWeather.CLOUDY)c=phase==ProceduralWeather.NIGHT?0xff0a172b:0xff172738;
        return alternate?ProceduralWeather.blend(c,0xff343054,.30f):c;
    }
    private static float value(double a,float def) {
        return Double.isFinite(a)?(float)a:def;
    }
    private static float wrap(float a) {
        return a-(float)Math.floor(a);
    }
    private boolean active() {
        return isAttachedToWindow()&&isShown()&&getWindowVisibility()==VISIBLE&&hasWindowFocus()&&getGlobalVisibleRect(visible)&&!visible.isEmpty();
    }
    private void wake() {
        removeCallbacks(tick);
        if(active()) {
            nextCheck=0;
            invalidate();
        }
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnScrollChangedListener(scroll);
        wake();
    }
    @Override protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        if(job!=null)job.cancel(true);
        job=null;
        pendingKey="";
        if(getViewTreeObserver().isAlive())getViewTreeObserver().removeOnScrollChangedListener(scroll);
        super.onDetachedFromWindow();
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        wake();
    }
    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if(tick!=null)wake();
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        super.onSizeChanged(w,h,oldW,oldH);
        nextCheck=0;
    }
    private void request() {
        float progress=daylight(weather,now(weather));
        int phase=phase(progress);
        cloud=ProceduralWeather.clamp(value(weather.current("cloud_cover"),kind==0?0:kind==1?45:95)/100);
        wind=Math.max(0,Math.min(25,value(weather.current("wind_speed_10m"),2)));
        drift=(float)-Math.sin(Math.toRadians(value(weather.current("wind_direction_10m"),270)))*(.008f+wind*.003f);
        // Width cap keeps generation cost predictable; scene coordinates preserve composition.
        int w=Math.min(900,getWidth()),h=Math.max(1,Math.round(w*760f/900));
        if(w<=0)return;
        int bucket=phase==ProceduralWeather.DAY?Math.max(0,Math.min(12,(int)(progress*12))):0;
        int cover=Math.round(cloud*8);
        final int type=kind;
        final int moonBucket=phase==ProceduralWeather.NIGHT?LunarPhase.bucket(System.currentTimeMillis()):0;
        String key=w+":"+h+":"+phase+":"+type+":"+bucket+":"+cover+":"+moonBucket+":"+top+":"+base;
        if(key.equals(sceneKey)||key.equals(pendingKey)||key.equals(failedKey))return;
        Bitmap cached=CACHE.get(key);
        if(job!=null)job.cancel(true);
        job=null;
        pendingKey="";
        if(cached!=null) {
            showScene(cached);
            sceneKey=key;
            return;
        }
        pendingKey=key;
        final boolean tryDisk=!diskChecked&&scene==null;
        diskChecked=true;
        job=WORK.submit(()->{
            try {
                if(tryDisk) {
                    Bitmap prior=loadLast();
                    if(prior!=null&&!Thread.currentThread().isInterrupted()) {
                        post(()->{
                            if(isAttachedToWindow()&&key.equals(pendingKey)&&scene==null) {
                                scene=prior;
                                invalidate();
                            }
                        });
                    }
                }
                Bitmap result=new ProceduralWeather(w,h,phase,type,top,base,bucket/12f,cover/8f,moonBucket/(float)LunarPhase.BUCKETS).render();
                if(Thread.currentThread().isInterrupted())return;
                CACHE.put(key,result);
                lastFrame=new LastFrame(top,base,result);
                post(()->{
                    if(isAttachedToWindow()&&key.equals(pendingKey)) {
                        showScene(result);
                        sceneKey=key;
                        pendingKey="";
                        job=null;
                        invalidate();
                    }
                });
                saveLast(result);
            } catch(CancellationException ignored) {} catch(RuntimeException e) {
                android.util.Log.w("LivingLandscape","Procedural scene failed",e);
                post(()->{
                    if(key.equals(pendingKey)) {
                        failedKey=key;
                        pendingKey="";
                        job=null;
                        invalidate();
                    }
                });
            }
        });
    }
    private Bitmap loadLast() {
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(disk.openRead()))) {
            if(in.readInt()!=0x50414e54||in.readInt()!=top||in.readInt()!=base)return null;
            Bitmap b=BitmapFactory.decodeStream(in);
            if(b==null||b.getWidth()>900||b.getHeight()>760)return null;
            return b;
        } catch(IOException|RuntimeException ignored) {
            return null;
        }
    }
    private void saveLast(Bitmap b) {
        FileOutputStream file=null;
        try {
            file=disk.startWrite();
            DataOutputStream out=new DataOutputStream(file);
            out.writeInt(0x50414e54);
            out.writeInt(top);
            out.writeInt(base);
            if(!b.compress(Bitmap.CompressFormat.JPEG,92,out))throw new IOException("Cache encoding failed");
            out.flush();
            disk.finishWrite(file);
        } catch(IOException|RuntimeException ignored) {
            if(file!=null)disk.failWrite(file);
        }
    }
    private void showScene(Bitmap b) {
        if(scene==b)return;
        fadeFrom=scene;
        scene=b;
        fadeStart=ValueAnimator.areAnimatorsEnabled()?SystemClock.uptimeMillis():0;
        if(fadeStart==0)fadeFrom=null;
    }
    private void fallback(Canvas c,float w,float h) {
        p.setColor(Color.WHITE);
        p.setShader(new LinearGradient(0,0,0,h,new int[]{
            top,ProceduralWeather.blend(top,0xffaab3db,.37f),base
        },new float[]{
            0,.57f,1
        },Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,p);
        p.setShader(null);
        for(int layer=0;layer<3;layer++) {
            float level=.60f+layer*.10f;
            placeholder.reset();
            placeholder.moveTo(0,h);
            for(int i=0;i<=40;i++) {
                float u=i/40f;
                float y=level-.07f*(float)Math.sin(u*7+layer*1.7)-.023f*(float)Math.sin(u*20+layer);
                placeholder.lineTo(w*u,h*y);
            }
            placeholder.lineTo(w,h);
            placeholder.close();
            p.setColor(ProceduralWeather.blend(top,base,.45f+layer*.22f));
            c.drawPath(placeholder,p);
        }
        p.setColor(Color.WHITE);
        p.setShader(new LinearGradient(0,h*.74f,0,h,base&0x00ffffff,base,Shader.TileMode.CLAMP));
        c.drawRect(0,h*.74f,w,h,p);
        p.setShader(null);
    }
    // Uniform cover scaling. Keep the celestial disc and the temple in the
    // visible band on phone-sized heroes; on very wide views favor the terrain.
    // The source composition is 900x760 (including cached frames).
    private void sceneTarget(float sourceW,float sourceH,float w,float h) {
        float scale=Math.max(w/sourceW,h/sourceH);
        float width=sourceW*scale,height=sourceH*scale;
        float excess=Math.max(0,height-h);
        float unit=height/760f;
        float crop=Math.min(excess*.65f,145f*unit);
        // Keep the temple and enough foreground for the transition to base.
        crop=Math.min(excess,Math.max(crop,625f*unit-h));
        float left=(w-width)*.5f;
        target.set(left,-crop,left+width,height-crop);
    }
    private void drawScene(Canvas c,Bitmap bitmap,float w,float h) {
        if(bitmap!=null) {
            sceneTarget(bitmap.getWidth(),bitmap.getHeight(),w,h);
            c.drawBitmap(bitmap,null,target,p);
        } else {
            sceneTarget(900,760,w,h);
            c.save();
            c.translate(target.left,target.top);
            fallback(c,target.width(),target.height());
            c.restore();
        }
    }
    private void blendCroppedBottom(Canvas c,float w,float h) {
        if(target.bottom<=h+.5f)return;
        if(bottomBlend==null||bottomBlendHeight!=h) {
            bottomBlend=new LinearGradient(0,h*.84f,0,h,base&0x00ffffff,base,Shader.TileMode.CLAMP);
            bottomBlendHeight=h;
        }
        p.setColor(Color.WHITE);
        p.setShader(bottomBlend);
        c.drawRect(0,h*.84f,w,h,p);
        p.setShader(null);
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w=getWidth(),h=getHeight();
        if(w<=0||h<=0)return;
        long now=SystemClock.uptimeMillis();
        boolean active=active(),motion=ValueAnimator.areAnimatorsEnabled();
        if((active||scene==null)&&now>=nextCheck) {
            nextCheck=now+60000;
            request();
        }
        p.setColor(Color.WHITE);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        boolean fading=scene!=null&&fadeStart>0&&motion&&now-fadeStart<240;
        c.save();
        c.clipRect(0,0,w,h);
        if(fading) {
            drawScene(c,fadeFrom,w,h);
            p.setColor(Color.WHITE);
            p.setAlpha((int)(255*ProceduralWeather.smooth(0,240,now-fadeStart)));
            drawScene(c,scene,w,h);
            p.setAlpha(255);
        } else {
            fadeStart=0;
            fadeFrom=null;
            drawScene(c,scene,w,h);
        }
        blendCroppedBottom(c,w,h);
        c.restore();
        float time=motion?(now-start)/1000f:0f;
        if(kind==ProceduralWeather.RAIN||kind==ProceduralWeather.THUNDER||kind==ProceduralWeather.SNOW)weatherParticles(c,w,h,time,kind==ProceduralWeather.SNOW);
        // A low-opacity moving veil, independent from the cached detailed cloud banks.
        if(kind==ProceduralWeather.PARTLY||kind==ProceduralWeather.FOG) {
            float y=h*(kind==ProceduralWeather.FOG?.75f:.38f);
            for(int i=0;i<3;i++) {
                float x=wrap(i/3f+time*drift*.12f)*w;
                int color=kind==ProceduralWeather.FOG?0x179aabc4:0x0fe5e9f4;
                p.setColor(Color.WHITE);
                p.setShader(new RadialGradient(x,y,w*.36f,color,color&0xffffff,Shader.TileMode.CLAMP));
                c.save();
                c.scale(1,.26f,x,y);
                c.drawCircle(x,y,w*.36f,p);
                c.restore();
                p.setShader(null);
            }
        }
        if(kind==ProceduralWeather.THUNDER&&motion&&time%28<.22f&&scene!=null) {
            // One occasional distant bolt, no screen-wide strobe.
            bolt.reset();
            bolt.moveTo(w*.77f,h*.15f);
            bolt.lineTo(w*.73f,h*.27f);
            bolt.lineTo(w*.75f,h*.29f);
            bolt.lineTo(w*.68f,h*.41f);
            bolt.lineTo(w*.70f,h*.43f);
            bolt.lineTo(w*.63f,h*.57f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1,w*.003f));
            p.setColor(0xaadbe6ff);
            c.drawPath(bolt,p);
            p.setStyle(Paint.Style.FILL);
        }
        removeCallbacks(tick);
        if(active) {
            boolean precip=kind==ProceduralWeather.RAIN||kind==ProceduralWeather.THUNDER||kind==ProceduralWeather.SNOW;
            postDelayed(tick,fading?16:motion&&precip?50:motion&&(kind==ProceduralWeather.PARTLY||kind==ProceduralWeather.FOG)?100:60000);
        }
    }
    private void weatherParticles(Canvas c,float w,float h,float t,boolean allSnow) {
        int count=particleCount;
        for(int i=0;i<count;i++) {
            boolean snow=allSnow||(sleet&&(i&1)==0);
            float a=particles[i*4],b=particles[i*4+1],s=particles[i*4+2],z=particles[i*4+3];
            float y=wrap(b+t*(snow?.07f+s*.08f:.62f+s*.53f))*h;
            float x=wrap(a+t*drift*(snow?.65f:1.2f)+(snow?.014f*(float)Math.sin(t+i):0))*w;
            int alpha=(int)((35+z*85)*(1-.72f*y/h));
            p.setColor(Color.argb(alpha,snow?234:190,snow?242:213,snow?255:244));
            if(snow)c.drawCircle(x,y,w*(.0011f+s*.003f),p);
            else {
                p.setStrokeWidth(Math.max(1,w*(.0009f+z*.0012f)));
                float length=h*(.018f+s*.038f);
                c.drawLine(x,y,x+w*drift*.25f,y+length,p);
            }
        }
    }
}
