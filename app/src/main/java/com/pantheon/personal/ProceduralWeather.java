package com.pantheon.personal;

import android.graphics.Bitmap;
import java.util.Random;
import java.util.Arrays;

/** Procedural V5 scene: terrain, atmosphere, forest, and depth-tested stone geometry.
 * All coordinates refer to an original 900x760 design space. No asset files. */
final class ProceduralWeather {
    static final int DAWN=0, DAY=1, DUSK=2, NIGHT=3;
    static final int CLEAR=0, PARTLY=1, CLOUDY=2, FOG=3, RAIN=4, SNOW=5, THUNDER=6;
    static int kind(int code) {
        if(code>=95&&code<=99)return THUNDER;
        if((code>=71&&code<=77)||code==85||code==86)return SNOW;
        if((code>=51&&code<=67)||(code>=80&&code<=82))return RAIN;
        if(code==45||code==48)return FOG;
        if(code==3)return CLOUDY;
        if(code==1||code==2)return PARTLY;
        return CLEAR;
    }
    static final int[][] SKY={
        {
            0xff182c5b,0xff374b8f,0xff777ab3,0xffe29692,0xfff6b897
        },
        {
            0xff1a4e97,0xff3576b9,0xff579ed3,0xff8bbadd,0xffb6cde5
        },
        {
            0xff182b6b,0xff2f4090,0xff5255ac,0xff8171c1,0xffc78bb4
        },
        {
            0xff060d27,0xff0d1841,0xff1c285a,0xff2e3a70,0xff444d7f
        }
    };
    static final int[] HEAVY_DAY={
        0xff2d425b,0xff455770,0xff63778f,0xff909fb1,0xffb1becd
    };
    static final int[] HEAVY_NIGHT={
        0xff0d162a,0xff16233d,0xff27344e,0xff42516c,0xff67778f
    };
    static float clamp(float a) {
        return Math.max(0,Math.min(1,a));
    }
    static float smooth(float a,float b,float n) {
        float t=clamp((n-a)/(b-a));
        return t*t*(3-2*t);
    }
    static float mix(float a,float b,float t) {
        return a+(b-a)*t;
    }
    static int rgb(float r,float g,float b) {
        return 0xff000000|((int)Math.max(0,Math.min(255,r))<<16)|((int)Math.max(0,Math.min(255,g))<<8)|(int)Math.max(0,Math.min(255,b));
    }
    static int blend(int a,int b,float t) {
        t=clamp(t);
        return rgb(mix((a>>16)&255,(b>>16)&255,t),mix((a>>8)&255,(b>>8)&255,t),mix(a&255,b&255,t));
    }
    static int shade(int c,float a) {
        return rgb(((c>>16)&255)*a,((c>>8)&255)*a,(c&255)*a);
    }
    static int tint(int c,float a) {
        return rgb(((c>>16)&255)+a*.85f,((c>>8)&255)+a*.93f,(c&255)+a*1.12f);
    }
    static float exp(float a) {
        return (float)Math.exp(a);
    }
    static final class Field {
        final int nx,ny;
        final float[] n;
        Field(int nx,int ny,int seed) {
            this.nx=nx;
            this.ny=ny;
            n=new float[nx*ny];
            Random r=new Random(seed);
            for(int i=0;i<n.length;i++)n[i]=r.nextFloat();
        }
        float get(float x,float y) {
            x=clamp(x)*(nx-1);
            y=clamp(y)*(ny-1);
            int i=Math.min(nx-2,(int)x),j=Math.min(ny-2,(int)y);
            float a=x-i,b=y-j;
            a=a*a*(3-2*a);
            b=b*b*(3-2*b);
            int k=j*nx+i;
            return mix(mix(n[k],n[k+1],a),mix(n[k+nx],n[k+nx+1],a),b);
        }
    }
    static final class Noise {
        final Field[] f;
        final float[] weights;
        Noise(int seed,int[][] sizes,float... weights) {
            this.weights=weights;
            f=new Field[sizes.length];
            for(int i=0;i<f.length;i++)f[i]=new Field(sizes[i][0],sizes[i][1],seed+i*293);
        }
        float get(float x,float y) {
            float v=0;
            for(int i=0;i<f.length;i++)v+=f[i].get(x,y)*weights[i];
            return v;
        }
    }
    final int w,h,phase,kind,base,top;
    final boolean night,day,heavy;
    final float sunX,sunY,cloud,moonPhase,moonIllumination,moonlight,moonGlow;
    final Field lunarSurface=new Field(19,19,5123);
    final Field relief=new Field(31,47,4921);
    final Field geology=new Field(14,21,8271);
    final int[] pix;
    final float sx,sy;
    final Noise cirrus=new Noise(1849,new int[][]{
        {
            9,42
        },{
            23,105
        },{
            48,220
        },{
            106,410
        }
    },.50f,.29f,.15f,.06f);
    final Noise banks=new Noise(1703,new int[][]{
        {
            5,9
        },{
            11,18
        },{
            22,35
        },{
            45,70
        }
    },.51f,.28f,.15f,.06f);
    final Noise texture=new Noise(1871,new int[][]{
        {
            14,29
        },{
            34,75
        },{
            90,160
        },{
            210,400
        }
    },.42f,.28f,.21f,.09f);
    final Noise haze=new Noise(1923,new int[][]{
        {
            6,53
        },{
            16,115
        },{
            38,230
        },{
            95,450
        }
    },.48f,.29f,.15f,.08f);
    final Field warp=new Field(8,17,872);
    ProceduralWeather(int w,int h,int phase,int kind,int top,int base,float progress,float cloud,float moonPhase) {
        this.w=w;
        this.h=h;
        this.phase=phase;
        this.kind=kind;
        this.top=top;
        this.base=base;
        this.cloud=cloud;
        night=phase==NIGHT;
        day=phase==DAY;
        heavy=kind>=CLOUDY;
        this.moonPhase=moonPhase-(float)Math.floor(moonPhase);
        moonIllumination=LunarPhase.illumination(this.moonPhase);
        float transmission=kind==CLEAR?1:kind==PARTLY?mix(.86f,.40f,cloud):kind==FOG?.11f:.035f;
        moonGlow=night?LunarPhase.light(this.moonPhase):0;
        moonlight=moonGlow*transmission;
        sx=w/900f;
        sy=h/760f;
        pix=new int[w*h];
        sunX=phase==DAWN?620:phase==DUSK?696:night?684:mix(520,730,clamp(progress));
        sunY=phase==DAWN?480:phase==DUSK?443:night?272:mix(305,200,(float)Math.sin(Math.PI*clamp(progress)));
    }
    void cancelled() {
        if(Thread.currentThread().isInterrupted())throw new java.util.concurrent.CancellationException();
    }
    int sky(float y) {
        int[] colors=heavy?(night?HEAVY_NIGHT:HEAVY_DAY):SKY[phase];
        float p=Math.min(4,Math.max(0,y/148f));
        int a=Math.min(3,(int)p);
        int c=blend(colors[a],colors[a+1],p-a);
        if(kind==THUNDER)c=shade(c,.68f);
        if(kind==FOG)c=blend(c,night?0xff6d7d9b:0xffb7c3d0,night?.35f:.48f);
        return blend(c,top,1-smooth(0,85,y));
    }
    void atmosphere() {
        for(int j=0;j<h;j++) {
            if((j&15)==0)cancelled();
            float y=j/sy,yn=y/1600f;
            int background=sky(y);
            for(int i=0;i<w;i++) {
                float x=i/sx,u=x/900f,dx=x-sunX,dy=y-sunY,r2=dx*dx+dy*dy;
                int c=background;
                if(!heavy||kind==FOG) {
                    float p=kind==FOG?.18f:kind==PARTLY?.73f:1;
                    int glow=night?0xffa6bdf3:day?0xfffff6e0:0xffffb99d;
                    float glowStrength=night?moonGlow:1;
                    c=blend(c,glow,p*glowStrength*(.20f*exp(-r2/130050)+.32f*exp(-r2/36450)+.22f*exp(-r2/9522)));
                    float r=night?32:day?34:45;
                    float disc=smooth(r+1,r-1,(float)Math.sqrt(r2));
                    if(night) {
                        if(moonIllumination<.001f||disc<=0)disc=0;
                        else {
                            disc*=smooth(-.65f,.65f,LunarPhase.litDistance(moonPhase,dx,dy,r));
                            float surface=lunarSurface.get(clamp(dx/(2*r)+.5f),clamp(dy/(2*r)+.5f));
                            int lunarColor=blend(0xffaebedb,0xfff3f6ff,.48f+.45f*surface);
                            c=blend(c,lunarColor,disc*p);
                        }
                    } else c=blend(c,day?0xfffff9e1:0xffffe0b3,disc*p);
                }
                if(!heavy) {
                    float v=cirrus.get(clamp(u+(warp.get(u,yn)-.5f)*.07f),clamp(yn+(warp.get(u,yn)-.5f)*.045f+(u-.5f)*.07f));
                    float bands=.75f*exp(-sq((yn-(.198f-.045f*(u-.5f)))/.032f))+.9f*exp(-sq((yn-(.26f-.06f*(u-.5f)))/.022f))+.45f*exp(-sq((yn-.14f)/.025f));
                    float light=exp(-r2/110450)*(night?moonGlow:1);
                    int cc=night?blend(0xff21305e,0xff8497cb,.35f+.24f*light):day?blend(0xffa0bfdc,0xfff4f8ff,.50f):blend(0xff7e74b8,0xffffb3b8,.45f+.42f*light);
                    c=blend(c,cc,smooth(.48f,.73f,v)*bands*(.47f+.42f*u)*smooth(.36f,.30f,yn)*(day?.42f:.77f));
                }
                if(kind==PARTLY||heavy) {
                    float v=banks.get(u,clamp(yn+(warp.get(u,yn)-.5f)*.03f));
                    float density=kind==PARTLY?smooth(.46f-cloud*.10f,.72f,v)*smooth(.46f,.29f,yn)*clamp(.55f+.30f*(float)Math.sin(u*5+yn*14)+.16f*(float)Math.cos(u*11-yn*7))*1.25f:(.63f+.36f*smooth(.26f,.72f,v))*smooth(.49f,.32f,yn);
                    int lo=night?0xff2b375c:0xff6982a4,hi=night?0xff7f92bd:0xffeef2f8;
                    if(heavy) {
                        lo=night?0xff172137:0xff425065;
                        hi=night?0xff52607d:0xffabb9c9;
                    }
                    if(kind==THUNDER) {
                        lo=night?0xff0d1329:0xff222b41;
                        hi=night?0xff3f4c6c:0xff75829e;
                    }
                    if(kind==SNOW) {
                        lo=night?0xff324160:0xff768da3;
                        hi=night?0xff7a8db1:0xffe0e7ed;
                    }
                    c=blend(c,blend(lo,hi,.22f+.68f*smooth(.27f,.73f,v)),density);
                    if(kind==FOG)c=blend(c,night?0xff6d7d9b:0xffb7c3d0,.65f+.24f*smooth(.05f,.38f,yn));
                }
                pix[j*w+i]=c;
            }
        }
        if(night&&!heavy) {
            Random r=new Random(303);
            for(int i=0;i<430;i++) {
                float x=r.nextFloat()*900,y=r.nextFloat()*460;
                float radius=.55f+r.nextFloat()*1.25f;
                float alpha=(.2f+r.nextFloat()*.55f)*(kind==PARTLY?.35f:1)*mix(1,.34f,moonlight);
                if(moonIllumination>.001f&&sq(x-sunX)+sq(y-sunY)<sq(33+radius))continue;
                disc(x,y,radius,0xffd2e1ff,alpha);
            }
        }
    }
    static float sq(float x) {
        return x*x;
    }
    void disc(float x,float y,float radius,int color,float alpha) {
        int x0=Math.max(0,(int)((x-radius)*sx)),x1=Math.min(w-1,(int)Math.ceil((x+radius)*sx));
        int y0=Math.max(0,(int)((y-radius)*sy)),y1=Math.min(h-1,(int)Math.ceil((y+radius)*sy));
        for(int j=y0;j<=y1;j++)for(int i=x0;i<=x1;i++) {
            float d=sq(i/sx-x)+sq(j/sy-y);
            if(d<=radius*radius)pix[j*w+i]=blend(pix[j*w+i],color,alpha);
        }
    }
    int ground(int c) {
        float r=(c>>16)&255,g=(c>>8)&255,b=c&255;
        if(day) {
            r=r*.77f+9;
            g=g*1.10f+19;
            b=b*1.07f+15;
        }
        else if(phase==DAWN) {
            r=r*1.1f+5;
            g+=1;
            b=b*.96f+2;
        }
        else if(night) {
            r*=mix(.35f,.66f,moonlight);
            g*=mix(.45f,.81f,moonlight);
            b*=mix(.62f,1.04f,moonlight);
        }
        if(heavy) {
            float grey=(r+g+b)/3;
            r=mix(r,grey*.93f,.35f);
            g=mix(g,grey*1.02f,.35f);
            b=mix(b,grey*1.12f,.35f);
            if(kind==RAIN||kind==THUNDER) {
                r*=.83f;
                g*=.83f;
                b*=.83f;
            }
        }
        int col=rgb(r,g,b);
        if(kind==SNOW)col=blend(col,night?blend(0xff34435d,0xff93adcb,moonlight):0xffc2d1de,.25f);
        if(kind==FOG)col=blend(col,night?0xff5e6e8c:0xffa0b1c2,.42f);
        return col;
    }
    float[] ridge(float baseline,float[][] peaks,float rough,int seed) {
        float[] line=new float[w];
        Noise n=new Noise(seed,new int[][]{
            {
                14,2
            },{
                40,2
            },{
                105,2
            },{
                260,2
            },{
                600,2
            }
        },1,.50f,.23f,.12f,.038f);
        for(int i=0;i<w;i++) {
            float u=(float)i/w,z=baseline;
            for(float[] p:peaks)z-=p[1]*(float)Math.pow(Math.max(0,1-Math.abs(u-p[0])/p[2]),1.13);
            line[i]=z+(n.get(u,.5f)-.944f)*2*rough;
        }
        return line;
    }
    /** depth: 0 = far horizon, 1 = near slope. All dimensions are in design space. */
    void mountain(float[] line,int upper,int lower,float detail,float depth) {
        upper=ground(upper);
        lower=ground(lower);
        float contrast=kind==FOG?.52f:kind==RAIN?.72f:kind==THUNDER?.76f:kind==CLOUDY?.87f:1;
        float atmosphere=kind==FOG?.76f:kind==RAIN?.47f:kind==THUNDER?.40f:kind==SNOW?.32f:kind==CLOUDY?.29f:kind==PARTLY?.18f:.12f;
        float light=night?moonlight:kind==CLEAR?1:kind==PARTLY?.62f:kind==CLOUDY?.13f:0;
        int air=sky(480);
        int rim=night?0xffa6c2ed:day?0xffd2e1ea:0xffe9b4ae;
        int snow=night?blend(0xff354760,0xffa9c0df,moonlight):0xffdce5ed;
        float width=mix(19,36,depth);
        int sample=Math.max(1,Math.round(7*sx));
        for(int i=0;i<w;i++) {
            if((i&31)==0)cancelled();
            float x=i/sx,u=x/900;
            float slope=(line[Math.min(w-1,i+sample)]-line[Math.max(0,i-sample)])/(2*sample/sx);
            slope=Math.max(-1.7f,Math.min(1.7f,slope));
            float face=slope*(sunX>x?-1:1);
            int from=Math.max(0,(int)(line[i]*sy));
            for(int j=from;j<h;j++) {
                float y=j/sy,dep=y-line[i];
                float v=clamp(y/760);
                // Coherent gullies run down the slopes, not screen-space white noise.
                float shifted=clamp((x+dep*slope*.38f+18*(geology.get(u,v)-.5f))/900);
                float broad=geology.get(shifted,clamp(v*.85f+depth*.12f));
                float ribs=relief.get(shifted,clamp(v*.40f+depth*.53f));
                float tex=texture.get(shifted,clamp(y/1600));
                int c=blend(upper,lower,smooth(0,220,dep));
                float material=contrast*mix(.62f,1.22f,depth);
                c=tint(c,material*((broad-.5f)*width+(ribs-.5f)*detail*1.45f+(tex-.5f)*detail*.7f+face*detail*.36f*exp(-Math.max(0,dep)/118)));
                c=blend(c,broad>.5f?0xff556486:0xff293e58,Math.abs(broad-.5f)*.20f*material);
                if(kind==RAIN||kind==THUNDER) {
                    float wet=smooth(.42f,.76f,ribs)*mix(.045f,.20f,depth);
                    c=blend(shade(c,mix(.98f,.83f,depth)*(.94f+.06f*broad)),0xff728399,wet);
                }
                if(kind==SNOW) {
                    float cap=smooth(.33f,.71f,broad+.24f*exp(-Math.max(0,dep)/95)-.11f*Math.abs(slope));
                    c=blend(c,snow,cap*mix(.54f,.80f,depth));
                }
                // Illuminated crests remain subtle and obey distance and weather.
                float edge=exp(-Math.max(0,dep)/8)*(.45f+.55f*clamp(.5f+face));
                c=blend(c,rim,edge*light*mix(.07f,.17f,depth));
                float aerial=atmosphere*(1-depth*.78f)*mix(.78f,1.07f,smooth(0,180,dep));
                c=blend(c,air,aerial);
                pix[j*w+i]=blend(pix[j*w+i],c,smooth(-1,1,dep));
            }
        }
    }
    void mist(float center,float width,float strength,int color,int seed) {
        if(night) {
            color=rgb(((color>>16)&255)*mix(.37f,.69f,moonlight),((color>>8)&255)*mix(.48f,.80f,moonlight),(color&255)*mix(.65f,1.02f,moonlight));
            strength*=.85f;
        }
        else if(day) {
            color=rgb(((color>>16)&255)*.89f,((color>>8)&255)*1.1f,(color&255)*1.08f);
            strength*=.78f;
        }
        if(kind==RAIN||kind==THUNDER) {
            strength=Math.min(1,strength*1.24f);
            color=blend(color,sky(480),.34f);
        }
        if(kind==FOG) {
            strength=Math.min(1,strength*1.8f);
            color=night?0xff7484a5:0xffc2cdd8;
        }
        for(int i=0;i<w;i++) {
            float u=(float)i/w,curve=center+14*(float)Math.sin(u*8+seed)+10*(float)Math.sin(u*17+seed*.8);
            int j0=Math.max(0,(int)((curve-3*width)*sy)),j1=Math.min(h,(int)((curve+3*width)*sy)+1);
            for(int j=j0;j<j1;j++) {
                float y=j/sy,alpha=exp(-sq((y-curve)/width))*smooth(.25f,.78f,haze.get(clamp(u+seed*.011f),clamp(y/1600)))*strength;
                pix[j*w+i]=blend(pix[j*w+i],color,alpha);
            }
        }
    }
    void trees(float[] line,int count,int seed,float size,int color) {
        Random r=new Random(seed);
        color=ground(color);
        for(int j=0;j<count;j++) {
            int x=r.nextInt(w);
            float u=x/sx,y=line[x]+r.nextFloat()*4,z=size*(.45f+.95f*r.nextFloat()),a=z*(.17f+.13f*r.nextFloat());
            // Three overlapping conifer crowns, anchored to the ridge.
            for(int k=0;k<3;k++) {
                float yy=y-z+k*z*.22f,hh=z*(.58f+.02f*k),ww=a*(.58f+.21f*k);
                int start=Math.max(0,(int)(yy*sy)),end=Math.min(h-1,(int)((yy+hh)*sy));
                for(int row=start;row<=end;row++) {
                    float half=ww*clamp((row/sy-yy)/hh);
                    for(int i=Math.max(0,(int)Math.ceil((u-half)*sx));i<=Math.min(w-1,(int)((u+half)*sx));i++)pix[row*w+i]=color;
                }
            }
        }
    }
    void landscape() {
        // Two overlapping distant ridges, especially visible on the left.
        mountain(ridge(486,new float[][]{
            {.11f,73,.24f},{.31f,91,.27f},{.61f,38,.24f},{.89f,55,.24f}
        },7,101),0xff787eab,0xff525e8a,10,.04f);
        mountain(ridge(518,new float[][]{
            {
                .52f,103,.42f
            },{
                .16f,43,.27f
            },{
                .88f,42,.26f
            }
        },10,3),0xff6064aa,0xff505d97,17,.20f);
        mountain(ridge(554,new float[][]{
            {
                .43f,75,.33f
            },{
                .66f,47,.25f
            },{
                .94f,45,.20f
            }
        },10,5),0xff425391,0xff324880,21,.37f);
        mist(559,23,.70f,0xffab9bcd,1);
        float[] l=ridge(611,new float[][]{
            {
                .18f,65,.28f
            },{
                .56f,49,.23f
            },{
                .96f,38,.24f
            }
        },13,17);
        mountain(l,0xff2f427a,0xff203662,28,.55f);
        trees(l,460,61,6,0xff2b3d71);
        mist(610,31,.80f,0xff9f97ca,3);
        l=ridge(666,new float[][]{
            {
                .80f,124,.36f
            },{
                .99f,120,.27f
            },{
                .12f,39,.28f
            }
        },12,22);
        for(int i=0;i<w;i++) {
            float u=(float)i/w;
            if(u>.74f&&u<.95f)l[i]=Math.min(l[i],554+Math.max(Math.abs(u-.845f)-.070f,0)*270);
        }
        mountain(l,0xff223467,0xff132750,32,.75f);
        trees(l,520,70,9,0xff1b2d5c);
        mist(663,28,.60f,0xff7780b7,4);
        for(int j=Math.max(0,(int)(530*sy));j<Math.min(h,(int)(577*sy));j++)for(int i=Math.max(0,(int)(665*sx));i<Math.min(w,(int)(850*sx));i++) {
            float x=i/sx,y=j/sy;
            float shadow=.68f*exp(-sq((x-758)/69)-sq((y-551-.13f*(x-758))/7));
            float shelf=.80f*exp(-sq((x-758)/72)-sq((y-549)/14));
            int stone=tint(ground(0xff293963),(texture.get(x/900,y/1600)-.5f)*17);
            pix[j*w+i]=blend(blend(pix[j*w+i],stone,shelf),0xff0c1831,shadow);
        }
        new Temple(this).draw();
        mist(695,40,.72f,0xff7b84b7,9);
        // Lower-left shoulder breaks the large flat foreground silhouette.
        mountain(ridge(708,new float[][]{{.12f,115,.31f},{.39f,47,.29f},{.85f,29,.20f}},12,73),0xff253b69,0xff15294c,30,.82f);
        l=ridge(763,new float[][]{
            {
                .03f,157,.48f
            },{
                .29f,54,.31f
            },{
                .93f,55,.32f
            }
        },14,39);
        mountain(l,0xff192c50,0xff0d1d3b,34,1);
        trees(l,560,80,10,0xff112048);
        mist(751,39,.37f,0xff5d6da6,5);
        if(kind==FOG) {
            mist(510,80,.75f,0xff8192b2,31);
            mist(630,100,.70f,0xff6a7b9d,33);
        }
        for(int j=0;j<h;j++) {
            float a=smooth(706,759,j/sy);
            if(a>0)for(int i=0;i<w;i++)pix[j*w+i]=blend(pix[j*w+i],base,a);
        }
    }
    Bitmap render() {
        atmosphere();
        landscape();
        cancelled();
        return Bitmap.createBitmap(pix,w,h,Bitmap.Config.ARGB_8888);
    }
    /** Orthographic mesh rasterizer. Z buffer resolves pillars/walls/roof, not draw order. */
    static final class Temple {
        final ProceduralWeather p;
        final float[] depth;
        final int x0,y0,ww,hh,ss=2;
        final int[] colors;
        final double[] cam=norm(.46,-.855,.235),right=norm(.855,.46,0),up;
        final double[] sun;
        Temple(ProceduralWeather p) {
            this.p=p;
            up=cross(cam,right);
            sun=p.day?norm(-.40,-.65,.65):norm(-.6,.64,.48);
            x0=(int)(645*p.sx);
            y0=(int)(435*p.sy);
            ww=Math.max(1,(int)Math.ceil(220*p.sx)*ss);
            hh=Math.max(1,(int)Math.ceil(145*p.sy)*ss);
            depth=new float[ww*hh];
            Arrays.fill(depth,Float.NEGATIVE_INFINITY);
            colors=new int[ww*hh];
        }
        static double[] norm(double... v) {
            double l=Math.sqrt(dot(v,v));
            return new double[]{
                v[0]/l,v[1]/l,v[2]/l
            };
        }
        static double dot(double[] a,double[] b) {
            return a[0]*b[0]+a[1]*b[1]+a[2]*b[2];
        }
        static double[] cross(double[] a,double[] b) {
            return new double[]{
                a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]
            };
        }
        double[] project(double[] a) {
            return new double[]{
                ((756+.85*dot(a,right))*p.sx-x0)*ss,((550-.85*dot(a,up))*p.sy-y0)*ss,dot(a,cam)
            };
        }
        int stone(double[] n,int mat,double[] center,boolean inside) {
            n=norm(n);
            double direct=Math.max(0,dot(n,sun)),fill=Math.max(0,dot(n,new double[]{
                -.72,-.65,.24
            }));
            double sky=.37+.24*Math.max(0,n[2])+.24*fill,bounce=.11*Math.max(0,-n[2]);
            double r=((mat>>16)&255)*(sky*.94+bounce+.48*direct),g=((mat>>8)&255)*(sky*.99+bounce+.35*direct),b=(mat&255)*(sky*1.17+bounce+.20*direct);
            if(p.day) {
                r*=1.18;
                g*=1.18;
                b*=1.18;
            }
            if(p.night) {
                r*=mix(.37f,.73f,p.moonlight);
                g*=mix(.45f,.85f,p.moonlight);
                b*=mix(.66f,1.10f,p.moonlight);
            }
            if(p.heavy) {
                r*=.86;
                g*=.86;
                b*=.86;
            }
            if(inside&&!p.day) {
                double[] d={
                    -center[0],34-center[1],17-center[2]
                };
                double r2=dot(d,d),lam=Math.max(0,dot(n,d)/Math.max(1,Math.sqrt(r2)))*350/(350+r2);
                r+=100*lam;
                g+=50*lam;
                b+=16*lam;
            }
            return rgb((float)(r*.88+55*.12),(float)(g*.88+66*.12),(float)(b*.88+116*.12));
        }
        void triangle(double[] a,double[] b,double[] c,int col) {
            int l=Math.max(0,(int)Math.floor(Math.min(a[0],Math.min(b[0],c[0])))),r=Math.min(ww-1,(int)Math.ceil(Math.max(a[0],Math.max(b[0],c[0]))));
            int t=Math.max(0,(int)Math.floor(Math.min(a[1],Math.min(b[1],c[1])))),bot=Math.min(hh-1,(int)Math.ceil(Math.max(a[1],Math.max(b[1],c[1]))));
            double den=(b[1]-c[1])*(a[0]-c[0])+(c[0]-b[0])*(a[1]-c[1]);
            if(Math.abs(den)<1e-8)return;
            for(int y=t;y<=bot;y++)for(int x=l;x<=r;x++) {
                double u=((b[1]-c[1])*(x+.5-c[0])+(c[0]-b[0])*(y+.5-c[1]))/den;
                double v=((c[1]-a[1])*(x+.5-c[0])+(a[0]-c[0])*(y+.5-c[1]))/den,q=1-u-v;
                if(u>=-1e-5&&v>=-1e-5&&q>=-1e-5) {
                    float z=(float)(u*a[2]+v*b[2]+q*c[2]);
                    int i=y*ww+x;
                    if(z>depth[i]) {
                        depth[i]=z;
                        colors[i]=col;
                    }
                }
            }
        }
        void face(int mat,boolean inner,double[] n,double[]... v) {
            if(dot(n,cam)<=0)return;
            double[] center={
                0,0,0
            };
            for(double[] a:v)for(int i=0;i<3;i++)center[i]+=a[i]/v.length;
            int c=stone(n,mat,center,inner);
            double[] a=project(v[0]);
            for(int i=1;i<v.length-1;i++)triangle(a,project(v[i]),project(v[i+1]),c);
        }
        static double[] v(double... a) {
            return a;
        }
        void box(double a,double b,double z,double w,double d,double h,int mat,boolean inner) {
            double A=a+w,B=b+d,Z=z+h;
            face(mat,inner,v(0,-1,0),v(a,b,z),v(A,b,z),v(A,b,Z),v(a,b,Z));
            face(mat,inner,v(1,0,0),v(A,b,z),v(A,B,z),v(A,B,Z),v(A,b,Z));
            face(mat,inner,v(0,1,0),v(A,B,z),v(a,B,z),v(a,B,Z),v(A,B,Z));
            face(mat,inner,v(-1,0,0),v(a,B,z),v(a,b,z),v(a,b,Z),v(a,B,Z));
            face(mat,inner,v(0,0,1),v(a,b,Z),v(A,b,Z),v(A,B,Z),v(a,B,Z));
        }
        final int marble=0xffafadc0,trim=0xffb8aec0,wall=0xff434965;
        double[] shaft(double a,double b,double q,double z,double rad) {
            double f=1-.065*(.5+.5*Math.cos(q*12));
            return v(a+rad*f*Math.cos(q),b+rad*f*Math.sin(q),z);
        }
        void column(double a,double b) {
            box(a-4.6,b-4.6,11,9.2,9.2,2.3,trim,false);
            box(a-3.8,b-3.8,13.3,7.6,7.6,1.8,marble,false);
            for(int i=0;i<48;i++) {
                double q=2*Math.PI*i/48,r=2*Math.PI*(i+1)/48,m=(q+r)/2;
                face(marble,false,v(Math.cos(m),Math.sin(m),.015),shaft(a,b,q,15.1,3.4),shaft(a,b,r,15.1,3.4),shaft(a,b,r,58,2.75),shaft(a,b,q,58,2.75));
            }
            box(a-3.8,b-3.8,58,7.6,7.6,1.6,trim,false);
            box(a-4.8,b-4.8,59.6,9.6,9.6,2.2,trim,false);
        }
        void draw() {
            for(int i=0;i<4;i++)box(-66+i*2.8,-13+i*3,i*2.7,132-i*5.6,62-i*4,2.7,marble,false);
            box(-33,25,11,7,5,48,wall,true);
            box(26,25,11,7,5,48,wall,true);
            box(-26,25,11,17,5,48,wall,true);
            box(9,25,11,17,5,48,wall,true);
            box(-9,25,48,18,5,11,wall,true);
            box(-33,30,11,5,13,48,wall,true);
            box(28,30,11,5,13,48,wall,true);
            box(-33,43,11,66,5,48,0xff6b5e6f,true);
            box(-8,26,11,16,16,.35,0xff867274,true);
            for(int a=-24;a<25;a+=6)for(int b=3;b<24;b+=5)face(0xff7f7e96,true,v(0,0,1),v(a,b,10.86),v(a+5.9,b,10.86),v(a+5.9,b+4.9,10.86),v(a,b+4.9,10.86));
            for(int a:new int[]{
                -52,-31,-10,11,32,53
            }) {
                column(a,0);
                column(a,40);
            }
            column(-52,20);
            column(53,20);
            box(-61,-5,61.8,123,51,5.7,marble,false);
            for(int i=0;i<15;i++)box(-57+i*113./14,-5.7,63,2.1,.9,3.2,0xff707996,false);
            box(-65,-8,67.5,130,57,3.2,trim,false);
            int roof=p.kind==SNOW?0xffd6e2ee:0xff898bb1;
            face(roof,false,v(0,-1,0),v(-65,-8,70.7),v(65,-8,70.7),v(0,-8,94));
            face(roof,false,v(0,1,0),v(-65,49,70.7),v(0,49,94),v(65,49,70.7));
            face(roof,false,v(.34,0,.94),v(0,-8,94),v(65,-8,70.7),v(65,49,70.7),v(0,49,94));
            face(roof,false,v(-.34,0,.94),v(-65,-8,70.7),v(0,-8,94),v(0,49,94),v(-65,49,70.7));
            for(int a:new int[]{
                -1,1
            })face(trim,false,v(0,-1,0),v(0,-8.25,94),v(a*65,-8.25,70.7),v(a*65,-8.25,72),v(0,-8.25,95.4));
            for(int i=0;i<13;i++) {
                double b=-6+i*53./12;
                face(0xff8187a4,false,v(.34,0,.94),v(0,b,94.12),v(65,b,70.82),v(65,b+.35,70.82),v(0,b+.35,94.12));
            }
            for(int y=0;y<hh/ss&&y+y0<p.h;y++)for(int x=0;x<ww/ss&&x+x0<p.w;x++) {
                int r=0,g=0,b=0,count=0;
                for(int dy=0;dy<ss;dy++)for(int dx=0;dx<ss;dx++) {
                    int c=colors[(y*ss+dy)*ww+x*ss+dx];
                    if(c!=0) {
                        r+=(c>>16)&255;
                        g+=(c>>8)&255;
                        b+=c&255;
                        count++;
                    }
                }
                if(count>0) {
                    int i=(y+y0)*p.w+x+x0;
                    p.pix[i]=blend(p.pix[i],rgb(r/(float)count,g/(float)count,b/(float)count),count/(float)(ss*ss));
                }
            }
        }
    }
}
