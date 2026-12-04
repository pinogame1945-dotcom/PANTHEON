package com.pantheon.personal;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;

/** Reusable, synchronous API client. Call from a worker thread. */
final class NexusClient {
    static final String BASE="https://nexus-v01.ad9taw.chatgpt.site";
    static final String MUSE_BASE="https://muse-bridge-v01.ad9taw.chatgpt.site";
    static final class ApiException extends IOException {
        final int http;
        ApiException(int http,String message){super(message);this.http=http;}
    }
    static final class Job {
        final String id,requestId,prompt,status,answer,createdAt,completedAt,eventId,delivery;
        Job(JSONObject j,boolean muse) throws Exception {
            id=j.getString("id");requestId=j.getString("request_id");prompt=j.getString("prompt");
            status=j.getString("status");answer=nullable(j,"answer");createdAt=nullable(j,"created_at");
            completedAt=nullable(j,"completed_at");eventId=nullable(j,"event_id");
            if(!validId(id,muse)||!("pending".equals(status)||"completed".equals(status)||(muse&&"claimed".equals(status)))
                    ||("completed".equals(status)&&answer==null))throw new IOException("APIの応答形式が不正です");
            if(muse){delivery=null;return;}
            JSONArray ds=j.optJSONArray("deliveries");
            if(ds==null||ds.length()==0){delivery="配送記録なし";return;}
            StringBuilder b=new StringBuilder();
            for(int i=0;i<ds.length();i++){
                JSONObject d=ds.optJSONObject(i);if(d==null)continue;
                if(b.length()>0)b.append(" / ");
                String s=d.optString("status","");
                b.append("delivered".equals(s)?"通知済み":"failed".equals(s)?"通知失敗":"pending".equals(s)?"通知待ち":"通知状態不明");
                if(!d.isNull("http_status"))b.append(" HTTP ").append(d.optInt("http_status"));
                String error=d.optString("error","");
                if(error.matches("callback_http_error|subscription_inactive|timeout|delivery_error"))b.append(" (").append(error).append(")");
            }
            delivery=b.length()==0?"配送記録なし":b.toString();
        }
        private static String nullable(JSONObject j,String k){return j.isNull(k)?null:j.optString(k,null);}
    }
    private final NexusCredentials.Tokens tokens;
    private final boolean muse;
    NexusClient(NexusCredentials.Tokens tokens,String actor){this.tokens=tokens;this.muse="muse".equals(actor);}
    private static boolean validId(String id,boolean muse){return id!=null&&id.matches(muse?"[A-Za-z0-9_-]{1,128}":"job_[A-Za-z0-9_-]+");}
    Job create(String requestId,String prompt) throws Exception {
        JSONObject payload=new JSONObject().put("request_id",requestId).put("prompt",prompt);
        Job job=new Job(call("POST","/api/jobs",payload),muse);
        if(!requestId.equals(job.requestId)||!prompt.equals(job.prompt))throw new IOException("依頼IDまたは命令が一致しません");
        return job;
    }
    Job get(String id) throws Exception {
        if(!validId(id,muse))throw new IllegalArgumentException("ジョブID不正");
        Job job=new Job(call("GET","/api/jobs/"+id,null),muse);
        if(!id.equals(job.id))throw new IOException("ジョブIDが一致しません");
        return job;
    }
    private JSONObject call(String method,String path,JSONObject payload) throws Exception {
        HttpsURLConnection conn=(HttpsURLConnection)new URL((muse?MUSE_BASE:BASE)+path).openConnection();
        try{
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);conn.setReadTimeout(30000);conn.setUseCaches(false);
            conn.setRequestMethod(method);conn.setRequestProperty("Accept","application/json");
            conn.setRequestProperty("Authorization","Bearer "+tokens.api);
            if(!muse)conn.setRequestProperty("OAI-Sites-Authorization","Bearer "+tokens.sites);
            if(payload!=null){
                byte[] bytes=payload.toString().getBytes(StandardCharsets.UTF_8);
                conn.setDoOutput(true);conn.setRequestProperty("Content-Type","application/json; charset=UTF-8");
                conn.setFixedLengthStreamingMode(bytes.length);
                try(OutputStream out=conn.getOutputStream()){out.write(bytes);}
            }
            int code=conn.getResponseCode();
            String type=conn.getContentType();
            boolean json=type!=null&&(type.toLowerCase(Locale.ROOT).contains("application/json")||type.toLowerCase(Locale.ROOT).contains("+json"));
            if(code!=200&&!(payload!=null&&code==201)){
                String error="";
                if(json){try{JSONObject o=readJson(conn.getErrorStream());String e=o.optString("error","");
                    if(e.matches("invalid_request|unauthorized|forbidden|job_not_found|not_found|request_id_conflict|internal_error"))error=" · "+e;
                }catch(Exception ignored){}}
                if(code==401||code==403)error+=" · 認証情報を確認";
                throw new ApiException(code,"HTTP "+code+error);
            }
            if(!json)throw new ApiException(code,"HTTP "+code+" · JSONではない応答（接続先・認証を確認）");
            return readJson(conn.getInputStream());
        }finally{conn.disconnect();}
    }
    private static JSONObject readJson(InputStream stream) throws Exception {
        if(stream==null)throw new IOException("空の応答");
        try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1){if(out.size()+n>2*1024*1024)throw new IOException("応答が大きすぎます");out.write(buf,0,n);}
            return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
        }
    }
    static String errorMessage(Exception e){
        if(e instanceof ApiException)return e.getMessage();
        if(e instanceof java.net.SocketTimeoutException)return "通信タイムアウト";
        if(e instanceof java.net.UnknownHostException)return "接続先の名前解決に失敗";
        if(e instanceof javax.net.ssl.SSLException)return "TLS通信に失敗";
        if(e instanceof org.json.JSONException)return "APIのJSON応答が不正です";
        if(e instanceof IOException)return "通信または応答確認に失敗";
        return "処理に失敗";
    }
}
