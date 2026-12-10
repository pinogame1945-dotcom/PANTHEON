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
    static boolean canRead(String url){
        if(!allowed(url))return false;
        String p=URI.create(url).getPath();
        if(p==null)return false;
        if(p.equals("/search"))return true;
        if(p.matches("/[A-Za-z0-9_]{1,15}/status/[0-9]+/?"))return true;
        if(!p.matches("/[A-Za-z0-9_]{1,15}/?"))return false;
        String name=p.replace("/","").toLowerCase(Locale.ROOT);
        return !java.util.Arrays.asList("home","login","logout","messages","notifications","settings","explore","compose","i","intent","account","privacy","tos","signup","bookmarks","communities","premium").contains(name);
    }
}
