package dev.ender3721.mcmod;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import org.joml.Vector3f;

/** The challenge belongs to the attacker, while the damage history belongs
 * to this individual dragon. Healing and chunk reloads cannot reset it. */
final class DragonStrike {
    private static final String HURT = "mcmod.dragon_hurt";
    private static final String FULL = "mcmod.dragon_full";
    private static final String FIRST = "mcmod.dragon_strike";
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1f,.66f,.08f),1.3f);
    private static final DustParticleOptions AMETHYST = new DustParticleOptions(new Vector3f(.66f,.24f,1f),1.15f);

    static void before(LivingDamageEvent.Pre event) {
        if (event.getEntity() instanceof EnderDragon dragon && dragon.level() instanceof ServerLevel world
                && world.dimension()==Level.END)
            dragon.getPersistentData().putBoolean(FULL,dragon.getHealth()>=dragon.getMaxHealth());
    }

    static void after(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof EnderDragon dragon) || dragon.level().dimension()!=Level.END
                || !(dragon.level() instanceof ServerLevel) || !(event.getNewDamage()>0)) return;
        var tag=dragon.getPersistentData();
        boolean first=!tag.getBoolean(HURT) && tag.getBoolean(FULL);
        tag.putBoolean(HURT,true);
        tag.remove(FULL);
        tag.remove(FIRST);
        // Count only real health damage. A cancelled or fully absorbed hit
        // does not invalidate the run. A crystal explosion that wounds it does.
        if (first && dragon.getHealth()<=0 && event.getNewDamage()>=dragon.getMaxHealth()
                && event.getSource().getEntity() instanceof ServerPlayer player && Gathering.active(player)
                && directAttack(event.getSource(),player)) tag.putUUID(FIRST,player.getUUID());
    }

    private static boolean directAttack(DamageSource source,ServerPlayer player) {
        if (source.is(DamageTypeTags.IS_EXPLOSION)) return false;
        if (source.getDirectEntity() instanceof Projectile projectile) return projectile.getOwner()==player;
        return source.getDirectEntity()==player && source.is(DamageTypes.PLAYER_ATTACK);
    }

    // Called once, from the server dragon death handler, after the normal reward.
    static void finish(EnderDragon dragon, DamageSource source) {
        var tag=dragon.getPersistentData();
        if (!tag.hasUUID(FIRST)) return;
        var id=tag.getUUID(FIRST);
        tag.remove(FIRST);
        if (!(source.getEntity() instanceof ServerPlayer p) || !p.getUUID().equals(id)
                || !Gathering.active(p) || p.level()!=dragon.level() || !directAttack(source,p)) return;
        if (!Progress.of(p).has(Deed.ONE_STRIKE)) {
            Deed.ONE_STRIKE.award(p);
            Relics.giveCore(p,false);
            p.sendSystemMessage(Component.translatable("mcmod.strike.reward").withStyle(ChatFormatting.GOLD));
        }
        celebrate(p);
    }

    private static void celebrate(ServerPlayer p) {
        Progress.of(p).showStrike();
        WorkshopNet.sync(p,false);
        p.connection.send(new ClientboundSetTitlesAnimationPacket(3,43,16));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.translatable("mcmod.strike.echo")
                .withStyle(ChatFormatting.AQUA)));
        p.connection.send(new ClientboundSetTitleTextPacket(Component.translatable("mcmod.deed.one_strike")
                .withStyle(ChatFormatting.GOLD,ChatFormatting.BOLD)));
        p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,1F,.75F);
        // One falling arc, one fleck per chip from the very first dirt block.
        var look=p.getLookAngle();
        var right=Vec3.directionFromRotation(0,p.getYRot()+90);
        var up=right.cross(look).normalize();
        var middle=p.getEyePosition().add(look.scale(4));
        for(int i=0;i<64;i++) {
            double t=(i-31.5)/31.5;
            var spot=middle.add(right.scale(3.35*t)).add(up.scale(1.65*t+.45*t*t));
            if (i%7==0) p.serverLevel().sendParticles(p,net.minecraft.core.particles.ParticleTypes.END_ROD,
                    true,spot.x,spot.y,spot.z,1,0,0,0,.02);
            else p.serverLevel().sendParticles(p,i%4==0?AMETHYST:GOLD,true,spot.x,spot.y,spot.z,1,0,0,0,0);
        }
    }
}
