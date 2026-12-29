package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

final class DomainCheck {
    static BlockPos home, source, soil, neighbor, far, moved, auto, protectedCell;
    static UUID guest;
    static int slot;
    static long output;

    static MillEntity place(ServerPlayer p,ServerLevel w,BlockPos pos,Economy.Line line,int count,String mode){
        w.setBlockAndUpdate(pos,Machines.block(line).defaultBlockState());
        var mill=(MillEntity)w.getBlockEntity(pos);
        mill.bind(p);
        var tag=mill.saveWithoutMetadata(p.registryAccess());
        tag.putInt("stored",count);
        tag.putString("mode",mode);
        tag.putInt("fraction",19);
        tag.putInt("work",25);
        mill.restoreAfterMove(tag);
        return mill;
    }
    static ServerPlayer guest(ServerPlayer p,ServerLevel w) {
        var profile=new GameProfile(guest,"Visitor");
        var other=new ServerPlayer(p.server,w,profile,ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(p.server,new Connection(PacketFlow.SERVERBOUND),other,
                CommonListenerCookie.createInitial(profile,false));
        return other;
    }
    static volatile boolean released;
    static BlockPos idleMachine;
    static int previousChest;
    static int tickets(ServerLevel level) {
        var data = level.getDataStorage().get(net.minecraft.world.level.ForcedChunksSavedData.factory(),
                net.minecraft.world.level.ForcedChunksSavedData.FILE_ID);
        if (data==null) return 0;
        return data.getEntityForcedChunks().getTickingChunks().values().stream().mapToInt(java.util.Set::size).sum();
    }

    static int count(ServerLevel world) {
        var chest=(ChestBlockEntity)world.getBlockEntity(auto.below());
        int total=0;
        for (int slot=0;slot<chest.getContainerSize();slot++)
            if (chest.getItem(slot).is(Items.DIRT)) total+=chest.getItem(slot).getCount();
        return total;
    }

    static void checkRunning(ServerPlayer p,String label) {
        var realm=p.server.getLevel(Domain.KEY);
        var own=DomainPlots.get(realm).plot(p.getUUID());
        require(realm.players().isEmpty() && tickets(realm)==9,"nine ticking tickets with no player in the domain, owner in "+label);
        int chunks=0;
        for (int x=0;x<3;x++) for (int z=0;z<3;z++)
            if(realm.getChunkSource().getChunkNow((own.x>>4)+x,(own.z>>4)+z)!=null) chunks++;
        require(chunks==9,"all nine domain chunks are actually loaded from "+label);
        int now=count(realm);
        require(now>previousChest && Progress.of(p).output()>output,
                "production credited across dimensions in "+label+" (chest "+previousChest+" -> "+now+")");
        output=Progress.of(p).output();
        previousChest=now;
        var offline=((MillEntity)realm.getBlockEntity(idleMachine)).saveWithoutMetadata(p.registryAccess());
        require(offline.getInt("work")==25 && offline.getInt("stored")==0,"an offline owner's mill stays idle even inside a loaded chunk");
    }

    static void setup(ServerPlayer p) {
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,
                (net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) -> {
                    if (e.getEntity() instanceof ServerPlayer owner) {
                        released=tickets(owner.server.getLevel(Domain.KEY))==0;
                        if (state>=0) log("all tickets released at disconnect="+released);
                    }
                });
        home=p.blockPosition();
        var level=p.serverLevel();
        guest=UUID.randomUUID();
        var realm=p.server.getLevel(Domain.KEY);
        require(realm!=null,"dimension loaded");
        var progress=Progress.of(p);
        while(progress.stage()<6)progress.advance(Economy.Skill.ARM);
        Item a=Relics.III.get(),b=Items.ENDER_EYE,c=Items.DIAMOND,d=Items.ENDER_CHEST;
        var input=CraftingInput.of(3,3,List.of(a,b,a,c,d,c,a,b,a).stream().map(ItemStack::new).toList());
        var recipe=level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,input,level).orElseThrow();
        var key=recipe.value().assemble(input,p.registryAccess());
        require(key.is(Relics.DOMAIN.get()),"real 3x3 domain recipe");
        p.setItemInHand(InteractionHand.MAIN_HAND,key);
        source=home.offset(0,1,3);
        soil=home.offset(2,0,2);
        neighbor=home.offset(-2,0,3);
        far=home.offset(18,0,0);
        level.setBlockAndUpdate(source.below(),Blocks.CHEST.defaultBlockState());
        for(int i=0;i<27;i++)
            ((ChestBlockEntity)level.getBlockEntity(source.below())).setItem(i,new ItemStack(Items.ENDER_PEARL,7));
        var diamond=place(p,level,source,Economy.Line.DIAMOND,37,"refine");
        place(p,level,soil,Economy.Line.SOIL,0,"produce");
        var stranger=guest(p,level);
        var foreign=place(stranger,level,neighbor,Economy.Line.GOLD,9,"overflow");
        place(p,level,far,Economy.Line.IRON,0,"produce");
        require(DomainMove.nearby(p).size()==2,"only two owned nearby machines");
        foreign.use(p);
        foreign.switchMode(p);
        require(foreign.stored()==9 && foreign.mode()==Economy.Mode.PRODUCE && !p.gameMode.destroyBlock(neighbor),
                "no foreign stock, mode or breaking in overworld");
        var books=DomainPlots.get(realm);
        var own=books.claim(realm,p.getUUID());
        var other=books.claim(realm,guest);
        slot=own.slot;
        require(slot!=other.slot && (own.x&15)==0 && (own.z&15)==0,"distinct chunk-aligned plots");
        require(own.contains(own.at(47,0,47)) && !own.contains(own.at(48,0,47)) &&
                !own.contains(own.at(0,0,-1)),"precisely 3x3 chunks");
        require(!Domain.canEdit(realm,other.at(6,2,6),p) &&
                Domain.canEdit(realm,own.landing(),p) && Domain.canEdit(realm,own.at(6,2,6),p),"plot protected, owner may build at the center");
        books.tickets(realm,guest,false);
        protectedCell=own.at(24,2,29);
        realm.setBlockAndUpdate(protectedCell,Blocks.DIAMOND_BLOCK.defaultBlockState());
        var before=diamond.saveWithoutMetadata(p.registryAccess());
        require(DomainMove.move(p,realm,other,List.of(diamond))==DomainMove.FAILED,"foreign plot rejected");
        require(DomainMove.move(p,realm,own,Collections.nCopies(35938,diamond))==DomainMove.FULL,"not enough space aborts before mutation");
        require(DomainMove.move(p,realm,own,List.of(diamond,diamond))==DomainMove.FAILED,"duplicate source rejected before removal");
        require(DomainMove.move(p,realm,own,DomainMove.nearby(p),own.landing(),()->false)==DomainMove.FAILED,
                "vetoed dimension transfer rolls all mills back");
        var restored=((MillEntity)level.getBlockEntity(source));
        require(restored!=null && before.equals(restored.saveWithoutMetadata(p.registryAccess())),"restored original data");
        var hit=new BlockHitResult(source.getCenter(),Direction.UP,source,false);
        p.getInventory().setItem(11,new ItemStack(Items.DIAMOND,17));
        p.gameMode.useItemOn(p,level,key,InteractionHand.MAIN_HAND,hit);
        var entry=progress.domainEntry();
        require(entry!=null && entry.moveMills() && p.level()==level && !level.isEmptyBlock(source),
                "right click starts an animation without moving machines");
        require(!progress.serializeNBT(p.registryAccess()).contains("domain_start"),"no pending travel persists on disk");
        p.getMainHandItem().use(level,p,InteractionHand.MAIN_HAND);
        require(progress.domainEntry()==entry,"second use does not restart or repeat travel");
    }

    static void arrived(ServerPlayer p) {
        var realm=p.server.getLevel(Domain.KEY);
        var own=DomainPlots.get(realm).plot(p.getUUID());
        var level=p.server.overworld();
        var progress=Progress.of(p);
        require(p.level()==realm && Combat.safe(realm,p.blockPosition()) && level.isEmptyBlock(source) && level.isEmptyBlock(soil),
                "both machines and owner arrive together at a clear landing");
        require(p.getInventory().getItem(11).getCount()==17 && p.getMainHandItem().is(Relics.DOMAIN.get()),
                "inventory and domain key preserved");
        require(level.getBlockEntity(far) instanceof MillEntity && level.getBlockEntity(neighbor) instanceof MillEntity foreign
                && !foreign.ownedBy(p),"foreign and distant machines untouched");
        require(((ChestBlockEntity)level.getBlockEntity(source.below())).getItem(0).getCount()==7,"chest untouched");
        require(level.getEntitiesOfClass(ItemEntity.class,new AABB(source).inflate(4)).isEmpty(),"no stock spilled");
        require(realm.getBlockState(protectedCell).is(Blocks.DIAMOND_BLOCK),"occupied bay untouched");
        int mills=0;
        for(int dx=0;dx<3;dx++)for(int dz=0;dz<3;dz++)for(var be:realm.getChunk((own.x>>4)+dx,(own.z>>4)+dz).getBlockEntities().values()){
            if(!(be instanceof MillEntity m))continue;
            mills++;
            require(m.ownedBy(p) && own.contains(m.getBlockPos()),"preserved owner and location");
            if(m.line==Economy.Line.DIAMOND)moved=m.getBlockPos();
            if(m.line==Economy.Line.SOIL)auto=m.getBlockPos();
        }
        require(mills==2 && auto!=null && moved!=null,"exactly two live machines in domain");
        require(moved.subtract(auto).equals(source.subtract(soil)), "preserved exact horizontal offsets and height difference");
        var carried=((MillEntity)realm.getBlockEntity(moved)).saveWithoutMetadata(p.registryAccess());
        require(carried.getInt("stored")==37 && carried.getInt("work")>25 && carried.getInt("fraction")==19,
                "stock, accrued work and fraction preserved");
        realm.setBlockAndUpdate(auto.below(),Blocks.CHEST.defaultBlockState());
        var visitor=guest(p,realm);
        visitor.setPos(moved.getCenter());
        var target=(MillEntity)realm.getBlockEntity(moved);
        target.use(visitor);
        target.switchMode(visitor);
        var attempt=NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(realm,moved,target.getBlockState(),visitor));
        require(attempt.isCanceled() && target.stored()==37 && target.refining(),"visitor cannot use or break a mill");
        idleMachine=own.at(6,2,6);
        place(visitor,realm,idleMachine,Economy.Line.SOIL,0,"produce");
        output=progress.output();
        p.inventoryMenu.broadcastChanges();
        WorkshopNet.sync(p,false);
    }

    static void tick(){
        if(ticks>500)throw new AssertionError("domain timeout "+state);
        if(state==2) switch(ticks){
            case 1->server(DomainCheck::setup);
            case 7->{mc.gui.getChat().clearMessages(true);mc.getToasts().clear();mc.player.setXRot(14);mc.player.setYRot(0);}
            case 18->{
                require(Progress.of(mc.player).domainEntry()!=null,"client has live entry animation");
                capture("domain-expanding");
            }
            case 37->{
                capture("domain-radius");
                server(p->require(p.level().dimension()==Level.OVERWORLD && !p.level().isEmptyBlock(source),
                        "mills stay active until collapse"));
            }
            case 45->capture("domain-fold");
            case 69->server(DomainCheck::arrived);
            case 78->server(p->require(Domain.leave(p),"can return with the domain command"));
            case 99->server(p->{
                place(p,p.serverLevel(),soil,Economy.Line.SOIL,0,"produce");
                p.getMainHandItem().use(p.serverLevel(),p,InteractionHand.MAIN_HAND);
                p.getInventory().selected=1;
            });
            case 113->server(p->{
                require(Progress.of(p).domainEntry()==null && !p.level().isEmptyBlock(soil),"putting key away cancels transfer");
                p.getInventory().selected=0;
            });
            case 159->server(p->{
                var level=p.server.getLevel(Domain.KEY);
                var chest=(ChestBlockEntity)level.getBlockEntity(auto.below());
                require(chest.getItem(0).is(Items.DIRT),"machine exports to chest while owner is in overworld");
                checkRunning(p,"Overworld");
                p.setShiftKeyDown(true);
                p.getMainHandItem().use(p.serverLevel(),p,InteractionHand.MAIN_HAND);
                p.setShiftKeyDown(false);
            });
            case 221->{
                require(mc.level.dimension()==Domain.KEY && Progress.of(mc.player).domainSlot()==slot,"shift-use enters shared domain");
                server(p->require(p.server.overworld().getBlockEntity(soil) instanceof MillEntity,
                        "sneak at activation keeps the nearby mill behind"));
                require(mc.level.getBlockEntity(moved) instanceof MillEntity,"client has moved machine in dimension");
                mc.gui.getChat().clearMessages(true);mc.getToasts().clear();
                mc.player.setXRot(13);mc.player.setYRot(0);
            }
            case 240->capture("domain-arrival");
            case 248->server(p->{
                var at=DomainPlots.get(p.serverLevel()).plot(p.getUUID()).landing();
                p.teleportTo(p.serverLevel(),at.getX()+.5,at.getY()+18,at.getZ()-15.5,0,48);
                p.getAbilities().mayfly=true;p.getAbilities().flying=true;p.onUpdateAbilities();
            });
            case 266->{mc.options.hideGui=true;mc.player.setXRot(48);mc.player.setYRot(0);}
            case 282->capture("domain-bays");
            case 290->{
                mc.options.hideGui=false;
                server(p->{
                    p.getAbilities().mayfly=false;p.getAbilities().flying=false;p.onUpdateAbilities();
                    var at=DomainPlots.get(p.serverLevel()).plot(p.getUUID()).landing();
                    p.teleportTo(at.getX()+.5,at.getY(),at.getZ()+.5);
                });
            }
            case 303->PowerCheck.reload();
        }
        if(state==10)switch(ticks) {
            case 35->server(p->{
                require(released,"logout removed all nine tickets before saving player");
                require(tickets(p.serverLevel())==9,"logging in renewed just the owner tickets");
                require(p.serverLevel().dimension()==Domain.KEY,"saved inside correct dimension");
                var w=p.serverLevel();
                var plots=DomainPlots.get(w);
                require(plots.plot(p.getUUID()).slot==slot && plots.plot(guest).slot!=slot,"persistent unique plots");
                var m=(MillEntity)w.getBlockEntity(moved);
                require(m.ownedBy(p) && m.stored()==37 && m.refining(),"no reinitialization or lost inventory on relog");
                var pad=plots.plot(p.getUUID()).landing();
                p.teleportTo(pad.getX(),30,pad.getZ());
            });
            case 50->server(p->{
                require(p.getY()>=65,"void recovery");
                p.getMainHandItem().use(p.serverLevel(),p,InteractionHand.MAIN_HAND);
            });
            case 75->{
                require(mc.level.dimension()==Level.OVERWORLD && mc.player.blockPosition().equals(home),"return to original overworld site");
                require(mc.player.getMainHandItem().is(Relics.DOMAIN.get()),"key not consumed");
                server(p->{
                    RouteTest.platform(p,p.server.getLevel(Level.NETHER),new BlockPos(0,112,0));
                    previousChest=count(p.server.getLevel(Domain.KEY));
                    output=Progress.of(p).output();
                });
            }
            case 211 -> server(p->{
                require(p.level().dimension()==Level.NETHER,"owner in Nether");
                checkRunning(p,"Nether");
                RouteTest.platform(p,p.server.getLevel(Level.END),new BlockPos(102,91,0));
            });
            case 347 -> {
                server(p->{
                    require(p.level().dimension()==Level.END,"owner in End");
                    checkRunning(p,"End");
                    var homeWorld=p.server.overworld();
                    homeWorld.getChunkAt(home);
                    p.teleportTo(homeWorld,home.getX()+.5,home.getY(),home.getZ()+.5,0,0);
                });
            }
            case 460 -> {
                require(mc.level.dimension()==Level.OVERWORLD && mc.player.blockPosition().equals(home),
                        "owner back at home before closing");
                finish();
            }
        }
    }
}
