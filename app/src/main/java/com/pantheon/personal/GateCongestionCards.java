package com.pantheon.personal;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Match only visible rows in the bounded congestion section; never guess across rows. */
final class GateCongestionCards {
    private static final String CONDITIONS="やや空いています|空いています|やや混んでいます|混んでいます|やや空いている|空いている|やや混んでいる|混んでいる|非常に混んでいます|大変混んでいます";
    private static final String TIME="(?:[01]?\\d|2[0-3]):[0-5]\\d";
    private static final Pattern CONDITION=Pattern.compile("^("+CONDITIONS+")(?:\\s*("+TIME+")\\s*時点)?$");
    private static final Pattern CLOCK=Pattern.compile("^("+TIME+")\\s*時点$");
    private static final Pattern COUNT=Pattern.compile("^([0-9]{1,4})\\s*(?:人|名)$");
    private static final Pattern NAME=Pattern.compile("^[\\p{L}][\\p{L}\\p{N} ・ー-]{0,39}$");
    static final class Item {
        final String text; final int l,t,r,b;
        Item(String text,int l,int t,int r,int b){this.text=Normalizer.normalize(text,Normalizer.Form.NFKC).trim();this.l=l;this.t=t;this.r=r;this.b=b;}
        int y(){return t+(b-t)/2;} int x(){return l+(r-l)/2;} int h(){return b-t;}
    }
    static final class Row {
        final String store,condition,updated;
        final int count;
        Row(String store,int count,String condition,String updated){this.store=store;this.count=count;this.condition=condition;this.updated=updated;}
    }
    static final class Result {
        final String status; final List<Row> rows;
        Result(String status,List<Row> rows){this.status=status;this.rows=rows;}
        boolean success(){return "ok".equals(status);}
    }
    private static Result fail(String s){return new Result(s,Collections.emptyList());}
    static Result parse(List<Item> input){
        ArrayList<Item> items=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for(Item a:input){
            if(a.text.isEmpty()||a.r<=a.l||a.b<=a.t||a.text.length()>240)continue;
            if(seen.add(a.text+"|"+a.l+"|"+a.t+"|"+a.r+"|"+a.b))items.add(a);
        }
        int top=-1,bottom=Integer.MAX_VALUE;
        for(Item a:items)if("混雑状況".equals(a.text))top=Math.max(top,a.b);
        if(top<0)return fail("header_missing");
        for(Item a:items)if(a.t>=top&&(a.text.startsWith("更新する")||a.text.startsWith("次回更新まで")))bottom=Math.min(bottom,a.t);
        if(bottom==Integer.MAX_VALUE)return fail("footer_missing");
        ArrayList<Item> section=new ArrayList<>(), conditions=new ArrayList<>(), counts=new ArrayList<>();
        for(Item a:items)if(a.t>=top&&a.b<=bottom){
            section.add(a);
            if(CONDITION.matcher(a.text).matches())conditions.add(a);
            if(COUNT.matcher(a.text).matches())counts.add(a);
        }
        conditions.sort(Comparator.comparingInt(Item::y));
        if(conditions.isEmpty()||conditions.size()>20||counts.size()!=conditions.size())return fail("row_count_mismatch");
        ArrayList<Row> rows=new ArrayList<>();
        Set<String> stores=new HashSet<>();Set<Item> used=new HashSet<>();
        for(int i=0;i<conditions.size();i++){
            Item c=conditions.get(i);
            int tolerance=Math.max(8,c.h());
            int upper=i==0?top:(conditions.get(i-1).y()+c.y())/2;
            int lower=i+1==conditions.size()?bottom:(c.y()+conditions.get(i+1).y())/2;
            if(i>0&&c.y()-conditions.get(i-1).y()<Math.max(c.h(),conditions.get(i-1).h()))return fail("overlapping_rows");
            ArrayList<Item> people=new ArrayList<>(),names=new ArrayList<>(),clocks=new ArrayList<>();
            for(Item a:section){
                if(a==c||a.y()<upper||a.y()>=lower)continue;
                if(COUNT.matcher(a.text).matches()&&Math.abs(a.y()-c.y())<=tolerance&&a.x()<c.x())people.add(a);
                if(CLOCK.matcher(a.text).matches()&&Math.abs(a.y()-c.y())<=tolerance&&a.x()>c.x())clocks.add(a);
                if(NAME.matcher(a.text).matches()&&!CONDITION.matcher(a.text).matches()
                    &&a.b<=c.t+Math.max(2,c.h()/4)&&c.y()-a.y()<=4*tolerance
                    &&Math.abs(a.l-c.l)<=Math.max(12,c.h())&&!a.text.equals("混雑状況"))names.add(a);
            }
            if(people.size()!=1||names.size()!=1||clocks.size()>1||!used.add(people.get(0)))return fail("row_unresolved");
            Matcher cm=CONDITION.matcher(c.text);cm.matches();
            String updated=cm.group(2);
            if(!clocks.isEmpty()){
                Matcher tm=CLOCK.matcher(clocks.get(0).text);tm.matches();
                if(updated!=null&&!updated.equals(tm.group(1)))return fail("time_conflict");
                updated=tm.group(1);
            }
            String store=names.get(0).text;
            if(!stores.add(store))return fail("duplicate_store");
            Matcher pm=COUNT.matcher(people.get(0).text);pm.matches();
            rows.add(new Row(store,Integer.parseInt(pm.group(1)),cm.group(1),updated));
        }
        return new Result("ok",rows);
    }
}
