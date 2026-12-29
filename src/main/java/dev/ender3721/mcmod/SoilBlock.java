package dev.ender3721.mcmod;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/** Legacy 0.3 block id. Restore its real block and the saved crack progress on first load. */
public final class SoilBlock extends Block implements EntityBlock {
    public static final IntegerProperty CUT = IntegerProperty.create("cut", 1, Economy.FRAGMENTS - 1);
    private static final MapCodec<SoilBlock> CODEC = simpleCodec(SoilBlock::new);
    SoilBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(CUT, 1));
    }

    public static boolean natural(BlockState s) {
        // Keep block entities, crops, waterlogged blocks and other mods' special soils intact.
        return s.is(Blocks.DIRT) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.COARSE_DIRT)
                || s.is(Blocks.ROOTED_DIRT) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM)
                || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(Blocks.GRAVEL)
                || s.is(Blocks.CLAY) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SOUL_SOIL)
                || s.is(Blocks.MUD) || s.is(Blocks.MUDDY_MANGROVE_ROOTS);
    }

    public static int cut(BlockState s) { return s.getBlock() instanceof SoilBlock ? s.getValue(CUT) : 0; }
    public static boolean canShave(BlockState s) { return s.getBlock() instanceof SoilBlock || natural(s); }

    @Override protected MapCodec<SoilBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(CUT); }

    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.ENTITYBLOCK_ANIMATED; }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Layer(pos, state); }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        var be = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        var original = be instanceof Layer l ? l.base : Blocks.DIRT.defaultBlockState();
        return original.getDrops(params);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(level.getBlockEntity(pos) instanceof Layer l ? l.base.getBlock() : Blocks.DIRT);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, net.minecraft.util.RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof Layer layer)) return;
        var original = layer.base();
        int saved = cut(state);
        if (level.setBlock(pos, original, Block.UPDATE_ALL)) Cuts.carve(level, pos, original, saved);
    }

    public static final class Layer extends BlockEntity {
        private BlockState base = Blocks.DIRT.defaultBlockState();
        Layer(BlockPos pos, BlockState state) { super(Machines.LAYER.get(), pos, state); }
        public BlockState base() { return base; }

        @Override public void onLoad() {
            super.onLoad();
            if (level instanceof ServerLevel world)
                world.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.put("soil", NbtUtils.writeBlockState(base));
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            var decoded = NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), tag.getCompound("soil"));
            base = natural(decoded) ? decoded : Blocks.DIRT.defaultBlockState();
        }

        @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }

        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }
    }
}
