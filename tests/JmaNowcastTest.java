package com.pantheon.personal;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

/** Pure Java regression cases. Compile with Android SDK android.jar on classpath. */
public final class JmaNowcastTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static void chunk(DataOutputStream out,String name,byte[] data)throws IOException{
        byte[] type=name.getBytes(StandardCharsets.US_ASCII);
        CRC32 crc=new CRC32();crc.update(type);crc.update(data);
        out.writeInt(data.length);out.write(type);out.write(data);out.writeInt((int)crc.getValue());
    }
    static byte[] tile()throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        DataOutputStream out=new DataOutputStream(bytes);
        out.writeLong(0x89504e470d0a1a0aL);
        ByteArrayOutputStream h=new ByteArrayOutputStream();
        DataOutputStream header=new DataOutputStream(h);
        header.writeInt(256);header.writeInt(256);header.write(new byte[]{4,3,0,0,0});
        chunk(out,"IHDR",h.toByteArray());
        int[] colors={0x000000,0xffffff,0xf2f2ff,0xa0d2ff,0x218cff,0x0041ff,0xfaf500,0xff9900,0xff2800,0xb40068};
        ByteArrayOutputStream palette=new ByteArrayOutputStream();
        for(int c:colors){palette.write(c>>16);palette.write(c>>8);palette.write(c);}
        chunk(out,"PLTE",palette.toByteArray());chunk(out,"tRNS",new byte[]{0,0});
        ByteArrayOutputStream compressed=new ByteArrayOutputStream();
        try(DeflaterOutputStream z=new DeflaterOutputStream(compressed)){
            for(int y=0;y<256;y++){
                byte[] row=new byte[129];
                row[1]=0x01;row[2]=0x29;z.write(row);
            }
        }
        chunk(out,"IDAT",compressed.toByteArray());chunk(out,"IEND",new byte[0]);
        return bytes.toByteArray();
    }
    public static void main(String[] args)throws Exception{
        byte[] tile=tile();
        check(JmaNowcast.decode(tile,0,255)==0);
        check(JmaNowcast.decode(tile,1,255)==1);
        check(JmaNowcast.decode(tile,2,0)==2);
        check(JmaNowcast.decode(tile,3,0)==9);
        check(JmaNowcast.classify(0xffffff,0)==1);
        check(JmaNowcast.classify(0,0)==0);
        check(JmaNowcast.classify(0xff2800,255)==8);
        check(JmaNowcast.classify(0x123456,255)==-1);
        check(JmaNowcast.classify(0xff2800,100)==-1);
        check(RainAlertPolicy.choose(-1,java.util.List.of(new JmaNowcast.Frame(600000,3)),300000).kind==RainAlertPolicy.PREDICTED);
        check(RainAlertPolicy.choose(1,java.util.List.of(new JmaNowcast.Frame(600000,3)),300000).kind==RainAlertPolicy.START);
        check(RainAlertPolicy.choose(3,java.util.List.of(new JmaNowcast.Frame(600000,6)),300000).kind==RainAlertPolicy.STRONG);
        check(RainAlertPolicy.choose(3,java.util.List.of(new JmaNowcast.Frame(900000,1),new JmaNowcast.Frame(1200000,1),new JmaNowcast.Frame(1500000,-1),new JmaNowcast.Frame(1800000,1)),300000)==null);
        check(RainAlertPolicy.choose(3,java.util.List.of(new JmaNowcast.Frame(1200000,1),new JmaNowcast.Frame(1500000,1),new JmaNowcast.Frame(1800000,1)),300000).kind==RainAlertPolicy.STOP);
        check(RainAlertPolicy.duplicate(300000,600000,RainAlertPolicy.START,new RainAlertPolicy.Event(RainAlertPolicy.PREDICTED,3,900000),600000));
        tile[tile.length-1]^=1;
        check(JmaNowcast.decode(tile,1,0)==-1);
        check(JmaNowcast.reconcile(51,1,12,93,0.1)==3);
        check(JmaNowcast.reconcile(51,0,12,93,0.1)==51);
        check(JmaNowcast.reconcile(51,1,12,Double.NaN,0.1)==51);
        check(JmaNowcast.reconcile(61,1,12,93,1)==61);
        check(JmaNowcast.reconcile(3,5,12,93,0)==65);
        check(JmaNowcast.reconcile(71,5,0,93,0)==71);
        check(JmaNowcast.reconcile(95,1,12,93,0)==95);
        check(JmaNowcast.reconcile(3,5,0,93,0)==3);
        check(JmaNowcast.fresh(1000,901000));
        check(!JmaNowcast.fresh(1000,901001));
        check(!JmaNowcast.fresh(2000,1000));
        check(JmaNowcast.particleCount(3,1,5)==0);
        check(JmaNowcast.particleCount(3,9,5)==0);
        check(JmaNowcast.particleCount(61,2,15)==32);
        check(JmaNowcast.particleCount(65,9,0)==300);
        for(int i=2;i<9;i++)check(JmaNowcast.particleCount(61,i,0)<JmaNowcast.particleCount(61,i+1,0));
        check(JmaNowcast.particleCount(71,1,0)>0);
        check(JmaNowcast.particleCount(61,-1,2)==109);
        check(JmaNowcast.particleCount(95,-1,Double.NaN)==109);
        for(int i=0;i<15;i++){
            int rgb=JmaNowcast.WNI_PALETTE[i/5][i%5];
            check(JmaNowcast.tileColor(true,rgb,192)==i);
            check(JmaNowcast.tileColor(true,rgb,0)==-1);
            check(JmaNowcast.phaseCode(3,i)==(i<5?61:i<10?68:71));
        }
        check(JmaNowcast.tileColor(true,0xF69FBC,255)==-1);
        check(JmaNowcast.phaseCode(5,11)==75);
        check(JmaNowcast.particleCount(68,3,0)==75);
        System.out.println("JmaNowcast regression cases passed");
    }
}
