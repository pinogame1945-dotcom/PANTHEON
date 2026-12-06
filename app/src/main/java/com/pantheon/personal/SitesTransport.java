package com.pantheon.personal;

import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;

/** Shared HTTPS setup and bounded response reading. Endpoint-specific HTTP rules stay in each client. */
final class SitesTransport {
    private static final int CONNECT_TIMEOUT_MS=15000;
    private static final int READ_TIMEOUT_MS=30000;
    static HttpsURLConnection open(String base,String path,String method,NexusCredentials.Tokens tokens,boolean muse)throws IOException{
        HttpsURLConnection connection=(HttpsURLConnection)new URL(base+path).openConnection();
        try{
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setUseCaches(false);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Accept","application/json");
            connection.setRequestProperty("Authorization","Bearer "+tokens.api);
            if(!muse)connection.setRequestProperty("OAI-Sites-Authorization","Bearer "+tokens.sites);
            return connection;
        }catch(IOException|RuntimeException error){connection.disconnect();throw error;}
    }
    static String readText(InputStream stream,int maxBytes,String emptyError,String sizeError)throws IOException{
        if(stream==null)throw new IOException(emptyError);
        try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[8192];int count;
            while((count=in.read(buffer))!=-1){
                if(out.size()+count>maxBytes)throw new IOException(sizeError);
                out.write(buffer,0,count);
            }
            return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }
    }
}
