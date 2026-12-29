package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;

/** Builds only the optional demo, on a fresh QA world in the isolated run. */
final class MeridianMap {
    static DomainPlots.Plot plot;
    static ServerLevel w;
    static void tile(int x,int y,int z,Block b) { w.setBlockAndUpdate(plot.at(x,y,z),b.defaultBlockState()); }
    static void sign(int x,DyeColor color,String... words) {
        var pos=plot.at(x,2,21);
        w.setBlockAndUpdate(pos,Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING,Direction.SOUTH));
        var board=(SignBlockEntity)w.getBlockEntity(pos);
        var text=board.getFrontText().setColor(color).setHasGlowingText(true);
        for(int i=0;i<words.length;i++)text=text.setMessage(i,Component.literal(words[i]));
        board.setText(text,true); board.setWaxed(true);board.setChanged();
    }
    static void create(ServerPlayer p) {
        var d=Progress.of(p);
        while(d.stage()<8)d.advance(Economy.Skill.ARM);
        for(int i=0;i<6;i++) {
            d.advance(Economy.Skill.DRIVE);d.advance(Economy.Skill.GUARD);
            d.advance(Economy.Skill.STRIKE);d.advance(Economy.Skill.STRIDE);
        }
        d.earn(2_000_000_000L);
        d.temper(155,d.receipt());
        for(int i=1;i<Talents.COUNT;i++) d.learn(i,d.receipt());
        d.mark(Deed.DRAGON);d.coreGift=true;
        Combat.apply(p);p.setHealth(p.getMaxHealth());
        var sword=new ItemStack(Gear.item(Gear.Kind.SWORD,3));
        sword.enchant(p.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS),4);
        sword.setDamageValue(200);
        sword.set(DataComponents.CUSTOM_NAME,Component.literal("渡星"));
        var inv=p.getInventory();
        inv.setItem(0,new ItemStack(SummoningCore.CORE.get()));
        inv.setItem(9,new ItemStack(SummoningCore.METAL.get(),8));
        inv.setItem(10,new ItemStack(Relics.DOMAIN.get()));
        inv.setItem(11,new ItemStack(Items.STICK,16));
        inv.setItem(12,new ItemStack(Items.LAPIS_LAZULI,32));
        inv.setItem(1,sword);
        inv.setItem(2,new ItemStack(Gear.item(Gear.Kind.PICKAXE,3)));
        inv.setItem(3,new ItemStack(Backpacks.ADVANCED.get()));
        inv.setItem(4,new ItemStack(Items.GOLDEN_CARROT,64));
        inv.setItem(5,new ItemStack(Relics.COMPASS.get()));
        inv.setItem(7,new ItemStack(Relics.DOMAIN.get()));
        inv.setItem(8,new ItemStack(Relics.III.get(),64));
        p.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Gear.item(Gear.Kind.HELMET,3)));
        p.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Gear.item(Gear.Kind.CHESTPLATE,3)));
        p.setItemSlot(EquipmentSlot.LEGS,new ItemStack(Gear.item(Gear.Kind.LEGGINGS,3)));
        p.setItemSlot(EquipmentSlot.FEET,new ItemStack(Gear.item(Gear.Kind.BOOTS,3)));
        p.giveExperienceLevels(45);
        Domain.enter(p,false);
    }

    static void build(ServerPlayer p) {
        w=p.serverLevel();
        require(w.dimension()==Domain.KEY,"ready to build demo");
        plot=DomainPlots.get(w).plot(p.getUUID());
        for(int x:new int[]{5,42}) for(int z:new int[]{8,32}) {
            for(int j=0;j<8;j++) {
                int i=x<24?1:-1;
                tile(x,1,z+j, j%2==0?Blocks.WAXED_CUT_COPPER:Blocks.WAXED_OXIDIZED_CUT_COPPER);
                DomainCheck.place(p,w,plot.at(x,2,z+j),j==0||j==7?Economy.Line.DIAMOND:Economy.Line.ANCIENT,0,"refine");
                if (j==0 || j==7) {
                    for(int y=1;y<=4;y++) tile(x-i,y,z+j,y==3?Blocks.SEA_LANTERN:Blocks.DEEPSLATE_TILES);
                    tile(x-i,5,z+j,Blocks.AMETHYST_BLOCK);
                    tile(x-i,6,z+j,Blocks.END_ROD);
                }
            }
        }
        tile(24,1,41,Blocks.CHEST);
        DomainCheck.place(p,w,plot.at(24,2,41),Economy.Line.IRON,0,"produce");
        // Leave the entire centre clear. The boards face the arriving player.
        for(int s:new int[]{-1,1}) {
            int column=24+2*s;
            tile(column,1,20,Blocks.WAXED_CUT_COPPER);
            tile(column,2,20,Blocks.POLISHED_BLACKSTONE);
            tile(column,3,20,Blocks.WAXED_OXIDIZED_CUT_COPPER_SLAB);
            tile(column+s,1,20,Blocks.DEEPSLATE_TILES);
            tile(column+s,2,20,Blocks.SEA_LANTERN);
            tile(column+s,3,20,Blocks.AMETHYST_BLOCK);
            tile(column+s,4,20,Blocks.END_ROD);
        }
        tile(22,1,21,Blocks.CRAFTING_TABLE);
        tile(26,1,21,Blocks.ENCHANTING_TABLE);
        sign(22,DyeColor.YELLOW,"终焉试炼","右键中心灯面","放下召唤核心","再右键激活");
        sign(26,DyeColor.CYAN,"工厂已就绪","G 面板升级","一阶段 5 分钟","二阶段 1 分钟");
        p.connection.teleport(plot.x+24.5,65,plot.z+27.5,180,28);
        p.setDeltaMovement(0,0,0);
        var d=Progress.of(p);
        for(int i=0;i<33;i++)d.machineBuilt();
        d.forge(208);Deed.attach(p);WorkshopNet.sync(p,false);
        p.inventoryMenu.sendAllDataToRemote();
    }

    static void tick() {
        switch(ticks) {
            case 1 -> server(MeridianMap::create);
            case 30 -> server(MeridianMap::build);
            case 56 -> {mc.getToasts().clear();mc.gui.getChat().clearMessages(true);}
            case 80 -> capture("v8-altar");
            case 90 -> server(p->{
                require(p.getMainHandItem().is(SummoningCore.CORE.get().asItem()) && Progress.of(p).forecast()>0 && DomainCheck.tickets(p.serverLevel())==9,"working demo");
                p.server.getPlayerList().saveAll();
                p.server.saveEverything(true,true,true);
            });
            case 107 -> {log("MERIDIAN_SAVED "+worldName);finish();}
        }
    }
}
