package dev.ender3721.mcmod;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Flying melee dial or ranged broken dial. The shot is owned by the caster
 * so killing it or ending the wave cannot leave a stray projectile behind. */
public final class ClockEcho extends Monster {
    private static final EntityDataAccessor<Integer> RANK =
            SynchedEntityData.defineId(ClockEcho.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> AIM =
            SynchedEntityData.defineId(ClockEcho.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> SHOT =
            SynchedEntityData.defineId(ClockEcho.class, EntityDataSerializers.INT);
    public static final int WINDUP = 16;
    public static final float BOLT_SPEED = .68F;
    TrialMinion minion;
    private int wait;
    private Vec3 firingPoint;
    private double lane;

    ClockEcho(EntityType<? extends ClockEcho> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setNoGravity(true);
        noPhysics = true;
        xpReward = 0;
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(RANK, 1);
        b.define(AIM, new Vector3f());
        b.define(SHOT, 0);
    }

    void bind(TrialMinion member, int slot) {
        minion = member;
        entityData.set(RANK, member.rank());
        var player = member.challenger();
        lane = Math.atan2(getZ() - player.getZ(), getX() - player.getX());
        wait = 12 + slot * 3;
    }

    public int rank() { return entityData.get(RANK); }
    public boolean ranged() { return getType() == Hunter.SHARD.get(); }
    public Vector3f aim() { return entityData.get(AIM); }
    public int shot() { return entityData.get(SHOT); }

    @Override public boolean isPushable() { return false; }
    @Override public void push(Entity e) {}
    @Override public boolean canUsePortal(boolean allowPassengers) { return false; }
    @Override public boolean canChangeDimensions(Level from, Level to) { return false; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override protected boolean shouldDropLoot() { return false; }

    @Override public boolean hurt(DamageSource source, float amount) {
        return source.getEntity() instanceof ServerPlayer p
                && TrialMinion.fighting(this,p) && super.hurt(source, amount);
    }

    @Override public void die(DamageSource source) {
        super.die(source);
        if (minion != null) minion.defeated(source);
    }

    @Override public void aiStep() {
        super.aiStep();
        setDeltaMovement(Vec3.ZERO);
        if (!(level() instanceof ServerLevel world) || !isAlive()) return;
        var plot = minion == null ? null : minion.arena();
        if (plot == null) {
            discard();
            return;
        }
        var p = minion.challenger();
        if (shot() != 0) {
            setPos(firingPoint);
            shoot(world, p);
            return;
        }
        double orbit = lane + .009 * tickCount;
        double targetY = p.getY() + .58 + .13 * Math.sin(.1 * tickCount + lane);
        // Dip into sword reach after firing. Don't kite a challenger into a wall.
        double radius = ranged() && wait <= 19 && hasLineOfSight(p) ? 6.25 : 1.54;
        double x = Math.clamp(p.getX() + Math.cos(orbit) * radius, plot.x + .5, plot.x + DomainPlots.SIZE - .5);
        double z = Math.clamp(p.getZ() + Math.sin(orbit) * radius, plot.z + .5, plot.z + DomainPlots.SIZE - .5);
        Vec3 delta = new Vec3(x, targetY, z).subtract(position());
        double step = TrialWaves.speed(rank());
        setPos(position().add(delta.lengthSqr() <= step * step ? delta : delta.normalize().scale(step)));
        if (wait > 0) wait--;
        if (ranged()) {
            if (wait == 0 && distanceToSqr(p) < 12 * 12 && hasLineOfSight(p)) {
                var deltaAim = p.getBoundingBox().getCenter().subtract(position().add(0,.55,0));
                if (deltaAim.lengthSqr() < .01) return;
                firingPoint = position();
                entityData.set(AIM, deltaAim.toVector3f());
                entityData.set(SHOT, -WINDUP);
                playSound(SoundEvents.AMETHYST_BLOCK_RESONATE,.75F,1.7F);
            }
        } else if (wait == 0 && distanceToSqr(p) < 2.15 * 2.15 && hasLineOfSight(p)) {
            wait = 38 - rank();
            p.hurt(damageSources().mobAttack(this), (float)getAttributeValue(Attributes.ATTACK_DAMAGE));
        }
    }

    // Negative ticks mark the locked sight line. Positive ticks advance a
    // swept segment along that same line, stopped by solid blocks or the owner.
    private void shoot(ServerLevel world, ServerPlayer p) {
        int tick = shot();
        if (tick < 0) {
            if (tick == -1) playSound(SoundEvents.AMETHYST_CLUSTER_BREAK,.9F,1.35F);
            entityData.set(SHOT, tick == -1 ? 1 : tick + 1);
            return;
        }
        var step = new Vec3(aim()).normalize().scale(BOLT_SPEED);
        var from = position().add(0,.55,0).add(step.scale(tick - 1));
        var hit = world.clip(new ClipContext(from,from.add(step),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this));
        var target = p.getBoundingBox().inflate(.1);
        boolean struck = target.contains(from) || target.clip(from,hit.getLocation()).isPresent();
        if (struck || hit.getType() != HitResult.Type.MISS || tick >= 22) {
            entityData.set(SHOT, 0);
            wait = 55 - rank();
            if (struck) p.hurt(damageSources().mobAttack(this), (float)getAttributeValue(Attributes.ATTACK_DAMAGE));
        } else entityData.set(SHOT, tick + 1);
    }
}
