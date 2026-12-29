package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import static net.minecraft.world.level.storage.loot.BuiltInLootTables.*;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

final class ChestCheck {
    static void sample(ServerPlayer p) {
        var reg=p.server.reloadableRegistries();
        var args=new LootParams.Builder(p.serverLevel()).withParameter(LootContextParams.ORIGIN,p.position())
                .withOptionalParameter(LootContextParams.THIS_ENTITY,p).create(LootContextParamSets.CHEST);
        var tables=List.of(ABANDONED_MINESHAFT,DESERT_PYRAMID,WOODLAND_MANSION,VILLAGE_DESERT_HOUSE,
                RUINED_PORTAL,SHIPWRECK_TREASURE,STRONGHOLD_LIBRARY,NETHER_BRIDGE,BASTION_TREASURE,END_CITY_TREASURE);
        int small=0, medium=0, runs=0;
        long example=0;
        for(var key : tables) {
            var table=reg.getLootTable(key);
            int found=0;
            for(int i=0;i<2000;i++) {
                long seed=++runs;
                var loot=table.getRandomItems(args,seed);
                boolean hasBottle=false;
                for(var stack : loot) if(stack.getItem() instanceof DustBottle) {
                    if(hasBottle || stack.getCount()!=1 || stack.is(DustBottle.LARGE.get()))
                        throw new AssertionError("invalid "+key+" "+stack);
                    hasBottle=true;
                    found++;
                    if (stack.is(DustBottle.SMALL.get())) small++;
                    else if(stack.is(DustBottle.MEDIUM.get())) {
                        medium++;
                        if(key==DESERT_PYRAMID) example=seed;
                    }
                }
            }
            require(found>100 && found<405,key.location()+" extra bottles in "+found+" / 2000 chests");
        }
        require(small>2200 && small<2800 && medium>50 && medium<155 && example!=0,
                "20000 vanilla loot rolls small="+small+" medium="+medium+" large=0 no doubles");
        for(var id : List.of(SPAWN_BONUS_CHEST,TRIAL_CHAMBERS_INTERSECTION_BARREL,TRIAL_CHAMBERS_REWARD,
                TRIAL_CHAMBERS_REWARD_OMINOUS,TRIAL_CHAMBERS_CORRIDOR_POT,TRIAL_CHAMBERS_CORRIDOR_DISPENSER)) {
            if (ChestBottles.eligible(id.location())) throw new AssertionError(id.toString());
        }
        for (var id:List.of("minecraft:entities/zombie","another:chests/overworld","minecraft:blocks/chest",
                "minecraft:gameplay/fishing","minecraft:archaeology/desert_well"))
            if (ChestBottles.eligible(ResourceLocation.parse(id))) throw new AssertionError(id);
        for (long seed=1;seed<=200;seed++) {
            if(reg.getLootTable(SPAWN_BONUS_CHEST).getRandomItems(args,seed).stream().anyMatch(s->s.getItem() instanceof DustBottle))
                throw new AssertionError("bottle in spawn bonus");
        }
        require(true,"starter chest, vaults, mob drops, block drops and other loot excluded");
        var pos=p.blockPosition().east(2);
        var level=p.serverLevel();
        level.setBlockAndUpdate(pos,Blocks.CHEST.defaultBlockState());
        var chest=(ChestBlockEntity)level.getBlockEntity(pos);
        require(chest.isEmpty() && chest.getLootTable()==null,"ordinary storage unaffected");
        chest.setLootTable(DESERT_PYRAMID,example);
        chest.unpackLootTable(p);
        int selected=-1,original=0;
        for(int i=0;i<chest.getContainerSize();i++) {
            var item=chest.getItem(i);
            if(item.is(DustBottle.MEDIUM.get())) selected=i;
            else if(!item.isEmpty())original++;
        }
        require(chest.getLootTable()==null && selected>=0 && original>0,"actual chest retains normal loot and one rare bottle");
        var sample=chest.removeItemNoUpdate(selected);
        chest.unpackLootTable(p);
        require(chest.getItem(selected).isEmpty(),"reopening does not reroll");
        chest.setItem(selected,sample);
        p.openMenu(chest);
    }
    static void tick() {
        if(state!=2)return;
        if(ticks==1) {mc.gui.getChat().clearMessages(true);server(ChestCheck::sample);}
        if(ticks==12) {
            require(mc.screen instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen,"opened test chest");
            capture("v9-chest");
        }
        if(ticks==18)finish();
    }
}
