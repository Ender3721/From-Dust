package dev.ender3721.mcmod;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;

/** A wave slot belongs to exactly one clock, including when two waves overlap. */
record TrialMinion(Monster mob, FinalBoss clock, ServerPlayer challenger, int wave) {
    static TrialMinion of(Entity entity) {
        return entity instanceof ClockEcho echo ? echo.minion
                : entity instanceof TrialHunter hunter ? hunter.minion : null;
    }

    static boolean fighting(Entity entity, ServerPlayer player) {
        var member = of(entity);
        return member != null && member.fighting(player);
    }

    int rank() { return TrialWaves.rank(clock.phase(), wave); }

    void spawn(Vec3 point) {
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(TrialWaves.health(rank()));
        mob.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(TrialWaves.damage(rank()));
        mob.setHealth(mob.getMaxHealth());
        mob.moveTo(point.x, point.y, point.z, 0, 0);
    }

    boolean fighting(ServerPlayer p) {
        if (p != challenger || !clock.isAlive() || !clock.resting() || !clock.ownedBy(p)
                || p.level() != mob.level() || p.level() != clock.level() || !p.isAlive()
                || p.level().dimension() != Domain.KEY || !Gathering.active(p)) return false;
        var d = Progress.of(p);
        return d.bossId() == clock.getId() && d.phase() == clock.phase() && d.restTicks() > 0;
    }

    DomainPlots.Plot arena() {
        if (!fighting(challenger)) return null;
        var plot = DomainPlots.get(challenger.serverLevel()).plot(challenger.getUUID());
        return plot != null && plot.contains(challenger.blockPosition()) ? plot : null;
    }

    void defeated(DamageSource source) {
        if (!mob.isDeadOrDying() || source.getEntity() != challenger || !fighting(challenger)) return;
        challenger.serverLevel().sendParticles(ParticleTypes.END_ROD, mob.getX(), mob.getY() + .5, mob.getZ(),
                12, .22, .25, .22, .055);
        clock.echoDefeated(challenger, this);
    }
}
