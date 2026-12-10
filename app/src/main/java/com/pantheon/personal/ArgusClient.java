package com.pantheon.personal;

import android.net.Uri;
import android.webkit.CookieManager;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;

final class ArgusClient {
    private static final String PATH="/graphql/pq4JqttrkAz73WE6s2yUqg/TweetResultByRestId";
    private static final String FEATURES="{\"creator_subscriptions_tweet_preview_api_enabled\":\"true\",\"c9s_tweet_anatomy_moderator_badge_enabled\":\"true\",\"tweetypie_unmention_optimization_enabled\":\"true\",\"responsive_web_edit_tweet_api_enabled\":\"true\",\"graphql_is_translatable_rweb_tweet_is_translatable_enabled\":\"true\",\"view_counts_everywhere_api_enabled\":\"true\",\"longform_notetweets_consumption_enabled\":\"true\",\"responsive_web_twitter_article_tweet_consumption_enabled\":\"true\",\"tweet_awards_web_tipping_enabled\":\"false\",\"freedom_of_speech_not_reach_fetch_enabled\":\"true\",\"standardized_nudges_misinfo\":\"true\",\"tweet_with_visibility_results_prefer_gql_limited_actions_policy_enabled\":\"true\",\"rweb_video_timestamps_enabled\":\"true\",\"longform_notetweets_rich_text_read_enabled\":\"true\",\"longform_notetweets_inline_media_enabled\":\"true\",\"responsive_web_graphql_exclude_directive_enabled\":\"true\",\"verified_phone_label_enabled\":\"false\",\"responsive_web_graphql_skip_user_profile_image_extensions_enabled\":\"false\",\"responsive_web_graphql_timeline_navigation_enabled\":\"true\",\"responsive_web_enhance_cards_enabled\":\"false\"}";
    private static final String API="https://api.x.com"+PATH;
    private static final String HOME="https://x.com/home";
    private static final String UA="Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0 Mobile Safari/537.36";
    private static final Pattern ENTRY=Pattern.compile("[\"'](https://abs\\.twimg\\.com/[^\"']+/entry-client[\\w-]*\\.js)[\"']");
    private static final Pattern IMPORT=Pattern.compile("from\\s*[\"'`]([./\\w-]+\\.js)[\"'`]");
    private static final Pattern SIGN=Pattern.compile("import\\(\\s*[\"'`]([./\\w-]+\\.js)[\"'`]\\s*\\)\\.then\\(\\s*\\(?(\\w+)\\)?\\s*=>\\s*\\2\\.default\\(\\)\\s*\\)");
    // The web client application identifier is public browser code, not an account credential.
    private static final Pattern PUBLIC_ID=Pattern.compile("AAAAA[A-Za-z0-9%_-]{50,180}");
    private static final int MAX_ASSETS=24,MAX_ASSET_BYTES=3*1024*1024,MAX_TOTAL=16*1024*1024;
    private int fetched=0,total=0;
    private final ArgusDiagnostic diagnostic=new ArgusDiagnostic();
    String diagnostic(Result result){return diagnostic.report(result.http,result.post!=null,result.message);}
    static final class Result {final int http;final String message;final JSONObject post;Result(int h,String m,JSONObject p){http=h;message=m;post=p;}}
    static final class Failure extends IOException {final int http;Failure(int h,String m){super(m);http=h;}}
    static String id(String value){
        String s=value==null?"":value.trim();if(s.matches("[0-9]{1,20}"))return s;
        return ArgusRules.postId(s);
    }
    static boolean safeAsset(URI u){return "https".equalsIgnoreCase(u.getScheme())&&"abs.twimg.com".equalsIgnoreCase(u.getHost())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&u.getPath()!=null&&u.getPath().endsWith(".js");}
    private static String csrf(String cookies){
        if(cookies==null)return "";
        for(String pair:cookies.split(";")){String s=pair.trim();if(s.startsWith("ct0="))return s.substring(4);}
        return "";
    }
    private static boolean hasSession(String cookies){return cookies!=null&&Pattern.compile("(?:^|;\\s*)auth_token=[^;]+").matcher(cookies).find();}
    private static HttpsURLConnection connection(String url)throws IOException{
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(12000);
        c.setUseCaches(false);c.setRequestMethod("GET");c.setRequestProperty("User-Agent",UA);
        c.setRequestProperty("Accept-Language","en-US,en;q=0.9");
        return c;
    }
    private String publicText(URI initial)throws IOException{
        boolean home=ArgusPublicRedirect.home(initial);
        if(!home&&!safeAsset(initial))throw new Failure(0,"公開アセットURLの形式が変わりました");
        URI u=initial;Set<URI> visited=new HashSet<>();visited.add(u);int hops=0;
        while(true){
            if(++fetched>MAX_ASSETS||total>=MAX_TOTAL)throw new Failure(0,"公開アセット取得上限");
            diagnostic.begin(home?"公開ホーム取得":"公開アセット取得",u);
            HttpsURLConnection c=connection(u.toString());
            try{
                int code=c.getResponseCode();String location=c.getHeaderField("Location");
                diagnostic.response(code,u,location);
                if(code!=200){
                    URI next=home?ArgusPublicRedirect.next(u,code,location,hops,visited):null;
                    if(next!=null){diagnostic.followed();visited.add(next);hops++;u=next;continue;}
                    throw new Failure(code,ArgusPublicRedirect.redirect(code)?"許可対象外または循環する転送で停止":"公開ページの通信を停止しました");
                }
                String contentType=c.getContentType();
                if(home&&contentType!=null&&!contentType.toLowerCase(Locale.ROOT).contains("text/html"))
                    throw new Failure(code,"公開ページの応答形式がHTMLではありません");
                String data=BoundedResponse.readText(c.getInputStream(),Math.min(MAX_ASSET_BYTES,MAX_TOTAL-total),"empty","too large");
                total+=data.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;return data;
            }finally{c.disconnect();}
        }
    }
    private static String findPublicId(String s){
        Matcher m=PUBLIC_ID.matcher(s);while(m.find()){
            String candidate=m.group();
            if(candidate.length()>=80&&candidate.contains("%"))return "Bearer "+candidate;
        }
        return null;
    }
    Result fetchOne(String id,String cookies){
        if(!id.matches("[0-9]{1,20}"))return new Result(0,"投稿IDが不正です",null);
        String csrf=csrf(cookies);
        if(!hasSession(cookies)||csrf.isEmpty())return new Result(0,"API宛先で利用できるログインセッションがありません",null);
        try{
            String html=publicText(URI.create(HOME));
            diagnostic.phase("公開ページ応答の確認");
            Matcher em=ENTRY.matcher(html);if(!em.find())return new Result(0,"公開クライアントの入口が見つかりません",null);
            URI entry=URI.create(em.group(1));String first=publicText(entry);
            String bearer=findPublicId(first),signModule=null;
            Matcher sm=SIGN.matcher(first);if(sm.find())signModule=publicText(entry.resolve(sm.group(1)));
            Matcher imports=IMPORT.matcher(first);Set<URI> seen=new HashSet<>();
            while((bearer==null||signModule==null)&&imports.find()&&fetched<MAX_ASSETS){
                URI u=entry.resolve(imports.group(1));if(!safeAsset(u)||!seen.add(u))continue;
                String module=publicText(u);
                if(bearer==null)bearer=findPublicId(module);
                if(signModule==null){Matcher m=SIGN.matcher(module);if(m.find())signModule=publicText(u.resolve(m.group(1)));}
            }
            diagnostic.phase("公開アセット解析");
            if(bearer==null||signModule==null)return new Result(0,"公開クライアント識別情報またはリクエスト形式を取得できません",null);
            diagnostic.phase("リクエスト準備");
            ArgusTransaction transaction=ArgusTransaction.fromSources(html,signModule);
            JSONObject vars=new JSONObject().put("tweetId",id).put("withCommunity",false).put("includePromotedContent",false).put("withVoice",false);
            String url=API+"?variables="+Uri.encode(vars.toString())+"&features="+Uri.encode(FEATURES);
            diagnostic.begin("投稿API通信",URI.create(API));
            HttpsURLConnection c=connection(url);
            try{
                c.setRequestProperty("Authorization",bearer);
                c.setRequestProperty("Cookie",cookies);
                c.setRequestProperty("x-csrf-token",csrf);
                c.setRequestProperty("x-client-transaction-id",transaction.id("GET",PATH));
                c.setRequestProperty("x-twitter-auth-type","OAuth2Session");
                c.setRequestProperty("x-twitter-active-user","yes");
                c.setRequestProperty("x-twitter-client-language","en");
                c.setRequestProperty("Accept","application/json");
                c.setRequestProperty("Origin","https://x.com");c.setRequestProperty("Referer","https://x.com/");
                int code=c.getResponseCode();
                diagnostic.response(code,URI.create(API),c.getHeaderField("Location"));
                if(code!=200)return new Result(code,"Xが通信を受理しませんでした。再試行なし",null);
                diagnostic.phase("投稿JSON解析");
                String raw=BoundedResponse.readText(c.getInputStream(),2*1024*1024,"empty","too large");
                JSONObject root=new JSONObject(raw),data=root.optJSONObject("data"),tr=data==null?null:data.optJSONObject("tweetResult");
                JSONObject tweet=tr==null?null:tr.optJSONObject("result");
                if(tweet!=null&&tweet.has("tweet"))tweet=tweet.optJSONObject("tweet");
                if(tweet==null||!id.equals(tweet.optString("rest_id")))return new Result(code,"JSON応答あり。ただし指定投稿の取得は確認できません",null);
                JSONObject legacy=tweet.optJSONObject("legacy");
                if(legacy==null)return new Result(code,"指定投稿の本文データがありません",null);
                JSONObject result=new JSONObject().put("id",id);
                for(String field:new String[]{"full_text","created_at","favorite_count","retweet_count","reply_count","quote_count"})if(legacy.has(field))result.put(field,legacy.get(field));
                JSONObject core=tweet.optJSONObject("core"),ur=core==null?null:core.optJSONObject("user_results"),user=ur==null?null:ur.optJSONObject("result");
                JSONObject profile=user==null?null:user.optJSONObject("core"),old=user==null?null:user.optJSONObject("legacy");
                String name=profile==null?"":profile.optString("screen_name");if(name.isEmpty()&&old!=null)name=old.optString("screen_name");
                if(!name.isEmpty())result.put("author",name);
                return new Result(code,"指定投稿1件を取得しました",result);
            }finally{c.disconnect();}
        }catch(Failure e){return new Result(e.http,e.getMessage(),null);}
        catch(Exception e){return new Result(0,"通信または公開クライアント形式の解析に失敗："+e.getClass().getSimpleName(),null);}
    }
    static String session(){return CookieManager.getInstance().getCookie(API);}
}
