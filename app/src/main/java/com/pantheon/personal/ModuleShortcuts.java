package com.pantheon.personal;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.*;
import android.graphics.drawable.Icon;
import android.widget.Toast;
import java.util.HashSet;
import java.util.Set;

/** Optional launcher-pinned icons. The existing modules and app-private data stay shared. */
final class ModuleShortcuts {
    private static final class Entry {
        final String id,label,glyph; final Class<? extends Activity> target; final int color;
        Entry(String i,String l,String g,Class<? extends Activity> t,int c){id=i;label=l;glyph=g;target=t;color=c;}
    }
    private static final Entry[] ENTRIES={
        new Entry("weather","天気","☀",MainActivity.class,0xff4278b6),
        new Entry("memoria","MEMORIA","ME",MemoriaActivity.class,0xff5865a6),
        new Entry("mimir","MIMIR","MI",MimirActivity.class,0xff7259a4),
        new Entry("clipboard","クリップボード","CL",ClipboardActivity.class,0xff39788b),
        new Entry("notes","メモ","≡",ClipboardActivity.class,0xff39788b),
        new Entry("notification","通知管理","N",NotificationActivity.class,0xff9b7443),
        new Entry("monitor","システム分析","S",MonitorActivity.class,0xff397d69),
        new Entry("chronos","CHRONOS","CH",ChronosActivity.class,0xff33798e),
        new Entry("atlas","ATLAS","AT",AtlasActivity.class,0xff41846e),
        new Entry("gate","GATE","GT",GateActivity.class,0xff166b66),
        new Entry("argus","ARGUS","AR",ArgusActivity.class,0xff166b66),
        new Entry("gate_stats","GATE 統計","▥",GateStatsActivity.class,0xff166b66),
        new Entry("mogador","MOGADOR","MO",MogadorActivity.class,0xff7451bc),
        new Entry("nexus","NEXUS","AI",NexusActivity.class,0xff395a9b),
        new Entry("inbox","INBOX","IN",InboxActivity.class,0xff486d9d)
    };
    static void show(Activity activity,boolean dawn){
        ShortcutManager manager=activity.getSystemService(ShortcutManager.class);
        if(manager==null||!manager.isRequestPinShortcutSupported()){
            new AlertDialog.Builder(activity).setTitle("ホーム画面に追加")
                .setMessage("現在のホームアプリは個別ショートカットの追加に対応していません。")
                .setPositiveButton("閉じる",null).show();return;
        }
        Set<String> pinned=new HashSet<>();
        for(ShortcutInfo info:manager.getPinnedShortcuts())pinned.add(info.getId());
        String[] labels=new String[ENTRIES.length];
        for(int i=0;i<ENTRIES.length;i++)labels[i]=ENTRIES[i].label+(pinned.contains(id(ENTRIES[i]))?"（追加済み）":"");
        new AlertDialog.Builder(activity).setTitle("ホーム画面に追加")
            .setItems(labels,(dialog,index)->pin(activity,dawn,ENTRIES[index]))
            .setNegativeButton("閉じる",null).show();
    }
    private static String id(Entry e){return "module."+e.id;}
    private static void pin(Activity activity,boolean dawn,Entry e){
        ShortcutManager manager=activity.getSystemService(ShortcutManager.class);
        if(manager==null||!manager.isRequestPinShortcutSupported())return;
        try{
            for(ShortcutInfo info:manager.getPinnedShortcuts()){
                if(info.getId().equals(id(e))){
                    Toast.makeText(activity,"追加済みです。ホーム画面をご確認ください",Toast.LENGTH_SHORT).show();return;
                }
            }
            Intent intent=new Intent(activity,e.target).setAction(Intent.ACTION_VIEW);
            intent.putExtra("dawn",dawn);
            if(e.id.equals("weather"))intent.setAction("com.pantheon.personal.WIDGET_WEATHER");
            if(e.id.equals("notes"))intent.putExtra("notes",true);
            if(e.id.equals("clipboard"))intent.putExtra("notes",false);
            ShortcutInfo shortcut=new ShortcutInfo.Builder(activity,id(e))
                .setActivity(new ComponentName(activity,MainActivity.class))
                .setShortLabel(e.label).setLongLabel("PANTHEON · "+e.label)
                .setIcon(makeIcon(e)).setIntent(intent).build();
            boolean requested=manager.requestPinShortcut(shortcut,null);
            Toast.makeText(activity,requested?"ホームアプリの追加確認を行ってください":"追加を要求できませんでした",Toast.LENGTH_SHORT).show();
        }catch(RuntimeException ex){
            Toast.makeText(activity,"ショートカットを追加できませんでした",Toast.LENGTH_SHORT).show();
        }
    }
    private static Icon makeIcon(Entry e){
        Bitmap bitmap=Bitmap.createBitmap(108,108,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);
        canvas.drawColor(0xff142d63);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(e.color);canvas.drawCircle(54,54,35,paint);
        paint.setColor(0xfff7f8ff);paint.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(e.glyph.length()>1?27:35);
        canvas.drawText(e.glyph,54,54-(paint.ascent()+paint.descent())/2,paint);
        return Icon.createWithAdaptiveBitmap(bitmap);
    }
}
