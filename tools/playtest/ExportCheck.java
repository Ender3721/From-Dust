package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import java.math.BigInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

final class ExportCheck {
    static BlockPos here,far;
    static BigInteger huge=BigInteger.TEN.pow(30);
    static void craft(ServerPlayer p){
        var w=p.serverLevel();
        var inv=p.getInventory(); inv.clearContent();
        var table=p.blockPosition().west(2);
        var state=Blocks.CRAFTING_TABLE.defaultBlockState();
        w.setBlockAndUpdate(table,state);
        p.openMenu(state.getMenuProvider(w,table));
        var menu=p.containerMenu;
        for(int i=1;i<=9;i++)menu.getSlot(i).set(new ItemStack(Relics.III.get(),8));
        require(menu.getSlot(0).getItem().is(SummoningCore.METAL.get().asItem()),"9 III ingots per block");
        menu.clicked(0,0,ClickType.QUICK_MOVE,p);
        var blocks=SummoningCore.METAL.get().asItem();
        require(inv.countItem(blocks)==8 && inv.countItem(Relics.III.get())==0,"72 ingots yield 8 blocks");
        for(int i=1;i<=9;i++) {
            if(i==5)menu.getSlot(i).set(new ItemStack(Relics.DOMAIN.get()));
            else menu.getSlot(i).set(inv.removeItem(inv.findSlotMatchingUnusedItem(new ItemStack(blocks)),1));
        }
        require(menu.getSlot(0).getItem().is(SummoningCore.CORE.get().asItem()),"core pattern matches");
        menu.clicked(0,0,ClickType.QUICK_MOVE,p);
        for(int i=1;i<=9;i++)require(menu.getSlot(i).getItem().isEmpty(),"no remainder at "+i);
        p.closeContainer();
        require(inv.countItem(SummoningCore.CORE.get().asItem())==1 && inv.countItem(Relics.DOMAIN.get())==0
                && inv.countItem(blocks)==0,"one core and no returned center");
        inv.clearContent();
        inv.selected=0;
        var bag=new ItemStack(Backpacks.FINAL.get());
        bag.set(Backpacks.CONTENTS.get(),PackData.EMPTY.replace(431,new ItemStack(Items.IRON_INGOT),huge));
        inv.setItem(0,bag);
        here=p.blockPosition().south(2).above();
        far=here.south(18);
        w.setBlockAndUpdate(here.below(),Blocks.CHEST.defaultBlockState());
        DomainCheck.place(p,w,here,Economy.Line.IRON,127,"refine");
        DomainCheck.place(p,w,far,Economy.Line.IRON,12,"refine");
        p.inventoryMenu.broadcastChanges();
    }
    static int inBox(ServerPlayer p){
        return ((ChestBlockEntity)p.level().getBlockEntity(here.below())).getItem(0).getCount();
    }
    static void toggle(ServerPlayer p,InteractionHand hand){
        p.setShiftKeyDown(true);
        p.getItemInHand(hand).use(p.serverLevel(),p,hand);
        p.setShiftKeyDown(false);
    }
    static void tick() {
        switch(ticks) {
            case 1 -> server(ExportCheck::craft);
            case 18 -> server(p->{
                var w=p.serverLevel();
                var data=Backpacks.read(p.getMainHandItem());
                require(data.used()==1 && data.count(431).equals(huge.add(BigInteger.valueOf(127))) && inBox(p)==0,
                        "near owner's final pack merges into eighth page before chest, no duplicate");
                require(((MillEntity)w.getBlockEntity(far)).stored()==12,"distant machines untouched");
                var mill=(MillEntity)w.getBlockEntity(here);
                require(mill.stored()==0,"stock removed once");
                DomainCheck.guest=java.util.UUID.randomUUID();
                var other=DomainCheck.guest(p,w);
                other.setPos(p.position());
                other.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Backpacks.FINAL.get()));
                require(!Backpacks.collect(other,mill,1),"no collection from other player's machine");
                p.getMainHandItem().use(w,p,InteractionHand.MAIN_HAND);
                var bag=(PackMenu)p.containerMenu;
                require(bag.pages()==8 && bag.clickMenuButton(p,7),"open last page");
                DomainCheck.place(p,w,here,Economy.Line.IRON,19,"refine");
            });
            case 36 -> {
                require(mc.player.containerMenu instanceof PackMenu page && page.count(53).equals(huge.add(BigInteger.valueOf(146)))
                        && page.getSlot(53).getItem().is(Items.IRON_INGOT),"external deposit refreshes open client menu");
                capture("v8-collection");
                mc.screen.onClose();
            }
            case 42 -> server(p->{
                toggle(p,InteractionHand.MAIN_HAND);
                require(!Backpacks.automatic(p.getMainHandItem()),"manual toggle");
                DomainCheck.place(p,p.serverLevel(),here,Economy.Line.IRON,17,"refine");
            });
            case 60 -> server(p->{
                require(inBox(p)==17 && Backpacks.read(p.getMainHandItem()).count(431).equals(huge.add(BigInteger.valueOf(146))),
                        "disabled pack leaves normal chest output");
                var bag=p.getMainHandItem();
                p.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
                p.setItemSlot(EquipmentSlot.OFFHAND,bag);
                toggle(p,InteractionHand.OFF_HAND);
                require(Backpacks.automatic(p.getOffhandItem()),"toggle on in offhand");
                DomainCheck.place(p,p.serverLevel(),here,Economy.Line.IRON,27,"refine");
            });
            case 78 -> server(p->{
                require(inBox(p)==17 && Backpacks.read(p.getOffhandItem()).count(431).equals(huge.add(BigInteger.valueOf(173))),
                        "offhand auto works and cannot draw old chest inventory");
                var full=PackData.EMPTY;
                for(int i=0;i<432;i++)full=full.replace(i,new ItemStack(Items.PAPER),BigInteger.ONE);
                p.getOffhandItem().set(Backpacks.CONTENTS.get(),full);
                DomainCheck.place(p,p.serverLevel(),here,Economy.Line.IRON,34,"refine");
            });
            case 98->{
                server(p->require(inBox(p)==51 && Backpacks.read(p.getOffhandItem()).used()==432,"full pack passes unmatched stock to chest"));
                finish();
            }
        }
    }
}
