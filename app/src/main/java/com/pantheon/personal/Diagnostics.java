package com.pantheon.personal;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import java.util.ArrayList;
import java.util.Collections;

/** Bounded local counters; no payloads, identifiers, credentials or exception messages. */
final class Diagnostics {
    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("diagnostics_v1",Context.MODE_PRIVATE);
    }
    static synchronized void record(Context c,String code,Throwable error) {
        try {
            if(!code.matches("[a-z_]{1,48}"))return;
            SharedPreferences p=prefs(c);
            String key="count_"+code;
            if(!p.contains(key)&&p.getAll().size()>=192)return;
            long old=p.getLong(key,0);
            p.edit().putLong(key,old==Long.MAX_VALUE?old:old+1).putLong("time_"+code,System.currentTimeMillis())
            .putString("type_"+code,error==null?"failure":error.getClass().getSimpleName()).apply();
        } catch(RuntimeException ignored) {
            Log.w("PANTHEON","Diagnostic storage unavailable");
        }
    }
    static void show(Activity a) {
        InboxUi ui=new InboxUi(a);
        InboxUi.Page page=ui.page("診断情報",null,null);
        ui.add(page.content,ui.text("端末内の障害カウンターです。本文・認証情報・例外メッセージは保存しません。記録なしは正常性の保証ではありません。",13,InboxUi.MUTED,false));
        ui.space(page.content,12);
        SharedPreferences p=prefs(a);
        ArrayList<String> keys=new ArrayList<>();
        for(String k:p.getAll().keySet())if(k.startsWith("count_"))keys.add(k);
        Collections.sort(keys);
        if(keys.isEmpty())ui.add(page.content,ui.label("記録された障害なし"));
        StringBuilder export=new StringBuilder();
        for(String key:keys) {
            String code=key.substring(6);
            String line=code+" · "+p.getLong(key,0)+"件\n最終 "+InboxUi.fullDate(p.getLong("time_"+code,0))+" · "+p.getString("type_"+code,"failure");
            ui.add(ui.card(page.content),ui.text(line,14,InboxUi.WHITE,false));
            export.append(line).append('\n');
        }
        ui.add(page.content,ui.button("診断情報をコピー",()->ui.copy(export.toString())));
        ui.space(page.content,10);
        ui.add(page.content,ui.button("診断記録を消去",()->PantheonDialog.confirm(a,"診断記録を消去","障害カウンターのみ消去します。","取消","消去",()->{
            p.edit().clear().apply();
            page.close();
            show(a);
        })));
    }
}
