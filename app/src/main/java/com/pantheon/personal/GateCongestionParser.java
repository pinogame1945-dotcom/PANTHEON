package com.pantheon.personal;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Strict extraction of visible, non-editable congestion labels. Never persists source text. */
final class GateCongestionParser {
    private static final Pattern COUNT = Pattern.compile("^(?:(?:現在の?(?:利用者数|利用人数|滞在人数|入館人数|人数)|利用者数|利用人数|滞在人数|入館人数)\\s*[:：]?\\s*)?([0-9]{1,4})\\s*(?:人|名)$");
    private static final Pattern LABEL = Pattern.compile("^(?:現在の?(?:利用者数|利用人数|滞在人数|入館人数|人数)|利用者数|利用人数|滞在人数|入館人数)\\s*[:：]?$");
    private static final Pattern STORE = Pattern.compile("^(?:FIT\\s*PLACE\\s*24\\s*|FIT\\s*PLACE\\s+)[\\p{L}\\p{N} 　・ー-]{1,40}店$", Pattern.CASE_INSENSITIVE);
    private static final Map<String,String> CONDITIONS = new HashMap<>();
    static {
        CONDITIONS.put("空いています","空いています"); CONDITIONS.put("空いている","空いています");
        CONDITIONS.put("やや空いています","やや空いています"); CONDITIONS.put("やや空いている","やや空いています");
        CONDITIONS.put("やや混んでいます","やや混んでいます"); CONDITIONS.put("やや混んでいる","やや混んでいます");
        CONDITIONS.put("混んでいます","混んでいます"); CONDITIONS.put("混んでいる","混んでいます");
    }

    static final class Result {
        final String status, condition, store;
        final Integer count;
        Result(String status,String condition,Integer count,String store){
            this.status=status;this.condition=condition;this.count=count;this.store=store;
        }
        boolean success(){return "ok".equals(status);}
    }
    static Result parse(List<String> visible){
        Set<String> conditions=new HashSet<>(), stores=new HashSet<>();
        Set<Integer> counts=new HashSet<>();
        int conditionHits=0; boolean pendingLabel=false;
        for(String raw:visible){
            if(raw==null||raw.length()>240)continue;
            for(String part:raw.split("[\\r\\n]+")){
                String s=Normalizer.normalize(part,Normalizer.Form.NFKC).trim();
                if(s.isEmpty())continue;
                String condition=CONDITIONS.get(s);
                if(condition!=null){conditions.add(condition);conditionHits++;}
                if(STORE.matcher(s).matches())stores.add(s);
                Matcher m=COUNT.matcher(s);
                if(m.matches())counts.add(Integer.parseInt(m.group(1)));
                else if(pendingLabel&&s.matches("[0-9]{1,4}"))counts.add(Integer.parseInt(s));
                pendingLabel=LABEL.matcher(s).matches();
            }
        }
        if(conditions.isEmpty())return new Result("no_condition",null,null,null);
        if(conditions.size()!=1||conditionHits>1||counts.size()>1||stores.size()>1)
            return new Result("ambiguous",null,null,null);
        return new Result("ok",conditions.iterator().next(),counts.isEmpty()?null:counts.iterator().next(),
            stores.isEmpty()?null:stores.iterator().next());
    }
}
