package dev.ender3721.mcmod;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import java.util.UUID;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** A player-hunting construct. No door-breaking, explosives, summoning or village targets. */
public class Hunter extends Monster {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, McMod.ID);
    public static final DeferredHolder<EntityType<?>, EntityType<Hunter>> TYPE = TYPES.register("hunter", () ->
            EntityType.Builder.of(Hunter::new, MobCategory.MONSTER).sized(.62F, 1.96F)
                    .clientTrackingRange(9).build("mcmod:hunter"));
    public static final DeferredHolder<EntityType<?>, EntityType<DomainLord>> LORD = TYPES.register("domain_lord", () ->
            EntityType.Builder.of(DomainLord::new, MobCategory.MONSTER).sized(1.8F, 2.45F)
                    .fireImmune().noSave().clientTrackingRange(10).updateInterval(2).build("mcmod:domain_lord"));
    public static final DeferredHolder<EntityType<?>, EntityType<FinalBoss>> FINAL=TYPES.register("final_boss",()->
            EntityType.Builder.of(FinalBoss::new,MobCategory.MONSTER).sized(2.6F,3.4F)
                    .fireImmune().noSave().clientTrackingRange(10).updateInterval(1).build("mcmod:final_boss"));
    public static final DeferredHolder<EntityType<?>, EntityType<ClockEcho>> ECHO=TYPES.register("clock_echo",()->
            EntityType.Builder.of(ClockEcho::new,MobCategory.MONSTER).sized(.94F,1.1F)
                    .fireImmune().noSave().noSummon().clientTrackingRange(7).updateInterval(1).build("mcmod:clock_echo"));
    public static final DeferredHolder<EntityType<?>, EntityType<ClockEcho>> SHARD=TYPES.register("clock_shard",()->
            EntityType.Builder.of(ClockEcho::new,MobCategory.MONSTER).sized(.94F,1.1F)
                    .fireImmune().noSave().noSummon().clientTrackingRange(7).updateInterval(1).build("mcmod:clock_shard"));
    public static final DeferredHolder<EntityType<?>, EntityType<TrialHunter>> TRIAL_HUNTER=TYPES.register("trial_hunter",()->
            EntityType.Builder.of(TrialHunter::new,MobCategory.MONSTER).sized(.62F,1.96F)
                    .fireImmune().noSave().noSummon().clientTrackingRange(7).build("mcmod:trial_hunter"));
    private static final EntityDataAccessor<Integer> RANK =
            SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> CHARGING =
            SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> QUARRY =
            SynchedEntityData.defineId(Hunter.class, EntityDataSerializers.INT);
    private UUID quarry;
    private int retarget;
    private int recovery = 65;
    private int windup;
    private Vec3 marked;

    static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener(Hunter::attributes);
        bus.addListener(Hunter::placements);
    }
    private static void attributes(EntityAttributeCreationEvent e) {
        var echo=Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH,6)
                .add(Attributes.ATTACK_DAMAGE,2).add(Attributes.KNOCKBACK_RESISTANCE,.8).build();
        e.put(ECHO.get(),echo);
        e.put(SHARD.get(),echo);
        e.put(FINAL.get(),Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH,1000)
                .add(Attributes.ATTACK_DAMAGE,24).add(Attributes.FOLLOW_RANGE,80)
                .add(Attributes.KNOCKBACK_RESISTANCE,1).build());
        e.put(LORD.get(), Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH,720).add(Attributes.ATTACK_DAMAGE,18)
                .add(Attributes.FOLLOW_RANGE,80).add(Attributes.KNOCKBACK_RESISTANCE,1).build());
        var hunter=Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 22).add(Attributes.ATTACK_DAMAGE, 4)
                .add(Attributes.MOVEMENT_SPEED, .245).add(Attributes.FOLLOW_RANGE, 36)
                .add(Attributes.KNOCKBACK_RESISTANCE, .16).build();
        e.put(TYPE.get(),hunter);
        e.put(TRIAL_HUNTER.get(),hunter);
    }
    private static void placements(RegisterSpawnPlacementsEvent e) {
        e.register(TYPE.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (type, level, reason, pos, random) -> level instanceof ServerLevel server
                        && Monster.checkMonsterSpawnRules(type, level, reason, pos, random)
                        && Hunts.nearbyPower(server, pos) > 0, RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    Hunter(EntityType<? extends Hunter> type, Level level) {
        super(type, level);
        xpReward = 9;
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(RANK, 1);
        builder.define(CHARGING, false);
        builder.define(QUARRY, -1);
    }
    public int rank() { return entityData.get(RANK); }
    public boolean charging() { return entityData.get(CHARGING); }
    void rank(int value) { entityData.set(RANK, Math.max(value, 1)); }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.08, false));
        goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, .85));
        goalSelector.addGoal(4, new LookAtPlayerGoal(this, Player.class, 12));
        goalSelector.addGoal(5, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("hunterRank", rank());
        if (quarry != null) tag.putUUID("quarry",quarry);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        rank(tag.getInt("hunterRank"));
        quarry = tag.hasUUID("quarry") ? tag.getUUID("quarry") : null;
        if (quarry != null) setPersistenceRequired();
    }
    @Override protected SoundEvent getAmbientSound() { return SoundEvents.AMETHYST_BLOCK_CHIME; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.AMETHYST_CLUSTER_BREAK; }

    public boolean pursuing(Player player) { return entityData.get(QUARRY) == player.getId(); }

    UUID quarry() { return quarry; }
    boolean reservedForAnother(Player player) { return quarry != null && !player.getUUID().equals(quarry); }

    void pursue(ServerPlayer player) {
        quarry = player.getUUID();
        setPersistenceRequired();
        entityData.set(QUARRY, player.getId());
        setTarget(player);
        getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(56);
    }

    void signal(ServerLevel world) {
        addEffect(new MobEffectInstance(MobEffects.GLOWING, 360, 0, false, false));
        world.sendParticles(ParticleTypes.REVERSE_PORTAL, getX(),getY()+1,getZ(), 30,.5,.7,.5,.1);
        playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.4F, 1.2F);
        resetFallDistance();
    }

    void resetForJump() {
        marked = null;
        windup = 0;
        recovery = 50;
        entityData.set(CHARGING, false);
        setDeltaMovement(Vec3.ZERO);
        resetFallDistance();
    }

    private void follow(ServerLevel world) {
        if (++retarget < 10) return;
        retarget = 0;
        if (!(world.getPlayerByUUID(quarry) instanceof ServerPlayer player)
                || Progress.of(player).pursuits.find(getUUID()) == null) {
            discard();
            return;
        }
        if (!Gathering.active(player)) { setTarget(null); return; }
        if (getTarget() != player || !pursuing(player)) pursue(player);
        if (!charging() && distanceToSqr(player) > 4 && (getNavigation().isDone() || tickCount % 40 == 0))
            getNavigation().moveTo(player,1.22);
    }

    @Override public void aiStep() {
        super.aiStep();
        if (!(level() instanceof ServerLevel world) || !isAlive()) return;
        if (quarry != null) follow(world);
        if (rank() < 3 || !isAlive()) return;
        if (!(getTarget() instanceof Player target) || !Gathering.active(target) || !hasLineOfSight(target)) {
            windup = 0;
            if (charging()) entityData.set(CHARGING, false);
            return;
        }
        if (recovery > 0) { recovery--; return; }
        if (windup == 0) {
            if (distanceToSqr(target) > 100) return;
            marked = target.position();
            windup = 32;
            entityData.set(CHARGING, true);
            playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, .9F, .75F);
        }
        getNavigation().stop();
        if (--windup % 4 == 0) {
            for (int i = 0; i < 12; i++) {
                double a = Math.PI * i / 6 + windup * .02;
                world.sendParticles(ParticleTypes.WITCH, marked.x + 1.7 * Math.cos(a), marked.y + .12,
                        marked.z + 1.7 * Math.sin(a), 1, 0, .04, 0, 0);
            }
        }
        if (windup == 0) {
            entityData.set(CHARGING, false);
            recovery = rank() >= 7 ? 115 : 170;
            world.sendParticles(ParticleTypes.ELECTRIC_SPARK, marked.x, marked.y + .65, marked.z,
                    30, .9, .5, .9, .04);
            playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, .9F, .55F);
            if (target.position().distanceToSqr(marked) < 1.7 * 1.7 && distanceToSqr(target) < 144) {
                target.hurt(damageSources().mobAttack(this), (float) getAttributeValue(Attributes.ATTACK_DAMAGE));
            }
            if (rank() >= 7 && onGround()) {
                var jump = marked.subtract(position()).multiply(1, 0, 1).normalize().scale(.75);
                setDeltaMovement(jump.x, .32, jump.z);
                hasImpulse = true;
            }
        }
    }
}
