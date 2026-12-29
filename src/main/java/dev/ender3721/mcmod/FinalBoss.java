package dev.ender3721.mcmod;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import static dev.ender3721.mcmod.FinalTrial.message;

/** Each clock fights its summoner only. The telegraphs and the damage test
 * use the exact same fixed center. Only the awake second body can displace the owner's mills. */
public final class FinalBoss extends Monster {
    private static final EntityDataAccessor<Integer> STAGE=SynchedEntityData.defineId(FinalBoss.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SPELL=SynchedEntityData.defineId(FinalBoss.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> COUNT=SynchedEntityData.defineId(FinalBoss.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> LOCK=SynchedEntityData.defineId(FinalBoss.class,EntityDataSerializers.VECTOR3);
    static final ResourceKey<DamageType> STRIKE = ResourceKey.create(Registries.DAMAGE_TYPE,McMod.id("clock_strike"));
    private int lastCast;
    int lastCast() { return lastCast; }
    public static final int CROSS=1, RING=2, PULSE=3, STAR=4;
    public static final float REACH=14, INNER=2.5F, OUTER=6.5F, PULSE_RADIUS=9;
    public static final double CROSS_WIDTH=1.35, STAR_WIDTH=.88;
    private static final int[] FIRST={CROSS,RING,PULSE};
    private static final int[] LAST={STAR,PULSE,RING,CROSS,STAR,RING};
    private final ServerBossEvent bar=new ServerBossEvent(message("title"),BossEvent.BossBarColor.PURPLE,
            BossEvent.BossBarOverlay.NOTCHED_10);
    private final ClockSwarm swarm = new ClockSwarm();
    private UUID owner;
    private int delay,sequence,charge,contact;
    private Vec3 rushTarget;

    FinalBoss(EntityType<? extends FinalBoss> type,Level world) {
        super(type,world);
        setPersistenceRequired();
        setNoGravity(true);
        noPhysics=true;
        xpReward=0;
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(STAGE,-1);
        b.define(SPELL,0);
        b.define(COUNT,0);
        b.define(LOCK,new Vector3f());
    }
    boolean ownedBy(ServerPlayer p) { return p.getUUID().equals(owner); }
    public int phase() { return Math.abs(entityData.get(STAGE)); }
    public boolean resting() { return entityData.get(STAGE)<0; }
    public int spell() { return entityData.get(SPELL); }
    public int count() { return entityData.get(COUNT); }
    public Vector3f mark() { return entityData.get(LOCK); }
    public int windup() { return phase()==1 ? 48 : (spell()==STAR?40:32); }
    @Override public boolean isPushable() { return false; }
    @Override public void push(Entity e) {}
    @Override public boolean canUsePortal(boolean allowPassengers) { return false; }
    @Override public boolean canChangeDimensions(Level from,Level to) { return false; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public void remove(RemovalReason reason) {
        swarm.clear();
        bar.removeAllPlayers();
        super.remove(reason);
    }
    boolean initialize(ServerPlayer player,DomainPlots.Plot plot,BlockPos landing) {
        owner=player.getUUID();
        var best=spawnPoint(player,plot,landing);
        if(best==null) return false;
        moveTo(best.x,best.y,best.z,180,0);
        setHealth(getMaxHealth());
        return true;
    }

    // Check the actual 2.6 × 3.4 body, not just a point. Never use an obstructed
    // fallback. Prefer a visible hover spot near the player's new landing.
    private Vec3 spawnPoint(ServerPlayer p,DomainPlots.Plot plot,BlockPos landing) {
        var world=p.serverLevel();
        var origin=Vec3.atBottomCenterOf(landing);
        Vec3 fallback=null;
        for(int dy:new int[]{4,2,0,7,10,14,20,28,40}) {
            for(int radius:new int[]{8,11,6,15,20}) for(int i=0;i<16;i++) {
                double angle=i*Math.PI/8;
                var sample=origin.add(radius*Math.sin(angle),dy,radius*Math.cos(angle));
                var box=getBoundingBox().move(sample.subtract(position()));
                if(box.minX<plot.x || box.minZ<plot.z || box.maxX>plot.x+DomainPlots.SIZE
                        || box.maxZ>plot.z+DomainPlots.SIZE || box.maxY>=world.getMaxBuildHeight()
                        || !world.noCollision(this,box) || world.containsAnyLiquid(box)) continue;
                var sight=world.clip(new net.minecraft.world.level.ClipContext(origin.add(0,1.62,0),sample.add(0,1.6,0),
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
                if(sight.getType()==net.minecraft.world.phys.HitResult.Type.MISS) return sample;
                if(fallback==null) fallback=sample;
            }
        }
        return fallback;
    }
    void rest(ServerPlayer p,Progress d) {
        swarm.clear();
        charge=sequence=0;
        rushTarget=null;
        delay=d.phase==1 ? 32:18;
        contact=20;
        entityData.set(STAGE,-d.phase);
        entityData.set(SPELL,0);
        entityData.set(COUNT,0);
        var plot=DomainPlots.get(p.serverLevel()).plot(owner);
        if (plot!=null && d.phase==2) {
            var best=spawnPoint(p,plot,p.blockPosition());
            if(best!=null) moveTo(best.x,best.y,best.z,180,0);
        }
        p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,position().add(0,1.6,0));
        setDeltaMovement(Vec3.ZERO);
        bar.addPlayer(p);
        bar.setColor(BossEvent.BossBarColor.PURPLE);
        bar.setProgress(getHealth()/getMaxHealth());
        announce(d);
        p.playNotifySound(SoundEvents.END_PORTAL_SPAWN,SoundSource.HOSTILE,.42F,d.phase==1?.85F:1.45F);
        p.serverLevel().sendParticles(ParticleTypes.REVERSE_PORTAL,getX(),getY()+1.7,getZ(),120,1.8,2,1.8,.18);
    }
    private void announce(Progress d) {
        int seconds=(d.restTicks+19)/20;
        int wave=TrialWaves.current(d.phase,d.restTicks);
        bar.setName(message("rest",d.phase==1?"I":"II",seconds/60,seconds%60<10?"0"+seconds%60:""+seconds%60,
                wave==0?message("grace"):message("progress",wave,d.echoes)));
    }
    void echoDefeated(ServerPlayer p,TrialMinion echo) {
        var d=Progress.of(p);
        int before=d.restTicks;
        swarm.defeated(p,echo);
        if (d.restTicks==0) {
            wake(p,d);
            return;
        }
        announce(d);
        if (before!=d.restTicks) WorkshopNet.sync(p,false);
    }

    private void wake(ServerPlayer p,Progress d) {
        swarm.clear();
        d.echoes=0;
        d.changed();
        entityData.set(STAGE,d.phase);
        hunting();
        p.playNotifySound(SoundEvents.WARDEN_ROAR,SoundSource.HOSTILE,.5F,1.5F);
        WorkshopNet.sync(p,false);
    }

    // Applied after all incoming damage multipliers, including tempering.
    float limitDamage(float amount) {
        if (resting()) return 0;
        float shield=phase()==1?4:6;
        float available=Math.max(0,getHealth()-(phase()==1?getMaxHealth()*.5F:0));
        return Math.min(available,Math.min(25,amount/shield));
    }
    @Override public boolean hurt(DamageSource source,float amount) {
        if (resting() || !(source.getEntity() instanceof ServerPlayer player) || source.getDirectEntity()!=player
                || !ownedBy(player) || Progress.of(player).bossId!=getId() || !Gathering.active(player)) return false;
        float before=getHealth();
        boolean hit=super.hurt(source,amount);
        if (hit && isAlive() && Math.ceil(before/100F)>Math.ceil(getHealth()/100F))
            FinalTrial.supply(player,3,2,false);
        if (hit && phase()==1 && getHealth()<=getMaxHealth()*.5F && isAlive()) {
            setHealth(getMaxHealth()*.5F);
            FinalTrial.round(player,this,2);
        }
        return hit;
    }
    @Override public void die(DamageSource source) {
        entityData.set(SPELL,0);
        super.die(source);
        if (!isDeadOrDying()) return;
        bar.removeAllPlayers();
        if (level() instanceof ServerLevel w && source.getEntity() instanceof ServerPlayer p && ownedBy(p)
                && !resting() && phase()==2) {
            w.sendParticles(ParticleTypes.TOTEM_OF_UNDYING,getX(),getY()+1.6,getZ(),220,1.6,1.6,1.6,.38);
            w.sendParticles(ParticleTypes.END_ROD,getX(),getY()+1.6,getZ(),160,.4,1,.4,.35);
            FinalTrial.victory(p,this);
        }
    }
    @Override public void aiStep() {
        super.aiStep();
        setDeltaMovement(Vec3.ZERO);
        if (!(level() instanceof ServerLevel world) || !isAlive()) return;
        if (owner==null || !(world.getPlayerByUUID(owner) instanceof ServerPlayer p)
                || Progress.of(p).bossId!=getId() || !Gathering.active(p)) { discard(); return; }
        var d=Progress.of(p);
        lookAt(p,35,30);
        bar.setProgress(getHealth()/getMaxHealth());
        if (d.restTicks>0) {
            if (--d.restTicks==0) {
                wake(p,d);
                return;
            }
            swarm.tick(this,p,d);
            if (d.restTicks%20==0) {
                d.changed();
                announce(d);
                if (d.restTicks<=100) p.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(),
                        SoundSource.HOSTILE,.7F,1.2F);
            }
            return;
        }
        if (phase()==2 && rushTarget!=null) {
            var before=position();
            var delta=rushTarget.subtract(before);
            boolean arrived=delta.lengthSqr()<=1.25*1.25;
            setPos(arrived ? rushTarget : before.add(delta.normalize().scale(1.25)));
            TrialReturns.contact(this,p,before);
            world.sendParticles(ParticleTypes.REVERSE_PORTAL,getX(),getY()+1.5,getZ(),24,.8,.85,.8,.1);
            if(arrived) {
                rushTarget=null;
                hunting();
            }
            return;
        }
        if (phase()==2) TrialReturns.contact(this,p,position());
        if (charge>0) {
            --charge;
            if (charge==20 && spell()==STAR)
                p.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(),SoundSource.HOSTILE,1F,1.9F);
            if (charge%2==0) entityData.set(COUNT,charge);
            if (charge==0) impact(world,p);
            return;
        }
        if (--delay<=0) {
            int[] spells=phase()==1?FIRST:LAST;
            int spell=spells[sequence++%spells.length];
            entityData.set(SPELL,spell);
            charge=windup();
            entityData.set(COUNT,charge);
            var center=spell==RING?position():p.position();
            entityData.set(LOCK,new Vector3f((float)center.x,(float)p.getY(),(float)center.z));
            bar.setColor(spell==RING?BossEvent.BossBarColor.BLUE:spell==PULSE?
                    BossEvent.BossBarColor.YELLOW:BossEvent.BossBarColor.RED);
            bar.setName(message("cast."+spell));
            p.playNotifySound(SoundEvents.BEACON_POWER_SELECT,SoundSource.HOSTILE,.8F,spell==RING?.7F:1.6F);
            return;
        }
        // A hovering core can follow its challenger around tall factories.
        // Move to the player's eye level and leave room for fist attacks.
        // Stand slightly lower in phase II to clip the upper face of mills
        // under a player running across a factory roof.
        double targetY=phase()==1?p.getY()+.12:Math.max(DomainPlots.FLOOR+1.02,p.getY()-.58);
        var direction=new Vec3(p.getX(),targetY,p.getZ()).subtract(position());
        double distance=direction.length();
        if (distance>2.45) {
            var next=position().add(direction.normalize().scale(Math.min(distance-2.45,
                    Math.max(phase()==1?.26:.38,distance*.066))));
            var start=position();
            setPos(next);
            if(phase()==2 && !resting()) TrialReturns.contact(this,p,start);
        }
        if (--contact<=0 && distance<3.02) {
            contact=phase()==1?32:22;
            p.hurt(damageSources().mobAttack(this),phase()==1?6:8);
        }
    }
    private void hunting() {
        bar.setColor(phase()==1?BossEvent.BossBarColor.PINK:BossEvent.BossBarColor.RED);
        bar.setName(message(phase()==1?"hunt.1":"hunt.2"));
    }
    static boolean hits(int spell,double dx,double dy,double dz) {
        double r=dx*dx+dz*dz;
        return switch (spell) {
            case CROSS -> Math.min(Math.abs(dx),Math.abs(dz))<CROSS_WIDTH && r<REACH*REACH;
            case RING -> r<INNER*INNER || r>OUTER*OUTER;
            case PULSE -> r<PULSE_RADIUS*PULSE_RADIUS && dy<.62;
            case STAR -> r<REACH*REACH && (Math.min(Math.abs(dx),Math.abs(dz))<STAR_WIDTH ||
                    Math.min(Math.abs(dx+dz),Math.abs(dx-dz))<STAR_WIDTH*Math.sqrt(2));
            default -> false;
        };
    }
    public boolean threatened(net.minecraft.world.entity.player.Player p) {
        var c=mark();
        return hits(spell(),p.getX()-c.x,p.getY()-c.y,p.getZ()-c.z);
    }
    private void impact(ServerLevel w,ServerPlayer p) {
        int spell=spell();
        var pos=mark();
        boolean hit=threatened(p);
        entityData.set(SPELL,0);
        delay=phase()==1 ? 46:28;
        hunting();
        w.sendParticles(spell==RING?ParticleTypes.SOUL_FIRE_FLAME:spell==PULSE?ParticleTypes.END_ROD:ParticleTypes.FLAME,
                pos.x,pos.y+.35,pos.z,72,1.5,.7,1.5,.17);
        p.playNotifySound(hit?SoundEvents.TRIDENT_THUNDER.value():SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.HOSTILE,hit?.6F:1,hit?1.55F:2F);
        if (spell==STAR && phase()==2) {
            // Rush through the *old* telegraphed position. Moving away redirects
            // the next attack but never retargets the one already in progress.
            var plot=DomainPlots.get(w).plot(owner);
            if(plot!=null) {
                var toward=new Vec3(pos.x-getX(),0,pos.z-getZ());
                var direction=toward.lengthSqr()<.01 ? new Vec3(0,0,1) : toward.normalize();
                var goal=new Vec3(pos.x,Math.max(DomainPlots.FLOOR+1.02,pos.y-.58),pos.z).add(direction.scale(2.55));
                var delta=goal.subtract(position());
                if(delta.lengthSqr()>16*16) goal=position().add(delta.normalize().scale(16));
                rushTarget=new Vec3(Math.clamp(goal.x,plot.x+1.31,plot.x+DomainPlots.SIZE-1.31),goal.y,
                        Math.clamp(goal.z,plot.z+1.31,plot.z+DomainPlots.SIZE-1.31));
                bar.setName(message("rush"));
                p.playNotifySound(SoundEvents.TRIDENT_RIPTIDE_3.value(),SoundSource.HOSTILE,.62F,.85F);
            }
        }
        if (hit) {
            lastCast=spell;
            var type=w.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(STRIKE);
            p.hurt(new DamageSource(type,this),p.getMaxHealth()*.25F);
        }
    }
}
