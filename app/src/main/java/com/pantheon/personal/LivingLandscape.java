package com.pantheon.personal;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewTreeObserver;
import java.time.*;
import java.util.Random;

/** Original layered weather illustration. No external images or animation dependencies. */
final class LivingLandscape extends View {
    private final Weather weather;
    private final int top, base;
    private final boolean dawn;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Rect visible = new Rect();
    private final float[] seeds = new float[360];
    private final ViewTreeObserver.OnScrollChangedListener scrollListener = this::wake;
    private final Runnable tick = this::invalidate;
    private final long start = SystemClock.uptimeMillis();
    private Object gpu;
    private boolean gpuFailed;

    LivingLandscape(Context context, Weather weather, boolean dawn, int top, int base) {
        super(context);
        this.weather=weather; this.dawn=dawn; this.top=top; this.base=base;
        Random random=new Random(28117);
        for(int i=0;i<seeds.length;i++) seeds[i]=random.nextFloat();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    private static float clamp(float n,float lo,float hi){return Math.max(lo,Math.min(hi,n));}
    private static float value(double n,float fallback){return Double.isFinite(n)?(float)n:fallback;}
    private static float wrap(float x){return x-(float)Math.floor(x);}
    private boolean active(){return isAttachedToWindow()&&isShown()&&getWindowVisibility()==VISIBLE&&hasWindowFocus()&&getGlobalVisibleRect(visible)&&!visible.isEmpty();}
    private void wake(){removeCallbacks(tick);if(active())invalidate();}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();getViewTreeObserver().addOnScrollChangedListener(scrollListener);wake();}
    @Override protected void onDetachedFromWindow(){removeCallbacks(tick);if(getViewTreeObserver().isAlive())getViewTreeObserver().removeOnScrollChangedListener(scrollListener);super.onDetachedFromWindow();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);wake();}
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);if(tick!=null)wake();}
    private LocalDateTime localNow(){
        try {return LocalDateTime.now(ZoneId.of(weather.data.optString("timezone")));}catch(Exception ignored){return LocalDateTime.now();}
    }
    private float daylight(LocalDateTime now){
        LocalDateTime rise=now.toLocalDate().atTime(6,0), set=now.toLocalDate().atTime(18,0);
        try{
            LocalDateTime a=LocalDateTime.parse(weather.item("daily","sunrise",0)), b=LocalDateTime.parse(weather.item("daily","sunset",0));
            if(a.toLocalDate().equals(now.toLocalDate())&&b.isAfter(a)){rise=a;set=b;}
        }catch(Exception ignored){}
        double duration=Math.max(1,Duration.between(rise,set).toSeconds());
        return (float)(Duration.between(rise,now).toSeconds()/duration);
    }
    private void polygon(Canvas c,int color,float... xy){
        paint.setShader(null);paint.setColor(color);path.reset();path.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);
        path.close();c.drawPath(path,paint);
    }
    private void rect(Canvas c,int color,float l,float t,float r,float b){paint.setShader(null);paint.setColor(color);c.drawRect(l,t,r,b,paint);}
    private void glow(Canvas c,float x,float y,float radius,int color){
        paint.setColor(Color.WHITE);paint.setShader(new RadialGradient(x,y,radius,new int[]{color,color&0x00ffffff},null,Shader.TileMode.CLAMP));
        c.drawCircle(x,y,radius,paint);paint.setShader(null);
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
        boolean motion=ValueAnimator.areAnimatorsEnabled();
        float time=motion?(SystemClock.uptimeMillis()-start)/1000f:0f;
        LocalDateTime now=localNow();float day=daylight(now);
        boolean night=day<0||day>1, twilight=day>=-.06f&&day<=1.06f&&(day<.10f||day>.90f);
        int code=weather.code();
        boolean storm=code>=95&&code<=99, snow=(code>=71&&code<=77)||code==85||code==86;
        boolean rain=(code>=51&&code<=67)||(code>=80&&code<=82)||storm;
        boolean fog=code==45||code==48;
        float cloud=clamp(value(weather.current("cloud_cover"),code==0?0:code==1?25:code==2?55:code<0?0:92)/100,0,1);
        if(rain||snow||storm||fog)cloud=Math.max(.80f,cloud);
        float wind=clamp(value(weather.current("wind_speed_10m"),2),0,25);
        float direction=value(weather.current("wind_direction_10m"),270);
        float drift=(float)-Math.sin(Math.toRadians(direction))*(.008f+wind*.003f);
        float precipitation=clamp(value(weather.current("precipitation"),2),0,15);
        int upper=night?0xff131c48:twilight?0xff515caa:dawn?0xff7b80c8:0xff4f5de7;
        int mid=night?0xff39416f:twilight?0xffb78ba6:dawn?0xffc98ea7:0xff8d87e8;
        if(rain||snow||fog||storm){upper=night?0xff1a243d:0xff475c7c;mid=night?0xff414b63:0xff8b9bac;}
        paint.setColor(Color.WHITE);paint.setShader(new LinearGradient(0,0,0,h,new int[]{top,upper,mid,base},new float[]{0,.13f,.64f,1},Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,paint);paint.setShader(null);
        if(night&&cloud<.75f){
            for(int i=0;i<42;i++){float a=(1-cloud)*(.28f+.55f*seeds[i*3+2]);paint.setColor(Color.argb((int)(a*255),232,237,255));c.drawCircle(w*seeds[i*3],h*(.10f+.50f*seeds[i*3+1]),w*(.0015f+.0017f*seeds[i*3+2]),paint);}
        }
        if(!fog&&cloud<.86f){
            float progress=night?(now.getHour()+now.getMinute()/60f+6)%24/12f:day;
            progress=clamp(progress,0,1);
            float x=w*(.12f+.76f*progress), y=h*(.68f-.42f*(float)Math.sin(Math.PI*progress));
            float r=w*(night?.037f:.047f);
            glow(c,x,y,w*.19f,night?0x55d4ddff:0x88fff0c5);
            paint.setColor(night?0xffe1e7f9:0xfff8e6c5);c.drawCircle(x,y,r,paint);
        }
        if(cloud>.12f)drawClouds(c,w,h,time,cloud,drift,night,rain||storm);
        if(fog){paint.setColor(Color.WHITE);paint.setShader(new LinearGradient(0,h*.30f,0,h*.81f,new int[]{0x00dce8ee,0x88dce8ee,0x00dce8ee},null,Shader.TileMode.CLAMP));c.drawRect(0,h*.3f,w,h*.81f,paint);paint.setShader(null);}
        int far=night?0xff303c67:dawn?0xff67617f:0xff485995;
        int near=night?0xff202e55:dawn?0xff454263:0xff2a427a;
        if(rain||fog||storm){far=0xff46566c;near=0xff30435d;}
        polygon(c,far,0,h*.78f,w*.12f,h*.72f,w*.25f,h*.76f,w*.42f,h*.67f,w*.55f,h*.74f,w*.72f,h*.69f,w*.91f,h*.75f,w,h*.70f,w,h,0,h);
        polygon(c,near,0,h*.84f,w*.18f,h*.80f,w*.35f,h*.83f,w*.50f,h*.78f,w*.69f,h*.82f,w*.89f,h*.77f,w,h*.80f,w,h,0,h);
        float x=w*.77f,y=h*.80f,t=w*.16f,k=t*.56f;
        int temple=night?0xff17284d:dawn?0xff38354f:0xff21396d;
        polygon(c,temple,x-t*.5f,y-k,x,y-k-t*.22f,x+t*.5f,y-k,x+t*.5f,y-k+t*.06f,x-t*.5f,y-k+t*.06f);
        for(int i=0;i<4;i++)rect(c,temple,x-t*.38f+i*t*.23f,y-k+t*.08f,x-t*.30f+i*t*.23f,y);
        rect(c,temple,x-t*.52f,y,x+t*.52f,y+t*.06f);
        if(rain||snow)particles(c,w,h,time,wind,drift,precipitation,snow);
        // Keep the foreground UI legible and blend into the existing theme.
        paint.setColor(Color.WHITE);paint.setShader(new LinearGradient(0,h*.77f,0,h,base&0x00ffffff,base,Shader.TileMode.CLAMP));c.drawRect(0,h*.77f,w,h,paint);paint.setShader(null);
        removeCallbacks(tick);
        if(active())postDelayed(tick,motion&&(rain||snow)?50:motion&&cloud>.12f?100:60000);
    }
    private void particles(Canvas c,float w,float h,float time,float wind,float drift,float precipitation,boolean snow){
        int count=(int)clamp(24+precipitation*6,24,90);
        for(int i=0;i<count;i++){
            float a=seeds[i*3],b=seeds[i*3+1],s=seeds[i*3+2];
            float y=wrap(b+time*(snow?.07f+s*.07f:.65f+s*.45f))*h;
            float x=wrap(a+time*drift*(snow?.65f:1.2f)+(snow?.018f*(float)Math.sin(time+i):0))*w;
            paint.setColor(snow?0xbbeaf2ff:0x70c2dcff);
            if(snow)c.drawCircle(x,y,w*(.0016f+s*.003f),paint);
            else {paint.setStrokeWidth(Math.max(1,w*.0016f));c.drawLine(x,y,x+w*drift*.32f,y+h*(.023f+s*.018f),paint);}
        }
    }
    private void drawClouds(Canvas c,float w,float h,float time,float cloud,float drift,boolean night,boolean heavy){
        if(Build.VERSION.SDK_INT>=33&&c.isHardwareAccelerated()&&!gpuFailed){
            try {
                if(gpu==null)gpu=new CloudShader();
                ((CloudShader)gpu).draw(c,paint,w,h,time,cloud,drift,night,heavy);return;
            } catch(RuntimeException|LinkageError e){gpuFailed=true;gpu=null;paint.setShader(null);}
        }
        // API 26-32 and software rendering fallback: softly blended cloud banks.
        for(int i=0;i<7;i++){
            float x=wrap(seeds[i*3]+time*drift*.12f)*w;
            float y=h*(.19f+.32f*seeds[i*3+1]);float r=w*(.17f+.10f*seeds[i*3+2]);
            int a=(int)(cloud*(heavy?88:65));int color=(a<<24)|(night?0x8995b2:0xe5e9f4);
            glow(c,x,y,r,color);
        }
    }
    @android.annotation.TargetApi(33)
    private static final class CloudShader {
        private final RuntimeShader shader=new RuntimeShader(
            "uniform float2 size; uniform float time; uniform float cover; uniform float drift; uniform float dark;\n"+
            "float hash(float2 p){return fract(sin(dot(p,float2(127.1,311.7)))*43758.5453);}\n"+
            "float noise(float2 p){float2 i=floor(p),f=fract(p);f=f*f*(3.0-2.0*f);return mix(mix(hash(i),hash(i+float2(1,0)),f.x),mix(hash(i+float2(0,1)),hash(i+float2(1,1)),f.x),f.y);}\n"+
            "half4 main(float2 pos){float2 uv=pos/size;float2 p=float2(uv.x*5.0-time*drift,uv.y*13.0);float n=noise(p)*0.58+noise(p*2.1)*0.28+noise(p*4.3)*0.14;float threshold=mix(0.76,0.30,cover);float mask=smoothstep(threshold-0.09,threshold+0.12,n);float band=smoothstep(0.02,0.17,uv.y)*(1.0-smoothstep(0.52,0.77,uv.y));float a=mask*band*mix(0.28,0.77,cover);float3 col=mix(float3(0.94,0.96,1.0),float3(0.35,0.41,0.54),dark);return half4(col*a,a);}"
        );
        void draw(Canvas c,Paint p,float w,float h,float time,float cover,float drift,boolean night,boolean heavy){
            shader.setFloatUniform("size",w,h);shader.setFloatUniform("time",time);shader.setFloatUniform("cover",cover);shader.setFloatUniform("drift",drift);shader.setFloatUniform("dark",night?.85f:heavy?.55f:0f);
            p.setColor(Color.WHITE);p.setShader(shader);c.drawRect(0,0,w,h,p);p.setShader(null);
        }
    }
}
