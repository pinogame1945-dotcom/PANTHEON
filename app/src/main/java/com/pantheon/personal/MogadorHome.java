package com.pantheon.personal;

import android.app.*;
import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import android.widget.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.UUID;
import javax.crypto.*;
import javax.crypto.spec.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class MogadorHome {
    static final String[] DEV={"ライト","ライト2","扇風機","エアコン"};
    private static final String KEY="pantheon.mogador.switchbot.v1";
    private final SharedPreferences prefs;
    MogadorHome(Context c){prefs=c.getSharedPreferences("mogador",0);}
    private SecretKey key() throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if(ks.containsAlias(KEY))return (SecretKey)ks.getKey(KEY,null);
        KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
        return gen.generateKey();
    }
    private static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    private static String enc(byte[] b){return Base64.encodeToString(b,Base64.NO_WRAP);}
    private synchronized JSONObject read() throws Exception{
        String raw=prefs.getString("sb","");
        if(raw.isEmpty())return new JSONObject();
        String[] parts=raw.split(":");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],0)));
        return new JSONObject(new String(c.doFinal(Base64.decode(parts[1],0)),StandardCharsets.UTF_8));
    }
    private synchronized void save(JSONObject obj)throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,key());
        byte[] data=c.doFinal(bytes(obj.toString()));
        if(!prefs.edit().putString("sb",enc(c.getIV())+":"+enc(data)).commit())throw new Exception();
    }
    void settings(Activity a){
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40,16,40,16);
        String[] keys={"token","secret",DEV[0],DEV[1],DEV[2],DEV[3]};
        EditText[] fields=new EditText[keys.length];
        JSONObject old;
        try{old=read();}catch(Exception e){old=new JSONObject();}
        final JSONObject config=old;
        TextView hint=new TextView(a);
        hint.setText("SwitchBot の認証情報と各リモコンの deviceId を入力。認証欄は空白で既存値を維持します。");
        box.addView(hint);
        for(int i=0;i<keys.length;i++){
            EditText f=fields[i]=new EditText(a);
            f.setSingleLine();f.setSaveEnabled(false);
            f.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
            f.setHint(keys[i]+(i<2&&old.has(keys[i])?"（登録済み）":""));
            if(i<2)f.setInputType(129);else f.setText(old.optString(keys[i]));
            box.addView(f);
        }
        ScrollView scroll=new ScrollView(a);scroll.addView(box);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("SwitchBot 設定").setView(scroll)
            .setNegativeButton("閉じる",null).setPositiveButton("保存",null)
            .setNeutralButton("登録解除",(d,n)->prefs.edit().remove("sb").apply()).create();
        dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        dialog.getButton(-1).setOnClickListener(v->{
            try{
                for(int i=0;i<keys.length;i++){
                    String value=fields[i].getText().toString().trim();
                    if(i>=2||!value.isEmpty())config.put(keys[i],value);
                }
                if(config.optString("token").isEmpty()||config.optString("secret").isEmpty())throw new Exception();
                save(config);dialog.dismiss();
                Toast.makeText(a,"端末に保存しました",0).show();
            }catch(Exception e){hint.setText("保存失敗。認証情報を確認してください。");}
        });
    }
    String execute(String device,String arg)throws Exception{
        if(!java.util.Arrays.asList(DEV).contains(device))return "機器名が不正です";
        boolean ac=device.equals("エアコン")&&arg.matches("(1[6-9]|2[0-9]|30),[1-5],1,on");
        if(!ac&&!arg.matches("turnOn|turnOff"))return "操作または温度が範囲外です";
        JSONObject cfg=read();
        String id=cfg.optString(device);
        if(!id.matches("[A-Za-z0-9_-]{1,128}")||id.contains("DUMMY"))return device+"のIDを設定してください";
        String token=cfg.getString("token"),time=String.valueOf(System.currentTimeMillis()),nonce=UUID.randomUUID().toString();
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(bytes(cfg.getString("secret")),"HmacSHA256"));
        HttpsURLConnection c=(HttpsURLConnection)new URL("https://api.switch-bot.com/v1.1/devices/"+id+"/commands").openConnection();
        try{
            c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setInstanceFollowRedirects(false);
            c.setRequestMethod("POST");c.setDoOutput(true);
            c.setRequestProperty("Authorization",token);c.setRequestProperty("t",time);
            c.setRequestProperty("nonce",nonce);c.setRequestProperty("sign",enc(mac.doFinal(bytes(token+time+nonce))));
            c.setRequestProperty("Content-Type","application/json");
            byte[] payload=bytes(new JSONObject().put("commandType","command").put("command",ac?"setAll":arg)
                .put("parameter",ac?arg:"default").toString());
            c.setFixedLengthStreamingMode(payload.length);
            try(java.io.OutputStream stream=c.getOutputStream()){stream.write(payload);}
            if(c.getResponseCode()!=200)return "SwitchBot 通信エラー "+c.getResponseCode();
            JSONObject response=new JSONObject(SitesTransport.readText(c.getInputStream(),65536,"empty","large"));
            int code=response.getInt("statusCode");
            return code==100?device+"の操作をSwitchBotが受け付けたよぉ。":"SwitchBot 受付失敗 "+code;
        }finally{c.disconnect();}
    }
}
