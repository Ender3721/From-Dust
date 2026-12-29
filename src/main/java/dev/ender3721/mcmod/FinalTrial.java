package dev.ender3721.mcmod;

import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** A trial is an overlay on one player. Normal progression never gets zeroed
 * on disk. An interrupted trial always loads the pre-trial inventory. */
final class FinalTrial {

    static void register(IEventBus game) {
        game.addListener(EventPriority.HIGHEST,FinalTrial::login);
        game.addListener(EventPriority.HIGHEST,FinalTrial::logout);
        game.addListener(EventPriority.HIGHEST,FinalTrial::respawn);
        game.addListener(EventPriority.HIGHEST,FinalTrial::transfer);
        game.addListener(EventPriority.HIGHEST,FinalTrial::death);
        game.addListener(EventPriority.LOWEST,FinalTrial::limit);
        game.addListener(EventPriority.HIGH,FinalTrial::tick);
    }

    /** Only the placed block can start a fight. Rejecting any condition keeps it in place.
     * No inventory payment here: the crafting grid has already paid for the whole core. */
    static String activate(ServerPlayer p,BlockPos pos) {
        var world=p.serverLevel();
        if (!SummoningCore.ownsSite(world,p,pos) || !world.getBlockState(pos).is(SummoningCore.CORE.get()))
            return "personal";
        var plot=DomainPlots.get(world).plot(p.getUUID());
        if (!plot.contains(p.blockPosition()) || !p.canInteractWithBlock(pos,1.0)) return "closer";
        if (world.getDifficulty()==Difficulty.PEACEFUL) return "peaceful";
        var root=Progress.root(p);
        if (root.vault!=null || root.live!=null || !DomainLord.active(world,plot,p).isEmpty()) return "busy";
        if (!Gathering.active(p) || p.isPassenger() || p.isSleeping() || p.isChangingDimension()) return "survival";
        if (p.containerMenu!=p.inventoryMenu || !p.inventoryMenu.getCarried().isEmpty()
                || !p.inventoryMenu.getCraftSlots().isEmpty()) return "hands";
        var landing=plot.safeLanding(world);
        if (landing==null) return "blocked";
        var saved=snapshot(p);
        if (saved==null) return "inventory";
        var boss=Hunter.FINAL.get().create(world);
        if (boss==null) return "retry";
        if(!boss.initialize(p,plot,landing)) return "no_space";
        if (!world.addFreshEntity(boss)) return "retry";
        // Spawn listeners can veto a boss or alter the world. Only consume this
        // exact token after the server has accepted the entity.
        if (boss.isRemoved() || !world.getBlockState(pos).is(SummoningCore.CORE.get())
                || !world.removeBlock(pos,false)) {
            boss.discard();
            return "retry";
        }
        world.sendParticles(ParticleTypes.END_ROD,pos.getX()+.5,pos.getY()+.65,pos.getZ()+.5,35,.45,.55,.45,.08);
        root.vault=saved;
        root.stopDigging();
        round(p,boss,1);
        workbench(p,plot,landing);
        return null;
    }

    // Use an ordinary, reusable workbench. Never replace another block.
    private static void workbench(ServerPlayer p,DomainPlots.Plot plot,BlockPos landing) {
        var w=p.serverLevel();
        var at=BlockPos.findClosestMatch(landing,5,2,pos->plot.contains(pos)
                && w.getBlockState(pos).is(Blocks.CRAFTING_TABLE));
        if (at.isEmpty()) {
            // Start just off the line between the player and the clock.
            var forward=p.getDirection();
            var side=landing.relative(forward,2).relative(forward.getClockWise(),2);
            at=BlockPos.findClosestMatch(side,8,4,pos->plot.contains(pos)
                    && pos.distSqr(landing)>=4 && pos.distSqr(landing)<=64 && w.isEmptyBlock(pos)
                    && Combat.safe(w,pos));
            if (at.isPresent() && !w.setBlockAndUpdate(at.get(),Blocks.CRAFTING_TABLE.defaultBlockState()))
                at=java.util.Optional.empty();
        }
        at.ifPresent(pos->{
            w.sendParticles(ParticleTypes.END_ROD,pos.getX()+.5,pos.getY()+1.2,pos.getZ()+.5,30,.3,.4,.3,.04);
            p.sendSystemMessage(message("bench",pos.getX(),pos.getY(),pos.getZ()).withStyle(ChatFormatting.YELLOW));
        });
        if (at.isEmpty()) p.getInventory().placeItemBackInInventory(new ItemStack(Blocks.CRAFTING_TABLE));
    }

    static void supply(ServerPlayer p,int rank,int count,boolean sticks) {
        var inv=p.getInventory();
        inv.placeItemBackInInventory(new ItemStack(Gear.ingot(rank),count));
        if (sticks) inv.placeItemBackInInventory(new ItemStack(Items.STICK,2));
        p.containerMenu.broadcastChanges();
        p.playNotifySound(SoundEvents.ITEM_PICKUP,SoundSource.PLAYERS,.55F,1.3F);
    }

    private static CompoundTag snapshot(ServerPlayer p) {
        var n=new CompoundTag();
        var original=p.getInventory();
        n.put("items",original.save(new ListTag()));
        n.putInt("selected",original.selected);
        // Verify that the precise stacks (including custom components) can
        // round-trip through the save format before touching any original.
        var test=readInventory(p,n);
        for (int i=0;i<original.getContainerSize();i++)
            if (!ItemStack.matches(test.getItem(i),original.getItem(i))) return null;
        n.putFloat("hp",p.getHealth());
        n.putFloat("absorption",p.getAbsorptionAmount());
        p.getFoodData().addAdditionalSaveData(n);
        var effects=new ListTag();
        for (var effect:p.getActiveEffects()) effects.add(effect.save());
        n.put("effects",effects);
        return n;
    }
    private static Inventory readInventory(ServerPlayer p,CompoundTag n) {
        var inv=new Inventory(p);
        inv.load(n.getList("items",Tag.TAG_COMPOUND));
        inv.selected=Math.clamp(n.getInt("selected"),0,8);
        return inv;
    }
    private static void moveHome(ServerPlayer p) {
        if (p.level().dimension()!=Domain.KEY || p.isChangingDimension()) return;
        var plot=DomainPlots.get(p.serverLevel()).plot(p.getUUID());
        var landing=plot==null?null:plot.safeLanding(p.serverLevel());
        if (landing==null) return;
        p.stopRiding();
        var pos=Vec3.atBottomCenterOf(landing);
        p.teleportTo(pos.x,pos.y,pos.z);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
        p.hurtMarked=true;
    }

    static void round(ServerPlayer p,FinalBoss boss,int phase) {
        var root=Progress.root(p);
        if (root.vault==null) return;
        p.stopUsingItem();
        Talents.endFlight(p,Progress.of(p));
        if (phase==1) p.getInventory().clearContent();
        else if (p.containerMenu!=p.inventoryMenu) p.closeContainer();
        p.removeAllEffects();
        p.clearFire();
        p.setAbsorptionAmount(0);
        var d=root.beginRound(phase,boss.getId(),TrialWaves.duration(phase));
        moveHome(p);
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(8);
        p.getFoodData().setExhaustion(0);
        Combat.apply(p);
        p.setHealth(p.getMaxHealth());
        p.inventoryMenu.broadcastChanges();
        boss.rest(p,d);
        p.sendSystemMessage(message(phase==1?"begin":"again").withStyle(ChatFormatting.LIGHT_PURPLE));
        p.sendSystemMessage(message("how").withStyle(ChatFormatting.AQUA));
        WorkshopNet.sync(p,true);
    }

    private static FinalBoss boss(ServerPlayer p,Progress d) {
        var w=p.server.getLevel(Domain.KEY);
        return w!=null && w.getEntity(d.bossId) instanceof FinalBoss b && b.ownedBy(p) ? b : null;
    }
    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        var d=Progress.of(p);
        if (!d.inTrial()) return;
        var plot=p.level().dimension()==Domain.KEY ? DomainPlots.get(p.serverLevel()).plot(p.getUUID()):null;
        var boss=boss(p,d);
        if (plot==null || !plot.contains(p.blockPosition())) leave(p);
        else if (!Gathering.active(p)) finish(p,"mode");
        else if (p.level().getDifficulty()==Difficulty.PEACEFUL) finish(p,"peaceful");
        else if (boss==null || !boss.isAlive()) finish(p,"missing");
    }

    private static void limit(LivingDamageEvent.Pre e) {
        if (e.getEntity() instanceof FinalBoss boss)
            e.setNewDamage(boss.limitDamage(e.getNewDamage()));
        else if (e.getEntity() instanceof ServerPlayer p && e.getSource().is(FinalBoss.STRIKE))
            e.setNewDamage(p.getMaxHealth()*.25F);
    }
    private static void death(LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && Progress.of(p).inTrial()) {
            e.setCanceled(true);
            p.setHealth(1);
            var source=e.getSource();
            String cause=source.getEntity() instanceof FinalBoss clock
                    ? source.is(FinalBoss.STRIKE) ? "spell."+clock.lastCast() : "touch"
                    : source.getEntity() instanceof TrialHunter ? "hunter"
                    : source.getEntity() instanceof ClockEcho echo ? echo.ranged() ? "shard" : "echo" : "fatal";
            finish(p,cause);
        }
    }
    private static void login(PlayerEvent.PlayerLoggedInEvent e) {
        recover(e);
        if (e.getEntity() instanceof ServerPlayer p) TrialReturns.remind(p);
    }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent e) { recover(e); }
    private static void transfer(PlayerEvent.PlayerChangedDimensionEvent e) { recover(e); }
    private static void respawn(PlayerEvent.PlayerRespawnEvent e) { recover(e); }
    private static void recover(PlayerEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && Progress.root(p).vault!=null) finish(p,"interrupted");
    }

    static boolean abort(ServerPlayer p) { return finish(p,"abandon"); }
    static void leave(ServerPlayer p) { finish(p,"left"); }
    static void victory(ServerPlayer p,FinalBoss defeated) {
        var d=Progress.of(p);
        if (d.phase==2 && d.bossId==defeated.getId() && defeated.ownedBy(p)) finish(p,"win");
    }
    private static boolean finish(ServerPlayer p,String outcome) {
        boolean won=outcome.equals("win");
        var root=Progress.root(p);
        var saved=root.vault;
        if (saved==null) return false;
        var restored=readInventory(p,saved);
        int phase=root.live==null?0:root.live.phase;
        int remaining=0;
        if (p.containerMenu!=p.inventoryMenu) p.closeContainer();
        p.inventoryMenu.removed(p);
        if (root.live!=null) {
            var boss=boss(p,root.live);
            if (boss!=null && !won) {
                remaining=(int)Math.ceil(100F*boss.getHealth()/boss.getMaxHealth());
                boss.discard();
            }
            TrialReturns.unused(p);
            Talents.endFlight(p,root.live);
            root.receipt=root.live.receipt+1;
        }
        p.stopUsingItem();
        p.removeAllEffects();
        p.clearFire();
        var current=p.getInventory();
        current.replaceWith(restored);
        current.selected=restored.selected;
        root.live=null;
        root.vault=null;
        root.refreshEquipment(p);
        root.changed();
        for (Tag effect:saved.getList("effects",Tag.TAG_COMPOUND)) {
            var instance=MobEffectInstance.load((CompoundTag)effect);
            if (instance!=null) p.addEffect(instance);
        }
        Combat.apply(p);
        p.setHealth(Math.clamp(saved.getFloat("hp"),1F,p.getMaxHealth()));
        p.setAbsorptionAmount(saved.getFloat("absorption"));
        p.getFoodData().readAdditionalSaveData(saved);
        moveHome(p);
        p.invulnerableTime=30;
        if (won) {
            Deed.FINALE.award(p);
            TrialReturns.reward(root);
            p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,SoundSource.PLAYERS,.8F,1.1F);
        }
        LogUtils.getLogger().info("From Dust | trial outcome={} phase={} remaining={} percent displaced={} stock={}",
                outcome,phase,remaining,saved.getInt("broken"),saved.getLong("stock"));
        TrialReturns.finish(p,saved);
        p.inventoryMenu.broadcastChanges();
        var reason=message("outcome."+outcome);
        boolean defeated=outcome.startsWith("spell.") || outcome.equals("touch") || outcome.equals("echo")
                || outcome.equals("hunter") || outcome.equals("shard") || outcome.equals("fatal");
        var detail=won?message("prize"):defeated?message("result",reason,remaining):reason;
        if (!outcome.equals("interrupted")) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(5,65,15));
            p.connection.send(new ClientboundSetSubtitleTextPacket(detail.withStyle(ChatFormatting.WHITE)));
            p.connection.send(new ClientboundSetTitleTextPacket(message(won?"victory":defeated?"defeat":"stopped")
                    .withStyle(won?ChatFormatting.GOLD:ChatFormatting.RED)));
        }
        p.sendSystemMessage((won?message("win"):defeated?message("exit",reason,remaining):message("cancel",reason))
                .withStyle(won?ChatFormatting.GOLD:ChatFormatting.YELLOW));
        WorkshopNet.sync(p,false);
        return true;
    }
    static net.minecraft.network.chat.MutableComponent message(String key,Object... args) {
        return Component.translatable("mcmod.trial."+key,args);
    }
    private FinalTrial() {}
}
