package com.pantheon.personal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.math.BigDecimal;
import java.util.regex.*;
import java.util.ArrayList;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;

final class ArgusTransaction {
    private final byte[] key;
    private final String animation;
    private ArgusTransaction(byte[] k,String a){key=k;animation=a;}
    static ArgusTransaction fromSources(String html,String module){
        Document doc=Jsoup.parse(html);
        Element meta=doc.selectFirst("meta[name=twitter-site-verification]");
        if(meta==null)throw new IllegalArgumentException("verification metadata unavailable");
        byte[] key=Base64.getDecoder().decode(meta.attr("content"));
        if(key.length<6||key.length>256)throw new IllegalArgumentException("unexpected verification format");
        Matcher m=Pattern.compile("\\(\\w\\[(\\d{1,2})\\],\\s*16\\)").matcher(module);
        ArrayList<Integer> indices=new ArrayList<>();
        while(m.find()){indices.add(Integer.parseInt(m.group(1)));if(indices.size()>12)throw new IllegalArgumentException("unexpected index count");}
        if(indices.size()<2)throw new IllegalArgumentException("request format changed");
        for(int i:indices)if(i>=key.length)throw new IllegalArgumentException("invalid index");
        int row=(key[indices.get(0)]&255)%16;
        long product=1;for(int i=1;i<indices.size();i++)product*=((key[indices.get(i)]&255)%16);
        double target=Math.floor(product/10.0+0.5)*10.0/4096.0;
        Element frame=doc.getElementById("loading-x-anim-"+((key[5]&255)%4));
        if(frame==null||frame.childrenSize()<1||frame.child(0).childrenSize()<2)throw new IllegalArgumentException("animation metadata unavailable");
        String d=frame.child(0).child(1).attr("d");
        if(d.length()<9)throw new IllegalArgumentException("animation format changed");
        ArrayList<int[]> rows=new ArrayList<>();
        for(String segment:d.substring(9).split("C")){
            String cleaned=segment.replaceAll("[^0-9]+"," ").trim();
            if(cleaned.isEmpty())continue;
            String[] values=cleaned.split("\\s+");int[] nums=new int[values.length];
            for(int i=0;i<values.length;i++)nums[i]=Integer.parseInt(values[i]);
            rows.add(nums);
        }
        if(row>=rows.size()||rows.get(row).length!=11)throw new IllegalArgumentException("animation row changed");
        return new ArgusTransaction(key,animate(rows.get(row),target));
    }
    static double round2(double x){return Math.copySign(Math.floor(Math.abs(x)*100+0.5)/100,x);}
    static double solve(double v,double min,double max,boolean floor){double x=v*(max-min)/255+min;return floor?Math.floor(x):round2(x);}
    static double bezier(double a,double b,double m){return 3*a*(1-m)*(1-m)*m+3*b*(1-m)*m*m+m*m*m;}
    static double cubic(double[] c,double t){
        if(t<=0){double g=c[0]>0?c[1]/c[0]:c[1]==0&&c[2]>0?c[3]/c[2]:0;return g*t;}
        if(t>=1){double g=c[2]<1?(c[3]-1)/(c[2]-1):c[2]==1&&c[0]<1?(c[1]-1)/(c[0]-1):0;return 1+g*(t-1);}
        double lo=0,hi=1,m=0;
        for(int i=0;i<64;i++){m=(lo+hi)/2;double x=bezier(c[0],c[2],m);if(Math.abs(t-x)<0.00001)break;if(x<t)lo=m;else hi=m;}
        return bezier(c[1],c[3],m);
    }
    static String hex(double v){
        StringBuilder b=new StringBuilder();long whole=(long)v;if(whole>0)b.append(Long.toHexString(whole).toUpperCase(java.util.Locale.ROOT));
        double f=v-whole;
        if(f!=0){if(b.length()==0)b.append('0');for(int i=0;i<32&&f!=0;i++){f*=16;int x=(int)f;b.append(Character.forDigit(x,16));f-=x;}}
        return b.length()==0?"0":b.toString();
    }
    static String animate(int[] a,double target){
        double[] curve=new double[4];for(int i=0;i<4;i++)curve[i]=solve(a[7+i],i%2==0?0:-1,1,false);
        double f=cubic(curve,target);StringBuilder b=new StringBuilder();
        for(int i=0;i<3;i++)b.append(Long.toHexString(Math.round(Math.max(0,Math.min(255,a[i]*(1-f)+a[i+3]*f)))));
        double rad=Math.toRadians(solve(a[6],60,360,true)*f);
        for(double x:new double[]{Math.cos(rad),-Math.sin(rad),Math.sin(rad),Math.cos(rad)})b.append(hex(Math.abs(round2(x))));
        return b.append("00").toString();
    }
    String id(String method,String path,long now,int random)throws Exception{
        long time=(now-1682924400000L)/1000;
        byte[] digest=MessageDigest.getInstance("SHA-256").digest((method+"!"+path+"!"+time+"obfiowerehiring"+animation).getBytes(StandardCharsets.UTF_8));
        byte[] bytes=new byte[1+key.length+4+16+1];bytes[0]=(byte)random;
        System.arraycopy(key,0,bytes,1,key.length);
        for(int i=0;i<4;i++)bytes[1+key.length+i]=(byte)(time>>(8*i));
        System.arraycopy(digest,0,bytes,1+key.length+4,16);bytes[bytes.length-1]=3;
        for(int i=1;i<bytes.length;i++)bytes[i]^=(byte)random;
        return Base64.getEncoder().withoutPadding().encodeToString(bytes);
    }
    String id(String method,String path)throws Exception{return id(method,path,System.currentTimeMillis(),new SecureRandom().nextInt(256));}
}
