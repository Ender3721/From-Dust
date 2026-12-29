package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.TrialCheck.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** A fully occupied centre, elevated off-centre core and two players' machines
 * adjacent to each other. Mocks only elapsed time and phase transition. */
final class CollisionCheck {
    static BlockPos main,foreign,box,core;
    static void setup(ServerPlayer p) {
        arrive(p);
        var w=p.serverLevel();
        core=plot.at(5,4,36);
        var platform=core.below();
        w.setBlockAndUpdate(platform,Blocks.COPPER_BLOCK.defaultBlockState());
        p.teleportTo(platform.getX()+.5,platform.getY()+1,platform.getZ()+.5);
        for(int i=22;i<=25;i++)for(int j=22;j<=25;j++)for(int h=1;h<=3;h++)
            w.setBlockAndUpdate(plot.at(i,h,j),Blocks.COBBLESTONE.defaultBlockState());
        for(int i=1;i<36;i++) if(p.getInventory().getItem(i).isEmpty()) p.getInventory().setItem(i,new ItemStack(Items.PAPER,64));
        p.getInventory().selected=0;
        p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(SummoningCore.CORE.get()));
        useAt(p,platform);
        require(w.getBlockState(core).is(SummoningCore.CORE.get()) && p.getMainHandItem().isEmpty(),"any legal location including elevated far side usable");
        useAt(p,core);
        require(w.isEmptyBlock(core) && Progress.of(p).inTrial() && !p.blockPosition().equals(plot.landing())
                && Combat.safe(w,p.blockPosition()),"player rerouted to clear standing space");
        checkStart(p,true);
        require(w.noCollision(boss,boss.getBoundingBox()) && boss.distanceTo(p)>4,"clear spawn and no overlap");
        main=plot.at(12,1,12);
        foreign=main.east();
        box=main.west();
        DomainCheck.place(p,w,main,Economy.Line.IRON,91,"refine");
        DomainCheck.place(visitor,w,foreign,Economy.Line.IRON,57,"refine");
        w.setBlockAndUpdate(box,Blocks.CHEST.defaultBlockState());
        touch();
        Progress.of(p).restTicks=1;
    }
    static void touch(){boss.setPos(main.getX()+.5,main.getY()+.02,main.getZ()+.5);}
    static void tick() {
        if(state==10 && ticks==24) {
            server(p->{
                var inv=p.getInventory();
                require(!Progress.root(p).unclaimed.isEmpty(),"offline vault survives save and rejoin");
                inv.setItem(5,ItemStack.EMPTY);
                p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack(),"mcmod reclaim");
                require(inv.countItem(Items.IRON_INGOT)==64 && !Progress.root(p).unclaimed.isEmpty(),"first free slot reclaims 64");
                inv.setItem(6,ItemStack.EMPTY);
                require(TrialReturns.claim(p)==27 && inv.countItem(Items.IRON_INGOT)==91 && Progress.root(p).unclaimed.isEmpty(),
                    "reclaim exact remaining 27 and no loss");
                require(TrialReturns.claim(p)==0 && inv.countItem(Items.IRON_INGOT)==91,"claim is idempotent");
            });
            finish();
            return;
        }
        if(state!=2) return;
        switch(ticks){
            case 1->server(TrialCheck::enter);
            case 31->server(CollisionCheck::setup);
            case 41->server(p->{
                require(!boss.resting() && p.level().getBlockEntity(main) instanceof MillEntity,"awake phase one cannot break");
                FinalTrial.round(p,boss,2);
                touch();
            });
            case 53->server(p->{
                require(boss.resting() && p.level().getBlockEntity(main) instanceof MillEntity,"phase two production protected during 60s rest");
                Progress.of(p).restTicks=1;
            });
            case 61->server(p->{
                require(!boss.resting() && p.level().isEmptyBlock(main),"physical second phase collision removed machine");
                require(p.level().getBlockEntity(foreign) instanceof MillEntity m && m.stored()==57
                        && p.level().getBlockState(box).is(Blocks.CHEST),"other player's machine and chest never damaged");
                require(p.serverLevel().getEntitiesOfClass(ItemEntity.class,new AABB(main).inflate(3)).isEmpty(),"no collectible loot during trial");
                var copy=new Progress();
                copy.deserializeNBT(p.registryAccess(),Progress.root(p).serializeNBT(p.registryAccess()));
                require(copy.vault.getInt("broken")==1 && copy.vault.getLong("stock")==91
                        && !copy.unclaimed.isEmpty() && !copy.snapshot(p.registryAccess(),false).contains("trial_returns"),
                        "lossless private recovery from the sealed trial");
                require(TrialReturns.claim(p)==0 && p.getInventory().isEmpty(),"no early claim");
                require(FinalTrial.abort(p),"abandon ends trial and returns machines");
                var inv=p.getInventory();
                require(inv.countItem(Machines.block(Economy.Line.IRON).asItem())==1 && inv.countItem(Items.IRON_INGOT)==0
                        && !Progress.root(p).unclaimed.isEmpty(),"only empty slot gets machine first, stock retained");
            });
            case 75->{
                if(mc.screen!=null)mc.screen.onClose();
                PowerCheck.reload();
            }
        }
    }
}
