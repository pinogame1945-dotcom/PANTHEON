package com.pantheon.personal;

import java.time.*;

/** Wall-clock daily/weekly schedules, or elapsed minutes from the previous dispatch.
 * Missed occurrences are coalesced rather than replayed. */
final class RoutineSchedule {
    static long next(String mode,int minute,int days,int interval,long now,ZoneId zone) {
        if("interval".equals(mode)) {
            if(interval<15||interval>10080)throw new IllegalArgumentException("interval");
            return now+interval*60000L;
        }
        if(!("daily".equals(mode)||"weekly".equals(mode))||minute<0||minute>=1440||("weekly".equals(mode)&&(days<1||days>127)))throw new IllegalArgumentException("schedule");
        ZonedDateTime current=Instant.ofEpochMilli(now).atZone(zone);
        for(int offset=0;offset<=7;offset++) {
            LocalDate date=current.toLocalDate().plusDays(offset);
            if("weekly".equals(mode)&&(days&(1<<(date.getDayOfWeek().getValue()-1)))==0)continue;
            long candidate=date.atTime(minute/60,minute%60).atZone(zone).toInstant().toEpochMilli();
            if(candidate>now)return candidate;
        }
        throw new IllegalStateException("no next date");
    }
}
