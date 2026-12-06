package com.pantheon.personal;

/** Approximate mean synodic cycle, UTC reference new moon 2000-01-06 18:14.
 * Phase is not an ephemeris: no local moonrise, altitude or parallactic angle. */
final class LunarPhase {
    static final double PERIOD_DAYS=29.530588853;
    static final int BUCKETS=96;
    private static final long EPOCH=947182440000L;
    static double fraction(long millis) {
        double cycles=((double)millis-EPOCH)/86400000.0/PERIOD_DAYS;
        return cycles-Math.floor(cycles);
    }
    static int bucket(long millis) {
        return (int)Math.round(fraction(millis)*BUCKETS)%BUCKETS;
    }
    static float illumination(double phase) {
        return (float)((1-Math.cos(2*Math.PI*phase))*.5);
    }
    static float light(double phase) {
        return (float)Math.pow(illumination(phase),.8);
    }
    /** Positive signed distance is on the illuminated side; north-up artistic orientation. */
    static float litDistance(double phase,float x,float y,float radius) {
        float half=(float)Math.sqrt(Math.max(0,radius*radius-y*y));
        float edge=(float)Math.cos(2*Math.PI*phase)*half;
        return (phase<=.5?x:-x)-edge;
    }
}
