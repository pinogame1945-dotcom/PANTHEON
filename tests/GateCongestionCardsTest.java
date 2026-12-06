package com.pantheon.personal;
import java.util.*;
public final class GateCongestionCardsTest {
    static GateCongestionCards.Item item(String s,int l,int t,int r,int b){return new GateCongestionCards.Item(s,l,t,r,b);}
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        List<GateCongestionCards.Item> sample=new ArrayList<>(Arrays.asList(
            item("混雑状況",55,220,180,253),item("北戸田",165,317,265,351),
            item("１１ 人",84,369,143,395),item("空いています",165,366,333,396),
            item("00:00 時点",342,367,460,395),item("東戸塚",165,467,265,501),
            item("7 人",87,519,140,545),item("空いています",165,516,333,546),
            item("00:00 時点",342,517,460,545),item("更新する",200,608,317,635),
            item("予約する",44,844,143,875)));
        Collections.reverse(sample);
        GateCongestionCards.Result r=GateCongestionCards.parse(sample);
        check(r.success()&&r.rows.size()==2&&r.rows.get(0).store.equals("北戸田")&&r.rows.get(0).count==11
            &&r.rows.get(1).store.equals("東戸塚")&&r.rows.get(1).count==7&&r.rows.get(1).updated.equals("00:00"));
        sample.add(item("12人",90,370,145,396));
        check(!GateCongestionCards.parse(sample).success());
        sample.remove(sample.size()-1);
        sample.removeIf(a->a.text.equals("混雑状況"));
        check(!GateCongestionCards.parse(sample).success());
        System.out.println("GATE multi-store geometry parser PASS");
    }
}
