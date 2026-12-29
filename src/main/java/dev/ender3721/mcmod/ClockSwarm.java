package dev.ender3721.mcmod;

import java.util.ArrayList;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static dev.ender3721.mcmod.FinalTrial.message;

/** Lives with a single boss. Never search another plot or count a despawn as a kill. */
final class ClockSwarm {
    private final ArrayList<TrialMinion> alive = new ArrayList<>();
    private int wave, remaining;

    void clear() {
        for (var member : alive) if (!member.mob().isRemoved()) member.mob().discard();
        alive.clear();
        wave = remaining = 0;
    }

    void tick(FinalBoss clock, ServerPlayer p, Progress d) {
        int due = TrialWaves.spawnAt(d.phase, d.restTicks);
        int toNext = TrialWaves.untilNext(d.phase, d.restTicks);
        if (toNext == 60 && TrialWaves.current(d.phase, d.restTicks) < TrialWaves.COUNT) {
            p.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.HOSTILE, .7F, .85F);
            p.displayClientMessage(message("incoming", wave + 1).withStyle(ChatFormatting.GOLD), true);
        }
        if (due > wave) {
            wave = due;
            remaining = 0;
            var plot = DomainPlots.get(p.serverLevel()).plot(p.getUUID());
            if (plot == null || !plot.contains(p.blockPosition())) return;
            int size = TrialWaves.size(wave);
            for (int slot = 0; slot < size; slot++) {
                var role = TrialWaves.role(wave, slot);
                Monster mob = switch (role) {
                    case ECHO -> Hunter.ECHO.get().create(p.serverLevel());
                    case HUNTER -> Hunter.TRIAL_HUNTER.get().create(p.serverLevel());
                    case SHARD -> Hunter.SHARD.get().create(p.serverLevel());
                };
                if (mob == null) continue;
                var pos = spot(p, clock, plot, mob, slot, size);
                // A fully built-up factory may have no safe ground for a hunter.
                if (pos == null && mob instanceof TrialHunter) {
                    mob = Hunter.ECHO.get().create(p.serverLevel());
                    if (mob == null) continue;
                    pos = spot(p, clock, plot, mob, slot, size);
                }
                if (pos == null) continue;
                var member = new TrialMinion(mob, clock, p, wave);
                member.spawn(pos);
                if (mob instanceof TrialHunter hunter) hunter.bind(member);
                else ((ClockEcho)mob).bind(member, slot);
                if (!p.serverLevel().addFreshEntity(mob) || mob.isRemoved()) continue;
                alive.add(member);
                remaining++;
                p.serverLevel().sendParticles(ParticleTypes.REVERSE_PORTAL, pos.x, pos.y + .5, pos.z,
                        24, .45, .38, .45, .075);
            }
            p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, .95F, .9F + wave * .18F);
            var hint = TrialWaves.wakeOnClear(d.phase, wave) ? message("wave.final")
                    : message("wave", wave, TrialWaves.fastWindow(d.phase) / 20, TrialWaves.bonus(d.phase) / 20);
            p.displayClientMessage(hint.withStyle(ChatFormatting.LIGHT_PURPLE), true);
        }
        if (d.restTicks % 20 == 0) {
            alive.removeIf(e -> !e.mob().isAlive());
            d.echoes = alive.size();
        }
    }

    void defeated(ServerPlayer p, TrialMinion echo) {
        if (!alive.remove(echo)) return;
        var d = Progress.of(p);
        d.echoes = alive.size();
        d.changed();
        FinalTrial.supply(p, d.phase == 2 ? 3 : (echo.wave() + 1) / 2, 3, echo.wave() == 1);
        // Only kills from this wave count. A failed spawn must not leave a phantom target.
        if (echo.wave() != wave || --remaining != 0) return;
        int saved = TrialWaves.saved(d.phase, d.restTicks, wave);
        if (saved == 0) return;
        d.restTicks -= saved;
        if (d.restTicks == 0) {
            p.displayClientMessage(message("wave.cleared").withStyle(ChatFormatting.GOLD), true);
            return;
        }
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, .52F, 1.6F);
        p.displayClientMessage(message(wave == TrialWaves.COUNT ? "fast.last" : "fast",
                saved / 20).withStyle(ChatFormatting.AQUA), true);
    }

    // Fan out towards the owner's view, at least six blocks away. Near edges
    // rotate the fan or fly higher, never spawn inside machinery or the clock.
    private Vec3 spot(ServerPlayer p, FinalBoss clock, DomainPlots.Plot plot, Monster mob, int slot, int count) {
        var world = p.serverLevel();
        double facing = Math.toRadians(p.getYRot() + 90) + (slot - (count - 1) / 2.0) * .52;
        Vec3 fallback = null;
        boolean ground = mob instanceof TrialHunter;
        double[] heights = ground ? new double[]{0, -1, 1, -2, 2, -3, 3} : new double[]{.65, 1.72, 3.5, 6, 10, 16, 24};
        for (double y : heights) {
            for (int i = 0; i < 24; i++) {
                double angle = facing + ((i & 1) == 0 ? i : -i - 1) * Math.PI / 24;
                double radius = 6.75 + (i % 3) * .82;
                var sample = p.position().add(radius * Math.cos(angle), y, radius * Math.sin(angle));
                var point = ground ? Vec3.atBottomCenterOf(BlockPos.containing(sample)) : sample;
                var box = mob.getBoundingBox().move(point.subtract(mob.position()));
                if (box.minX < plot.x || box.minZ < plot.z || box.maxX > plot.x + DomainPlots.SIZE
                        || box.maxZ > plot.z + DomainPlots.SIZE || box.maxY >= world.getMaxBuildHeight()
                        || ground && !Combat.safe(world,BlockPos.containing(point))
                        || box.intersects(clock.getBoundingBox()) || !world.noCollision(mob, box)
                        || world.containsAnyLiquid(box) || alive.stream().anyMatch(e -> e.mob().distanceToSqr(point) < 1.6)) continue;
                var ray = world.clip(new ClipContext(p.getEyePosition(), point.add(0, .5, 0),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
                if (ray.getType() == HitResult.Type.MISS) return point;
                if (fallback == null) fallback = point;
            }
        }
        return fallback;
    }
}
