package dev.ender3721.mcmod;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

public final class Domain {
    public static final ResourceKey<Level> KEY=ResourceKey.create(Registries.DIMENSION,McMod.id("domain"));

    static void register(IEventBus mod,IEventBus game) {
        mod.addListener((RegisterTicketControllersEvent e)->e.register(DomainPlots.TICKETS));
        game.addListener(EventPriority.HIGH,Domain::login);
        game.addListener(Domain::logout);
        game.addListener(EventPriority.HIGH,Domain::respawn);
        game.addListener(Domain::advanceEntry);
        game.addListener(Domain::recover);
        game.addListener(EventPriority.HIGHEST,Domain::hit);
        game.addListener(EventPriority.HIGHEST,Domain::interact);
        game.addListener(EventPriority.HIGHEST,Domain::breaking);
        game.addListener(EventPriority.HIGHEST,Domain::placing);
        game.addListener(EventPriority.LOWEST,Domain::blast);
        game.addListener(Domain::piston);
    }

    private static void tickets(Player player,boolean add) {
        if (!(player instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        var level=p.server.getLevel(KEY);
        if (level==null) return;
        var plots=DomainPlots.get(level);
        var plot=plots.plot(p.getUUID());
        if (plot==null) return;
        if (!add) DomainLord.active(level,plot,p).forEach(DomainLord::discard);
        plots.tickets(level,p.getUUID(),add);
        if(add) Progress.of(p).domainSlot=plot.slot;
    }
    private static void login(PlayerEvent.PlayerLoggedInEvent event) { tickets(event.getEntity(),true); }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        Progress.root(event.getEntity()).domainEntry=null;
        tickets(event.getEntity(),false);
    }
    private static void respawn(PlayerEvent.PlayerRespawnEvent event) { tickets(event.getEntity(),true); }

    static boolean canEdit(ServerLevel level,BlockPos pos,Player p) {
        if(level.dimension()!=KEY) return true;
        var plot=DomainPlots.get(level).plot(p.getUUID());
        return plot!=null && plot.canEdit(pos);
    }
    private static boolean denied(ServerLevel level,BlockPos pos,Player p) {
        if (level.getBlockState(pos).is(SummoningCore.CORE.get()))
            return !SummoningCore.ownsSite(level,p,pos);
        return !canEdit(level,pos,p) || level.getBlockEntity(pos) instanceof MillEntity mill && !mill.permits(p);
    }
    private static void hit(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getLevel() instanceof ServerLevel world && denied(world,event.getPos(),event.getEntity())) {
            event.setCanceled(true);
            if (event.getAction()==PlayerInteractEvent.LeftClickBlock.Action.START)
                event.getEntity().displayClientMessage(Component.translatable("mcmod.domain.locked"),true);
        }
    }
    private static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().getBlockState(event.getPos()).is(SummoningCore.CORE.get())) {
            event.setUseBlock(TriState.TRUE);
            event.setUseItem(TriState.FALSE);
            return;
        }
        if (event.getItemStack().is(Relics.DOMAIN.get()) || event.getItemStack().is(Relics.SEAL.get())) {
            event.setUseBlock(TriState.FALSE);
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel world)) return;
        var player=event.getEntity();
        var pos=event.getPos();
        // The floor is protected but a player may build on their own floor.
        boolean outside=false;
        if(world.dimension()==KEY) {
            var plot=DomainPlots.get(world).plot(player.getUUID());
            outside=plot==null || !plot.contains(pos);
        }
        if (outside || world.getBlockEntity(pos) instanceof MillEntity mill && !mill.permits(player)) {
            event.setCanceled(true);
            player.displayClientMessage(Component.translatable("mcmod.owner"),true);
        }
    }
    private static void breaking(BlockEvent.BreakEvent event) {
        if(event.getLevel() instanceof ServerLevel world && denied(world,event.getPos(),event.getPlayer()))
            event.setCanceled(true);
    }
    private static void placing(BlockEvent.EntityPlaceEvent event) {
        if(!(event.getLevel() instanceof ServerLevel world)) return;
        if (event.getPlacedBlock().is(SummoningCore.CORE.get())) {
            if (!(event.getEntity() instanceof Player p) || !SummoningCore.ownsSite(world,p,event.getPos())
                    || event instanceof BlockEvent.EntityMultiPlaceEvent)
                event.setCanceled(true);
            return;
        }
        if (world.dimension()!=KEY) return;
        if (!(event.getEntity() instanceof Player p) || !canEdit(world,event.getPos(),p)) {
            event.setCanceled(true);
            return;
        }
        if(event instanceof BlockEvent.EntityMultiPlaceEvent multi && multi.getReplacedBlockSnapshots()
                .stream().anyMatch(s->!canEdit(world,s.getPos(),p))) event.setCanceled(true);
    }
    private static void blast(ExplosionEvent.Detonate event) {
        if(event.getLevel().dimension()==KEY) event.getAffectedBlocks().clear();
    }
    private static void piston(PistonEvent.Pre event) {
        if(!(event.getLevel() instanceof ServerLevel world) || world.dimension()!=KEY) return;
        // A piston cannot push across the void gap, but it must not dislodge the base or block the landing.
        var at=event.getPos();
        var direction=event.getDirection();
        for(int i=0;i<=13;i++) {
            BlockPos cell=at.relative(direction,i);
            if (cell.getY()<=DomainPlots.FLOOR || cell.getY()<=DomainPlots.FLOOR+3
                    && Math.floorMod(cell.getX()+16,64)>=22 && Math.floorMod(cell.getX()+16,64)<=25
                    && Math.floorMod(cell.getZ()+16,64)>=22 && Math.floorMod(cell.getZ()+16,64)<=25) {
                event.setCanceled(true);
                return;
            }
            if (i>0 && world.isEmptyBlock(cell)) break;
        }
    }

    private static boolean ready(ServerPlayer p) {
        return p.isAlive() && !p.isRemoved() && !p.isSpectator() && !p.isPassenger() && !p.isSleeping()
                && !p.isChangingDimension() && !(p instanceof FakePlayer) && p.containerMenu==p.inventoryMenu;
    }

    private static void cooldown(ServerPlayer p, int ticks) {
        Progress.of(p).domainCooldown=ticks;
        p.getCooldowns().addCooldown(Relics.DOMAIN.get(),ticks);
    }

    static void use(ServerPlayer p) {
        if (!ready(p)) return;
        var data=Progress.of(p);
        if (data.domainCooldown>0 || data.domainEntry!=null) return;
        if (p.level().dimension()==KEY) { cooldown(p,16); leave(p); return; }
        if (p.level().dimension()!=Level.OVERWORLD) { tell(p,"world"); return; }
        if (p.server.getLevel(KEY)==null) { tell(p,"missing"); return; }
        data.domainEntry=new DomainEntry(p.level().getGameTime(),!p.isSecondaryUseActive());
        cooldown(p,DomainEntry.TOTAL);
        p.playNotifySound(SoundEvents.BEACON_ACTIVATE,SoundSource.PLAYERS,.45F,1.35F);
        tell(p,data.domainEntry.moveMills()?"sweep":"solo");
        WorkshopNet.sync(p,false);
    }

    private static void advanceEntry(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        var data=Progress.root(p);
        var entry=data.domainEntry;
        if (entry==null) return;
        if (!ready(p) || p.level().dimension()!=Level.OVERWORLD || !p.isHolding(Relics.DOMAIN.get())) {
            data.domainEntry=null;
            cooldown(p,6);
            tell(p,"canceled");
            WorkshopNet.sync(p,false);
            return;
        }
        long age=p.level().getGameTime()-entry.start();
        if (age==DomainEntry.EXPAND)
            p.playNotifySound(SoundEvents.RESPAWN_ANCHOR_CHARGE,SoundSource.PLAYERS,.45F,1.7F);
        if (age<DomainEntry.TOTAL) return;
        data.domainEntry=null;
        cooldown(p,16);
        enter(p,entry.moveMills());
        WorkshopNet.sync(p,false);
    }

    static void enter(ServerPlayer p,boolean moveMills) {
        if (!ready(p) || p.level().dimension()!=Level.OVERWORLD) return;
        var data=Progress.of(p);
        var level=p.server.getLevel(KEY);
        if (level==null) { tell(p,"missing"); return; }
        var plots=DomainPlots.get(level);
        var plot=plots.claim(level,p.getUUID());
        if (plot==null) { tell(p,"capacity"); return; }
        data.domainSlot=plot.slot;
        data.changed();
        var landing=plot.safeLanding(level);
        if(landing==null) { tell(p,"blocked"); return; }
        var origin=p.blockPosition();
        var sources=moveMills ? DomainMove.nearby(p) : java.util.List.<MillEntity>of();
        int moved=DomainMove.move(p,level,plot,sources,landing,()->
                Combat.safe(level,landing) && travel(p,level,Vec3.atBottomCenterOf(landing),0));
        if(moved<0) { tell(p,moved==DomainMove.FULL?"full":"failed"); return; }
        plot.returnTo=origin;
        plots.setDirty();
        if(moved>0) p.sendSystemMessage(Component.translatable("mcmod.domain.moved",moved,plot.slot+1)
                .withStyle(ChatFormatting.AQUA));
        p.sendSystemMessage(Component.translatable("mcmod.domain.welcome",plot.slot+1)
                .withStyle(ChatFormatting.AQUA));
    }

    static boolean leave(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator() || p.level().dimension()!=KEY || p.isChangingDimension()
                || p.isPassenger() || p.isSleeping()) return false;
        if (Progress.of(p).inTrial()) FinalTrial.leave(p);
        var world=p.server.overworld();
        var plot=DomainPlots.get(p.serverLevel()).plot(p.getUUID());
        if (plot!=null && plot.returnTo!=null) {
            var pos=plot.returnTo;
            world.getChunkAt(pos);
            for (int offset:new int[]{0,1,-1,2,-2,3,-3}) {
                var at=pos.above(offset);
                if (Combat.safe(world,at)) {
                    return travel(p,world,Vec3.atBottomCenterOf(at),p.getYRot());
                }
            }
        }
        var target=new DimensionTransition(world,p,DimensionTransition.DO_NOTHING);
        return travel(p,world,target.pos(),target.yRot());
    }
    private static boolean travel(ServerPlayer p,ServerLevel world,Vec3 pos,float yaw) {
        var data=Progress.of(p);
        Talents.endFlight(p,data);
        data.stopDigging();
        p.teleportTo(world,pos.x,pos.y,pos.z,yaw,0);
        if (p.level()!=world) return false;
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked=true;
        p.resetFallDistance();
        p.playNotifySound(SoundEvents.ENDERMAN_TELEPORT,SoundSource.PLAYERS,.5F,.9F);
        return true;
    }

    // Keep visitors inside the finite shared archipelago and recover void falls.
    private static void recover(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.level().dimension()!=KEY || p.isSpectator()
                || !p.isAlive() || p.isChangingDimension() || p.tickCount%5!=0) return;
        if (p.getY()>DomainPlots.FLOOR-10 && Math.abs(p.getX()+16)<2048 && Math.abs(p.getZ()+16)<2048) return;
        var plot=DomainPlots.get(p.serverLevel()).plot(p.getUUID());
        var landing=plot==null?null:plot.safeLanding(p.serverLevel());
        if (landing==null) { leave(p); return; }
        p.stopRiding();
        travel(p,p.serverLevel(),Vec3.atBottomCenterOf(landing),0);
    }
    private static void tell(ServerPlayer p,String key) {
        p.displayClientMessage(Component.translatable("mcmod.domain."+key),true);
    }
    private Domain() {}
}
