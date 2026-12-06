package com.pantheon.personal;

import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Experimental own-account session, isolated in memory. No credential extraction. */
final class FitPlaceClient {
    private static final String BASE="https://api.app.fitplace.jp";
    private static final int LIMIT=1024*1024;
    private final java.net.CookieManager cookies=new java.net.CookieManager(null,CookiePolicy.ACCEPT_ORIGINAL_SERVER);
    private String csrf;
    private boolean authenticated;
    private volatile boolean closed;
    private volatile HttpsURLConnection active;
    private final ArrayList<String> steps=new ArrayList<>();

    static final class Failure extends IOException {
        Failure(String detail){super(detail);}
    }
    private void step(String s){if(steps.size()<32)steps.add(s);}
    String diagnostics(){return String.join("\n",steps);}
    void resetDiagnostics(){steps.clear();}
    boolean authenticated(){return authenticated&&!closed;}
    private JSONObject request(String method,String path,JSONObject body)throws IOException,JSONException{
        if(closed)throw new Failure("セッション終了");
        if(!(("GET".equals(method)&&Arrays.asList("/status","/wp-studio/favorite?limit=3").contains(path))
            ||("POST".equals(method)&&Arrays.asList("/account/login","/account/logout").contains(path))))
            throw new Failure("未許可の操作");
        URI uri=URI.create(BASE+path);
        HttpsURLConnection con=(HttpsURLConnection)uri.toURL().openConnection();
        active=con;
        String label=method+" "+path;
        byte[] payload=null;
        try{
            if(closed)throw new Failure("セッション終了");
            con.setRequestMethod(method);con.setInstanceFollowRedirects(false);
            con.setUseCaches(false);con.setConnectTimeout(12000);con.setReadTimeout(12000);
            con.setRequestProperty("Accept","application/json");
            for(Map.Entry<String,List<String>> h:cookies.get(uri,Collections.emptyMap()).entrySet()){
                if("Cookie".equalsIgnoreCase(h.getKey())||"Cookie2".equalsIgnoreCase(h.getKey()))
                    con.setRequestProperty(h.getKey(),String.join("; ",h.getValue()));
            }
            if("POST".equals(method)){
                if(csrf!=null)con.setRequestProperty("csrf",csrf);
                con.setDoOutput(true);con.setRequestProperty("Content-Type","application/json; charset=UTF-8");
                payload=(body==null?"{}":body.toString()).getBytes(StandardCharsets.UTF_8);
                con.setFixedLengthStreamingMode(payload.length);
                try(OutputStream out=con.getOutputStream()){out.write(payload);}
            }
            int code=con.getResponseCode();
            step(label+" → HTTP "+code);
            if(code==401||code==403){clearSession();throw new Failure("認証・認可が拒否されました");}
            if(code<200||code>=300)throw new Failure("HTTP "+code+"（自動再試行なし）");
            String contentType=con.getContentType();
            if(contentType==null||!contentType.toLowerCase(Locale.ROOT).contains("json"))
                throw new Failure("JSON以外の応答");
            JSONObject json;
            try(InputStream in=con.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buffer=new byte[8192];int n;
                while((n=in.read(buffer))!=-1){
                    if(out.size()+n>LIMIT)throw new Failure("応答サイズ上限");
                    out.write(buffer,0,n);
                }
                json=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }
            if(json.has("error")&&!json.isNull("error")){
                JSONObject err=json.optJSONObject("error");
                String ec=err==null?"":err.optString("code","");
                if(!ec.matches("[A-Za-z][A-Za-z0-9_-]{0,31}"))ec="unknown";
                step("API error: "+ec);
                if("u0013".equals(ec))clearSession();
                throw new Failure("APIが要求を拒否しました: "+ec);
            }
            cookies.put(uri,con.getHeaderFields());
            Object token=json.opt("csrf");
            if(token instanceof String&&((String)token).length()<=4096&&!((String)token).contains("\r")&&!((String)token).contains("\n"))
                csrf=(String)token;
            if(closed)throw new Failure("セッション終了");
            return json;
        }finally{
            if(payload!=null)Arrays.fill(payload,(byte)0);
            con.disconnect();active=null;if(closed)clearSession();
        }
    }
    JSONObject loginAndFetch(String email,String password)throws IOException,JSONException{
        resetDiagnostics();clearSession();
        if(email==null||email.isEmpty()||password==null||password.isEmpty())throw new Failure("メールとパスワードを入力");
        try{
            request("GET","/status",null);
            JSONObject body=new JSONObject().put("email",email).put("password",password);
            try{request("POST","/account/login",body);}finally{body.remove("email");body.remove("password");}
            JSONObject status=request("GET","/status",null);
            if(status.optJSONObject("user")==null){throw new Failure("ログイン済みユーザーを確認できません");}
            authenticated=true;
            step("認証済みユーザー確認");
            return fetch();
        }catch(IOException|JSONException e){clearSession();throw e;}
    }
    JSONObject fetch()throws IOException,JSONException{
        if(!authenticated())throw new Failure("ログインが必要です");
        JSONObject json=request("GET","/wp-studio/favorite?limit=3",null);
        if(json.optJSONObject("user")==null){clearSession();throw new Failure("セッションを確認できません");}
        return parseCongestion(json);
    }
    void logout()throws IOException,JSONException{
        try{if(authenticated())request("POST","/account/logout",new JSONObject());}finally{clearSession();}
    }
    private void clearSession(){authenticated=false;csrf=null;cookies.getCookieStore().removeAll();}
    void close(){closed=true;HttpsURLConnection c=active;if(c!=null)c.disconnect();clearSession();}
    static JSONObject parseCongestion(JSONObject response)throws JSONException,Failure{
        JSONObject data=response.optJSONObject("data");
        JSONArray source=data==null?null:data.optJSONArray("wpStudios");
        if(source==null||source.length()>100)throw new Failure("混雑応答の構造が想定と異なります");
        JSONArray rows=new JSONArray();
        for(int i=0;i<source.length();i++){
            JSONObject studio=source.optJSONObject(i);
            if(studio==null)throw new Failure("店舗データ形式が不正");
            JSONObject congestion=studio.optJSONObject("studioCongestion");
            if(congestion==null)continue;
            String name=studio.optString("name","");
            if(name.isEmpty())name=congestion.optString("studioName","");
            if(name.isEmpty()||name.length()>120)continue;
            String condition=congestion.optString("condition","");
            String label;
            switch(condition){
                case "empty":label="空いています";break;
                case "few":label="やや空いています";break;
                case "crowded":label="やや混んでいます";break;
                case "full":label="混んでいます";break;
                default:label="不明";
            }
            Object count=congestion.opt("count");
            Integer number=null;
            if(count!=null&&count!=JSONObject.NULL&&count.toString().matches("[0-9]{1,6}"))number=Integer.parseInt(count.toString());
            String sync=congestion.optString("syncAt","");
            JSONObject row=new JSONObject();
            row.put("store",name);
            row.put("count",number==null?JSONObject.NULL:number);
            row.put("condition",label);
            row.put("sync_at",sync.matches("[0-9TtZz+:. /-]{1,64}")?sync:JSONObject.NULL);
            rows.put(row);
        }
        JSONObject result=new JSONObject();
        result.put("source","fitplace_api_experimental");
        result.put("captured_at_ms",System.currentTimeMillis());
        result.put("schema_version",2);
        result.put("stores",rows);
        return result;
    }
}
