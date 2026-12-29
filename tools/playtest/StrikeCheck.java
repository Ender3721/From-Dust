package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.lwjgl.glfw.GLFW;
import java.util.HashSet;
import java.util.UUID;

/** Vanilla dragon, then two complete four-crystal revival rituals. */
final class StrikeCheck {
    private static final HashSet<UUID> slain = new HashSet<>();
    private static int hitAt, nextCheck;
    private static boolean waiting;
    static void setup(ServerPlayer p) {
        var d=Progress.of(p);
        while(d.stage()<6) d.advance(Economy.Skill.ARM);
        while(d.level(Economy.Skill.STRIKE)<6) d.advance(Economy.Skill.STRIKE);
        Combat.apply(p);
        // The exact dust budget for 81 levels. No boss damage or weapon stats are overridden.
        d.earn(83_808_000L);
        require(d.temper(80,d.receipt()),"bought 80 tempering levels at stage 6");
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.DIAMOND_SWORD));
        p.getAbilities().invulnerable=true;
        p.onUpdateAbilities();
        var w=p.server.getLevel(Level.END);
        RouteTest.platform(p,w,new BlockPos(18,86,0));
        p.teleportTo(w,18.5,86,.5,90,-15);
        require(d.exploration.score()==0,"early End entry keeps exploration locked");
        WorkshopNet.sync(p,false);
        waiting=true;
    }
    static void strike(ServerPlayer p) {
        var w=p.serverLevel();
        var fight=w.getDragonFight();
        if (fight==null || fight.saveData().dragonKilled()) return;
        var dragon=w.getEntity(fight.getDragonUUID()==null?p.getUUID():fight.getDragonUUID());
        if (!(dragon instanceof EnderDragon boss) || !boss.isAlive() || slain.contains(boss.getUUID())) return;
        int prior=slain.size();
        require(prior==0 || fight.hasPreviouslyKilledDragon(),"live vanilla dragon generation "+(prior+1));
        var d=Progress.of(p);
        require(boss.getHealth()==boss.getMaxHealth(),"full health");
        boss.getPhaseManager().setPhase(prior==2?EnderDragonPhase.HOLDING_PATTERN:EnderDragonPhase.SITTING_SCANNING);
        require(p.getAttackStrengthScale(.5f)==1F,"fully charged attack");
        p.resetFallDistance(); // grounded damage, no crit
        if (prior==0 && d.tempered().intValueExact()==80) {
            // STRIKE VI and a fresh diamond sword deal 27 base damage to the head.
            // 27 × 7.40 = 199.8, just below the 200 health threshold.
            p.attack(boss.head);
            require(Math.abs(boss.getHealth()-.2F)<.01F,"level 80 leaves 0.2 health without a critical");
            require(!d.has(Deed.ONE_STRIKE) && Tuning.cores(p)==0,"nonlethal opening gives nothing");
            boss.setHealth(boss.getMaxHealth());
            require(d.temper(1,d.receipt()) && d.dust()==0,"bought level 81 from the exact budget");
            nextCheck=ticks+30;
            return;
        }
        require(d.tempered().intValueExact()==81,"level 81 with unenchanted diamond sword");
        p.attack(boss.head);
        require(boss.isDeadOrDying() || boss.getPhaseManager().getCurrentPhase().getPhase()==EnderDragonPhase.DYING,
                "single player sword attack was lethal");
        require(d.has(Deed.DRAGON),"normal dragon credit");
        if (prior==0) {
            require(!d.has(Deed.ONE_STRIKE) && Tuning.cores(p)==1,"prior damage disqualifies even after full healing");
        } else {
            RouteTest.checkAdv(p,Deed.ONE_STRIKE);
            require(Tuning.cores(p)==prior+2,prior==1?"respawn first one-shot earns extra core":"repeat one-shot only normal core");
        }
        require(p.getInventory().countItem(Relics.III.get())==8,"no duplicate first dragon ingots");
        require(d.exploration.score()==0,"defeating a dragon does not fill earlier route visits");
        WorkshopNet.sync(p,false);
        slain.add(boss.getUUID());
        log("dragon #"+slain.size()+" health="+boss.getHealth()+" cores="+Tuning.cores(p));
        hitAt=ticks;
        waiting=false;
        nextCheck=hitAt+220;
    }
    static void respawn(ServerPlayer p) {
        var w=p.serverLevel();
        var fight=w.getDragonFight();
        if (!fight.saveData().dragonKilled()) return;
        if (slain.size()==2) {
            var d=Progress.of(p);
            var tag=d.serializeNBT(p.registryAccess());
            d.deserializeNBT(p.registryAccess(),tag);
            Deed.attach(p);
            require(d.has(Deed.ONE_STRIKE) && Tuning.cores(p)==3,"one-strike credit survives reattachment without a second bonus");
        }
        var middle=fight.saveData().exitPortalLocation().orElseThrow().above();
        for (Direction s:Direction.Plane.HORIZONTAL) {
            var at=middle.relative(s,2);
            var crystal=new EndCrystal(w,at.getX()+.5,at.getY(),at.getZ()+.5);
            crystal.setShowBottom(false);
            require(w.addFreshEntity(crystal),"crystal placed "+s);
        }
        fight.tryRespawn();
        waiting=true;
        nextCheck=ticks+565;
        log("Ritual "+slain.size()+" started at "+ticks);
    }
    static void tick() {
        if(ticks==1) {server(StrikeCheck::setup);nextCheck=90;}
        if(ticks==66) {mc.getToasts().clear();mc.gui.getChat().clearMessages(true);}
        if(ticks>=nextCheck && ticks%10==0) {
            if(waiting) server(StrikeCheck::strike);
            else if(slain.size()<3) server(StrikeCheck::respawn);
            else {
                boolean[] dead={false};
                server(p->dead[0]=p.serverLevel().getDragonFight().saveData().dragonKilled());
                if (dead[0]) {
                    require(!Progress.of(mc.player).showingStrike(),"normal HUD returns after the airborne death animation");
                    finish();
                    return;
                }
            }
        }
        if(slain.size()>=2 && ticks==hitAt+5) {mc.getToasts().clear();mc.gui.getChat().clearMessages(true);}
        if(slain.size()>=2 && ticks==hitAt+12) {
            require(Progress.of(mc.player).showingStrike(),"personal title animation on strike "+slain.size());
            capture("v6-one-strike-"+slain.size());
        }
        if(slain.size()==3 && ticks==hitAt+105) key(GLFW.GLFW_KEY_G);
        if(slain.size()==3 && ticks==hitAt+110) mc.screen.keyPressed(GLFW.GLFW_KEY_5,0,0);
        if(slain.size()==3 && ticks==hitAt+115) click(43,192);
        if(slain.size()==3 && ticks==hitAt+120) {capture("v6-achievements");mc.screen.onClose();}
        if(ticks>3050) throw new AssertionError("dragon revival timeout "+slain.size()+" waiting="+waiting);
    }
}
