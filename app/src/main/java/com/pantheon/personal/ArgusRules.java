package com.pantheon.personal;
import java.util.*;
import java.util.regex.*;
final class ArgusRules {
    private static final Pattern URL=Pattern.compile("https?://(?:www\\.|mobile\\.)?(?:x\\.com|twitter\\.com)/(?:[A-Za-z0-9_]+/status/|i/web/status/)([0-9]+)",Pattern.CASE_INSENSITIVE);
    static String postId(String text){ Matcher m=URL.matcher(text==null?"":text); return m.find()?m.group(1):""; }
    static List<String> parse(String raw){
        LinkedHashSet<String> list=new LinkedHashSet<>();
        for(String line:raw.split("\\r?\\n")){String s=line.trim();if(!s.isEmpty()&&s.length()<=200&&list.size()<100)list.add(s);}
        return new ArrayList<>(list);
    }
    static boolean matches(String rule,String text){
        String q=rule.toLowerCase(Locale.ROOT), s=text.toLowerCase(Locale.ROOT);
        if(q.startsWith("@")&&q.length()>1) return Pattern.compile("(?<![a-z0-9_])"+Pattern.quote(q)+"(?![a-z0-9_])").matcher(s).find();
        return !q.isEmpty()&&s.contains(q);
    }
    static boolean any(List<String> rules,String text){for(String rule:rules)if(matches(rule,text))return true;return false;}
}
