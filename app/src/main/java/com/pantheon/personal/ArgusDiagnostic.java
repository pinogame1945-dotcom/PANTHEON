package com.pantheon.personal;

import java.net.URI;
import java.util.Locale;
import java.util.ArrayList;

/** Shareable diagnostic metadata only. Never accepts credentials or response bodies. */
final class ArgusDiagnostic {
    private String stage="セッション確認", target="なし", redirect="なし";
    private int http=0, followed=0;
    private final ArrayList<String> history=new ArrayList<>();
    void followed(){followed++;}
    private void record(String entry){if(history.size()<32)history.add(entry);}
    void begin(String stage,URI uri){
        this.stage=stage;target=safeRoute(uri);redirect="なし";http=0;
    }
    void phase(String stage){this.stage=stage;}
    void response(int code,URI source,String location){
        http=code;
        if(code>=300&&code<400){
            if(location==null||location.isEmpty())redirect="Location なし";
            else try{redirect=safeRoute(source.resolve(location));}
            catch(RuntimeException e){redirect="解析不能（非表示）";}
        }
        record(stage+" | "+safeRoute(source)+" | HTTP "+code+(code>=300&&code<400?" → "+redirect:""));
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
            if(path.matches("/(?:i/api/)?graphql/[^/]+/(?:TweetResultByRestId|UserByScreenName|UserTweets|SearchTimeline)"))path="/graphql/[非表示]/"+path.substring(path.lastIndexOf('/')+1);
            else if(host.equals("abs.twimg.com")&&path.endsWith(".js"))path="/[非表示].js";
            else path="/[非表示]";
        }
        return scheme.toLowerCase(Locale.ROOT)+"://"+host+path;
    }
    private static String safeReason(String m){
        if(m==null||m.isEmpty())return "なし";
        // Result messages are fixed application strings. Do not relay arbitrary exception text.
        switch(m){
            case "投稿IDが不正です":case "API宛先で利用できるログインセッションがありません":
            case "公開アセットURLの形式が変わりました":case "公開アセット取得上限":
            case "許可対象外または循環する転送で停止":case "公開ページの通信を停止しました":
            case "公開ページの応答形式がHTMLではありません":case "公開クライアントの入口が見つかりません":
            case "公開クライアント識別情報またはリクエスト形式を取得できません":
            case "Xが通信を受理しませんでした。再試行なし":case "JSON応答あり。ただし指定投稿の取得は確認できません":
            case "指定投稿の本文データがありません":case "指定投稿1件を取得しました":
            case "入力形式が不正です":case "ページ情報が不正です":case "APIがエラーを返しました。再試行なし":
            case "対象の公開プロフィールを確認できません":case "プロフィールを取得しました":
            case "タイムライン応答形式を確認できません":case "取得結果を解析しました":return m;
            default:return "通信・解析エラー（詳細非表示）";
        }
    }
    String report(int resultHttp,boolean success){return report(resultHttp,success,"");}
    String report(int resultHttp,boolean success,String message){
        return "ARGUS 通信診断 v0.44.0\n段階: "+stage+"\n通信先: "+target+
                "\nHTTP: "+(http==0?"未取得":Integer.toString(http))+
                "\n転送先: "+redirect+"\n最終結果: "+(success?"取得成功":resultHttp==0?"処理停止（HTTP結果なし）":"HTTP "+resultHttp+"（投稿取得未確認）")+
                "\n停止理由: "+safeReason(message)+"\n公開ホーム転送追跡: "+followed+"回（API転送なし）"+
                "\n通信履歴:\n"+(history.isEmpty()?"なし":String.join("\n",history))+"\n機密情報・投稿本文: 非表示";
    }
}
