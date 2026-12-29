package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Talents.*;

/** Shared price and timing curves in server ticks. No dependency on a running world. */
public final class TimingRules {
    public static final int MAX=6;
    private TimingRules() {}

    public static boolean supported(int id) {
        return id==FLIGHT || id==BLINK || id==SURFACE || id==HOME || id==BURST;
    }

    public static boolean timed(int id) { return id==FLIGHT || id==BURST; }

    public static long quote(int id,boolean extend,int level) {
        if (!supported(id) || extend && !timed(id) || level<0 || level>=MAX)
            return Economy.MAX_DUST+1;
        long first=switch(id) {
            case FLIGHT -> 96_000;
            case BLINK,HOME -> 64_000;
            case BURST -> 48_000;
            default -> 32_000;
        };
        for(int n=0;n<level;n++) first*=5;
        return first;
    }

    public static int durationTicks(int id,int level) {
        return switch(id) {
            case FLIGHT -> FLIGHT_TIME+160*level;
            case BURST -> Economy.BOOST_TICKS+100*level;
            default -> 0;
        };
    }

    public static int cooldownTicks(int id,int level,int stride) {
        return switch(id) {
            case FLIGHT -> FLIGHT_CD-100*level;
            case HOME -> HOME_CD-280*level;
            case SURFACE -> SURFACE_CD-80*level;
            case BLINK -> Economy.blinkTicks(stride)*(20-3*level)/20;
            case BURST -> Economy.RECHARGE_TICKS-Economy.BOOST_TICKS-180*level;
            default -> 0;
        };
    }
}
