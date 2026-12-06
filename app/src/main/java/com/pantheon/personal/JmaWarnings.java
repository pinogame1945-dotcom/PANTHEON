package com.pantheon.personal;
import org.json.*;
import java.util.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

final class JmaWarnings {
    static final String ROOT="https://www.jma.go.jp/bosai/";
    static final String[] PREF={
        "北海道","青森県","岩手県","宮城県","秋田県","山形県","福島県","茨城県","栃木県","群馬県","埼玉県","千葉県","東京都","神奈川県","新潟県","富山県","石川県","福井県","山梨県","長野県","岐阜県","静岡県","愛知県","三重県","滋賀県","京都府","大阪府","兵庫県","奈良県","和歌山県","鳥取県","島根県","岡山県","広島県","山口県","徳島県","香川県","愛媛県","高知県","福岡県","佐賀県","長崎県","熊本県","大分県","宮崎県","鹿児島県","沖縄県"
    };
    static final Map<String,String> NAMES=new HashMap<>();
    static {
        String[] entries={
            "02:暴風雪警報","03:レベル３大雨警報","05:暴風警報","06:大雪警報","07:波浪警報","08:レベル３高潮警報","09:レベル３土砂災害警報","10:レベル２大雨注意報","12:大雪注意報","13:風雪注意報","14:雷注意報","15:強風注意報","16:波浪注意報","17:融雪注意報","19:レベル２高潮注意報","20:濃霧注意報","21:乾燥注意報","22:なだれ注意報","23:低温注意報","24:霜注意報","25:着氷注意報","26:着雪注意報","29:レベル２土砂災害注意報","32:暴風雪特別警報","33:レベル５大雨特別警報","35:暴風特別警報","36:大雪特別警報","37:波浪特別警報","38:レベル５高潮特別警報","39:レベル５土砂災害特別警報","43:レベル４大雨危険警報","48:レベル４高潮危険警報","49:レベル４土砂災害危険警報"
        };
        for(String e:entries) {
            String[] p=e.split(":",2);
            NAMES.put(p[0],p[1]);
        }
    }
    static class Result {
        String area="",code="",status="未取得";
        final ArrayList<String> active=new ArrayList<>();
        long updated;
        boolean complete=false;
        String url() {
            return ROOT+"warning/"+(code.isEmpty()?"":"#area_type=class20s&area_code="+code+"&lang=ja");
        }
        String summary() {
            if(!active.isEmpty())return active.get(0)+(active.size()>1?" 他"+(active.size()-1)+"件":"");
            return complete?"警報・注意報なし":status;
        }
    }
    private JSONObject areas;
    private long areaFetched;
    Result fetch(String pref,String city,String district) {
        Result result=new Result();
        result.area=city==null?"":city;
        try {
            int prefIndex=Arrays.asList(PREF).indexOf(pref);
            if(prefIndex<0||city==null||city.isEmpty())throw new IOException("地域を特定できません");
            String prefix=String.format(Locale.US,"%02d",prefIndex+1);
            if(areas==null||System.currentTimeMillis()-areaFetched>86400000) {
                areas=Weather.readJson(ROOT+"common/const/area.json");
                areaFetched=System.currentTimeMillis();
            }
            JSONObject class20=areas.getJSONObject("class20s");
            ArrayList<String> exact=new ArrayList<>(), split=new ArrayList<>();
            String full=city+(district==null?"":district);
            for(Iterator<String> it=class20.keys();it.hasNext();) {
                String k=it.next();
                if(!k.startsWith(prefix))continue;
                String n=class20.getJSONObject(k).optString("name");
                if(n.equals(full)||n.equals(city)||(district!=null&&district.endsWith("区")&&n.equals(district)&&city.endsWith("市")&&"13".equals(prefix)))exact.add(k);
                else if(n.startsWith(city)&&!n.equals(city))split.add(k);
            }
            ArrayList<String> codes=exact.isEmpty()?split:exact;
            if(codes.isEmpty())throw new IOException("市区町村を特定できません");
            result.code=codes.size()==1?codes.get(0):"";
            result.area=codes.size()==1?class20.getJSONObject(codes.get(0)).getString("name"):city+"（複数区域）";
            Map<String,JSONArray> reports=new HashMap<>();
            boolean uncertain=false;
            for(String code:codes) {
                String p15=class20.getJSONObject(code).getString("parent");
                String p10=areas.getJSONObject("class15s").getJSONObject(p15).getString("parent");
                String office=areas.getJSONObject("class10s").getJSONObject(p10).getString("parent");
                if(!reports.containsKey(office))reports.put(office,readArray(ROOT+"warning/data/r8/"+office+".json"));
                JSONArray list=reports.get(office);
                if(list.length()==0)throw new IOException("警報データが空です");
                boolean matched=false;
                for(int i=0;i<list.length();i++) {
                    JSONArray items=list.getJSONObject(i).getJSONObject("warning").getJSONArray("class20Items");
                    for(int j=0;j<items.length();j++) {
                        JSONObject item=items.getJSONObject(j);
                        if(!code.equals(item.optString("areaCode")))continue;
                        matched=true;
                        JSONArray kinds=item.getJSONArray("kinds");
                        if(kinds.length()==0) {
                            uncertain=true;
                            continue;
                        }
                        for(int k=0;k<kinds.length();k++) {
                            JSONObject kind=kinds.getJSONObject(k);
                            String status=kind.optString("status"),c=kind.optString("code");
                            if(status.equals("解除")||status.equals("発表警報・注意報はなし"))continue;
                            String name=NAMES.get(c);
                            if(name==null) {
                                name="未判定の警報（"+c+"）";
                                uncertain=true;
                            }
                            if(!status.equals("発表")&&!status.equals("継続")) {
                                name+="（"+(status.isEmpty()?"状態不明":status)+"）";
                                uncertain=true;
                            }
                            if(codes.size()>1)name=class20.getJSONObject(code).getString("name")+"："+name;
                            if(!result.active.contains(name))result.active.add(name);
                        }
                    }
                }
                if(!matched)uncertain=true;
            }
            result.active.sort((a,b)->Integer.compare(severity(b),severity(a)));
            result.updated=System.currentTimeMillis();
            result.complete=!uncertain;
            result.status=uncertain?"一部の警報情報を確認できません":"取得済み";
        } catch(Exception e) {
            result.complete=false;
            result.status="警報情報を取得できません";
        }
        return result;
    }
    static int severity(String s) {
        return s.contains("特別警報")?4:s.contains("危険警報")?3:s.contains("注意報")?1:s.contains("警報")?2:0;
    }
    private static JSONArray readArray(String url)throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(12000);
            if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try(InputStream in=c.getInputStream()) {
                byte[] b=new byte[8192];
                int n;
                while((n=in.read(b))!=-1) {
                    out.write(b,0,n);
                    if(out.size()>4000000)throw new IOException("Too large");
                }
            }
            return new JSONArray(new String(out.toByteArray(),StandardCharsets.UTF_8));
        } finally {
            c.disconnect();
        }
    }
}
