package com.pantheon.personal;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class ArgusPayloadTest {
    private JSONObject tweet(String id,boolean locked)throws Exception{
        JSONObject u=new JSONObject().put("rest_id","9").put("core",new JSONObject().put("screen_name","example")).put("privacy",new JSONObject().put("protected",locked));
        return new JSONObject().put("rest_id",id).put("core",new JSONObject().put("user_results",new JSONObject().put("result",u))).put("legacy",new JSONObject().put("full_text","sample"));
    }
    private JSONObject entry(JSONObject t)throws Exception{
        return new JSONObject().put("content",new JSONObject().put("itemContent",new JSONObject().put("tweet_results",new JSONObject().put("result",t))));
    }
    @Test public void postAndProtection()throws Exception{
        assertEquals("sample",ArgusPayload.post(tweet("1",false)).getString("full_text"));
        assertNull(ArgusPayload.post(tweet("1",true)));
        assertNull(ArgusPayload.post(new JSONObject()));
        assertEquals("public",ArgusPayload.post(tweet("1",false)).getString("visibility"));
        assertEquals("unknown",ArgusPayload.visibility(new JSONObject()));
    }
    @Test public void pageAndCursor()throws Exception{
        JSONArray entries=new JSONArray().put(entry(tweet("1",false))).put(entry(tweet("1",false))).put(entry(tweet("2",true)));
        entries.put(new JSONObject().put("promotedMetadata",new JSONObject()).put("content",entry(tweet("3",false)).getJSONObject("content")));
        entries.put(new JSONObject().put("content",new JSONObject().put("cursorType","Bottom").put("value","next")));
        JSONArray ins=new JSONArray().put(new JSONObject().put("type","TimelineAddEntries").put("entries",entries));
        JSONObject root=new JSONObject().put("data",new JSONObject().put("search_by_raw_query",new JSONObject().put("search_timeline",new JSONObject().put("timeline",new JSONObject().put("instructions",ins)))));
        ArgusPayload.Page page=ArgusPayload.timeline(root,true);
        assertEquals(1,page.posts.length());assertEquals("next",page.cursor);assertEquals(1,page.skipped);
        assertNull(ArgusPayload.timeline(new JSONObject(),true));
        assertEquals(1,ArgusPayload.envelope("search",null,page.posts,true,page.skipped).getInt("count"));
    }
    @Test public void cooldown(){
        assertEquals(15000L,ArgusFetchGuard.delayFor(200,null,0));
        assertEquals(900000L,ArgusFetchGuard.delayFor(403,null,0));
        assertEquals(3600000L,ArgusFetchGuard.delayFor(429,"30",0));
        assertEquals(7200000L,ArgusFetchGuard.delayFor(429,"7200",0));
    }
}
