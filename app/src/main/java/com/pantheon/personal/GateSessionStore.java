package com.pantheon.personal;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.*;
import java.security.KeyStore;
import java.nio.charset.StandardCharsets;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

/** Local encrypted cookie snapshot; no passwords, no backup, no plaintext file. */
final class GateSessionStore {
    private static final String ALIAS="pantheon.gate.session.v1";
    private final AtomicFile file;
    GateSessionStore(Context c){file=new AtomicFile(new File(c.getNoBackupFilesDir(),"gate-session.v1"));}
    boolean exists(){return file.getBaseFile().exists();}
    private javax.crypto.SecretKey key(boolean create)throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        java.security.Key key=ks.getKey(ALIAS,null);
        if(key instanceof javax.crypto.SecretKey)return (javax.crypto.SecretKey)key;
        if(!create)throw new IOException("session key missing");
        KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setRandomizedEncryptionRequired(true).build());
        return gen.generateKey();
    }
    JSONObject load()throws Exception{
        if(!exists())return null;
        byte[] raw=file.readFully();
        if(raw.length<29||raw.length>128*1024||raw[0]!=1)throw new IOException("session format");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,raw,1,12));
        byte[] clear=cipher.doFinal(raw,13,raw.length-13);
        try{return new JSONObject(new String(clear,StandardCharsets.UTF_8));}
        finally{java.util.Arrays.fill(clear,(byte)0);}
    }
    void save(JSONObject value)throws Exception{
        if(value==null){clear();return;}
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(true));
        byte[] iv=cipher.getIV();if(iv.length!=12)throw new IOException("IV");
        byte[] plain=value.toString().getBytes(StandardCharsets.UTF_8);
        byte[] enc;
        try{enc=cipher.doFinal(plain);}finally{java.util.Arrays.fill(plain,(byte)0);}
        if(enc.length>128*1024-13)throw new IOException("session too large");
        FileOutputStream out=file.startWrite();
        try{out.write(1);out.write(iv);out.write(enc);file.finishWrite(out);}
        catch(Exception e){file.failWrite(out);throw e;}
    }
    void clear(){file.delete();}
}
