package com.pantheon.personal;

import java.net.URI;
import java.util.Set;

/** Only ordinary, unauthenticated home-page navigation; never used for API requests. */
final class ArgusPublicRedirect {
    static final int MAX_HOPS=2;
    static boolean home(URI u){
        return u!=null&&"https".equalsIgnoreCase(u.getScheme())&&"x.com".equalsIgnoreCase(u.getHost())
            &&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&u.getRawQuery()==null&&u.getRawFragment()==null
            &&("/home".equals(u.getRawPath())||"/".equals(u.getRawPath()));
    }
    static boolean redirect(int code){return code==301||code==302||code==303||code==307||code==308;}
    static URI next(URI source,int code,String location,int hops,Set<URI> visited){
        if(!home(source)||!redirect(code)||location==null||location.isEmpty()||hops>=MAX_HOPS)return null;
        try{
            URI next=source.resolve(location);
            if(!home(next))return null;
            URI canonical=URI.create("https://x.com"+next.getRawPath());
            return visited.contains(canonical)?null:canonical;
        }catch(RuntimeException e){return null;}
    }
}
