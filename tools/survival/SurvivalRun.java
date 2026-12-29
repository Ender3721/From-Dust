package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Economy.*;
import static dev.ender3721.mcmod.Economy.Line.*;
import static dev.ender3721.mcmod.Economy.Skill.*;
import static net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.*;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Opt-in test of the real server logic, on a fresh treeless superflat world.
 * The controller schedules normal mining, workshop, placement and use actions.
 * It never grants materials, sets progression, edits terrain or shortens a recipe.
 */
@EventBusSubscriber(modid = "mcmod", value = Dist.CLIENT)
public final class SurvivalRun {
    // Each entry is a real purchase. Automatically insert only those forging steps that
    // are needed to pay for the following order. The flat world waives structure gates.
    private static final List<Enum<?>> PLAN = new ArrayList<>();
    private static final EnumMap<Skill, Integer> levels = new EnumMap<>(Skill.class);
    private static final EnumMap<Material, Integer> stock = new EnumMap<>(Material.class);
    private static final boolean ENABLED = Boolean.getBoolean("mcmod.survivalTest");
    // The comparison run uses the same shopping plan but only production mode,
    // with no active overdrive. Its clock excludes travel and combat.
    private static final boolean PRODUCTION_ONLY = Boolean.getBoolean("mcmod.productionOnly");
    private static final int MAX_TICKS = PRODUCTION_ONLY ? 500_000 : 320_000;
    private static final long DEADLINE = System.nanoTime() + 300_000_000_000L;
    private static final EnumMap<Line, MillEntity> machines = new EnumMap<>(Line.class);
    private static final EnumMap<Line, Integer> need = new EnumMap<>(Line.class);
    private static final List<BlockPos> sites = new ArrayList<>();
    private static volatile UUID playerId;
    private static volatile boolean finished;
    private static boolean started, stopped, hidden;
    private static int elapsed, order, dug, remaining;
    private static long spent, charged;
    private static int renewAt=-1;
    private static BlockPos target, origin;

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    private static void log(String message) {
        System.out.println("DUST_SURVIVAL " + elapsed + "t " + message);
    }

    @SubscribeEvent
    public static void client(ClientTickEvent.Post event) {
        if (!ENABLED || stopped) return;
        var mc = Minecraft.getInstance();
        if (!hidden) {
            org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
            hidden = true;
        }
        if (finished || System.nanoTime() > DEADLINE) {
            if (!finished) log("FAIL timed out");
            stopped = true;
            mc.stop();
        } else if (!started && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
            started = true;
            var settings = new LevelSettings("Dust survival check", GameType.SURVIVAL, false,
                    Difficulty.PEACEFUL, false, new GameRules(), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("check-" + UUID.randomUUID(), settings,
                    new WorldOptions(1337L, false, false), registry -> registry.registryOrThrow(
                            Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value()
                            .createWorldDimensions(), mc.screen);
        } else if (started && playerId == null && mc.player != null && mc.screen == null
                && mc.getOverlay() == null && mc.player.tickCount > 32 && mc.player.onGround()) {
            playerId = mc.player.getUUID();
        }
    }

    @SubscribeEvent
    public static void server(ServerTickEvent.Post event) {
        if (!ENABLED || playerId == null || finished) return;
        var server = event.getServer();
        try {
            var player = server.getPlayerList().getPlayer(playerId);
            check(player != null && player.isAlive() && player.gameMode.isSurvival()
                    && !player.hasPermissions(2), "expected ordinary survival player");
            if (++elapsed == 1) {
                init(player);
                server.tickRateManager().requestGameToSprint(MAX_TICKS);
            }
            if (elapsed > MAX_TICKS) throw new AssertionError("blocked at order " + order + " " + need);
            act(player, Progress.of(player));
        } catch (Throwable e) {
            log("FAIL " + e);
            e.printStackTrace();
            finished = true;
        }
        if (finished) server.tickRateManager().stopSprinting();
    }

    private static void init(ServerPlayer p) {
        var d = Progress.of(p);
        check(d.lifetime() == 0 && d.dust() == 0 && d.stage() == 0 && d.built() == 0
                && p.getInventory().isEmpty(), "expected empty player");
        origin = p.blockPosition();
        for (int x = 0; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            if (x == 0 && (z == -1 || z == 0)) continue;
            sites.add(origin.offset(x, 0, z));
        }
        for (Line line : Line.values()) need.put(line, 0);
        for (var step : List.<Enum<?>>of(ARM, FOCUS, ARM, TIMBER, SOIL, WHEAT, ARM, QUARRY, COAL,
                DRIVE, ARM, IRON, Forge.COMPASS, DRIVE, ARM, REDSTONE, GOLD, DRIVE, ARM,
                DIAMOND, EMERALD, DRIVE, ARM, ANCIENT, DRIVE, ARM, DRIVE)) {
            plan(step);
            if (step == IRON || step == GOLD || step == DIAMOND || step == ANCIENT) {
                int rank = step == IRON ? 3 : step == GOLD ? 4 : step == DIAMOND ? 5 : 6;
                for (var skill : List.of(STRIKE, GUARD, STRIDE))
                    while (levels.getOrDefault(skill, 0) < rank) plan(skill);
            }
        }
        while (levels.get(FOCUS) < MAX_FOCUS) plan(FOCUS);
        need.replaceAll((line, count) -> Math.max(1, count));
        log(PRODUCTION_ONLY ? "production only, no active boost" : "active refinement and overdrive");
        log("empty survival inventory, material targets " + need);
    }

    private static void plan(Enum<?> step) {
        Price price;
        if (step instanceof Skill skill) {
            int rank = levels.getOrDefault(skill, 0);
            levels.put(skill, rank + 1);
            price = skill.price(rank);
        } else price = step instanceof Line l ? l.price : ((Forge)step).price;
        for (var part : price.parts()) {
            var material = part.material();
            var recipe = switch (material) {
                case INGOT_I -> Forge.I;
                case INGOT_II -> Forge.II;
                case INGOT_III -> Forge.III;
                default -> null;
            };
            if (recipe != null) {
                while (stock.getOrDefault(material, 0) < part.count()) {
                    plan(recipe);
                    stock.merge(material, recipe.amount, Integer::sum);
                }
                stock.merge(material, -part.count(), Integer::sum);
            } else {
                for (Line line : Line.values()) {
                    if (Workshop.product(line) == Workshop.sample(material))
                        need.merge(line, part.count(), Integer::sum);
                }
            }
        }
        PLAN.add(step);
    }

    private static void act(ServerPlayer p, Progress d) {
        if (elapsed==renewAt && d.running(Talents.BURST)) {
            int fee=AbilityCost.of(Talents.BURST).perSecond();
            spent+=fee;
            charged+=fee;
            renewAt+=20;
        }
        check(d.dust() + spent == d.lifetime(), "currency accounting at order " + order + " delta "
                + (d.lifetime()-d.dust()-spent));
        if (order < 4) {
            long cost = PLAN.get(order) instanceof Line l ? l.price.dust()
                    : ((Skill)PLAN.get(order)).price(d.level((Skill)PLAN.get(order))).dust();
            if (target != null || d.dust() < cost) {
                dig(p, d);
                return;
            }
        }
        if (elapsed % 5 != 0) return;
        if (collect(p)) return;
        if (order == PLAN.size()) {
            check(d.stage() == MAX_STAGE && d.handYield() == 11*d.boost() && d.machineYield() == 64*d.boost(),
                    "max upgrades not reached");
            for (var skill : Skill.values()) check(d.level(skill) == skill.max(), "missing " + skill);
            check(dug == 11 && d.built() == 11 && need.values().stream().allMatch(i -> i <= 0),
                    "missing machines or goods " + need);
            check(PRODUCTION_ONLY ? !d.learned(Talents.BURST) && charged==0 : d.learned(Talents.BURST) && charged>0,
                    "optional overdrive path");
            log("overdrive usage fees " + charged);
            log("PASS 8 stages, 11 lines, 3 ingots, compass and max skills, earned " + d.lifetime()
                    + ", spent " + spent + ", produced " + d.output() + " items");
            finished = true;
            return;
        }
        if (!PRODUCTION_ONLY && d.stage() >= BOOST_STAGE && d.timer()==0) {
            var quote=AbilityCost.of(Talents.BURST);
            // Extra output must pay for the entire fee. Keep one cycle in reserve.
            if (!d.learned(Talents.BURST) && d.dust()>=quote.unlock()+15L*quote.perSecond()
                    && (d.forecast(true)-d.forecast(false))>10L*quote.perSecond()) {
                Workshop.process(p,new WorkshopNet.Order(WorkshopNet.UNLOCK,Talents.BURST,d.receipt()));
                check(d.learned(Talents.BURST) && d.boost()==1,"overdrive purchase rejected");
                spent+=quote.unlock();
                return;
            }
            if (d.learned(Talents.BURST) && d.dust()>=15L*quote.perSecond()
                    && (d.forecast(true)-d.forecast(false))>10L*quote.perSecond()) {
                Workshop.process(p,new WorkshopNet.Order(WorkshopNet.TALENT,Talents.BURST,d.receipt()));
                check(d.boost()==4,"paid overdrive rejected");
                spent+=quote.perSecond();
                charged+=quote.perSecond();
                renewAt=elapsed+21;
                return;
            }
        }
        Enum<?> step = PLAN.get(order);
        Price price = step instanceof Line line ? line.price : step instanceof Forge f ? f.price
                : ((Skill) step).price(d.level((Skill) step));
        if (elapsed % 6000 == 0) log("waiting " + step + " dust " + d.dust() + "/" + price.dust() + " need " + need);
        if (!Workshop.affordable(p, price)) return;
        if (step instanceof Line line) {
            Workshop.process(p, new WorkshopNet.Order(WorkshopNet.BUILD, line.ordinal(), 0));
            place(p, line);
        } else if (step instanceof Forge recipe) {
            int before = p.getInventory().countItem(Relics.product(recipe));
            Workshop.process(p, new WorkshopNet.Order(WorkshopNet.FORGE, recipe.ordinal(), 0));
            int after = p.getInventory().countItem(Relics.product(recipe));
            check(after == before + recipe.amount, "craft rejected " + recipe);
        } else if (step instanceof Skill skill) {
            int old = d.level(skill);
            Workshop.process(p, new WorkshopNet.Order(WorkshopNet.UPGRADE, skill.ordinal(), old));
            check(d.level(skill) == old + 1, "upgrade rejected " + skill);
        }
        spent += price.dust();
        ++order;
        log(order + " " + step + " stage " + d.stage() + " balance " + d.dust());
    }

    private static void dig(ServerPlayer p, Progress d) {
        if (target == null) {
            check(dug < 11, "eleven full blocks should suffice");
            target = dug == 10 ? origin.offset(0, -1, -1) : origin.offset(-2 + dug/5, -1, dug%5 - 2);
            var state = p.level().getBlockState(target);
            check(SoilBlock.canShave(state), "expected dirt");
            p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atBottomCenterOf(target.above()));
            mine(p, START_DESTROY_BLOCK);
            remaining = soilTicks(d.stage());
            log("dig " + target + " in " + remaining + "t");
        } else if (--remaining <= 0) {
            check(p.level().getBlockState(target).isAir(), "block not mined " + target + " dust " + d.dust());
            ++dug;
            target = null;
        }
    }

    private static void mine(ServerPlayer p, Action action) {
        p.gameMode.handleBlockBreakAction(target, action, Direction.UP, p.level().getMaxBuildHeight(), elapsed);
    }

    private static void place(ServerPlayer p, Line line) {
        var inv = p.getInventory();
        int slot = inv.findSlotMatchingItem(new ItemStack(Machines.block(line)));
        check(slot >= 0, "not delivered " + line);
        inv.pickSlot(slot);
        var pos = sites.get(machines.size());
        interact(p, pos.below(), true);
        check(p.level().getBlockEntity(pos) instanceof MillEntity m && m.line == line, "not placed " + line);
        check(p.getMainHandItem().isEmpty(), "not consumed " + line);
        machines.put(line, (MillEntity) p.level().getBlockEntity(pos));
    }

    private static boolean collect(ServerPlayer p) {
        for (var entry : machines.entrySet()) {
            var line = entry.getKey();
            var m = entry.getValue();
            int held = p.getInventory().countItem(Workshop.product(line));
            // Keep one stack available. Resume production when crafting uses some of it.
            boolean enough = need.get(line) <= 0 || held >= 64;
            if (PRODUCTION_ONLY ? m.mode() != Mode.PRODUCE : m.refining() != enough) {
                interact(p, m.getBlockPos(), true);
                return true;
            }
            if (enough) continue;
            if (m.stored() > 0) {
                var inv = p.getInventory();
                int before = inv.countItem(Workshop.product(line));
                if (PRODUCTION_ONLY) {
                    // A right click empties the entire buffer (up to 8 stacks).
                    // Pull just the needed amount through the real hopper port.
                    int amount = Math.min(64 - held, need.get(line));
                    var extracted = m.outputPort().extractItem(0, amount, false);
                    check(!extracted.isEmpty() && inv.add(extracted) && extracted.isEmpty(), "no port space " + line);
                } else interact(p, m.getBlockPos(), false);
                int n = inv.countItem(Workshop.product(line)) - before;
                check(n > 0, "no delivery " + line);
                need.merge(line, -n, Integer::sum);
                return true;
            }
        }
        return false;
    }

    private static void interact(ServerPlayer p, BlockPos pos, boolean sneak) {
        check(p.canInteractWithBlock(pos, 0), "out of reach " + pos);
        if (p.level().getBlockEntity(pos) instanceof MillEntity && !p.getMainHandItem().isEmpty()) {
            int empty = p.getInventory().getFreeSlot();
            check(empty >= 0, "no free slot");
            p.getInventory().pickSlot(empty);
        }
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(pos.above()), Direction.UP, pos, false);
        p.setShiftKeyDown(sneak);
        try {
            p.gameMode.useItemOn(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        } finally {
            p.setShiftKeyDown(false);
        }
    }

    private SurvivalRun() {}
}
