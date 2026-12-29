package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import java.math.BigInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import dev.ender3721.mcmod.client.ForgeScreen;

final class RefinementCheck {
    static BlockPos bench,table;
    static ItemStack testPiece;
    static long start=500_000_000;
    static double stat(ItemStack stack,EquipmentSlot slot,net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr) {
        double[] amount={0};
        stack.getAttributeModifiers().forEach(slot,(key,value)->{if(key.equals(attr)) amount[0]+=value.amount();});
        return amount[0];
    }
    static void setup(ServerPlayer p) {
        var world=p.serverLevel(); var reg=p.registryAccess();
        table=p.blockPosition().offset(2,0,0);bench=p.blockPosition().offset(0,0,2);
        world.setBlockAndUpdate(table,Blocks.ENCHANTING_TABLE.defaultBlockState());
        world.setBlockAndUpdate(bench,IncrementForge.BLOCK.get().defaultBlockState());
        p.setYRot(0);
        p.giveExperienceLevels(200);
        var access=ContainerLevelAccess.create(world,table);
        var pool=reg.registryOrThrow(Registries.ENCHANTMENT);
        for(int tier=1;tier<=3;tier++) for(var kind:Gear.Kind.values()) {
            var original=new ItemStack(Gear.item(kind,tier));
            var enchant=new EnchantmentMenu(9,p.getInventory(),access);
            enchant.getSlot(0).set(original.copy());
            enchant.getSlot(1).set(new ItemStack(Items.LAPIS_LAZULI,3));
            int choice=-1;
            for(int i=0;i<=2;i++)if(enchant.enchantClue[i]!=-1)choice=i;
            var label=" "+kind+" "+tier;
            require(choice>=0 && enchant.clickMenuButton(p,choice) && enchant.getSlot(0).getItem().isEnchanted(),
                    "enchanting table"+label);
            var anvil=new AnvilMenu(10,p.getInventory(),access);
            var type=kind.armor()?Enchantments.PROTECTION:kind==Gear.Kind.SWORD?Enchantments.SHARPNESS:Enchantments.EFFICIENCY;
            var magic=pool.getHolderOrThrow(type);
            var book=EnchantedBookItem.createForEnchantment(new EnchantmentInstance(magic,3));
            anvil.getSlot(0).set(original.copy());
            anvil.getSlot(1).set(book);
            anvil.createResult();
            var piece=anvil.getSlot(2).getItem().copy();
            require(!piece.isEmpty() && piece.getEnchantmentLevel(magic)==3,"book via anvil"+label);
            piece.setDamageValue(71);
            piece.set(DataComponents.CUSTOM_NAME,Component.literal("星河"));
            var up=Reforging.improve(Reforging.improve(piece,10),1);
            require(Reforging.level(up).intValueExact()==11 && up.getDamageValue()==71
                    && up.getMaxDamage()==original.getMaxDamage()+11*Reforging.durabilityStep(original)
                    && up.getHoverName().getString().equals("星河") && up.getEnchantmentLevel(magic)==3
                    && ItemStack.matches(up,ItemStack.parseOptional(reg,(net.minecraft.nbt.CompoundTag)up.save(reg))),
                    "level, name, magic and durability round-trip"+label);
            if(kind.armor()) {
                var slot=((ArmorItem)up.getItem()).getEquipmentSlot();
                require(stat(up,slot,Attributes.ARMOR)==stat(original,slot,Attributes.ARMOR)+11
                        && stat(up,slot,Attributes.ARMOR_TOUGHNESS)==stat(original,slot,Attributes.ARMOR_TOUGHNESS)+5.5,
                        "actual armor increase"+label);
            } else {
                require(stat(up,EquipmentSlot.MAINHAND,Attributes.ATTACK_DAMAGE)==stat(original,EquipmentSlot.MAINHAND,Attributes.ATTACK_DAMAGE)+11*Reforging.attack(kind),
                        "actual attack increase"+label);
                if(kind==Gear.Kind.PICKAXE) {
                    var state=Blocks.STONE.defaultBlockState();
                    require(up.getDestroySpeed(state)==original.getDestroySpeed(state)+22,"actual mining speed"+label);
                }
            }
            if(kind==Gear.Kind.SWORD && tier==3) testPiece=piece;
        }
        var invalid=new AnvilMenu(11,p.getInventory(),access);
        invalid.getSlot(0).set(new ItemStack(Gear.item(Gear.Kind.SWORD,2)));
        invalid.getSlot(1).set(EnchantedBookItem.createForEnchantment(new EnchantmentInstance(pool.getHolderOrThrow(Enchantments.PROTECTION),2)));
        invalid.createResult();
        require(invalid.getSlot(2).getItem().isEmpty(),"armor books still rejected by swords");
        p.setItemInHand(InteractionHand.MAIN_HAND,testPiece.copy());
        Progress.of(p).earn(start);
        WorkshopNet.sync(p,false);
        p.inventoryMenu.broadcastChanges();
    }
    static void press(int button) {
        require(mc.screen instanceof ForgeScreen,"native custom container");
        var s=mc.screen;
        s.mouseClicked((s.width-248)/2+25+button*59,(s.height-220)/2+98,0);
    }
    static void tick() {
        if (state==10 && ticks==25) {
            require(mc.player.getInventory().contains(stack->Gear.piece(stack)!=null && Reforging.level(stack).intValueExact()==11
                    && stack.getHoverName().getString().equals("星河") && stack.isEnchanted() && !stack.isDamaged()),
                    "refined weapon after full relog");
            finish();return;
        }
        if (state!=2) return;
        switch(ticks) {
            case 1->server(RefinementCheck::setup);
            case 14->{mc.getToasts().clear();mc.gui.getChat().clearMessages(true);mc.player.setYRot(0);mc.player.setXRot(31);}
            case 24->capture("v7-forge-block");
            case 30->server(p->{
                p.gameMode.useItemOn(p,p.serverLevel(),p.getMainHandItem(),InteractionHand.MAIN_HAND,
                    new BlockHitResult(bench.getCenter(),Direction.NORTH,bench,false));
                require(p.containerMenu instanceof IncrementForge.Menu,"right click opens forge");
            });
            case 38->{capture("v7-forge-empty");server(p->{
                var m=(IncrementForge.Menu)p.containerMenu;
                require(!m.getSlot(0).mayPlace(new ItemStack(Items.DIAMOND_SWORD)) && !m.clickMenuButton(p,1),"no vanilla gear and no empty charges");
                m.quickMoveStack(p,28); m.broadcastChanges();
                require(ItemStack.matches(m.input(),testPiece),"shift-in one item");
                require(!m.clickMenuButton(p,99) && !m.clickMenuButton(p,3) && Progress.of(p).dust()==start,"bad button and unaffordable batch");
            });}
            case 44->capture("v7-forge-before");
            case 48->press(0);
            case 54->server(p->{
                var m=(IncrementForge.Menu)p.containerMenu;
                require(!m.input().isDamaged() && !m.clickMenuButton(p,0) && Progress.of(p).dust()==start-213000,"paid repair only once");
            });
            case 58->press(1);
            case 65->press(2);
            case 73->{capture("v7-forge-done");server(p->{
                var m=(IncrementForge.Menu)p.containerMenu;
                require(Reforging.level(m.input()).intValueExact()==11 && m.input().isEnchanted()
                        && Progress.of(p).dust()==start-213000-264000000,"real clicks +1 and +10 at arithmetic-series price");
            });}
            case 78->mc.screen.onClose();
            case 85->server(p->{
                require(p.getInventory().countItem(testPiece.getItem())==1,"close returns exactly one blade");
                var drops=net.minecraft.world.level.block.Block.getDrops(p.level().getBlockState(bench),p.serverLevel(),bench,null);
                require(drops.size()==1 && drops.getFirst().is(IncrementForge.BLOCK.get().asItem()),"block can be recovered");
            });
            case 94->PowerCheck.reload();
        }
    }
}
