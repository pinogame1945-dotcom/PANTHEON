package com.pantheon.personal;

import java.net.URI;
import java.util.Locale;

/** Shareable diagnostic metadata only. Never accepts credentials or response bodies. */
final class ArgusDiagnostic {
    private String stage="セッション確認", target="なし", redirect="なし";
    private int http=0;
    void begin(String stage,URI uri){
        this.stage=stage;target=safeRoute(uri);redirect="なし";http=0;
    }
    void phase(String stage){this.stage=stage;}
    void response(int code,URI source,String location){
        http=code;
        if(code>=300&&code<400){
            if(location==null||location.isEmpty()){redirect="Location なし";return;}
            try{redirect=safeRoute(source.resolve(location));}
            catch(RuntimeException e){redirect="解析不能（非表示）";}
        }
    }
    static String safeRoute(URI uri){
        if(uri==null)return "なし";
        String host=uri.getHost(),scheme=uri.getScheme();
        if(host==null||scheme==null||uri.getUserInfo()!=null)return "非表示";
        host=host.toLowerCase(Locale.ROOT);
        if(!"https".equalsIgnoreCase(scheme)&&!"http".equalsIgnoreCase(scheme))return "非表示";
        if(!host.equals("x.com")&&!host.equals("www.x.com")&&!host.equals("api.x.com")&&!host.equals("twitter.com")&&!host.equals("www.twitter.com")&&!host.equals("mobile.twitter.com")&&!host.equals("abs.twimg.com"))return "外部ホスト（非表示）";
        String path=uri.getRawPath();
        if(path==null||path.isEmpty())path="/";
        if(!path.matches("/|/home|/login|/i/flow/login|/i/flow/signup|/logout|/account/access|/i/flow/consent|/i/flow/verify|/i/flow/challenge|/robots[.]txt")){
            if(path.startsWith("/graphql/")&&path.endsWith("/TweetResultByRestId"))path="/graphql/[非表示]/TweetResultByRestId";
            else if(host.equals("abs.twimg.com")&&path.endsWith(".js"))path="/[非表示].js";
            else path="/[非表示]";
        }
        return scheme.toLowerCase(Locale.ROOT)+"://"+host+path;
    }
    String report(int resultHttp,boolean success){
        return "ARGUS 通信診断 v0.42.0\n段階: "+stage+"\n通信先: "+target+
                "\nHTTP: "+(http==0?"未取得":Integer.toString(http))+
                "\n転送先: "+redirect+"\n最終結果: "+(success?"投稿取得成功":resultHttp==0?"処理停止（HTTP結果なし）":"HTTP "+resultHttp+"（投稿取得未確認）")+
                "\n転送追跡: なし\n機密情報・投稿本文: 非表示";
    }
}
