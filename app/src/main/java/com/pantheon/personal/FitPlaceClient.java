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
    private final Map<String,Long> deadlines=new HashMap<>();
    private final Map<String,HttpCookie> identities=new HashMap<>();
    private static final long LOCAL_SESSION_LIMIT=30L*24*60*60*1000;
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
        if(closed||Thread.currentThread().isInterrupted())throw new Failure("セッション終了");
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
            if(code<200||code>=300){
                if(code>=400)inspectError(con);
                if(code==401||code==403){clearSession();throw new Failure("認証・認可が拒否されました");}
                throw new Failure("HTTP "+code+"（自動再試行なし）");
            }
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
            updateDeadlines();
            Object token=json.opt("csrf");
            if(token instanceof String&&((String)token).length()<=4096&&!((String)token).contains("\r")&&!((String)token).contains("\n"))
                csrf=(String)token;
            if("GET".equals(method)&&"/status".equals(path)){
                step("初期状態: user="+(json.optJSONObject("user")!=null?"あり":"なし")
                    +" / csrf="+(csrf!=null&&!csrf.isEmpty()?"あり":"なし")
                    +" / Cookie件数="+cookies.getCookieStore().getCookies().size());
            }
            if(closed)throw new Failure("セッション終了");
            return json;
        }finally{
            if(payload!=null)Arrays.fill(payload,(byte)0);
            con.disconnect();active=null;if(closed)clearSession();
        }
    }
    /** Inspect bounded JSON error metadata; never expose messages, values or headers. */
    private void inspectError(HttpsURLConnection con){
        String type=con.getContentType();
        if(type==null||!type.toLowerCase(Locale.ROOT).contains("json")){
            step("エラー応答: JSON以外または形式不明");return;
        }
        try(InputStream in=con.getErrorStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            if(in==null){step("エラー応答: 本文なし");return;}
            byte[] buffer=new byte[2048];int n;
            while((n=in.read(buffer))!=-1){
                if(out.size()+n>32768){step("エラー応答: サイズ上限");return;}
                out.write(buffer,0,n);
            }
            JSONObject json=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            JSONObject err=json.optJSONObject("error");
            if(err==null)err=json;
            String code=err.optString("code","");
            step("エラーコード: "+(code.matches("[A-Za-z][0-9]{3,6}")?code:"不明または非公開"));
            String message=err.optString("message","").toLowerCase(Locale.ROOT);
            step("エラー分類: "+classifyError(message));
            step("詳細項目: "+(err.has("subMessages")&&!err.isNull("subMessages")?"あり":"なし"));
        }catch(Exception e){step("エラー応答: 解析不能");}
    }
    private static String classifyError(String m){
        if(m.contains("csrf"))return "CSRF関連";
        if(m.contains("rate limit")||m.contains("too many")||m.contains("回数制限"))return "回数制限関連";
        if(m.contains("password")||m.contains("パスワード")||m.contains("credential"))return "資格情報関連";
        if(m.contains("validation")||m.contains("required")||m.contains("必須")||m.contains("入力"))return "入力検証関連";
        if(m.contains("権限")||m.contains("forbidden")||m.contains("unauthorized"))return "認証・認可関連";
        return "未分類";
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
    private static String key(HttpCookie c){return c.getName()+"|"+c.getDomain()+"|"+c.getPath();}
    private void updateDeadlines(){
        long now=System.currentTimeMillis();
        Set<String> live=new HashSet<>();
        for(HttpCookie c:cookies.getCookieStore().getCookies()){
            String k=key(c);live.add(k);
            HttpCookie previous=identities.get(k);
            long age=c.getMaxAge();
            long span=age<0?LOCAL_SESSION_LIMIT:Math.min(age,LOCAL_SESSION_LIMIT/1000)*1000;
            long deadline=now+span;
            // The same cookie value never gains lifetime merely by being serialized or read.
            if(previous!=null&&Objects.equals(previous.getValue(),c.getValue())&&deadlines.containsKey(k))
                deadline=Math.min(deadline,deadlines.get(k));
            deadlines.put(k,deadline);identities.put(k,c);
        }
        deadlines.keySet().retainAll(live);identities.keySet().retainAll(live);
    }
    JSONObject exportSession()throws JSONException{
        if(!authenticated())return null;
        JSONArray array=new JSONArray();long now=System.currentTimeMillis();
        for(HttpCookie c:cookies.getCookieStore().getCookies()){
            long expiry=deadlines.getOrDefault(key(c),0L);
            if(c.hasExpired()||expiry<=now)continue;
            array.put(new JSONObject().put("name",c.getName()).put("value",c.getValue())
                .put("domain",c.getDomain()).put("path",c.getPath()).put("secure",c.getSecure())
                .put("httpOnly",c.isHttpOnly()).put("version",c.getVersion()).put("ports",c.getPortlist()).put("expires",expiry));
        }
        return array.length()==0?null:new JSONObject().put("cookies",array);
    }
    void restoreSession(JSONObject saved)throws JSONException{
        clearSession();if(saved==null)return;
        JSONArray rows=saved.getJSONArray("cookies");long now=System.currentTimeMillis();
        if(rows.length()>64)throw new JSONException("cookie limit");
        URI uri=URI.create(BASE);
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);long expiry=row.getLong("expires");
            if(expiry<=now||expiry-now>LOCAL_SESSION_LIMIT)continue;
            HttpCookie c=new HttpCookie(row.getString("name"),row.getString("value"));
            String domain=row.optString("domain","");
            String normalized=domain.toLowerCase(Locale.ROOT);if(normalized.startsWith("."))normalized=normalized.substring(1);
            if(!normalized.isEmpty()&&!normalized.equals("api.app.fitplace.jp")&&!normalized.equals("app.fitplace.jp")&&!normalized.equals("fitplace.jp"))continue;
            if(!domain.isEmpty())c.setDomain(domain);
            c.setPath(row.optString("path","/"));c.setSecure(row.optBoolean("secure"));
            c.setHttpOnly(row.optBoolean("httpOnly"));c.setVersion(row.optInt("version",0));
            if(!row.isNull("ports"))c.setPortlist(row.getString("ports"));
            c.setMaxAge(Math.max(1,(expiry-now+999)/1000));
            cookies.getCookieStore().add(uri,c);deadlines.put(key(c),expiry);identities.put(key(c),c);
        }
    }
    JSONObject resumeAndFetch()throws IOException,JSONException{
        resetDiagnostics();
        if(cookies.getCookieStore().getCookies().isEmpty())throw new Failure("ログインが必要です");
        // Verify the server still recognizes the session; never extend server expiry or replay passwords.
        JSONObject status=request("GET","/status",null);
        if(status.optJSONObject("user")==null){clearSession();throw new Failure("セッション期限切れ。再ログインしてください");}
        authenticated=true;return fetch();
    }
    boolean hasSessionCookies(){return !cookies.getCookieStore().getCookies().isEmpty();}
    void resumeForLogout()throws IOException,JSONException{
        resetDiagnostics();
        if(!hasSessionCookies())return;
        JSONObject status=request("GET","/status",null);
        authenticated=status.optJSONObject("user")!=null;
    }
    private void clearSession(){authenticated=false;csrf=null;cookies.getCookieStore().removeAll();deadlines.clear();identities.clear();}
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
