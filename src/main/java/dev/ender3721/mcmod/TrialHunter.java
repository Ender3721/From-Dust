package dev.ender3721.mcmod;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.level.Level;

/** Use the normal hunter's chase, charge and leap without registering a persistent pursuit. */
public final class TrialHunter extends Hunter {
    TrialMinion minion;

    TrialHunter(EntityType<? extends TrialHunter> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 0;
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.08, true));
    }

    void bind(TrialMinion member) {
        minion = member;
        rank(member.rank());
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.22 + .012 * rank());
        setTarget(member.challenger());
    }

    @Override public boolean canUsePortal(boolean allowPassengers) { return false; }
    @Override public boolean canChangeDimensions(Level from, Level to) { return false; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override protected boolean shouldDropLoot() { return false; }

    @Override public boolean hurt(DamageSource source, float amount) {
        return source.getEntity() instanceof ServerPlayer p && TrialMinion.fighting(this, p) && super.hurt(source, amount);
    }

    @Override public void die(DamageSource source) {
        super.die(source);
        if (minion != null) minion.defeated(source);
    }

    @Override public void aiStep() {
        if (!level().isClientSide && isAlive()) {
            var plot = minion == null ? null : minion.arena();
            if (plot == null) { discard(); return; }
            var owner = minion.challenger();
            if (getTarget() != owner) setTarget(owner);
            if (!plot.contains(blockPosition()) || getY() < DomainPlots.FLOOR) {
                var landing = plot.safeLanding(owner.serverLevel());
                if (landing == null) { discard(); return; }
                resetForJump();
                moveTo(landing, 0, 0);
            }
        }
        super.aiStep();
    }
}
