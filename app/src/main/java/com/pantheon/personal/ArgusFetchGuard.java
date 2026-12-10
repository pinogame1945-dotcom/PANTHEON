package com.pantheon.personal;
final class ArgusFetchGuard {
    static final long MIN_INTERVAL=15000L, FALLBACK_LIMIT=3600000L, AUTH_PAUSE=900000L;
    static long delayFor(int code,String retryAfter,long now){
        if(code==401||code==403)return AUTH_PAUSE;
        if(code!=429&&code!=503)return MIN_INTERVAL;
        try{
            long n=Long.parseLong(retryAfter.trim());
            if(n>=0&&n<=Long.MAX_VALUE/1000)return Math.max(FALLBACK_LIMIT,n*1000);
        }catch(RuntimeException ignored){}
        try{
            java.time.Instant until=java.time.ZonedDateTime.parse(retryAfter,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            return Math.max(FALLBACK_LIMIT,until.toEpochMilli()-now);
        }catch(RuntimeException ignored){}
        return FALLBACK_LIMIT;
    }
    static long deadline(long now,long delay){return delay>Long.MAX_VALUE-now?Long.MAX_VALUE:now+delay;}
}
