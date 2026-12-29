package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import java.util.HashSet;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;

final class CreativeCheck {
    static final long TOTAL=1_001_001_000L;
    static CreativeModeInventoryScreen screen() {
        if (!(mc.screen instanceof CreativeModeInventoryScreen menu)) throw new AssertionError("creative inventory "+mc.screen);
        return menu;
    }
    static void selectWorkshop() {
        var s=screen();
        var tab=WorkshopTab.WORKSHOP.get();
        var items=new HashSet<Item>();
        for(var i : BuiltInRegistries.ITEM)
            if(BuiltInRegistries.ITEM.getKey(i).getNamespace().equals(McMod.ID))items.add(i);
        require(items.size()==65 && tab.getDisplayItems().size()==items.size(),"all 65 registered mod items visible");
        var search=BuiltInRegistries.CREATIVE_MODE_TAB.get(CreativeModeTabs.SEARCH);
        for(var stack : tab.getDisplayItems()) {
            if (!items.remove(stack.getItem()) || !search.contains(stack) || stack.getCount()!=1)
                throw new AssertionError("missing in global search or duplicate "+stack);
        }
        require(items.isEmpty(),"one entry per item and all stacks included in vanilla search");
        var button=s.children().stream().filter(b->b instanceof Button btn && btn.getMessage().getString().equals(">"))
                .map(b->(Button)b).findFirst().orElseThrow();
        button.onPress();
        int x=s.getGuiLeft()+12, y=s.getGuiTop()-14;
        s.mouseClicked(x,y,0);
        s.mouseReleased(x,y,0);
        var contents=s.getMenu().items;
        require(contents.size()==65 && contents.getFirst().is(DustBottle.SMALL.get())
                && contents.get(2).is(DustBottle.LARGE.get()),"page 2 bottle icon opens ordered workshop");
        for (int rank=1;rank<=4;rank++)
            for(var kind:Gear.Kind.values()) if (!contents.get(18+(rank-1)*9+kind.ordinal()).is(Gear.item(kind,rank)))
                throw new AssertionError("equipment row "+rank);
        log("ok four complete equipment rows, all mills below");
    }
    static void query() {
        var s=screen();
        for(char c:"增量之瓶".toCharArray()) s.charTyped(c,0);
        var items=s.getMenu().items;
        require(items.size()==3 && items.stream().allMatch(st->st.getItem() instanceof DustBottle),
                "Chinese creative search shows exactly three bottles");
        for (int i=0;i<3;i++) {
            var stack=items.get(i);
            String unit=new String[]{"1K","1M","1B"}[i];
            String name=new String[]{"小型","中型","大型"}[i]+"增量之瓶 · "+unit;
            require(stack.getHoverName().getString().equals(name),"exact localized name and denomination "+unit);
        }
    }
    static void slot(int id) {
        var s=screen();
        var slot=s.getMenu().getSlot(id);
        int x=s.getGuiLeft()+slot.x+6, y=s.getGuiTop()+slot.y+6;
        s.mouseClicked(x,y,0);
        s.mouseReleased(x,y,0);
    }
    static void select(int i) {
        slot(i);
        slot(45+i);
    }
    static void drink(int slot) {
        mc.player.getInventory().selected=slot;
        require(mc.player.getMainHandItem().getItem() instanceof DustBottle,"picked up bottle "+slot);
        require(mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND).consumesAction(),"use bottle "+slot);
    }
    static void backToSurvival(ServerPlayer p) {
        var d=Progress.of(p);
        require(d.dust()==TOTAL && d.lifetime()==TOTAL && d.output()==0 && d.recentProduction()==0,
                "face values bypass 37% bonus, machine history and production count");
        for(int i=0;i<3;i++)require(p.getInventory().getItem(i).getCount()==1,"reusable creative bottle "+i);
        var pos=p.blockPosition().east(2);
        p.serverLevel().setBlockAndUpdate(pos,Blocks.DIAMOND_ORE.defaultBlockState());
        require(p.gameMode.destroyBlock(pos) && p.level().getBlockState(pos).isAir() && d.dust()==TOTAL,
                "stage zero creative instant breaks ore without getting dust");
        p.setGameMode(GameType.SURVIVAL);
        p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(DustBottle.MEDIUM.get(),2));
        p.inventoryMenu.broadcastChanges();
        WorkshopNet.sync(p,false);
    }
    static void finishDrinks(ServerPlayer p) {
        var d=Progress.of(p);
        require(d.dust()==TOTAL+1_001_000 && p.getMainHandItem().isEmpty() && p.getOffhandItem().getCount()==1,
                "survival uses one item in either hand including last bottle");
        require(d.recentProduction()==0 && d.forecast()==0 && d.dustBonus().intValue()==37,"bottles leave output and equipped bonus untouched");
        var trial=new Progress();
        trial.phase=2;
        trial.redeem(DustBottle.LARGE.get());
        require(trial.dust()==1_000_000_000L && d.dust()==TOTAL+1_001_000,"bottle only affects current temporary wallet");
    }
    static void tick() {
        if (state==10 && ticks>30) {
            require(Progress.of(mc.player).dust()==TOTAL+1_001_000 && mc.player.getOffhandItem().getCount()==1,
                    "bottle count and exact credit survive save and reload");
            finish();return;
        }
        if(state!=2)return;
        switch(ticks) {
            case 1 -> server(p->{
                p.setItemSlot(EquipmentSlot.CHEST,Reforging.improve(new ItemStack(Gear.item(Gear.Kind.CHESTPLATE,2)),37));
                p.setGameMode(GameType.CREATIVE);
                p.inventoryMenu.broadcastChanges();
            });
            case 12 -> {mc.gui.getChat().clearMessages(true);key(GLFW.GLFW_KEY_E);}
            case 19 -> selectWorkshop();
            case 25 -> capture("v9-creative");
            case 28 -> query();
            case 32 -> capture("v9-search");
            case 36 -> {select(0);select(1);select(2);}
            case 42 -> screen().onClose();
            case 54 -> drink(0);
            case 63 -> {
                require(Progress.of(mc.player).dust()==1000,"creative sync 1K");
                drink(1);
            }
            case 72 -> {
                require(Progress.of(mc.player).dust()==1_001_000,"creative sync 1M");
                drink(2);
            }
            case 79 -> {
                require(Progress.of(mc.player).dust()==TOTAL,"creative sync 1B");
                capture("v9-balance");
            }
            case 88 -> server(CreativeCheck::backToSurvival);
            case 100 -> drink(0);
            case 110 -> mc.gameMode.useItem(mc.player,InteractionHand.OFF_HAND);
            case 123 -> server(CreativeCheck::finishDrinks);
            case 129 -> PowerCheck.reload();
        }
    }
}
