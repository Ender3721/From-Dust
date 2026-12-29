package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Economy.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

final class EconomyTest {
    @Test
    void unlocksHaveIndependentEligibilityAndPositivePrices() {
        for(int id=0;id<Talents.COUNT;id++) {
            var offer=AbilityCost.of(id);
            assertTrue(offer.unlock()>0);
            assertFalse(AbilityCost.eligible(id,offer.stage()-1,MAX_STAT));
            assertTrue(AbilityCost.eligible(id,offer.stage(),MAX_STAT));
            if(id==Talents.FOOD || id==Talents.TEMPER) assertEquals(0,offer.start());
            else assertTrue((offer.perSecond()>0) != (offer.perUse()>0));
        }
        assertFalse(AbilityCost.eligible(Talents.BLINK,MAX_STAGE,1));
        assertTrue(AbilityCost.eligible(Talents.BLINK,MAX_STAGE,2));
        assertFalse(AbilityCost.valid(-1));
        assertFalse(AbilityCost.valid(Talents.COUNT));
    }

    @Test
    void everyTimingRankCostsFiveTimesMoreAndKeepsCooldownAboveZero() {
        for(int id=0;id<Talents.COUNT;id++) {
            for(boolean longer : new boolean[]{true,false}) {
                if (!TimingRules.supported(id) || longer && !TimingRules.timed(id)) {
                    assertTrue(TimingRules.quote(id,longer,0)>MAX_DUST);
                    continue;
                }
                assertTrue(TimingRules.quote(id,longer,-1)>MAX_DUST);
                assertTrue(TimingRules.quote(id,longer,TimingRules.MAX)>MAX_DUST);
                long price=TimingRules.quote(id,longer,0);
                for(int rank=0;rank<TimingRules.MAX;rank++) {
                    assertEquals(price,TimingRules.quote(id,longer,rank));
                    assertTrue(price>0 && price<MAX_DUST);
                    price*=5;
                    if(longer) assertTrue(TimingRules.durationTicks(id,rank+1)>TimingRules.durationTicks(id,rank));
                    else for(int stride=2;stride<=MAX_STAT;stride++) {
                        int next=TimingRules.cooldownTicks(id,rank+1,stride);
                        assertTrue(next>0 && next<TimingRules.cooldownTicks(id,rank,stride));
                    }
                }
            }
        }
        assertEquals(60*20,TimingRules.durationTicks(Talents.FLIGHT,TimingRules.MAX));
        assertEquals(3*20,TimingRules.cooldownTicks(Talents.FLIGHT,TimingRules.MAX,2));
        assertEquals(300_000_000L,TimingRules.quote(Talents.FLIGHT,true,TimingRules.MAX-1));
    }

    @Test
    void scraperCostsOneBlockAndSoilGetsFaster() {
        assertEquals(960, soilTicks(0));
        assertEquals(416, soilTicks(1));
        assertEquals(FRAGMENTS, Skill.ARM.price(0).dust());
        assertEquals(6 * FRAGMENTS, Skill.ARM.price(1).dust());
        for (int k = 0; k <= WHOLE_STAGE; ++k) {
            assertEquals(new int[]{1,2,8,32,64}[k], scrapeSize(k));
            if (k > 0) assertTrue(soilTicks(k) < soilTicks(k - 1));
            for (int initial = 0; initial <= FRAGMENTS; initial++) {
                int credited = 0;
                for (int already = initial; already < FRAGMENTS; ) {
                    int next = portion(k, already);
                    assertTrue(next > 0 && next <= scrapeSize(k));
                    already += next;
                    credited += next;
                }
                assertEquals(FRAGMENTS, initial + credited);
            }
        }
        assertEquals(64, scrapeSize(4));
        assertEquals(64, scrapeSize(8));
        assertEquals(1, handYield(0, 0, 0));
    }

    @Test
    void powerGateAndDustRemainConsistentAcrossMaterials() {
        for (int stage=0; stage<=MAX_STAGE; ++stage) {
            int power = power(stage);
            int last = 64;
            for (int hardness=16; hardness<=1024; hardness*=2) {
                int step = step(power,hardness);
                assertTrue(step <= last && step >= 1);
                assertEquals(power >= hardness, step==FRAGMENTS);
                last = step;
                for (long reward : new long[]{64,96,180,277,24576000}) {
                    long paid = 0;
                    for(int n=0; n<64; n+=step) paid += creditSlice(reward,n,Math.min(64,n+step));
                    assertEquals(reward,paid);
                }
            }
        }
        assertEquals(8,step(power(2),64));
        assertEquals(4,step(power(2),128));
        assertEquals(32,step(power(3),64));
        assertEquals(16,step(power(3),128));
        assertEquals(64,step(power(4),64));
        assertEquals(32,step(power(4),128));
        assertEquals(64,step(power(5),128));
        assertEquals(64,step(power(6),256));
        assertEquals(64,step(power(7),512));
    }

    @Test
    void evenWithOnlyDustEveryStageAndEveryMachineIsReachable() {
        // What the player can produce without finding a tree, an ore vein or a village.
        var products = new EnumMap<Line, Material>(Line.class);
        products.put(Line.TIMBER, Material.LOG);
        products.put(Line.QUARRY, Material.STONE);
        products.put(Line.COAL, Material.COAL);
        products.put(Line.IRON, Material.IRON);
        products.put(Line.REDSTONE, Material.REDSTONE);
        products.put(Line.GOLD, Material.GOLD);
        products.put(Line.DIAMOND, Material.DIAMOND);
        products.put(Line.ANCIENT, Material.SCRAP);
        var known = EnumSet.noneOf(Material.class);
        var built = EnumSet.noneOf(Line.class);
        for (int stage = 0; stage <= MAX_STAGE; stage++) {
            boolean changed;
            do {
                changed = false;
                for (var line : Line.values()) {
                    if (built.contains(line) || line.price.stage() > stage) continue;
                    if (!line.price.parts().stream().allMatch(part -> known.contains(part.material()))) continue;
                    built.add(line);
                    if (products.containsKey(line)) known.add(products.get(line));
                    changed = true;
                }
                for (var recipe : Forge.values()) {
                    if (recipe.price.stage() > stage || recipe.ordinal() >= 3) continue;
                    if (recipe.price.parts().stream().allMatch(part -> known.contains(part.material()))) {
                        changed |= known.add(switch (recipe) {
                            case I -> Material.INGOT_I;
                            case II -> Material.INGOT_II;
                            case III -> Material.INGOT_III;
                            default -> throw new AssertionError();
                        });
                    }
                }
            } while (changed);
            if (stage < MAX_STAGE) {
                var price = Skill.ARM.price(stage);
                assertEquals(stage, price.stage());
                for (var part : price.parts()) assertTrue(known.contains(part.material()), "Unobtainable " + part);
            }
        }
        assertEquals(EnumSet.allOf(Line.class), built);
        for (var skill : Skill.values()) {
            for (int l = 0; l < skill.max(); l++) {
                for (var part : skill.price(l).parts()) assertTrue(known.contains(part.material()));
            }
        }
        assertTrue(Forge.COMPASS.price.parts().stream().allMatch(part -> known.contains(part.material())));
        assertTrue(Forge.EYES.price.parts().stream().anyMatch(part -> part.material() == Material.POWDER));
    }

    @Test
    void allRecipesUseDistinctIngredientsAndSensiblePrices() {
        for (var line : Line.values()) {
            checkPrice(line.price);
            assertTrue(line.seconds >= 1 && line.dust > 0);
        }
        for (var plan : Forge.values()) {
            checkPrice(plan.price);
            assertTrue(plan.amount >= 1 && plan.amount <= 64);
        }
        for (var skill : Skill.values()) {
            int max = skill.max();
            long last = 0;
            for (int level = 0; level < max; level++) {
                Price price = skill.price(level);
                checkPrice(price);
                assertTrue(price.dust() > last);
                last = price.dust();
            }
            assertNull(skill.price(-1));
            assertNull(skill.price(max));
            assertNull(skill.price(Integer.MAX_VALUE));
        }
    }

    private static void checkPrice(Price price) {
        assertTrue(price.stage() >= 0 && price.stage() <= MAX_STAGE);
        assertTrue(price.dust() > 0 && price.dust() <= MAX_DUST);
        var seen = new HashSet<Material>();
        for (var part : price.parts()) {
            assertTrue(part.count() > 0);
            assertTrue(seen.add(part.material()));
        }
    }

    @Test
    void overdriveRunsForExactlyFifteenSecondsThenRecharges() {
        int boostedTicks = 0;
        for (int left = RECHARGE_TICKS; left > 0; left--) {
            if (boost(BOOST_STAGE, left) == 4) boostedTicks++;
        }
        assertEquals(15 * 20, boostedTicks);
        assertEquals(1, boost(BOOST_STAGE, 0));
        assertEquals(11, handYield(MAX_FOCUS, MAX_STAGE, 0));
        assertEquals(64, machineYield(MAX_DRIVE, MAX_STAGE, 0));
        assertEquals(44, handYield(MAX_FOCUS, MAX_STAGE, RECHARGE_TICKS));
        assertEquals(256, machineYield(MAX_DRIVE, MAX_STAGE, RECHARGE_TICKS));
        assertEquals(1, boost(BOOST_STAGE - 1, RECHARGE_TICKS));
    }

    @Test
    void everyAbilityHasAPriceAndOnlyOneUsageModel() {
        for (int i=0; i<Talents.COUNT; i++) {
            var cost=AbilityCost.of(i);
            assertTrue(cost.unlock()>0 && cost.unlock()<MAX_DUST);
            assertFalse(AbilityCost.eligible(i,cost.stage()-1,MAX_STAT));
            assertTrue(AbilityCost.eligible(i,cost.stage(),MAX_STAT));
            assertTrue(cost.perSecond()==0 || cost.perUse()==0);
            assertEquals(i==Talents.FOOD || i==Talents.TEMPER,cost.start()==0);
        }
        assertFalse(AbilityCost.eligible(-1,MAX_STAGE,MAX_STAT));
        assertFalse(AbilityCost.eligible(Talents.COUNT,MAX_STAGE,MAX_STAT));
        assertFalse(AbilityCost.eligible(Talents.BLINK,MAX_STAGE,1));
        assertEquals(Tempering.quote(java.math.BigInteger.ZERO,1),AbilityCost.of(Talents.TEMPER).unlock());
        assertEquals(24,AbilityCost.of(Talents.NIGHT).perSecond());
        assertEquals(360,AbilityCost.of(Talents.BURST).perSecond());
    }

    @Test
    void productionGrindsOnlyExcessAndNeverConsumesExistingStock() {
        for (var line : Line.values()) {
            for (int size = 1; size <= 256; size *= 2) {
                for (int stock = 0; stock <= STORAGE; stock++) {
                    int free = STORAGE - stock;
                    var regular = batch(line, Mode.PRODUCE, size, stock);
                    var refine = batch(line, Mode.REFINE, size, stock);
                    assertEquals(Math.min(free, size), regular.items());
                    assertEquals((regular.items() + Math.max(0, size - free) * 2) * line.dust, regular.dust());
                    assertEquals(0, refine.items());
                    assertEquals(2 * size * line.dust, refine.dust());
                }
            }
        }
        assertEquals(2, Mode.values().length);
        assertEquals(Mode.REFINE, Mode.PRODUCE.next());
        assertEquals(Mode.PRODUCE, Mode.REFINE.next());
        assertEquals(Mode.PRODUCE, Mode.fromSave("overflow"));
        assertEquals(Mode.PRODUCE, Mode.fromSave("produce"));
        assertEquals(Mode.REFINE, Mode.fromSave("refine"));
    }

    @Test
    void powersGrowMonotonicallyAndBlinkNeedsStrideTwo() {
        assertEquals(0, blinkRange(1));
        assertEquals(8, blinkRange(2));
        assertEquals(32, blinkRange(MAX_STAT));
        for (int level = 1; level <= MAX_STAT; level++) {
            assertTrue(attack(level) > attack(level - 1));
            assertTrue(armor(level) > armor(level - 1));
            assertTrue(health(level) > health(level - 1));
            assertTrue(speed(level) > speed(level - 1));
            if (level > 2) {
                assertTrue(blinkRange(level) > blinkRange(level - 1));
                assertTrue(blinkTicks(level) < blinkTicks(level - 1));
            }
        }
    }

    @Test
    void baseThreatBeforeTemperingTopsOutAtTen() {
        assertEquals(0, threat(0, 0, 0, 0, 0, false));
        assertEquals(0, threat(1, 0, 0, 0, 0, false));
        assertEquals(1, threat(2, 0, 0, 0, 0, false));
        assertEquals(10, threat(MAX_STAGE, MAX_DRIVE, MAX_STAT, MAX_STAT, MAX_STAT, true));
        for (int i = 1; i <= 10; ++i) {
            assertTrue(enemyHealth(i) > enemyHealth(i-1));
            assertTrue(enemyDamage(i) > enemyDamage(i-1));
            assertTrue(enemySpeed(i) > enemySpeed(i-1));
        }
        assertTrue(enemySpeed(10) <= 25 && enemyDamage(10) < 100);
    }

    @Test
    void onlyValidIngotBatchesAwardExperience() {
        for (var recipe : Forge.values()) {
            int xp = switch (recipe) {
                case I -> 8;
                case II -> 16;
                case III -> 32;
                default -> 0;
            };
            for (int batch=1;batch<=recipe.maxBatches();batch++)
                assertEquals(batch * xp, recipe.experience(batch));
            for (int n : new int[]{-1,0,recipe.maxBatches()+1,Integer.MAX_VALUE})
                assertEquals(0,recipe.experience(n));
        }
    }

    @Test
    void shiftedRecipesChargeEachBatchAndRejectInvalidCounts() {
        for (var recipe : Forge.values()) {
            assertNull(recipe.cost(-1));
            assertNull(recipe.cost(0));
            assertNull(recipe.cost(Integer.MAX_VALUE));
            assertNull(recipe.cost(recipe.maxBatches() + 1));
            for (int n = 1; n <= recipe.maxBatches(); ++n) {
                Price price = recipe.cost(n);
                assertEquals(recipe.price.stage(), price.stage());
                assertEquals(recipe.price.dust() * n, price.dust());
                assertEquals(recipe.price.parts().size(), price.parts().size());
                for (int i = 0; i < price.parts().size(); ++i) {
                    assertEquals(recipe.price.parts().get(i).material(), price.parts().get(i).material());
                    assertEquals(recipe.price.parts().get(i).count() * n, price.parts().get(i).count());
                }
            }
        }
        assertNull(Forge.COMPASS.cost(2));
        assertEquals(4, Forge.III.maxBatches());
    }

    @Test
    void dustCannotOverflowOrBeDebitedThroughEarnings() {
        assertEquals(MAX_DUST, credit(MAX_DUST - 2, Long.MAX_VALUE));
        assertEquals(MAX_DUST, credit(MAX_DUST, 80));
        assertEquals(12, credit(12, -1));
        assertEquals(120, credit(40, 80));
    }
}
