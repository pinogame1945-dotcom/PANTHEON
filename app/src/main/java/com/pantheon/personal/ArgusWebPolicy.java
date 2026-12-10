package com.pantheon.personal;
import java.net.URI;
import java.util.Locale;
final class ArgusWebPolicy {
    static boolean allowed(String url) {
        try {
            URI u=URI.create(url);
            String host=u.getHost();
            if(host==null||!"https".equalsIgnoreCase(u.getScheme())||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))return false;
            host=host.toLowerCase(Locale.ROOT);
            return host.equals("x.com")||host.equals("www.x.com")||host.equals("twitter.com")||host.equals("www.twitter.com")||host.equals("mobile.twitter.com");
        }catch(RuntimeException e){return false;}
    }
    static boolean isHome(String url){return allowed(url)&&"/home".equals(URI.create(url).getPath());}
    static boolean isLogin(String url){if(!allowed(url))return false;String path=URI.create(url).getPath();return "/login".equals(path)||"/i/flow/login".equals(path);}
}
