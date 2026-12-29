package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Talents.*;
import java.math.BigInteger;

/** One quote shared by the panel, wheel and server. IDs are stable across saves. */
public record AbilityCost(int stage, long unlock, int perSecond, int perUse) {
    private static final AbilityCost[] COSTS = {
        new AbilityCost(Tempering.UNLOCK, Tempering.quote(BigInteger.ZERO, 1), 0, 0), // +1 is the purchase
        new AbilityCost(3, 4_800, 24, 0),        // night vision
        new AbilityCost(4, 24_000, 120, 0),      // fire resistance
        new AbilityCost(5, 120_000, 1_200, 0),   // flight
        new AbilityCost(4, 16_000, 0, 1_600),    // surface
        new AbilityCost(3, 6_400, 0, 0),         // recipe charges only
        new AbilityCost(4, 32_000, 0, 3_200),    // home
        new AbilityCost(3, 9_600, 0, 320),       // blink, also requires Stride II
        new AbilityCost(Economy.BOOST_STAGE, 32_000, 360, 0) // overdrive
    };

    public static boolean valid(int id) { return id >= TEMPER && id < COSTS.length; }
    public static AbilityCost of(int id) { return COSTS[id]; }
    public int start() { return perSecond + perUse; }
    public static boolean eligible(int id, int stage, int stride) {
        return valid(id) && stage >= of(id).stage && (id != BLINK || Economy.blinkRange(stride) > 0);
    }
}
