package com.pantheon.personal;
import org.json.*;
import java.util.*;

final class ArgusPayload {
    static final int LIMIT=10;
    static JSONObject at(JSONObject obj,String... path){for(String key:path){if(obj==null)return null;obj=obj.optJSONObject(key);}return obj;}
    static JSONArray array(JSONObject obj,String... path){
        if(path.length==0)return null;
        JSONObject parent=at(obj,Arrays.copyOf(path,path.length-1));
        return parent==null?null:parent.optJSONArray(path[path.length-1]);
    }
    static boolean protectedUser(JSONObject u){
        JSONObject legacy=at(u,"legacy"),privacy=at(u,"privacy");
        return (legacy!=null&&legacy.optBoolean("protected"))||(privacy!=null&&privacy.optBoolean("protected"))||(u!=null&&u.optBoolean("protected"));
    }
    static String visibility(JSONObject u){
        if(protectedUser(u))return "protected";
        JSONObject legacy=at(u,"legacy"),privacy=at(u,"privacy");
        if((legacy!=null&&Boolean.FALSE.equals(legacy.opt("protected")))||(privacy!=null&&Boolean.FALSE.equals(privacy.opt("protected")))||(u!=null&&Boolean.FALSE.equals(u.opt("protected"))))return "public";
        return "unknown";
    }
    static JSONObject user(JSONObject u)throws JSONException{
        if(u==null||protectedUser(u)||"UserUnavailable".equals(u.optString("__typename")))return null;
        String id=u.optString("rest_id");if(!id.matches("[0-9]{1,20}"))return null;
        JSONObject legacy=at(u,"legacy"),core=at(u,"core");
        String name=core==null?"":core.optString("screen_name");
        if(name.isEmpty()&&legacy!=null)name=legacy.optString("screen_name");
        if(!name.matches("[A-Za-z0-9_]{1,15}"))return null;
        JSONObject out=new JSONObject().put("id",id).put("screen_name",name).put("visibility",visibility(u));
        if(core!=null)copy(core,out,"name","created_at");
        if(legacy!=null){if(!out.has("name"))copy(legacy,out,"name");copy(legacy,out,"description","followers_count","friends_count","statuses_count");}
        return out;
    }
    private static void copy(JSONObject from,JSONObject to,String... keys)throws JSONException{
        for(String key:keys)if(from.has(key)&&!from.isNull(key))to.put(key,from.get(key));
    }
    static JSONObject post(JSONObject t)throws JSONException{
        if(t==null)return null;
        if(t.has("tweet"))t=t.optJSONObject("tweet");
        if(t==null)return null;
        String id=t.optString("rest_id");
        JSONObject legacy=at(t,"legacy"),u=at(t,"core","user_results","result");
        if(!id.matches("[0-9]{1,20}")||legacy==null||protectedUser(u)||!legacy.has("full_text"))return null;
        JSONObject out=new JSONObject().put("id",id);
        copy(legacy,out,"full_text","created_at","favorite_count","retweet_count","reply_count","quote_count","lang");
        JSONObject longText=at(t,"note_tweet","note_tweet_results","result");
        if(longText!=null&&!longText.optString("text").isEmpty())out.put("full_text",longText.optString("text"));
        JSONObject user=user(u);
        if(user!=null){out.put("author",user.optString("screen_name")).put("author_id",user.optString("id"));}
        out.put("visibility",visibility(u));
        out.put("url","https://x.com/i/web/status/"+id);
        return out;
    }
    static final class Page {
        final JSONArray posts=new JSONArray();final Set<String> seen=new HashSet<>();String cursor="";int skipped=0;
        void add(JSONObject p){if(p==null){skipped++;return;}if(!seen.add(p.optString("id")))return;if(posts.length()<LIMIT)posts.put(p);else skipped++;}
    }
    static Page timeline(JSONObject root,boolean search)throws JSONException{
        JSONArray ins;
        if(search)ins=array(root,"data","search_by_raw_query","search_timeline","timeline","instructions");
        else{
            ins=array(root,"data","user","result","timeline_v2","timeline","instructions");
            if(ins==null)ins=array(root,"data","user","result","timeline","timeline","instructions");
            if(ins==null)ins=array(root,"data","user_result","result","timeline_response","timeline","instructions");
        }
        if(ins==null)return null;
        Page p=new Page();boolean recognized=ins.length()==0;
        for(int i=0;i<ins.length();i++){
            JSONObject instruction=ins.optJSONObject(i);if(instruction==null)continue;
            String type=instruction.optString("type",instruction.optString("__typename"));
            if("TimelineAddEntries".equals(type)){
                recognized=true;JSONArray entries=instruction.optJSONArray("entries");
                if(entries!=null)for(int j=0;j<entries.length();j++)entry(entries.optJSONObject(j),p,0);
            }else if("TimelineReplaceEntry".equals(type)||"TimelinePinEntry".equals(type)){
                recognized=true;entry(instruction.optJSONObject("entry"),p,0);
            }else if("TimelineAddToModule".equals(type)){
                recognized=true;JSONArray items=instruction.optJSONArray("moduleItems");
                if(items!=null)for(int j=0;j<items.length();j++)entry(items.optJSONObject(j),p,0);
            }else if("TimelineTerminateTimeline".equals(type)||"TimelineClearCache".equals(type))recognized=true;
        }
        return recognized?p:null;
    }
    private static void entry(JSONObject node,Page p,int depth)throws JSONException{
        if(node==null||depth>4)return;
        if(node.has("promotedMetadata")&&!node.isNull("promotedMetadata"))return;
        JSONObject item=node.optJSONObject("item");if(item!=null)entry(item,p,depth+1);
        JSONObject content=node.optJSONObject("content");if(content!=null)entry(content,p,depth+1);
        JSONObject ic=node.optJSONObject("itemContent");if(ic!=null)entry(ic,p,depth+1);
        JSONObject tweet=at(node,"tweet_results","result");if(tweet==null)tweet=at(node,"tweetResult","result");
        if(tweet!=null)p.add(post(tweet));
        JSONObject cursor=at(node,"operation","cursor");if(cursor==null)cursor=node;
        if("Bottom".equalsIgnoreCase(cursor.optString("cursorType"))){
            String v=cursor.optString("value");if(v.length()<=2048)p.cursor=v;
        }
        JSONArray items=node.optJSONArray("items");if(items!=null)for(int i=0;i<items.length();i++)entry(items.optJSONObject(i),p,depth+1);
    }
    static JSONObject envelope(String kind,JSONObject profile,JSONArray posts,boolean more,int skipped)throws JSONException{
        JSONObject out=new JSONObject().put("schema_version",1).put("kind",kind).put("posts",posts).put("count",posts.length()).put("has_more",more).put("skipped",skipped);
        if(profile!=null)out.put("profile",profile);return out;
    }
}
