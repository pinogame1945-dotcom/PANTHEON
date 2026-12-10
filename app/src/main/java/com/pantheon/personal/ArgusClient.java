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
    private static final String PROFILE_PATH="/i/api/graphql/oUZZZ8Oddwxs8Cd3iW3UEA/UserByScreenName";
    private static final String TIMELINE_PATH="/i/api/graphql/rIIwMe1ObkGh_ByBtTCtRQ/UserTweets";
    private static final String SEARCH_PATH="/graphql/nK1dw4oV3k4w5TdtcAdSww/SearchTimeline";
    private static final String FULL_FEATURES="{\"android_ad_formats_media_component_render_overlay_enabled\":false,\"android_graphql_skip_api_media_color_palette\":false,\"android_professional_link_spotlight_display_enabled\":false,\"articles_api_enabled\":false,\"articles_preview_enabled\":true,\"blue_business_profile_image_shape_enabled\":false,\"c9s_tweet_anatomy_moderator_badge_enabled\":true,\"commerce_android_shop_module_enabled\":false,\"communities_web_enable_tweet_community_results_fetch\":true,\"creator_subscriptions_quote_tweet_preview_enabled\":false,\"creator_subscriptions_subscription_count_enabled\":false,\"creator_subscriptions_tweet_preview_api_enabled\":true,\"freedom_of_speech_not_reach_fetch_enabled\":true,\"graphql_is_translatable_rweb_tweet_is_translatable_enabled\":true,\"grok_android_analyze_trend_fetch_enabled\":false,\"grok_translations_community_note_auto_translation_is_enabled\":false,\"grok_translations_community_note_translation_is_enabled\":false,\"grok_translations_post_auto_translation_is_enabled\":false,\"grok_translations_timeline_user_bio_auto_translation_is_enabled\":false,\"hidden_profile_likes_enabled\":false,\"highlights_tweets_tab_ui_enabled\":false,\"immersive_video_status_linkable_timestamps\":false,\"interactive_text_enabled\":false,\"longform_notetweets_consumption_enabled\":true,\"longform_notetweets_inline_media_enabled\":true,\"longform_notetweets_richtext_consumption_enabled\":true,\"longform_notetweets_rich_text_read_enabled\":true,\"mobile_app_spotlight_module_enabled\":false,\"payments_enabled\":false,\"post_ctas_fetch_enabled\":true,\"premium_content_api_read_enabled\":false,\"profile_label_improvements_pcf_label_in_post_enabled\":true,\"profile_label_improvements_pcf_label_in_profile_enabled\":false,\"responsive_web_edit_tweet_api_enabled\":true,\"responsive_web_enhance_cards_enabled\":false,\"responsive_web_graphql_exclude_directive_enabled\":true,\"responsive_web_graphql_skip_user_profile_image_extensions_enabled\":false,\"responsive_web_graphql_timeline_navigation_enabled\":true,\"responsive_web_grok_analysis_button_from_backend\":true,\"responsive_web_grok_analyze_button_fetch_trends_enabled\":false,\"responsive_web_grok_analyze_post_followups_enabled\":true,\"responsive_web_grok_annotations_enabled\":true,\"responsive_web_grok_community_note_auto_translation_is_enabled\":false,\"responsive_web_grok_image_annotation_enabled\":true,\"responsive_web_grok_imagine_annotation_enabled\":true,\"responsive_web_grok_share_attachment_enabled\":true,\"responsive_web_grok_show_grok_translated_post\":false,\"responsive_web_jetfuel_frame\":true,\"responsive_web_media_download_video_enabled\":false,\"responsive_web_profile_redirect_enabled\":false,\"responsive_web_text_conversations_enabled\":false,\"responsive_web_twitter_article_notes_tab_enabled\":false,\"responsive_web_twitter_article_tweet_consumption_enabled\":true,\"responsive_web_twitter_blue_verified_badge_is_enabled\":true,\"rweb_lists_timeline_redesign_enabled\":true,\"rweb_tipjar_consumption_enabled\":true,\"rweb_video_screen_enabled\":false,\"rweb_video_timestamps_enabled\":false,\"spaces_2022_h2_clipping\":true,\"spaces_2022_h2_spaces_communities\":true,\"standardized_nudges_misinfo\":true,\"subscriptions_feature_can_gift_premium\":false,\"subscriptions_verification_info_enabled\":true,\"subscriptions_verification_info_is_identity_verified_enabled\":false,\"subscriptions_verification_info_reason_enabled\":true,\"subscriptions_verification_info_verified_since_enabled\":true,\"super_follow_badge_privacy_enabled\":false,\"super_follow_exclusive_tweet_notifications_enabled\":false,\"super_follow_tweet_api_enabled\":false,\"super_follow_user_api_enabled\":false,\"tweet_awards_web_tipping_enabled\":false,\"tweet_with_visibility_results_prefer_gql_limited_actions_policy_enabled\":true,\"tweetypie_unmention_optimization_enabled\":false,\"unified_cards_ad_metadata_container_dynamic_card_content_query_enabled\":false,\"unified_cards_destination_url_params_enabled\":false,\"verified_phone_label_enabled\":false,\"vibe_api_enabled\":false,\"view_counts_everywhere_api_enabled\":true,\"hidden_profile_subscriptions_enabled\":false}";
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
    static final class Result {
        final int http;final String message;final JSONObject post;final String cursor;final String retryAfter;
        Result(int h,String m,JSONObject p){this(h,m,p,"",null);}
        Result(int h,String m,JSONObject p,String cursor,String retryAfter){http=h;message=m;post=p;this.cursor=cursor;this.retryAfter=retryAfter;}
    }
    private String retryAfter=null;
    private static final class Prepared {final String bearer;final ArgusTransaction transaction;Prepared(String b,ArgusTransaction t){bearer=b;transaction=t;}}
    private Prepared prepared;
    static final class Failure extends IOException {final int http;Failure(int h,String m){super(m);http=h;}}
    static String id(String value){
        String s=value==null?"":value.trim();if(s.matches("[0-9]{1,20}"))return s;
        String extracted=ArgusRules.postId(s);return extracted.matches("[0-9]{1,20}")?extracted:"";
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
                retryAfter=c.getHeaderField("Retry-After");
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
    private Prepared prepare()throws Exception{
        if(prepared!=null)return prepared;
            String html=publicText(URI.create(HOME));
            diagnostic.phase("公開ページ応答の確認");
            Matcher em=ENTRY.matcher(html);if(!em.find())throw new Failure(0,"公開クライアントの入口が見つかりません");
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
            if(bearer==null||signModule==null)throw new Failure(0,"公開クライアント識別情報またはリクエスト形式を取得できません");
            diagnostic.phase("リクエスト準備");
            ArgusTransaction transaction=ArgusTransaction.fromSources(html,signModule);
        return prepared=new Prepared(bearer,transaction);
    }
    private JSONObject request(String host,String path,JSONObject vars,String features,boolean toggles,String cookies)throws Exception{
        if(!hasSession(cookies)||csrf(cookies).isEmpty())throw new Failure(0,"API宛先で利用できるログインセッションがありません");
        Prepared p=prepare();
        String endpoint="https://"+host+path;
        String url=endpoint+"?variables="+Uri.encode(vars.toString())+"&features="+Uri.encode(features);
        if(toggles)url+="&fieldToggles="+Uri.encode("{\"withArticlePlainText\":false}");
        diagnostic.begin("投稿API通信",URI.create(endpoint));
        HttpsURLConnection c=connection(url);
        try{
            c.setRequestProperty("Authorization",p.bearer);
            c.setRequestProperty("Cookie",cookies);
            c.setRequestProperty("x-csrf-token",csrf(cookies));
            c.setRequestProperty("x-client-transaction-id",p.transaction.id("GET",path));
            c.setRequestProperty("x-twitter-auth-type","OAuth2Session");
            c.setRequestProperty("x-twitter-active-user","yes");
            c.setRequestProperty("x-twitter-client-language","en");
            c.setRequestProperty("Accept","application/json");
            c.setRequestProperty("Origin","https://x.com");c.setRequestProperty("Referer","https://x.com/");
            int code=c.getResponseCode();retryAfter=c.getHeaderField("Retry-After");
            diagnostic.response(code,URI.create(endpoint),c.getHeaderField("Location"));
            if(code!=200)throw new Failure(code,"Xが通信を受理しませんでした。再試行なし");
            diagnostic.phase("投稿JSON解析");
            JSONObject root=new JSONObject(BoundedResponse.readText(c.getInputStream(),2*1024*1024,"empty","too large"));
            JSONArray errors=root.optJSONArray("errors");
            if(errors!=null&&errors.length()>0)throw new Failure(200,"APIがエラーを返しました。再試行なし");
            return root;
        }finally{c.disconnect();}
    }
    static String handle(String input){
        String s=input==null?"":input.trim();if(s.startsWith("@"))s=s.substring(1);
        return s.matches("[A-Za-z0-9_]{1,15}")?s:"";
    }
    static String validate(String kind,String input){
        if("post".equals(kind))return id(input);
        if("profile".equals(kind)||"timeline".equals(kind))return handle(input);
        String s=input==null?"":input.trim();return "search".equals(kind)&&s.length()<=200?s:"";
    }
    Result fetchOne(String id,String cookies){return fetch("post",id,"",cookies,null);}
    Result fetch(String kind,String input,String cursor,String apiCookies,String webCookies){
        String value=validate(kind,input);
        if(value.isEmpty())return new Result(0,"入力形式が不正です",null);
        if(cursor==null||cursor.length()>2048)return new Result(0,"ページ情報が不正です",null);
        try{
            if("post".equals(kind)){
                JSONObject vars=new JSONObject().put("tweetId",value).put("withCommunity",false).put("includePromotedContent",false).put("withVoice",false);
                JSONObject root=request("api.x.com",PATH,vars,FEATURES,false,apiCookies);
                JSONObject post=ArgusPayload.post(ArgusPayload.at(root,"data","tweetResult","result"));
                if(post==null||!value.equals(post.optString("id")))return new Result(200,"JSON応答あり。ただし指定投稿の取得は確認できません",null);
                return new Result(200,"指定投稿1件を取得しました",ArgusPayload.envelope(kind,null,new JSONArray().put(post),false,0));
            }
            JSONObject profile=null;
            JSONObject root;
            if("profile".equals(kind)||"timeline".equals(kind)){
                JSONObject vars=new JSONObject().put("screen_name",value).put("withHighlightedLabel",true).put("withSafetyModeUserFields",true).put("withSuperFollowsUserFields",true);
                JSONObject raw=request("x.com",PROFILE_PATH,vars,FULL_FEATURES,false,webCookies);
                profile=ArgusPayload.user(ArgusPayload.at(raw,"data","user","result"));
                if(profile==null||!value.equalsIgnoreCase(profile.optString("screen_name")))return new Result(200,"対象の公開プロフィールを確認できません",null);
                if("profile".equals(kind))return new Result(200,"プロフィールを取得しました",ArgusPayload.envelope(kind,profile,new JSONArray(),false,0));
                Thread.sleep(1500);
                vars=new JSONObject().put("userId",profile.optString("id")).put("count",Integer.toString(ArgusPayload.LIMIT)).put("includePromotedContent",false).put("withV2Timeline",true).put("withVoice",true).put("withQuickPromoteEligibilityTweetFields",true);
                if(!cursor.isEmpty())vars.put("cursor",cursor);
                root=request("x.com",TIMELINE_PATH,vars,FULL_FEATURES,true,webCookies);
            }else if("search".equals(kind)){
                JSONObject vars=new JSONObject().put("rawQuery",value).put("count",Integer.toString(ArgusPayload.LIMIT)).put("product","Latest").put("withDownvotePerspective",false).put("withReactionsMetadata",false).put("withReactionsPerspective",false);
                if(!cursor.isEmpty())vars.put("cursor",cursor);
                root=request("api.x.com",SEARCH_PATH,vars,FULL_FEATURES,false,apiCookies);
            }else return new Result(0,"入力形式が不正です",null);
            ArgusPayload.Page page=ArgusPayload.timeline(root,"search".equals(kind));
            if(page==null)return new Result(200,"タイムライン応答形式を確認できません",null);
            if(page.cursor.equals(cursor))page.cursor="";
            return new Result(200,"取得結果を解析しました",ArgusPayload.envelope(kind,profile,page.posts,!page.cursor.isEmpty(),page.skipped),page.cursor,null);
        }catch(Failure e){return new Result(e.http,e.getMessage(),null,"",retryAfter);}
        catch(Exception e){return new Result(0,"通信または公開クライアント形式の解析に失敗："+e.getClass().getSimpleName(),null);}
    }
    static String session(){return CookieManager.getInstance().getCookie(API);}
    static String webSession(){return CookieManager.getInstance().getCookie("https://x.com"+PROFILE_PATH);}
}
