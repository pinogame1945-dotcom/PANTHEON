package com.pantheon.personal;
import java.util.*;
public final class GateCongestionParserTest {
    private static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        GateCongestionParser.Result a=GateCongestionParser.parse(Arrays.asList("FIT PLACE24 戸田店","現在の利用人数","１２人","やや空いています"));
        check(a.success()&&a.count==12&&a.store.endsWith("戸田店"));
        a=GateCongestionParser.parse(Arrays.asList("空いている","現在の人数：0名"));
        check(a.success()&&a.count==0);
        a=GateCongestionParser.parse(Arrays.asList("混んでいます"));
        check(a.success()&&a.count==null);
        check(!GateCongestionParser.parse(Arrays.asList("メール","1234人")).success());
        check(!GateCongestionParser.parse(Arrays.asList("混んでいます","空いています","12人")).success());
        check(!GateCongestionParser.parse(Arrays.asList("空いています","12人","19人")).success());
        check(!GateCongestionParser.parse(Arrays.asList("空いています","空いています","12人")).success());
        a=GateCongestionParser.parse(Arrays.asList("空いています","会員番号: 1234","password","現在の人数","17"));
        check(a.success()&&a.count==17&&a.store==null);
        System.out.println("GATE congestion parser PASS");
    }
}
