package dev.ender3721.mcmod;

/** One click starts the outward sweep. Only the server commits at the end of the return sweep. */
public record DomainEntry(long start, boolean moveMills) {
    public static final int EXPAND = 40, COLLAPSE = 7, TOTAL = EXPAND + COLLAPSE;
    public static final int RADIUS = 16;

    public float radius(float age) {
        if (age <= 0 || age >= TOTAL) return 0;
        if (age < EXPAND) return RADIUS * (float)Math.sin(Math.PI * .5 * age / EXPAND);
        float t = (age - EXPAND) / COLLAPSE;
        return RADIUS * (1 - t*t);
    }
}
