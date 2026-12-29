package dev.ender3721.mcmod;

import java.math.BigInteger;

import static dev.ender3721.mcmod.Economy.MAX_DUST;

/** Closed-form quotes shared by the preview and the server. No character level ceiling. */
public final class Tempering {
    public static final int UNLOCK = 3;
    // Limit a single training order. The equipment wallet can grow past this quote range.
    static final int BATCH_LIMIT = 65_536;
    static final long TOO_EXPENSIVE = MAX_DUST + 1;
    private static final BigInteger FOUR = BigInteger.valueOf(4);

    static BigInteger parse(String value) {
        if (value.isEmpty()) return BigInteger.ZERO;
        try { return new BigInteger(value).max(BigInteger.ZERO); }
        catch (NumberFormatException ignored) { return BigInteger.ZERO; }
    }

    public static long quote(BigInteger level, int quantity) {
        if (quantity < 1 || quantity > BATCH_LIMIT || level.signum() < 0) return TOO_EXPENSIVE;
        // Cap the price of a single step at the original price limit, even for enormous saved levels.
        long n = level.bitLength() > 23 ? 5_000_000 : Math.min(level.longValue(), 5_000_000);
        long first = Math.min(MAX_DUST, 16_000 + 4_000 * n + 400 * n * n);
        long count = quantity;
        if (first > MAX_DUST / count) return TOO_EXPENSIVE;
        long pairs = count * (count - 1) / 2;
        long squares = count * (count - 1) * (2 * count - 1) / 6;
        return Math.min(TOO_EXPENSIVE, first * count + (4_000 + 800 * n) * pairs + 400 * squares);
    }

    public static int affordable(BigInteger level, long balance) {
        int lo = 0, hi = BATCH_LIMIT;
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (quote(level, mid) <= Math.min(MAX_DUST,balance)) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    public static BigInteger extraThreat(BigInteger level) {
        return level.add(FOUR).sqrt().subtract(BigInteger.TWO);
    }

    public static BigInteger nextThreatAt(BigInteger level) {
        return extraThreat(level).add(BigInteger.valueOf(3)).pow(2).subtract(FOUR);
    }

    public static double attack(BigInteger level) { return 1 + .08 * magnitude(level); }
    public static double resilience(BigInteger level) { return 1 + .05 * magnitude(level); }
    static double magnitude(BigInteger n) { return Math.min(1e100, n.doubleValue()); }

    private Tempering() {}
}
