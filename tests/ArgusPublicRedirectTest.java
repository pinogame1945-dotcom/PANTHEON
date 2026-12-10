package com.pantheon.personal;
import java.net.URI;
import java.util.HashSet;
import java.util.Set;
public final class ArgusPublicRedirectTest {
    private static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        URI home=URI.create("https://x.com/home"),root=URI.create("https://x.com/");
        Set<URI> seen=new HashSet<>();seen.add(home);
        check(root.equals(ArgusPublicRedirect.next(home,307,"/",0,seen)));
        check(root.equals(ArgusPublicRedirect.next(home,302,"https://x.com:443/",0,seen)));
        for(String loc:new String[]{"/i/flow/login","/account/access","/i/flow/challenge","https://example.com/","http://x.com/","https://x.com/?token=secret","/#fragment","https://u:p@x.com/","https://x.com:444/","/home","//x.com.evil.test/"})
            check(ArgusPublicRedirect.next(home,307,loc,0,seen)==null);
        check(ArgusPublicRedirect.next(home,403,"/",0,seen)==null);
        check(ArgusPublicRedirect.next(home,429,"/",0,seen)==null);
        check(ArgusPublicRedirect.next(home,307,"/",2,seen)==null);
        seen.add(root);
        check(ArgusPublicRedirect.next(root,307,"/home",1,seen)==null);
        check(ArgusPublicRedirect.next(URI.create("https://api.x.com/home"),307,"/",0,new HashSet<>())==null);
        System.out.println("ARGUS public redirect policy PASS");
    }
}
