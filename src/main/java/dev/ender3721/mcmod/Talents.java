package dev.ender3721.mcmod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.EffectCure;

/** Timed server grants. Nothing here changes the player's game mode or the world's rules. */
public final class Talents {
    public static final int TEMPER = 0, NIGHT = 1, FIRE = 2, FLIGHT = 3, SURFACE = 4, FOOD = 5, HOME = 6,
            BLINK = 7, BURST = 8, COUNT = 9;
    public static final int FLIGHT_TIME = 12 * 20, FLIGHT_CD = 33 * 20, SURFACE_CD = 30 * 20, HOME_CD = 90 * 20;
    private static final int DURATION = 360;
    private static final EffectCure WORKSHOP = EffectCure.get("mcmod:ability");
    private static final int[] UPKEEP_ORDER = {FIRE, FLIGHT, NIGHT, BURST};

    public static int stage(int ability) {
        return AbilityCost.valid(ability) ? AbilityCost.of(ability).stage() : Integer.MAX_VALUE;
    }

    static boolean use(ServerPlayer player, Progress data, int ability) {
        if (!Gathering.benefits(player) || !data.ready(ability)) return false;
        int cost = data.useCost(ability);
        switch (ability) {
            case BLINK -> {
                if (!Combat.blink(player, data)) return false;
            }
            case BURST -> {
                boolean on = !data.running(BURST);
                data.setBoost(on);
                player.playNotifySound(on ? SoundEvents.BEACON_ACTIVATE : SoundEvents.BEACON_DEACTIVATE,
                        SoundSource.PLAYERS, .7F, 1.25F);
                if (on) player.serverLevel().sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1,
                        player.getZ(), 36, .6, .7, .6, .06);
            }
            case NIGHT -> {
                data.night = !data.night;
                effect(player, MobEffects.NIGHT_VISION, data.night);
            }
            case FIRE -> {
                data.fireproof = !data.fireproof;
                effect(player, MobEffects.FIRE_RESISTANCE, data.fireproof);
            }
            case HOME -> {
                if (data.homeCooldown != 0 || !canMove(player) || !home(player, data)) return false;
                data.homeCooldown = data.recovery(HOME);
                data.stopDigging();
            }
            case SURFACE -> {
                if (data.surfaceCooldown != 0 || !canMove(player) || !returnUp(player)) return false;
                data.surfaceCooldown = data.recovery(SURFACE);
                data.stopDigging();
            }
            case FLIGHT -> {
                if (player.isCreative()) return false;
                if (data.flightTicks > 0) {
                    endFlight(player, data);
                } else {
                    var a = player.getAbilities();
                    if (data.flightCooldown > 0 || !canMove(player) || player.isFallFlying()
                            || player.mayFly() || a.flying || player.isSwimming()) return false;
                    if (player.onGround()) {
                        // LocalPlayer immediately folds its wings on ground contact. Put both
                        // sides above the floor before sending the flying flag.
                        var world = player.serverLevel();
                        if (!world.noCollision(player,player.getBoundingBox().expandTowards(0,.38,0))) return false;
                        player.teleportTo(player.getX(),player.getY()+.36,player.getZ());
                    }
                    data.flightTicks = data.tuning.duration(FLIGHT);
                    data.flightCooldown = data.recovery(FLIGHT);
                    a.mayfly = a.flying = true;
                    player.setOnGround(false);
                    player.resetFallDistance();
                    player.setDeltaMovement(0, .18, 0);
                    player.hurtMarked = true;
                    player.onUpdateAbilities();
                }
            }
            default -> { return false; }
        }
        data.payUse(ability, cost);
        data.changed();
        if (ability != BURST && ability != BLINK)
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, .65F, 1.4F);
        return true;
    }

    private static boolean canMove(ServerPlayer player) {
        return !player.isSleeping() && !player.isPassenger() && !player.isChangingDimension() && !player.isSpectator();
    }

    private static boolean home(ServerPlayer player, Progress data) {
        // The vanilla respawn resolution handles beds, valid charged anchors,
        // forced spawnpoints and the world spawn fallback. No anchor charge is spent.
        var target = player.findRespawnPositionAndUseSpawnBlock(true,
                net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING);
        var level = target.newLevel();
        Vec3 goal = target.pos();
        var at = BlockPos.containing(goal);
        if (!level.getWorldBorder().isWithinBounds(at) || level.isOutsideBuildHeight(at.above())) return false;
        var bounds = player.getBoundingBox().move(goal.subtract(player.position()));
        if (!level.noCollision(bounds) || !level.getBlockState(at).getFluidState().isEmpty()
                || !level.getBlockState(at.above()).getFluidState().isEmpty()) return false;
        if (data.flightTicks > 0) endFlight(player, data);
        player.teleportTo(level,goal.x,goal.y,goal.z,target.yRot(),0);
        if (player.serverLevel()!=level || player.distanceToSqr(goal) > 1) return false;
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
        level.sendParticles(ParticleTypes.REVERSE_PORTAL,goal.x,goal.y+1,goal.z,30,.38,.48,.38,.03);
        return true;
    }

    private static boolean returnUp(ServerPlayer player) {
        var world = player.serverLevel();
        if (world.dimension() != Level.OVERWORLD) return false;
        var from = player.blockPosition();
        if (world.canSeeSky(from)) return false;
        BlockPos best = null;
        int bestDist = 17;
        // Consult only already loaded columns. Never pierce a Nether ceiling,
        // force-load terrain or drop a player in water, a cactus or a low ceiling.
        for (int dx = -4; dx <= 4; ++dx) for (int dz = -4; dz <= 4; ++dz) {
            int distance = dx * dx + dz * dz;
            if (distance >= bestDist) continue;
            var column = from.offset(dx, 0, dz);
            if (!world.hasChunkAt(column)) continue;
            var at = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            if (at.getY() <= player.getY() || !world.canSeeSky(at) || !Combat.safe(world, at)) continue;
            best = at;
            bestDist = distance;
        }
        if (best == null) return false;
        var goal = Vec3.atBottomCenterOf(best);
        world.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1, player.getZ(), 24, .3, .4, .3, .05);
        player.teleportTo(goal.x, goal.y, goal.z);
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
        world.sendParticles(ParticleTypes.END_ROD, goal.x, goal.y + 1, goal.z, 24, .3, .4, .3, .05);
        return true;
    }

    // A private cure marks only our own effect. Never remove a potion or beacon buff.
    private static void effect(ServerPlayer player, Holder<MobEffect> type, boolean enabled) {
        var current = player.getEffect(type);
        if (current != null && (!current.getCures().contains(WORKSHOP) || !current.isAmbient()
                || current.isVisible() || current.showIcon() || current.getAmplifier() != 0
                || current.isInfiniteDuration() || current.getDuration() > DURATION)) return;
        if (!enabled) {
            if (current != null) player.removeEffect(type);
            return;
        }
        if (current == null || current.getDuration() < 260) {
            var next = new MobEffectInstance(type, DURATION, 0, true, false, false);
            next.getCures().add(WORKSHOP);
            player.addEffect(next);
        }
        if (type == MobEffects.FIRE_RESISTANCE) player.clearFire();
    }

    static void endFlight(ServerPlayer player, Progress data) {
        if (data.flightTicks <= 0) return;
        data.flightTicks = 0;
        data.flightPaused = false;
        data.changed();
        var a = player.getAbilities();
        if (player.isCreative() || player.isSpectator() || !a.mayfly) return;
        a.flying = a.mayfly = false;
        player.onUpdateAbilities();
        player.resetFallDistance();
        if (player.isAlive() && !player.onGround() && !player.hasEffect(MobEffects.SLOW_FALLING))
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 120, 0, false, false));
    }

    static void onLogin(ServerPlayer player, Progress data) {
        endFlight(player, data);
        if (!data.night) effect(player, MobEffects.NIGHT_VISION, false);
        if (!data.fireproof) effect(player, MobEffects.FIRE_RESISTANCE, false);
    }

    private static void stop(ServerPlayer player, Progress data, int id) {
        switch (id) {
            case NIGHT -> {
                data.night = false;
                effect(player, MobEffects.NIGHT_VISION, false);
            }
            case FIRE -> {
                data.fireproof = false;
                effect(player, MobEffects.FIRE_RESISTANCE, false);
            }
            case FLIGHT -> endFlight(player, data);
            case BURST -> data.setBoost(false);
        }
        data.changed();
    }

    static void tick(ServerPlayer player, Progress data) {
        // Prepay one second at a time. When due together, protect fire and
        // flight before convenience effects. Never draw on another wallet.
        boolean active = Gathering.benefits(player);
        // The game resets mayfly when leaving creative. Resume only a still
        // valid, previously paid flight, and never grant flight on login.
        if (data.flightTicks > 0) {
            if (!active) endFlight(player,data);
            else if (player.isCreative() && !data.flightPaused) {
                data.flightPaused=true;
                data.changed();
            } else if (data.flightPaused && !player.isCreative()) {
                data.flightPaused=false;
                data.changed();
                if (!canMove(player) || !data.learned(FLIGHT) || !data.eligible(FLIGHT)
                        || player.isFallFlying() || player.isSwimming()) endFlight(player,data);
                else {
                    var abilities=player.getAbilities();
                    abilities.mayfly=true;
                    abilities.flying=!player.onGround();
                    player.resetFallDistance();
                    player.onUpdateAbilities();
                }
            }
        }
        for (int id : UPKEEP_ORDER) {
            if (!data.running(id)) continue;
            if (!active) {
                stop(player, data, id);
            } else if (!data.maintain(id)) {
                stop(player, data, id);
                player.sendSystemMessage(Component.translatable("mcmod.talent.depleted",
                        Component.translatable("mcmod.talent." + id))
                        .withStyle(net.minecraft.ChatFormatting.GOLD));
            }
        }
        if (data.flightTicks == 0 && data.flightCooldown > 0 && --data.flightCooldown % 10 == 0) data.changed();
        if (data.homeCooldown > 0 && --data.homeCooldown % 20 == 0) data.changed();
        if (data.surfaceCooldown > 0 && --data.surfaceCooldown % 20 == 0) data.changed();
        if (data.flightTicks > 0 && !data.flightPaused) {
            if (data.flightTicks <= 1 || !canMove(player)
                    || !player.getAbilities().mayfly || data.stage() < stage(FLIGHT)) {
                endFlight(player, data);
            } else if (--data.flightTicks % 10 == 0) {
                data.changed();
                if (data.flightTicks == 60)
                    player.displayClientMessage(Component.translatable("mcmod.talent.landing"), true);
            }
        }
        if (player.tickCount % 10 == 0 && (data.night || data.fireproof)) {
            if (data.night) effect(player, MobEffects.NIGHT_VISION, true);
            if (data.fireproof) effect(player, MobEffects.FIRE_RESISTANCE, true);
        }
    }

    private Talents() {}
}
