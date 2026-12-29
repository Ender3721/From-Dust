package dev.ender3721.mcmod;

import java.util.List;

/** Shared integer prices, in server ticks and whole units. All orders are checked server-side. */
public final class Economy {
    public static final long MAX_DUST = 9_000_000_000_000_000L;
    public static final int STORAGE = 512;
    public static final int BOOST_TICKS = 15 * 20;
    public static final int RECHARGE_TICKS = 75 * 20;
    public static final int BOOST_STAGE = 4;
    public static final int MAX_FOCUS = 10;
    public static final int MAX_DRIVE = 6;
    public static final int MAX_STAT = 6;
    public static final int FRAGMENTS = 64;
    public static final int WHOLE_STAGE = 4; // bare hands vs. 64-unit soil
    public static final int AREA_STAGE = 6;
    public static final int HUNT_INTERVAL = 5 * 60 * 20;

    public enum Mode {
        PRODUCE("produce"), REFINE("refine");
        public final String key;
        Mode(String key) { this.key = key; }
        public Mode next() { return this == PRODUCE ? REFINE : PRODUCE; }

        // Both legacy "overflow" and "produce" now store first, then grind the excess.
        public static Mode fromSave(String key) { return "refine".equals(key) ? REFINE : PRODUCE; }
    }

    public record Batch(int items, int dust) {}

    public static Batch batch(Line line, Mode mode, int size, int stock) {
        int made = mode == Mode.REFINE ? 0 : Math.min(size, STORAGE - stock);
        int refined = size - made;
        return new Batch(made, line.dust * (made + 2 * refined));
    }

    public static int power(int stage) {
        return switch (stage) {
            case 0 -> 1;
            case 1 -> 2;
            case 2 -> 8;
            case 3 -> 32;
            case 4 -> 64;
            case 5 -> 128;
            case 6 -> 256;
            case 7 -> 512;
            default -> stage < 0 ? 1 : 1024;
        };
    }

    /** 64 means normal vanilla mining. Keep material thresholds separate from harvest permission. */
    public static int step(int power, int resistance) {
        if (resistance <= power) return FRAGMENTS;
        return Math.max(1, power * FRAGMENTS / resistance);
    }

    public static int scrapeSize(int stage) { return step(power(stage), FRAGMENTS); }
    public static int scrapeTicks(int stage) {
        return switch (stage) {
            case 0 -> 15;
            case 1 -> 13;
            case 2 -> 10;
            case 3 -> 7;
            case 4 -> 5;
            case 5 -> 4;
            case 6 -> 3;
            case 7 -> 2;
            default -> 1;
        };
    }

    // Difference of cumulative totals: no rounding bonus from repeated clicks or a second miner finishing it.
    public static long creditSlice(long total, int from, int to) {
        return total * to / FRAGMENTS - total * from / FRAGMENTS;
    }

    public static int soilTicks(int stage) { return FRAGMENTS * scrapeTicks(stage) / scrapeSize(stage); }
    public static int portion(int stage, int removed) { return Math.min(scrapeSize(stage), Math.max(0, FRAGMENTS - removed)); }

    public enum Material { LOG, STONE, COAL, IRON, REDSTONE, GOLD, DIAMOND, SCRAP, INGOT_I, INGOT_II, INGOT_III, POWDER }
    public record Part(Material material, int count) {}
    public record Price(int stage, long dust, List<Part> parts) {
        public Price(int stage, long dust, Part... parts) { this(stage, dust, List.of(parts)); }
    }
    private static Part part(Material m, int count) { return new Part(m, count); }

    public static final List<Price> STAGES = List.of(
            new Price(0, 64),
            new Price(1, 384),
            new Price(2, 3_200, part(Material.LOG, 12)),
            new Price(3, 48_000, part(Material.INGOT_I, 8), part(Material.STONE, 32)),
            new Price(4, 540_000, part(Material.INGOT_II, 12), part(Material.IRON, 32)),
            new Price(5, 5_400_000, part(Material.INGOT_II, 24), part(Material.REDSTONE, 64)),
            new Price(6, 65_000_000, part(Material.INGOT_III, 12), part(Material.DIAMOND, 32)),
            new Price(7, 600_000_000, part(Material.INGOT_III, 24), part(Material.SCRAP, 48))
    );
    public static final int MAX_STAGE = STAGES.size();

    public enum Skill {
        ARM, FOCUS, DRIVE, STRIKE, GUARD, STRIDE;
        public int max() {
            return switch (this) {
                case ARM -> MAX_STAGE;
                case FOCUS -> MAX_FOCUS;
                case DRIVE -> MAX_DRIVE;
                default -> MAX_STAT;
            };
        }
        public Price price(int level) {
            if (level < 0 || level >= max()) return null;
            return switch (this) {
                case ARM -> STAGES.get(level);
                case FOCUS -> new Price(1 + level / 2, 192L << (2 * level));
                case DRIVE -> DRIVE_COSTS.get(level);
                case STRIKE, GUARD, STRIDE -> STAT_COSTS.get(level);
            };
        }
    }

    private static final List<Price> DRIVE_COSTS = List.of(
            new Price(3, 24_000, part(Material.INGOT_I, 4)),
            new Price(4, 240_000, part(Material.INGOT_II, 4)),
            new Price(5, 2_400_000, part(Material.INGOT_II, 12), part(Material.REDSTONE, 24)),
            new Price(6, 24_000_000, part(Material.INGOT_III, 4), part(Material.GOLD, 32)),
            new Price(7, 240_000_000, part(Material.INGOT_III, 12), part(Material.DIAMOND, 48)),
            new Price(8, 1_200_000_000, part(Material.INGOT_III, 24), part(Material.SCRAP, 64))
    );
    private static final List<Price> STAT_COSTS = List.of(
            new Price(2, 960, part(Material.LOG, 4)),
            new Price(3, 9_600, part(Material.INGOT_I, 2)),
            new Price(4, 96_000, part(Material.INGOT_II, 2)),
            new Price(5, 960_000, part(Material.INGOT_II, 6)),
            new Price(6, 9_600_000, part(Material.INGOT_III, 2)),
            new Price(7, 96_000_000, part(Material.INGOT_III, 6))
    );

    public enum Forge {
        I(8, new Price(3, 4_800, part(Material.STONE, 24), part(Material.COAL, 4))),
        II(4, new Price(4, 48_000, part(Material.INGOT_I, 4), part(Material.IRON, 8))),
        III(2, new Price(6, 1_800_000, part(Material.INGOT_II, 4), part(Material.DIAMOND, 2))),
        COMPASS(1, new Price(4, 12_000, part(Material.INGOT_I, 2), part(Material.IRON, 4))),
        EYES(2, new Price(5, 160_000, part(Material.INGOT_II, 1), part(Material.POWDER, 1)));
        public final int amount;
        public final Price price;
        Forge(int amount, Price price) { this.amount = amount; this.price = price; }

        public int maxBatches() { return this == COMPASS ? 1 : 4; }

        /** Vanilla experience points for a complete, validated order, never levels. */
        public int experience(int batches) {
            if (batches < 1 || batches > maxBatches()) return 0;
            return batches * switch (this) {
                case I -> 8;
                case II -> 16;
                case III -> 32;
                case COMPASS, EYES -> 0;
            };
        }

        public Price cost(int batches) {
            if (batches == 1) return price;
            if (batches < 1 || batches > maxBatches()) return null;
            return new Price(price.stage(), price.dust() * batches,
                    price.parts().stream().map(p -> part(p.material(), p.count() * batches)).toList());
        }
    }

    public enum Line {
        SOIL("soil", 5, 5, 0xE8A46B, new Price(1, 128)),
        TIMBER("timber", 6, 16, 0x95D26B, new Price(2, 480)),
        WHEAT("wheat", 5, 22, 0xEFCA63, new Price(2, 640, part(Material.LOG, 4))),
        QUARRY("quarry", 4, 60, 0xACC4D5, new Price(3, 1_800, part(Material.LOG, 6))),
        COAL("coal", 7, 140, 0xA89AB9, new Price(3, 4_800, part(Material.STONE, 16))),
        IRON("iron", 8, 640, 0xF4C6AF, new Price(4, 25_000, part(Material.STONE, 24), part(Material.COAL, 8))),
        REDSTONE("redstone", 6, 1_800, 0xF66964, new Price(5, 160_000, part(Material.IRON, 16))),
        GOLD("gold", 10, 5_600, 0xFFCC44, new Price(5, 460_000, part(Material.IRON, 16), part(Material.REDSTONE, 32))),
        DIAMOND("diamond", 15, 24_000, 0x58EADB, new Price(6, 4_800_000, part(Material.GOLD, 48), part(Material.REDSTONE, 64))),
        EMERALD("emerald", 18, 54_000, 0x5AE985, new Price(6, 9_000_000, part(Material.GOLD, 32), part(Material.DIAMOND, 12))),
        ANCIENT("ancient", 24, 216_000, 0xDE92F6, new Price(7, 64_000_000, part(Material.DIAMOND, 64), part(Material.GOLD, 32)));

        public final String id;
        public final int seconds;
        public final int dust;
        public final int color;
        public final Price price;
        Line(String id, int seconds, int dust, int color, Price price) {
            this.id = id;
            this.seconds = seconds;
            this.dust = dust;
            this.color = color;
            this.price = price;
        }
        public String blockId() { return id + "_mill"; }
    }

    private static final int[] ATTACK = {0, 2, 4, 7, 10, 14, 20};
    private static final int[] ARMOR = {0, 2, 4, 6, 8, 10, 12};
    private static final int[] HEALTH = {0, 2, 4, 6, 10, 14, 20};
    private static final int[] SPEED = {0, 10, 20, 35, 50, 65, 85};
    private static final int[] DISTANCE = {0, 0, 8, 12, 18, 24, 32};
    private static final int[] BLINK_SECONDS = {0, 0, 12, 9, 6, 4, 2};
    public static int attack(int level) { return ATTACK[level]; }
    public static int armor(int level) { return ARMOR[level]; }
    public static int health(int level) { return HEALTH[level]; }
    public static int speed(int level) { return SPEED[level]; }
    public static int blinkRange(int level) { return DISTANCE[level]; }
    public static int blinkTicks(int level) { return BLINK_SECONDS[level] * 20; }

    public static int threat(int stage, int drive, int attack, int guard, int stride, boolean dragon) {
        if (stage < 2) return 0;
        return Math.min(10, stage - 1 + (drive + attack + guard + stride) / 6 + (dragon ? 1 : 0));
    }
    public static long enemyHealth(int rank) { return rank * 18L; }
    public static long enemyDamage(int rank) { return rank * 9L; }
    public static int enemySpeed(int rank) { return Math.min(18, rank) * 2; }
    public static int boost(int stage, int timer) {
        return stage >= BOOST_STAGE && timer > RECHARGE_TICKS - BOOST_TICKS ? 4 : 1;
    }
    public static int handYield(int focus, int stage, int timer) { return (1 + focus) * boost(stage, timer); }
    public static int machineYield(int drive, int stage, int timer) { return (1 << drive) * boost(stage, timer); }
    public static long credit(long balance, long earned) {
        return balance + Math.min(MAX_DUST - balance, Math.max(0, earned));
    }
    private Economy() {}
}
