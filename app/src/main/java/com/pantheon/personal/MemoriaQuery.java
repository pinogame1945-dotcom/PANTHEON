package com.pantheon.personal;
import java.text.Normalizer;
import java.util.*;
final class MemoriaQuery {
    final List<String> include=new ArrayList<>(),exclude=new ArrayList<>();
    static String normalize(String s){
        String n=Normalizer.normalize(s==null?"":s,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        StringBuilder b=new StringBuilder(n.length());
        for(int i=0;i<n.length();i++){char c=n.charAt(i);if(c>=0x30a1&&c<=0x30f6)c=(char)(c-0x60);b.append(c);}
        return b.toString();
    }
    static MemoriaQuery parse(String raw){
        String s=Normalizer.normalize(raw==null?"":raw,Normalizer.Form.NFKC).replace('“','"').replace('”','"');
        MemoriaQuery q=new MemoriaQuery();int i=0;
        while(i<s.length()){
            while(i<s.length()&&Character.isWhitespace(s.charAt(i)))i++;
            if(i==s.length())break;
            boolean negative=s.charAt(i)=='-';if(negative)i++;
            StringBuilder b=new StringBuilder();boolean quoted=false;
            while(i<s.length()){char c=s.charAt(i++);if(c=='"'){quoted=!quoted;continue;}if(!quoted&&Character.isWhitespace(c))break;b.append(c);}
            if(quoted)throw new IllegalArgumentException("引用符を閉じてください");
            String term=normalize(b.toString().trim());if(term.isEmpty())throw new IllegalArgumentException("空の検索語があります");
            (negative?q.exclude:q.include).add(term);
            if(q.include.size()+q.exclude.size()>20)throw new IllegalArgumentException("検索語は20個まで");
        }
        return q;
    }
    boolean matches(String normalized){
        for(String t:include)if(!normalized.contains(t))return false;
        for(String t:exclude)if(normalized.contains(t))return false;
        return true;
    }
    String excerpt(String original){
        if(original==null)return "";
        int length=original.length(),start=0;
        if(!include.isEmpty())for(int i=0;i<length;i+=120){
            String n=normalize(original.substring(i,Math.min(length,i+240)));
            if(include.stream().anyMatch(n::contains)){start=Math.max(0,i-15);break;}
        }
        int end=Math.min(length,start+280);
        if(start>0&&Character.isLowSurrogate(original.charAt(start)))start--;
        if(end<length&&end>0&&Character.isHighSurrogate(original.charAt(end-1)))end--;
        return (start>0?"…":"")+original.substring(start,end).replaceAll("\\s+"," ")+(end<length?"…":"");
    }
}
