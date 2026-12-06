package com.pantheon.personal;

final class NotificationRetentionTest {
    static void check(boolean condition){if(!condition)throw new AssertionError();}
    public static void main(String[] args){
        long now=1800000000000L,day=86400000L;
        check(NotificationRetention.keep(0,now,0));
        for(int days:new int[]{7,30,90,365}){
            long cut=now-days*day;check(NotificationRetention.cutoff(days,now)==cut);
            check(NotificationRetention.keep(days,now,cut));check(!NotificationRetention.keep(days,now,cut-1));
        }
        try{NotificationRetention.cutoff(-1,now);throw new AssertionError();}catch(IllegalArgumentException expected){}
        System.out.println("NotificationRetention PASS");
    }
}
