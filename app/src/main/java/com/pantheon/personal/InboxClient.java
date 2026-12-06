package com.pantheon.personal;

import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;

/** Separate INBOX API: never creates jobs or triggers MCP events. */
final class InboxClient {
    private final NexusCredentials.Tokens tokens;
    private final boolean muse;
    static String sender(String actor){return "muse".equals(actor)?"モガドール":"ChatGPT";}
    InboxClient(NexusCredentials.Tokens t,String actor){tokens=t;muse="muse".equals(actor);}
    static final class Message {
        final String id,sender,title,body,priority,created,category,taskId,taskName,runId;
        Message(JSONObject j,String actor) throws Exception {
            id=j.getString("message_id");sender=j.getString("sender");title=j.getString("title");
            body=j.getString("message");priority=j.getString("priority");created=j.getString("created_at");
            if(id.isEmpty()||id.length()>256||id.equals(".")||id.equals("..")||!sender.equals(InboxClient.sender(actor))
                ||!(priority.equals("low")||priority.equals("normal")||priority.equals("high"))||created.isEmpty())
                throw new IOException("Invalid inbox message");
            category=j.has("category")?required(j,"category",32):"spontaneous";
            if("routine".equals(category)){
                taskId=required(j,"task_id",128);taskName=required(j,"task_name",256);runId=required(j,"run_id",128);
            }else if("spontaneous".equals(category)){
                if(!j.isNull("task_id")||!j.isNull("task_name")||!j.isNull("run_id"))throw new IOException("Invalid VOICE metadata");
                taskId=null;taskName=null;runId=null;
            }else throw new IOException("Invalid inbox category");
        }
    }
    private static String required(JSONObject j,String key,int max) throws Exception {
        Object raw=j.get(key);
        if(!(raw instanceof String))throw new IOException("Invalid "+key);
        String s=(String)raw;
        if(s.length()>max||s.codePoints().allMatch(c->Character.isWhitespace(c)||Character.isSpaceChar(c)))throw new IOException("Invalid "+key);
        return s;
    }
    JSONArray list() throws Exception {return call("GET","/api/inbox/messages").getJSONArray("messages");}
    String ack(String id) throws Exception {
        JSONObject j=call("POST","/api/inbox/messages/"+Uri.encode(id)+"/ack");
        if(!id.equals(j.getString("message_id")))throw new IOException("ACK ID mismatch");
        String received=j.getString("received_at");if(received.isEmpty()||"null".equals(received))throw new IOException("Invalid ACK timestamp");
        return received;
    }
    private JSONObject call(String method,String path) throws Exception {
        HttpsURLConnection c=(HttpsURLConnection)new URL((muse?NexusClient.MUSE_BASE:NexusClient.BASE)+path).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setUseCaches(false);
            c.setRequestMethod(method);c.setRequestProperty("Accept","application/json");
            c.setRequestProperty("Authorization","Bearer "+tokens.api);
            if(!muse)c.setRequestProperty("OAI-Sites-Authorization","Bearer "+tokens.sites);
            if("POST".equals(method))c.setRequestProperty("Content-Length","0");
            int status=c.getResponseCode();
            if(status!=200)throw new NexusClient.ApiException(status,"INBOX HTTP "+status);
            String type=c.getContentType();
            if(type==null||!type.toLowerCase(Locale.ROOT).contains("json"))throw new IOException("Invalid response type");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))!=-1){if(out.size()+n>4*1024*1024)throw new IOException("Response too large");out.write(buf,0,n);}
                return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }
        }finally{c.disconnect();}
    }
}
