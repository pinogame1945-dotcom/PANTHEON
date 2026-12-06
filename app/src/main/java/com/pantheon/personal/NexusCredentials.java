package com.pantheon.personal;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** The two bearer tokens are encrypted together with an Android Keystore key. */
final class NexusCredentials {
    private static final String ALIAS="pantheon.nexus.credentials.v1";
    private final SharedPreferences prefs;
    private final SharedPreferences musePrefs;
    static final class Tokens {
        final String api,sites;
        Tokens(String api,String sites) {
            this.api=api;
            this.sites=sites;
        }
    }
    NexusCredentials(Context c) {
        prefs=c.getApplicationContext().getSharedPreferences("nexus_credentials",Context.MODE_PRIVATE);
        musePrefs=c.getApplicationContext().getSharedPreferences("muse_credentials",Context.MODE_PRIVATE);
    }
    boolean museConfigured() {
        return musePrefs.contains("ciphertext");
    }
    boolean ready(String actor) {
        return "muse".equals(actor)?museConfigured():configured();
    }
    synchronized void saveMuse(String token) throws Exception {
        token=token.trim();
        if(!valid(token))throw new IllegalArgumentException("トークン不正");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key(true));
        byte[] encrypted=cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
        String value=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(encrypted,Base64.NO_WRAP);
        if(!musePrefs.edit().putString("ciphertext",value).commit())throw new IllegalStateException("保存失敗");
    }
    synchronized Tokens loadFor(String actor) throws Exception {
        if(!"muse".equals(actor))return load();
        String value=musePrefs.getString("ciphertext",null);
        if(value==null)throw new IllegalStateException("認証情報未設定");
        String[] parts=value.split(":",-1);
        if(parts.length!=2)throw new IllegalStateException("認証情報破損");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
        String token=new String(cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),StandardCharsets.UTF_8);
        if(!valid(token))throw new IllegalStateException("認証情報不正");
        return new Tokens(token,null);
    }
    boolean configured() {
        return prefs.contains("ciphertext");
    }
    private SecretKey key(boolean create) throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if(ks.containsAlias(ALIAS))return (SecretKey)ks.getKey(ALIAS,null);
        if(!create)throw new IllegalStateException("Keystore key missing");
        KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setRandomizedEncryptionRequired(true).setKeySize(256).build());
        return gen.generateKey();
    }
    private static boolean valid(String s) {
        return s!=null&&!s.isEmpty()&&s.length()<=16384&&s.matches("[\\x21-\\x7e]+");
    }
    synchronized void save(String api,String sites) throws Exception {
        api=api.trim();
        sites=sites.trim();
        if(!valid(api)||!valid(sites))throw new IllegalArgumentException("トークンを確認してください");
        JSONObject data=new JSONObject().put("api",api).put("sites",sites);
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key(true));
        byte[] encrypted=cipher.doFinal(data.toString().getBytes(StandardCharsets.UTF_8));
        String value=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(encrypted,Base64.NO_WRAP);
        if(!prefs.edit().putString("ciphertext",value).commit())throw new IllegalStateException("保存失敗");
    }
    synchronized Tokens load() throws Exception {
        String value=prefs.getString("ciphertext",null);
        if(value==null)throw new IllegalStateException("認証情報未設定");
        String[] parts=value.split(":",-1);
        if(parts.length!=2)throw new IllegalStateException("認証情報破損");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
        JSONObject data=new JSONObject(new String(cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),StandardCharsets.UTF_8));
        String api=data.getString("api"),sites=data.getString("sites");
        if(!valid(api)||!valid(sites))throw new IllegalStateException("認証情報不正");
        return new Tokens(api,sites);
    }
}
