package com.pantheon.personal;

/** Zero means retain indefinitely. */
final class NotificationRetention {
    static boolean valid(int days) {
        return days==0||days==7||days==30||days==90||days==365;
    }
    static long cutoff(int days,long now) {
        if(!valid(days))throw new IllegalArgumentException("retention");
        return days==0?Long.MIN_VALUE:now-days*86400000L;
    }
    static boolean keep(int days,long now,long posted) {
        return posted>=cutoff(days,now);
    }
}
