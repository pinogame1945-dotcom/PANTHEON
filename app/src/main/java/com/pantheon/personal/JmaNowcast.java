package com.pantheon.personal;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.CRC32;
import java.util.zip.InflaterInputStream;
import org.json.*;

/** Local interpretation of JMA public nowcast tiles, not an official weather classification. */
final class JmaNowcast {
    private static final String ROOT="https://www.jma.go.jp/bosai/jmatile/data/nowc/";
    private static final long MAX_AGE=15*60*1000L;
    private static final int[] RGB={0xffffff,0xffffff,0xf2f2ff,0xa0d2ff,0x218cff,0x0041ff,0xfaf500,0xff9900,0xff2800,0xb40068};
    static final String KEY="_pantheon_nowcast";
    private JmaNowcast(){}

    static JSONObject fetch(double lat,double lon) {
        try {
            if(!Double.isFinite(lat)||!Double.isFinite(lon)||lat<20||lat>48||lon<118||lon>150)return null;
            JSONArray times=new JSONArray(new String(get(ROOT+"targetTimes_N1.json"),StandardCharsets.UTF_8));
            String latest="";
            for(int i=0;i<times.length();i++){
                JSONObject t=times.optJSONObject(i);
                if(t==null)continue;
                String b=t.optString("basetime"),v=t.optString("validtime");
                if(b.matches("[0-9]{14}")&&b.equals(v)&&b.compareTo(latest)>0)latest=b;
            }
            if(latest.isEmpty())return null;
            SimpleDateFormat utc=new SimpleDateFormat("yyyyMMddHHmmss",Locale.US);
            utc.setTimeZone(TimeZone.getTimeZone("UTC"));utc.setLenient(false);
            long observed=utc.parse(latest).getTime();
            if(!fresh(observed,System.currentTimeMillis()))return null;
            int level=sample(latest,latest,lat,lon);
            if(level<1)return null;
            return new JSONObject().put("level",level).put("observed",observed);
        } catch(Exception ignored){return null;}
    }

    // Forecast frames from the newest analysis cycle. Positive evidence only for alerts.
    static final class Frame {
        final long at; final int level;
        Frame(long at,int level){this.at=at;this.level=level;}
    }
    static ArrayList<Frame> outlook(double lat,double lon,java.util.function.BooleanSupplier stop) {
        ArrayList<Frame> out=new ArrayList<>();
        try {
            if(!Double.isFinite(lat)||!Double.isFinite(lon)||lat<20||lat>48||lon<118||lon>150)return out;
            JSONArray times=new JSONArray(new String(get(ROOT+"targetTimes_N2.json"),StandardCharsets.UTF_8));
            SimpleDateFormat utc=new SimpleDateFormat("yyyyMMddHHmmss",Locale.US);
            utc.setTimeZone(TimeZone.getTimeZone("UTC"));utc.setLenient(false);
            String base="";
            long now=System.currentTimeMillis();
            TreeMap<Long,String> frames=new TreeMap<>();
            for(int i=0;i<times.length();i++){
                JSONObject t=times.optJSONObject(i);if(t==null)continue;
                String b=t.optString("basetime"),v=t.optString("validtime");
                if(!b.matches("[0-9]{14}")||!v.matches("[0-9]{14}"))continue;
                long at=utc.parse(b).getTime();
                if(fresh(at,now)&&b.compareTo(base)>0)base=b;
            }
            if(base.isEmpty())return out;
            for(int i=0;i<times.length();i++){
                JSONObject t=times.optJSONObject(i);if(t==null||!base.equals(t.optString("basetime")))continue;
                String v=t.optString("validtime");if(!v.matches("[0-9]{14}"))continue;
                long at=utc.parse(v).getTime();
                if(at>now&&at<=now+30*60*1000L)frames.put(at,v);
            }
            for(Map.Entry<Long,String> entry:frames.entrySet()){
                if(stop.getAsBoolean()||!fresh(utc.parse(base).getTime(),System.currentTimeMillis()))break;
                int level=sample(base,entry.getValue(),lat,lon);
                out.add(new Frame(entry.getKey(),level));
            }
        }catch(Exception ignored){}
        return out;
    }
    private static int sample(String base,String valid,double lat,double lon){
        // Lower-resolution fallbacks only on unrecognised/empty tiles; never infer zero from a stub.
        for(int z=10;z>=8;z--){
            double world=256.0*(1<<z),rad=Math.toRadians(lat);
            int px=(int)Math.floor((lon+180)/360*world);
            int py=(int)Math.floor((1-Math.log(Math.tan(rad)+1/Math.cos(rad))/Math.PI)/2*world);
            try{
                byte[] png=get(ROOT+base+"/none/"+valid+"/surf/hrpns/"+z+"/"+(px/256)+"/"+(py/256)+".png");
                int level=decode(png,px%256,py%256);
                if(level>=1)return level;
            }catch(Exception ignored){}
        }
        return -1;
    }

    private static byte[] get(String url)throws IOException {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        try {
            if(url.startsWith("https://tile.weathernews.jp/"))c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(4000);c.setReadTimeout(4000);
            c.setRequestProperty("User-Agent","PANTHEON-Android/nowcast");
            if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[4096];int n;
                while((n=in.read(b))!=-1){out.write(b,0,n);if(out.size()>512*1024)throw new IOException("oversized");}
                return out.toByteArray();
            }
        } finally {c.disconnect();}
    }

    // Preserve raw RGBA/palette transparency: white no-echo versus unpainted unknown.
    // Unknown colors and malformed PNGs fail closed.
    static int decode(byte[] png,int x,int y)throws IOException {
        return decode(png,x,y,false);
    }
    static int decode(byte[] png,int x,int y,boolean wni)throws IOException {
        if(x<0||x>=256||y<0||y>=256)return -1;
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(png));
        if(in.readLong()!=0x89504e470d0a1a0aL)return -1;
        int depth=0,typeColor=0;boolean header=false,ended=false;
        byte[] palette=null,alpha=null;
        ByteArrayOutputStream compressed=new ByteArrayOutputStream();
        while(in.available()>0){
            int len=in.readInt();
            if(len<0||len>512*1024||in.available()<len+8)return -1;
            byte[] type=new byte[4],chunk=new byte[len];in.readFully(type);in.readFully(chunk);
            CRC32 crc=new CRC32();crc.update(type);crc.update(chunk);
            if(crc.getValue()!=Integer.toUnsignedLong(in.readInt()))return -1;
            String name=new String(type,StandardCharsets.US_ASCII);
            if("IHDR".equals(name)){
                if(header||len!=13)return -1;
                DataInputStream h=new DataInputStream(new ByteArrayInputStream(chunk));
                if(h.readInt()!=256||h.readInt()!=256)return -1;
                depth=h.readUnsignedByte();
                typeColor=h.readUnsignedByte();
                if(!((typeColor==3&&(depth==4||depth==8))||(typeColor==6&&depth==8))||h.readUnsignedByte()!=0||h.readUnsignedByte()!=0||h.readUnsignedByte()!=0)return -1;
                header=true;
            }else if("PLTE".equals(name))palette=chunk;
            else if("tRNS".equals(name))alpha=chunk;
            else if("IDAT".equals(name)){compressed.write(chunk);if(compressed.size()>512*1024)return -1;}
            else if("IEND".equals(name)){ended=true;break;}
        }
        if(!header||!ended)return -1;
        if(typeColor==3&&(palette==null||palette.length%3!=0||palette.length>768))return -1;
        int stride=typeColor==6?256*4:256*depth/8;
        int bpp=typeColor==6?4:1;
        byte[] previous=new byte[stride],row=new byte[stride];
        int value=-1;
        try(DataInputStream z=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(compressed.toByteArray())))){
            for(int j=0;j<256;j++){
                int filter=z.readUnsignedByte();if(filter>4)return -1;
                z.readFully(row);
                for(int i=0;i<stride;i++){
                    int a=i<bpp?0:row[i-bpp]&255,b=previous[i]&255,c=i<bpp?0:previous[i-bpp]&255;
                    int add=filter==1?a:filter==2?b:filter==3?(a+b)/2:filter==4?paeth(a,b,c):0;
                    row[i]=(byte)((row[i]&255)+add);
                }
                if(j==y){
                    if(typeColor==6){
                        int i=x*4;value=tileColor(wni,((row[i]&255)<<16)|((row[i+1]&255)<<8)|(row[i+2]&255),row[i+3]&255);
                    }else{
                        int idx=depth==8?row[x]&255:((row[x/2]&255)>>(x%2==0?4:0))&15;
                        if(idx*3+2>=palette.length)return -1;
                        int i=idx*3;
                        value=tileColor(wni,((palette[i]&255)<<16)|((palette[i+1]&255)<<8)|(palette[i+2]&255),alpha!=null&&idx<alpha.length?alpha[idx]&255:255);
                    }
                }
                byte[] swap=previous;previous=row;row=swap;
            }
            if(z.read()!=-1)return -1;
        }
        return value>=0&&value<(wni?15:10)?value:-1;
    }
    // WNI analysis PNGs carry unblended legend RGB with partial alpha.
    static int tileColor(boolean wni,int rgb,int alpha){
        if(!wni)return classify(rgb,alpha);
        if(alpha>0)for(int phase=0;phase<3;phase++)
            for(int band=0;band<5;band++)
                if(WNI_PALETTE[phase][band]==rgb)return phase*5+band;
        return -1;
    }
    static int classify(int rgb,int alpha){
        if(alpha==0)return rgb==0xffffff?1:0;
        if(alpha!=255)return -1;
        for(int i=2;i<RGB.length;i++)if(rgb==RGB[i])return i;
        return -1;
    }
    private static int paeth(int a,int b,int c){
        int p=a+b-c,pa=Math.abs(p-a),pb=Math.abs(p-b),pc=Math.abs(p-c);
        return pa<=pb&&pa<=pc?a:pb<=pc?b:c;
    }
    static boolean fresh(long observed,long now){return observed>0&&observed<=now&&now-observed<=MAX_AGE;}
    static int level(JSONObject forecast,long now){
        JSONObject obs=forecast==null?null:forecast.optJSONObject(KEY);
        if(obs==null||!fresh(obs.optLong("observed",0),now))return -1;
        int l=obs.optInt("level",-1);return l>=1&&l<=9?l:-1;
    }
    static JSONObject latestAnalysis(JSONObject index,long now){
        JSONArray tiles=index.optJSONArray("tile");
        if(tiles==null||index.optInt("max_zoom",-1)!=9)return null;
        JSONObject selected=null;
        long latest=0;
        for(int i=0;i<tiles.length();i++){
            JSONObject t=tiles.optJSONObject(i);
            if(t==null||!Boolean.FALSE.equals(t.opt("isForecast"))||!Boolean.FALSE.equals(t.opt("isPremium")))continue;
            long seconds=t.optLong("tm",0);
            if(seconds<=latest||seconds>now/1000||!fresh(seconds*1000,now))continue;
            if(!t.optString("d").matches("https://tile[.]weathernews[.]jp/4/tile/rad_anl_ameyuki/[0-9]{4}/[0-9]{2}/[0-9]{2}/[0-9_-]+Tiles_[0-9]+"))continue;
            latest=seconds;
            selected=t;
        }
        return selected;
    }
    static int[] radarPixel(double lat,double lon){
        double rad=Math.toRadians(lat),world=256.0*512;
        return new int[]{(int)((lon+180)/360*world),
            (int)((1-Math.log(Math.tan(rad)+1/Math.cos(rad))/Math.PI)/2*world)};
    }
    static void attachRadar(JSONObject forecast,double lat,double lon){
        if(level(forecast,System.currentTimeMillis())<2||!(lat>=20&&lat<=48&&lon>=122.5&&lon<=150))return;
        try{
            byte[] json=get("https://tile.weathernews.jp/4/json/ameyuki_1800.json");
            JSONObject t=latestAnalysis(new JSONObject(new String(json,StandardCharsets.UTF_8)),System.currentTimeMillis());
            if(t==null)return;
            int[] p=radarPixel(lat,lon);
            byte[] png=get(t.getString("d")+"/9_"+p[0]/256+"_"+p[1]/256+".png");
            int band=decode(png,p[0]%256,p[1]%256,true);
            if(band>=0)forecast.put("_pantheon_wni_band",band).put("_pantheon_wni_at",t.getLong("tm")*1000L);
        }catch(Exception ignored){ /* Optional source. Preserve the JMA/model result. */ }
    }
    static int phaseCode(int level,int band){
        int strength=level>=5?2:level==4?1:0;
        return band<5?61+2*strength:band<10?68:71+2*strength;
    }
    static int displayCode(JSONObject forecast,long now){
        JSONObject cur=forecast==null?null:forecast.optJSONObject("current");
        if(cur==null)return -1;
        int model=cur.optInt("weather_code",-1),l=level(forecast,now);
        if(snowRadarFresh(forecast,now))return phaseCode(l,forecast.optInt("_pantheon_wni_band",-1));
        if(l<1)return model;
        return reconcile(model,l,cur.optDouble("temperature_2m",Double.NaN),
            cur.optDouble("cloud_cover",Double.NaN),cur.optDouble("precipitation",Double.NaN));
    }
    static boolean snowRadarFresh(JSONObject forecast,long now){
        if(level(forecast,now)<2||!fresh(forecast.optLong("_pantheon_wni_at",0),now))return false;
        JSONObject cur=forecast.optJSONObject("current");
        int band=forecast.optInt("_pantheon_wni_band",-1);
        return cur!=null&&cur.optInt("weather_code",-1)<95&&band>=0&&band<15;
    }
    static final int[][] WNI_PALETTE={
        {0xBBDEFB,0x64B5F6,0x2196F3,0x1976D2,0x0D47A1},
        {0xEAEFF1,0xC1CCD1,0x90A4AE,0x6F7D84,0x4F575B},
        {0xF8BBD0,0xF06292,0xE91E63,0xC2185B,0x880E4F}
    };
    // Match opaque legend colors and plausible blends with neutral map backgrounds.
    // Gray alone cannot distinguish sleet from roads: leave it unconfirmed.
    static int radarColor(int argb){
        if((argb>>>24)!=255)return -1;
        int r=(argb>>>16)&255,g=(argb>>>8)&255,b=argb&255;
        int phase=r-g>=25&&b-g>=12&&r>b?2:b-r>=30&&g-r>=12?0:-1;
        if(phase<0)return -1;
        double best=Double.POSITIVE_INFINITY;int match=-1;
        for(int i=0;i<5;i++){
            int c=WNI_PALETTE[phase][i],pr=c>>16&255,pg=c>>8&255,pb=c&255;
            for(int a=65;a<=100;a+=5)for(int bg=100;bg<=255;bg+=5){
                double f=a/100.0,dr=r-(pr*f+bg*(1-f)),dg=g-(pg*f+bg*(1-f)),db=b-(pb*f+bg*(1-f));
                double d=dr*dr+dg*dg+db*db;
                if(d<best){best=d;match=phase*5+i;}
            }
        }
        return best<=1200?match:-1;
    }
    static boolean snowPixel(int argb){return radarColor(argb)>=10;}
    static int reconcile(int model,int level,double temp,double cloud,double precipitation){
        boolean dry=model>=0&&model<=3||model==45||model==48;
        boolean liquid=model==51||model==53||model==55||model==61||model==63||model==65||model==80||model==81||model==82;
        if(level>=2&&level<=9&&(liquid||dry&&Double.isFinite(temp)&&temp>2))
            return level<=3?61:level==4?63:65;
        // No detectable precipitation is not proof of dry ground: suppress only light modeled rain.
        boolean weak=model==51||model==53||model==55||model==61||model==80;
        if(level==1&&weak&&Double.isFinite(temp)&&temp>2&&Double.isFinite(precipitation)&&precipitation>=0&&precipitation<=0.25
                &&Double.isFinite(cloud)&&cloud>=0&&cloud<=100)
            return cloud<=10?0:cloud<=30?1:cloud<=70?2:3;
        return model;
    }
    /** Visual density only; radar intensity bands are not a measured accumulation. */
    static int particleCount(int code,int level,double modeledAmount){
        boolean precip=(code>=51&&code<=68)||(code>=71&&code<=77)
            ||(code>=80&&code<=82)||code==85||code==86||(code>=95&&code<=99);
        if(!precip)return 0;
        if(level>=2&&level<=9){
            int[] counts={0,0,32,75,115,155,195,235,270,300};
            return counts[level];
        }
        // When the model's precipitation category is retained (e.g. snow,
        // thunder or uncertain no-echo), keep its animation consistent too.
        double amount=Double.isFinite(modeledAmount)?Math.max(0,Math.min(15,modeledAmount)):2;
        return Math.min(300,(int)(85+amount*12));
    }
    static String summary(JSONObject forecast,long now){
        int l=level(forecast,now);if(l<1)return "降水実況：未取得・欠測・期限切れ";
        long at=forecast.optJSONObject(KEY).optLong("observed");
        SimpleDateFormat fmt=new SimpleDateFormat("HH:mm",Locale.JAPAN);fmt.setTimeZone(TimeZone.getTimeZone("Asia/Tokyo"));
        String[] ranges={"","検出なし","1未満","1〜5","5〜10","10〜20","20〜30","30〜50","50〜80","80以上"};
        return "気象庁 "+fmt.format(new Date(at))+"実況："+ranges[l]+(l==1?"":" mm/h")+"（PANTHEONによる判定）"
            +(snowRadarFresh(forecast,now)?" · ウェザーニュース "+fmt.format(new Date(forecast.optLong("_pantheon_wni_at")))+" 雨雪判定":"");
    }
}
