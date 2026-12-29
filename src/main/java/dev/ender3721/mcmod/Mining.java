package dev.ender3721.mcmod;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;

/** Material cost, arm power and normal harvest permission are three independent checks. */
public final class Mining {
    static boolean wood(BlockState s) { return s.is(BlockTags.LOGS) || s.is(BlockTags.PLANKS); }

    public static int gate(BlockState s) {
        if (s.is(Blocks.SNOW) || s.getBlock() instanceof BushBlock || s.getBlock() instanceof MillBlock || Gathering.soil(s)) return 0;
        if (wood(s)) return 2;
        if (Gathering.rock(s) || (s.requiresCorrectToolForDrops() && s.is(BlockTags.MINEABLE_WITH_PICKAXE))) return 3;
        return 0;
    }

    static boolean bypass(Player player, BlockPos pos, BlockState s) {
        return s.isAir() || s.is(Blocks.SNOW) || s.getBlock() instanceof BushBlock || s.getBlock() instanceof GameMasterBlock
                || s.getDestroySpeed(player.level(), pos) <= 0;
    }

    static int resistance(Player player, BlockPos pos, BlockState state) {
        if (Gathering.soil(state)) return 64;
        if (wood(state)) return 128;
        float hardness = state.getDestroySpeed(player.level(), pos);
        if (hardness <= .2F) return 16;
        if (hardness <= .4F) return 32;
        if (hardness <= .8F) return 64;
        if (hardness <= 2) return 128;
        if (hardness <= 5) return 256;
        if (hardness <= 50) return 512;
        return 1024;
    }

    public static int step(Player player, BlockPos pos, BlockState state) {
        if (bypass(player, pos, state)) return Economy.FRAGMENTS;
        int power = Economy.power(Progress.of(player).stage());
        ItemStack tool = player.getMainHandItem();
        power *= Gear.miningPower(tool,state);
        return Economy.step(power, resistance(player, pos, state));
    }

    static int dust(BlockState state) {
        if (Gathering.soil(state) || Gathering.rock(state)) return 64;
        if (state.is(BlockTags.LOGS)) return 96;
        if (state.is(Tags.Blocks.ORES)) return 180;
        return 0;
    }

    static void credit(Player player, BlockState state, ItemStack tool, int old, int cut) {
        var data = Progress.of(player);
        long base = Gear.miningDust(player,state,tool);
        if (base <= 0 || cut <= old) return;
        data.earn(Economy.creditSlice(base,old,cut));
    }

    private Mining() {}
}
