package com.pantheon.personal;
import java.time.*;
final class RoutineScheduleTest {
    public static void main(String[] args){
        ZoneId z=ZoneId.of("Asia/Tokyo");
        long now=ZonedDateTime.of(2026,12,6,15,0,0,0,z).toInstant().toEpochMilli();
        check(RoutineSchedule.next("daily",480,1,60,now,z),ZonedDateTime.of(2026,12,7,8,0,0,0,z).toInstant().toEpochMilli());
        check(RoutineSchedule.next("weekly",480,1,60,now,z),ZonedDateTime.of(2026,12,7,8,0,0,0,z).toInstant().toEpochMilli());
        check(RoutineSchedule.next("weekly",480,64,60,now,z),ZonedDateTime.of(2026,12,13,8,0,0,0,z).toInstant().toEpochMilli());
        check(RoutineSchedule.next("interval",480,1,15,now,z),now+900000);
        try{RoutineSchedule.next("interval",480,1,14,now,z);throw new AssertionError();}catch(IllegalArgumentException expected){}
        System.out.println("RoutineSchedule PASS");
    }
    private static void check(long a,long b){if(a!=b)throw new AssertionError(a+" != "+b);}
}
