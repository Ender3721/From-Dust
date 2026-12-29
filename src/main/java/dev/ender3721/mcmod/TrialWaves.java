package dev.ender3721.mcmod;

/** One authoritative countdown. Advancing within a period moves every later
 * deadline by the same amount, including the wakeup after the fifth wave. */
public final class TrialWaves {
    public static final int COUNT = 5;
    public static final int GRACE = 30 * 20;

    public static int period(int phase) { return (phase == 1 ? 54 : 6) * 20; }
    public static int duration(int phase) { return GRACE + COUNT * period(phase); }
    public static int fastWindow(int phase) { return period(phase) / 2; }
    public static int bonus(int phase) { return period(phase) / 3; }
    public static boolean wakeOnClear(int phase, int wave) { return phase == 1 && wave == COUNT; }

    /** Zero before the first wave and once awake. */
    public static int current(int phase, int left) {
        if (left <= 0 || left > COUNT * period(phase)) return 0;
        return COUNT - (left - 1) / period(phase);
    }

    /** Time to the next spawn or, for wave five, to the boss waking up. */
    public static int untilNext(int phase, int left) {
        if (left <= 0) return 0;
        return left - (COUNT - current(phase, left)) * period(phase);
    }

    static int spawnAt(int phase, int left) {
        return left > 0 && left % period(phase) == 0 ? current(phase, left) : 0;
    }

    /** A late kill from an older group cannot accelerate the current wave. */
    static int saved(int phase, int left, int wave) {
        if (wave <= 0 || current(phase, left) != wave) return 0;
        if (wakeOnClear(phase, wave)) return left;
        return period(phase) - untilNext(phase, left) <= fastWindow(phase) ? bonus(phase) : 0;
    }

    static int size(int wave) { return 2 + (wave - 1) / 2; }
    enum Role { ECHO, HUNTER, SHARD }
    static Role role(int wave, int slot) {
        if (slot == 1 && wave != 2) return Role.HUNTER;
        if (wave >= 2 && slot == size(wave) - 1) return Role.SHARD;
        return Role.ECHO;
    }
    static int rank(int phase, int wave) { return (phase - 1) * COUNT + wave; }
    static int health(int rank) { return 3 + rank * 3; }
    static float damage(int rank) { return 1.5F + rank * .5F; }
    static double speed(int rank) { return .155 + .019 * rank; }

    private TrialWaves() {}
}
