package dev.ender3721.mcmod;

import java.util.EnumMap;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Machines {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(McMod.ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(McMod.ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, McMod.ID);
    private static final EnumMap<Economy.Line, DeferredBlock<MillBlock>> MILLS = new EnumMap<>(Economy.Line.class);
    static final DeferredBlock<SoilBlock> SOIL = BLOCKS.registerBlock("cut_soil", SoilBlock::new,
            BlockBehaviour.Properties.of().strength(.5F).sound(SoundType.GRAVEL).dynamicShape()
                    .noOcclusion().pushReaction(PushReaction.BLOCK));
    public static final Supplier<BlockEntityType<SoilBlock.Layer>> LAYER = ENTITIES.register("layer",
            () -> BlockEntityType.Builder.of(SoilBlock.Layer::new, SOIL.get()).build(null));
    public static final Supplier<BlockEntityType<MillEntity>> TYPE = ENTITIES.register("mill",
            () -> BlockEntityType.Builder.of(MillEntity::new,
                    MILLS.values().stream().map(DeferredBlock::get).toArray(Block[]::new)).build(null));

    static void register(IEventBus bus) {
        for (Economy.Line line : Economy.Line.values()) {
            var mill = BLOCKS.registerBlock(line.blockId(), props -> new MillBlock(props, line),
                    BlockBehaviour.Properties.of().strength(1.15F, 6F).sound(SoundType.COPPER)
                            .noOcclusion().pushReaction(PushReaction.BLOCK)
                            .isRedstoneConductor((state, level, pos) -> false).lightLevel(state -> 5));
            MILLS.put(line, mill);
            ITEMS.registerSimpleBlockItem(mill);
        }
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(Machines::addToCreative);
        bus.addListener(Machines::registerOutput);
    }

    private static void addToCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) {
            for (var mill : MILLS.values()) event.accept(mill.get());
        }
    }

    private static void registerOutput(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, TYPE.get(), (mill, face) -> mill.outputPort());
    }

    public static MillBlock block(Economy.Line line) {
        return MILLS.get(line).get();
    }

    private Machines() {}
}
