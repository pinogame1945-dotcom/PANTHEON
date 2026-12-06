package com.pantheon.personal;

import android.graphics.Bitmap;
import java.awt.Graphics2D;
import java.awt.Color;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import javax.imageio.ImageIO;

public final class WeatherRenderTest {
    static final int W=450,H=380;
    static void check(boolean ok,String name) {if(!ok)throw new AssertionError(name);}
    static Bitmap scene(int phase,int kind,float moon) {
        int top=(kind>=ProceduralWeather.CLOUDY?(phase==3?ProceduralWeather.HEAVY_NIGHT:ProceduralWeather.HEAVY_DAY):ProceduralWeather.SKY[phase])[0];
        if(kind==6)top=ProceduralWeather.shade(top,.68f);
        int base=new int[]{0xff101f3e,0xff0f2a4b,0xff0c1935,0xff070f24}[phase];
        if(kind>=2)base=phase==3?0xff0a172b:0xff172738;
        return new ProceduralWeather(W,H,phase,kind,top,base,.5f,kind==0?0:kind==1?.5f:.9f,moon).render();
    }
    static long light(Bitmap b,int x0,int y0,int x1,int y1) {
        long sum=0;
        for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++) {
            int c=b.pixels[y*b.width+x];sum+=((c>>16)&255)+((c>>8)&255)+(c&255);
        }
        return sum;
    }
    static void tile(Graphics2D g,Bitmap b,int col,int row,String label) {
        int x=col*W,y=row*(H+26);
        BufferedImage image=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
        image.setRGB(0,0,W,H,b.pixels,0,W);
        g.drawImage(image,x,y+26,null);
        g.setColor(Color.WHITE);g.drawString(label,x+10,y+18);
    }
    public static void main(String[] args)throws Exception {
        check(LunarPhase.bucket(947182440000L)==0,"epoch");
        check(LunarPhase.bucket(947182440000L-86400000L)>0,"negative wrap");
        check(LunarPhase.illumination(0)<.0001&&LunarPhase.illumination(.5)>.9999,"illumination");
        check(LunarPhase.litDistance(.25,10,0,32)>0&&LunarPhase.litDistance(.75,10,0,32)<0,"wax/wane");
        check(LunarPhase.litDistance(.25,-10,0,32)<0&&LunarPhase.litDistance(.75,-10,0,32)>0,"wax/wane reverse");
        check(LunarPhase.litDistance(.5,0,0,32)>0,"full");
        // Test the actual valley-fog draw path for all 28 weather/time pairs.
        for(int k=0;k<7;k++)for(int p=0;p<4;p++) {
            ProceduralWeather renderer=new ProceduralWeather(W,H,p,k,0xff182c5b,0xff070f24,.5f,.5f,.5f);
            Arrays.fill(renderer.pix,0xff203040);
            int[] before=renderer.pix.clone();
            renderer.mist(559,23,.70f,0xffab9bcd,1);
            check(Arrays.equals(before,renderer.pix)==(k!=ProceduralWeather.FOG),"fog gating "+k+"/"+p);
        }
        File dir=new File(args[0]);dir.mkdirs();
        String[] names={"Clear","Partly cloudy","Cloudy","Fog","Rain","Snow","Thunder"};
        String[] periods={"Dawn","Day","Dusk","Night"};
        BufferedImage all=new BufferedImage(W*4,(H+26)*7,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=all.createGraphics();g.setFont(new Font("SansSerif",Font.BOLD,15));
        for(int k=0;k<7;k++)for(int p=0;p<4;p++) {
            Bitmap b=scene(p,k,.5f);
            check(b.pixels.length==W*H,"dimensions");
            for(int c:b.pixels)check((c>>>24)==255,"opaque");
            tile(g,b,p,k,names[k]+" / "+periods[p]);
        }
        g.dispose();ImageIO.write(all,"png",new File(dir,"weather-grid.png"));
        Bitmap n=scene(3,0,0),f=scene(3,0,.5f);
        check(light(f,330,120,355,150)>light(n,330,120,355,150),"moon disk");
        check(light(f,10,290,160,340)>light(n,10,290,160,340),"terrain moonlight");
        check(Arrays.equals(n.pixels,scene(3,0,0).pixels),"deterministic");
        check(Arrays.equals(scene(1,0,0).pixels,scene(1,0,.5f).pixels),"day unaffected by moon");
        BufferedImage moons=new BufferedImage(W*3,(H+26)*2,BufferedImage.TYPE_INT_RGB);
        Graphics2D m=moons.createGraphics();m.setFont(new Font("SansSerif",Font.BOLD,15));
        float[] values={0,.125f,.25f,.5f,.75f,.875f};
        for(int i=0;i<values.length;i++)tile(m,scene(3,0,values[i]),i%3,i/3,"Moon age "+String.format(java.util.Locale.ROOT,"%.1f",values[i]*LunarPhase.PERIOD_DAYS)+" d");
        m.dispose();ImageIO.write(moons,"png",new File(dir,"moon-grid.png"));
        System.out.println("Weather render: 28 weather/time combinations, fog gating and 6 moon phases PASS");
    }
}
