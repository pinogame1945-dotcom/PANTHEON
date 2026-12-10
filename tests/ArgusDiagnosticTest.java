package com.pantheon.personal;
import java.net.URI;
public final class ArgusDiagnosticTest {
    private static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        ArgusDiagnostic d=new ArgusDiagnostic();
        URI home=URI.create("https://x.com/home");
        d.begin("公開ホーム取得",home);
        d.response(307,home,"/i/flow/login?token=SECRET#PRIVATE");
        String r=d.report(307,false);
        check(r.contains("307")&&r.contains("https://x.com/i/flow/login")&&!r.contains("SECRET")&&!r.contains("PRIVATE"));
        d.response(307,home,"https://user:PASS@x.com/secret?abc=SECRET");
        check(!d.report(307,false).contains("PASS"));
        d.response(307,home,"https://secret.example/PRIVATE");
        check(!d.report(307,false).contains("secret.example")&&!d.report(307,false).contains("PRIVATE"));
        d.response(307,home,"https://x.com/PRIVATE?token=SECRET");
        check(!d.report(307,false).contains("PRIVATE")&&!d.report(307,false).contains("SECRET"));
        d.begin("投稿API通信",URI.create("https://api.x.com/graphql/secret/TweetResultByRestId"));
        check(d.report(0,false).contains("未取得")&&!d.report(0,false).contains("secret"));
        d.begin("公開ホーム取得",home);
        d.response(307,home,"/");
        d.followed();d.begin("公開ホーム取得",URI.create("https://x.com/"));
        d.response(200,URI.create("https://x.com/"),null);
        String chain=d.report(0,false,"公開クライアントの入口が見つかりません");
        check(chain.contains("307")&&chain.contains("200")&&chain.contains("1回")&&chain.contains("入口が見つかりません"));
        check(!d.report(0,false,"SECRET").contains("SECRET"));
        System.out.println("ARGUS diagnostic sanitization PASS");
    }
}
