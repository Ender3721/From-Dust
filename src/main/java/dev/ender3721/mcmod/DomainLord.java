package dev.ender3721.mcmod;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** A private encounter. No explosion, terrain edits, projectiles or area damage. */
public final class DomainLord extends Monster {
    private static final EntityDataAccessor<Integer> CAST =
            SynchedEntityData.defineId(DomainLord.class, EntityDataSerializers.INT);
    private static final DustParticleOptions HOT = new DustParticleOptions(new Vector3f(1,.12F,.16F),1.45F);
    private static final DustParticleOptions COOL = new DustParticleOptions(new Vector3f(.08F,.94F,1),1.45F);
    private final ServerBossEvent bar = new ServerBossEvent(Component.translatable("entity.mcmod.domain_lord"),
            BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);
    private UUID owner;
    private int delay=80, charge, cycle, contact;
    private Vec3 mark;
    private double resilience=1;
    private float damage=22;

    DomainLord(EntityType<? extends DomainLord> type,Level level) {
        super(type,level);
        setNoGravity(true);
        setPersistenceRequired();
        xpReward=120;
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(CAST,0);
    }

    public int cast() { return entityData.get(CAST); }
    public int phase() { return getHealth() > getMaxHealth()*.60F ? 1 : getHealth()>getMaxHealth()*.25F ? 2 : 3; }
    boolean ownedBy(ServerPlayer p) { return p.getUUID().equals(owner); }
    @Override public boolean isPushable() {return false;}
    @Override public void push(Entity other) {}
    @Override public boolean canUsePortal(boolean allowPassengers) {return false;}
    @Override public boolean canChangeDimensions(Level oldLevel,Level newLevel) {return false;}
    @Override public boolean removeWhenFarAway(double distance) {return false;}

    static java.util.List<DomainLord> active(ServerLevel world, DomainPlots.Plot plot, ServerPlayer p) {
        var area = new AABB(plot.x,world.getMinBuildHeight(),plot.z,plot.x+48,world.getMaxBuildHeight(),plot.z+48);
        return world.getEntitiesOfClass(DomainLord.class,area,b->b.ownedBy(p) && b.isAlive());
    }

    static String summon(ServerPlayer p) {
        var world=p.serverLevel();
        var d=Progress.of(p);
        if (d.inTrial()) return "busy";
        if (!Gathering.active(p) || !d.has(Deed.DRAGON)) return "dragon";
        if (world.dimension()!=Domain.KEY) return "plot";
        var plot=DomainPlots.get(world).plot(p.getUUID());
        if (plot==null || !plot.contains(p.blockPosition())) return "plot";
        if (world.getDifficulty()==Difficulty.PEACEFUL) return "peaceful";
        if (!world.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) return "loot";
        if (!active(world,plot,p).isEmpty())
            return "busy";
        var boss=Hunter.LORD.get().create(world);
        if (boss==null || !boss.reposition(world,plot,p)) return "room";
        boss.owner=p.getUUID();
        // A stronger challenger gets a tougher fight, without cancelling the
        // benefits of investing in the unlimited tempering track.
        double scale=Math.sqrt(Tempering.attack(d.tempered()));
        boss.resilience=scale;
        boss.damage=(float)(22*Math.sqrt(Tempering.resilience(d.tempered())));
        boss.getAttribute(Attributes.MAX_HEALTH).setBaseValue(Math.min(1024,720+8.0*d.threat()));
        boss.setHealth(boss.getMaxHealth());
        if(!world.addFreshEntity(boss)) return "room";
        boss.bar.addPlayer(p);
        world.sendParticles(ParticleTypes.REVERSE_PORTAL,boss.getX(),boss.getY()+1,boss.getZ(),64,1,1,1,.06);
        p.playNotifySound(SoundEvents.BEACON_ACTIVATE,SoundSource.HOSTILE,1F,.6F);
        p.sendSystemMessage(Component.translatable("mcmod.lord.rules").withStyle(net.minecraft.ChatFormatting.AQUA));
        return null;
    }

    private boolean clear(ServerLevel world,DomainPlots.Plot plot,Vec3 goal) {
        if (goal.x<plot.x+1.25 || goal.z<plot.z+1.25 || goal.x>plot.x+46.75 || goal.z>plot.z+46.75
                || goal.y<DomainPlots.FLOOR+1 || goal.y>world.getMaxBuildHeight()-3) return false;
        var bounds=getBoundingBox().move(goal.subtract(position()));
        return world.noCollision(this,bounds) && !world.containsAnyLiquid(bounds);
    }

    private boolean reposition(ServerLevel world,DomainPlots.Plot plot,ServerPlayer p) {
        double yaw=Math.toRadians(p.getYRot());
        double y=Math.max(DomainPlots.FLOOR+1.2,p.getY()+.3);
        for(int height=0;height<=4;height+=2) for (int i=0;i<16;i++) {
            double a=yaw+Math.PI/8*(i%2==0?i/2:-(i+1)/2);
            Vec3 pos=new Vec3(p.getX()-9*Math.sin(a),y+height,p.getZ()+9*Math.cos(a));
            if(!clear(world,plot,pos)) continue;
            moveTo(pos.x,pos.y,pos.z,p.getYRot()+180,0);
            setDeltaMovement(Vec3.ZERO);
            return true;
        }
        return false;
    }

    private boolean present(ServerPlayer p) {
        if (!(level() instanceof ServerLevel world) || world.dimension()!=Domain.KEY || p.level()!=world
                || !ownedBy(p) || !Gathering.active(p)) return false;
        var plot=DomainPlots.get(world).plot(owner);
        return plot!=null && plot.contains(p.blockPosition()) && plot.contains(blockPosition());
    }

    @Override public boolean hurt(DamageSource source,float amount) {
        if (!(source.getEntity() instanceof ServerPlayer player) || !present(player)) return false;
        return super.hurt(source,(float)(amount/resilience));
    }

    @Override public void remove(RemovalReason reason) {
        bar.removeAllPlayers();
        super.remove(reason);
    }

    @Override public void die(DamageSource source) {
        super.die(source);
        if (!isDeadOrDying()) return;
        bar.removeAllPlayers();
        if(level() instanceof ServerLevel w) w.sendParticles(ParticleTypes.END_ROD,getX(),getY()+1,getZ(),75,.95,1,.95,.18);
    }

    @Override public void aiStep() {
        super.aiStep();
        if (!(level() instanceof ServerLevel world) || !isAlive()) return;
        if (owner==null || !(world.getPlayerByUUID(owner) instanceof ServerPlayer p) || !present(p)) {
            discard();
            return;
        }
        bar.setProgress(getHealth()/getMaxHealth());
        setDeltaMovement(Vec3.ZERO);
        lookAt(p,30F,30F);
        if (charge>0) {
            if (charge%3==0) warn(world,p);
            if (--charge==0) resolve(world,p);
            return;
        }
        if (--delay<=0) {
            // First cast always teaches the red marker. Later phases mix in
            // a cyan safe zone. Once a marker appears it never follows the player.
            int spell = ++cycle%2==0 ? 2 : 1;
            entityData.set(CAST,spell);
            charge=spell==2 ? 60-5*phase() : 45-5*phase();
            mark=spell==2 ? position() : p.position();
            bar.setColor(spell==2 ? BossEvent.BossBarColor.BLUE : BossEvent.BossBarColor.RED);
            bar.setName(Component.translatable(spell==2?"mcmod.lord.in":"mcmod.lord.out"));
            p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.HOSTILE,1F,spell==2?.75F:1.8F);
            warn(world,p);
            return;
        }
        var plot=DomainPlots.get(world).plot(owner);
        Vec3 delta=p.position().add(0,.16,0).subtract(position());
        boolean visible=hasLineOfSight(p);
        if (tickCount%60==0 && (!visible || delta.lengthSqr()>26*26)) {
            reposition(world,plot,p);
            return;
        }
        if (delta.lengthSqr()>2.8*2.8) {
            var next=position().add(delta.normalize().scale(.12+.035*phase()));
            if (clear(world,plot,next)) setPos(next.x,next.y,next.z);
        }
        if (contact>0) contact--;
        if (tickCount>50 && contact<=0 && visible && distanceToSqr(p)<3.2*3.2) {
            p.hurt(damageSources().mobAttack(this),damage*.68F);
            contact=38-4*phase();
        }
    }

    private double radius() {return cast()==2 ? 5.5 : 3.25+.35*phase();}
    private void warn(ServerLevel world,ServerPlayer player) {
        double radius=radius();
        for(int i=0;i<44;i++) {
            double a=i*(Math.PI*2/44)+.025*charge;
            world.sendParticles(player,cast()==2?COOL:HOT,true,mark.x+radius*Math.cos(a),
                    mark.y+.18,mark.z+radius*Math.sin(a),1,0,0,0,0);
            if (i<8) {
                double spoke=i*Math.PI/4;
                for(double r=.65;r<radius-.25;r+=.65)
                    world.sendParticles(player,cast()==2?COOL:HOT,true,mark.x+r*Math.cos(spoke),
                            mark.y+.12,mark.z+r*Math.sin(spoke),1,0,0,0,0);
            }
        }
    }
    private void resolve(ServerLevel world,ServerPlayer p) {
        double dx=p.getX()-mark.x,dz=p.getZ()-mark.z;
        double distance=dx*dx+dz*dz;
        boolean hit=cast()==2?distance>radius()*radius():distance<radius()*radius();
        if (hit) p.hurt(damageSources().mobAttack(this),damage*(1.15F+phase()*.18F));
        p.playNotifySound(hit?SoundEvents.ANVIL_LAND:SoundEvents.AMETHYST_BLOCK_BREAK,SoundSource.HOSTILE,.62F,1.1F);
        world.sendParticles(ParticleTypes.END_ROD,mark.x,mark.y+.3,mark.z,26,1.7,.35,1.7,.14);
        entityData.set(CAST,0);
        bar.setColor(BossEvent.BossBarColor.PURPLE);
        bar.setName(Component.translatable("mcmod.lord.phase",phase()));
        delay=74-14*phase();
        contact=25;
    }
}
