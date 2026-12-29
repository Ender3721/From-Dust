package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import java.math.BigInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;

final class FinalGearCheck {
    private static final Gear.Kind[] ARMOR={Gear.Kind.HELMET,Gear.Kind.CHESTPLATE,Gear.Kind.LEGGINGS,Gear.Kind.BOOTS};
    private static final EquipmentSlot[] AT={EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    static void gear(ServerPlayer p) {
        var inv=p.getInventory();
        inv.clearContent();
        var d=Progress.of(p);
        for(int i=0;i<4;i++) {
            p.setItemSlot(AT[i],new ItemStack(Gear.item(ARMOR[i],4)));
            p.setHealth(20);
            p.invulnerableTime=0;
            int percentage=i<3?(i+1)*10:80;
            require(p.hurt(p.damageSources().magic(),10F) && Math.abs(p.getHealth()-(10+percentage*.1))<.02,
                    "actual magic reduction "+percentage+"% hp="+p.getHealth());
        }
        inv.clearContent();p.setHealth(20);
        var world=p.serverLevel();
        var table=p.blockPosition().east(2);
        world.setBlockAndUpdate(table,Blocks.ENCHANTING_TABLE.defaultBlockState());
        var access=ContainerLevelAccess.create(world,table);
        p.giveExperienceLevels(120);
        var pool=p.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        for(var k:Gear.Kind.values()) {
            var original=new ItemStack(Gear.item(k,4));
            var menu=new EnchantmentMenu(42,inv,access);
            menu.getSlot(0).set(original);
            menu.getSlot(1).set(new ItemStack(Items.LAPIS_LAZULI,3));
            int choice=-1;
            for(int i=0;i<3;i++) if(menu.enchantClue[i]>=0) choice=i;
            require(choice>=0 && menu.clickMenuButton(p,choice) && menu.getSlot(0).getItem().isEnchanted(),"real table accepted final "+k);
            inv.setItem(9+k.ordinal(),menu.getSlot(0).getItem().copy());
        }
        var anvil=new AnvilMenu(12,inv,access);
        var silk=pool.getHolderOrThrow(Enchantments.SILK_TOUCH);
        anvil.getSlot(0).set(new ItemStack(Gear.item(Gear.Kind.PICKAXE,4)));
        anvil.getSlot(1).set(EnchantedBookItem.createForEnchantment(new EnchantmentInstance(silk,1)));
        anvil.createResult();
        var tool=anvil.getSlot(2).getItem().copy();
        require(tool.getEnchantmentLevel(silk)==1,"anvil accepts silk book");
        tool.setDamageValue(33);
        tool.set(DataComponents.CUSTOM_NAME,Component.literal("试炼 · 逐星"));
        inv.selected=0;inv.setItem(0,tool);
        inv.setItem(1,new ItemStack(Gear.item(Gear.Kind.SWORD,4)));
        var old=new ItemStack(Gear.item(Gear.Kind.SWORD,3));
        old.enchant(pool.getHolderOrThrow(Enchantments.SHARPNESS),3);
        inv.setItem(2,old);
        inv.setItem(3,new ItemStack(Relics.FINAL.get(),12));
        inv.setItem(4,new ItemStack(Backpacks.FINAL.get()));
        inv.setItem(5,new ItemStack(SummoningCore.CORE.get()));
        inv.setItem(6,new ItemStack(SummoningCore.METAL.get(),8));
        for(int i=0;i<4;i++)p.setItemSlot(AT[i],inv.getItem(9+ARMOR[i].ordinal()).copy());
        while(d.stage()<8)d.advance(Economy.Skill.ARM);
        p.inventoryMenu.broadcastChanges();
        WorkshopNet.sync(p,false);
    }
    static void check(ServerPlayer p) {
        var inv=p.getInventory();
        var pool=p.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        int[] sizes={7,4,5,4,4,6,4,5,7};
        for(var k:Gear.Kind.values()) {
            var stack=inv.getItem(9+k.ordinal());
            var e=stack.getEnchantments();
            require(e.keySet().size()==sizes[k.ordinal()] && e.keySet().stream().allMatch(h->e.getLevel(h)==10)
                            && e.getLevel(pool.getHolderOrThrow(Enchantments.MENDING))==10,
                    "all compatible boons X for "+k+" "+e.keySet().size());
        }
        require(!inv.getItem(1).isEnchanted() && inv.getItem(2).getEnchantmentLevel(pool.getHolderOrThrow(Enchantments.SHARPNESS))==3,
                "plain final gear and enchanted tier III left unchanged");
        require(inv.getItem(0).getEnchantmentLevel(pool.getHolderOrThrow(Enchantments.SILK_TOUCH))==10 &&
                inv.getItem(0).getEnchantmentLevel(pool.getHolderOrThrow(Enchantments.FORTUNE))==0,"original silk selected");
        var modes=FinalEnchantments.modes(p);
        require(modes.size()==6 && !FinalEnchantments.cycle(p,0,-1) && !FinalEnchantments.cycle(p,1000,1),"modes + stale packets refused");
    }
    static void verifySwitch(ServerPlayer p) {
        var held=p.getMainHandItem();
        var pool=p.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        require(held.getEnchantmentLevel(pool.getHolderOrThrow(Enchantments.SILK_TOUCH))==0 &&
                held.getEnchantmentLevel(pool.getHolderOrThrow(Enchantments.FORTUNE))==10,"GUI switched to fortune only");
        var upgraded=Reforging.improve(held,11);
        require(upgraded.getEnchantments().equals(held.getEnchantments()) && Reforging.level(upgraded).intValueExact()==11
                && upgraded.getDamageValue()==33 && upgraded.getHoverName().getString().equals("试炼 · 逐星")
                && upgraded.getMaxDamage()>held.getMaxDamage(),"reforge keeps switched X, name and damage");
        p.setItemSlot(EquipmentSlot.MAINHAND,upgraded);
        for(var row:FinalEnchantments.modes(p)) {
            require(FinalEnchantments.cycle(p,row.id(),row.expected()),"cycle "+row.slot()+" "+row.id());
            require(!FinalEnchantments.cycle(p,row.id(),row.expected()),"no replay");
        }
        require(p.getMainHandItem().getEnchantmentLevel(pool.getHolderOrThrow(Enchantments.SILK_TOUCH))==10,
                "repeat switch and enchant X survives");
    }
    static void mine(ServerPlayer p,int shape) {
        var d=Progress.of(p);
        var w=p.serverLevel();
        var target=p.blockPosition().south(2).above();
        require(d.miningMode(p)==shape,"M switched to "+shape);
        var block=shape==2?Blocks.STONE:Blocks.DIAMOND_ORE;
        for(int i=-2;i<=2;i++) for(int j=-2;j<=2;j++) for(int z=0;z<(shape==2?1:3);z++)
            w.setBlockAndUpdate(target.offset(i,j,z),block.defaultBlockState());
        d.face=Direction.NORTH; d.aimed=target;
        require(p.gameMode.destroyBlock(target),"mine target");
        int removed=0;
        for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++)for(int z=0;z<(shape==2?1:3);z++)
            if(w.isEmptyBlock(target.offset(i,j,z)))removed++;
        require(removed==(shape==2?25:64),"real "+(shape==2?"5x5":"vein cap")+" mined "+removed);
        if(shape==3) {
            var hand=p.getMainHandItem();
            p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Gear.item(Gear.Kind.PICKAXE,3)));
            require(d.miningMode(p)==0,"tier III cannot retain exclusive mining");
            p.setItemSlot(EquipmentSlot.MAINHAND,hand);
        }
    }
    static void tick(){
        // Wait out the vanilla login shield before measuring actual magic damage.
        switch(ticks-80) {
            case 1->server(FinalGearCheck::gear);
            case 17->{server(FinalGearCheck::check);GearCheck.clear();key(GLFW.GLFW_KEY_J);}
            case 28->{
                require(mc.screen instanceof dev.ender3721.mcmod.client.AttuneScreen,"J mode selector");
                capture("v8-enchant");
            }
            case 31->{
                var screen=mc.screen;
                require(screen.mouseClicked(screen.width/2,(screen.height-220)/2+54,0),"click first mode");
            }
            case 39->capture("v8-switch");
            case 43->{mc.screen.onClose();server(FinalGearCheck::verifySwitch);}
            case 54,61->key(GLFW.GLFW_KEY_M);
            case 72->server(p->mine(p,2));
            case 84->key(GLFW.GLFW_KEY_M);
            case 95->server(p->mine(p,3));
            case 106->key(GLFW.GLFW_KEY_M);
            case 118->{require(Progress.of(mc.player).miningMode(mc.player)==0,"cycle to single");finish();}
        }
    }
}
