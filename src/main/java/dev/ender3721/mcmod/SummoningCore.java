package dev.ender3721.mcmod;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/** A deployed core is its own persistent payment token. The domain plot
 * supplies ownership so it survives relogs without a separate block entity. */
public final class SummoningCore extends Block {
    private static final DeferredRegister.Blocks BLOCKS=DeferredRegister.createBlocks(McMod.ID);
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(McMod.ID);
    public static final DeferredBlock<Block> METAL=BLOCKS.registerSimpleBlock("increment_block_iii",
            Properties.of().strength(2.5F,8F).sound(SoundType.NETHERITE_BLOCK).lightLevel(s->5));
    public static final DeferredBlock<SummoningCore> CORE=BLOCKS.registerBlock("summoning_core",SummoningCore::new,
            Properties.of().strength(0F,1200F).noOcclusion().lightLevel(s->13)
                    .sound(SoundType.AMETHYST).pushReaction(PushReaction.BLOCK));
    private static final MapCodec<SummoningCore> CODEC=simpleCodec(SummoningCore::new);
    private static final VoxelShape OUTLINE=Shapes.or(Block.box(1,0,1,15,4,15),Block.box(2,4,2,14,16,14));

    static void register(IEventBus bus) {
        ITEMS.registerSimpleBlockItem(METAL,new Item.Properties().rarity(Rarity.EPIC).fireResistant());
        ITEMS.registerItem("summoning_core",CoreItem::new,new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant());
        BLOCKS.register(bus);
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e)->{
            if (e.getTabKey()==CreativeModeTabs.FUNCTIONAL_BLOCKS) {
                e.accept(METAL.get());
                e.accept(CORE.get());
            }
        });
    }

    private SummoningCore(Properties settings) { super(settings); }
    @Override protected MapCodec<SummoningCore> codec() { return CODEC; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter w, BlockPos at, CollisionContext c) { return OUTLINE; }
    // Even a core placed directly on the spawn tile must not trap returning players.
    @Override protected VoxelShape getCollisionShape(BlockState s,BlockGetter w,BlockPos at,CollisionContext c) {
        return Shapes.empty();
    }

    static boolean ownsSite(ServerLevel world,Player p,BlockPos at) {
        if (world.dimension()!=Domain.KEY || Progress.of(p).inTrial()) return false;
        var plot=DomainPlots.get(world).plot(p.getUUID());
        return plot!=null && plot.acceptsCore(at);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
        if (player instanceof ServerPlayer p) {
            String reason=FinalTrial.activate(p,pos);
            if (reason!=null) p.displayClientMessage(FinalTrial.message(reason).withStyle(ChatFormatting.GOLD),true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void animateTick(BlockState state,Level level,BlockPos pos,RandomSource random) {
        double a=random.nextDouble()*Math.PI*2;
        level.addParticle(ParticleTypes.END_ROD,pos.getX()+.5+.38*Math.cos(a),pos.getY()+.34,
                pos.getZ()+.5+.38*Math.sin(a),0,.025,0);
    }

    private static final class CoreItem extends BlockItem {
        CoreItem(Item.Properties settings) { super(CORE.get(),settings); }

        @Override public InteractionResult place(BlockPlaceContext context) {
            var world=context.getLevel();
            var player=context.getPlayer();
            if (player==null) return InteractionResult.FAIL;
            var pos=context.getClickedPos();
            if (world instanceof ServerLevel level) {
                if (world.dimension()!=Domain.KEY) return reject(player,"domain_only");
                var plot=DomainPlots.get(level).plot(player.getUUID());
                if (plot==null || !plot.acceptsCore(pos)) return reject(player,"personal");
                if (Progress.of(player).inTrial()) return reject(player,"busy");
                if (!world.getBlockState(pos).canBeReplaced(context)) return reject(player,"blocked");
            } else {
                int slot=Progress.of(player).domainSlot();
                if (world.dimension()!=Domain.KEY || slot<0 || !new DomainPlots.Plot(slot).acceptsCore(pos)
                        || !world.getBlockState(pos).canBeReplaced(context)) return InteractionResult.FAIL;
            }
            var result=super.place(context);
            if (world instanceof ServerLevel level && result.consumesAction()) {
                player.displayClientMessage(FinalTrial.message("placed").withStyle(ChatFormatting.AQUA),true);
                level.playSound(null,pos,SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,.9F,1.3F);
            }
            return result;
        }
        private InteractionResult reject(Player player,String key,Object... args) {
            player.displayClientMessage(FinalTrial.message(key,args).withStyle(ChatFormatting.GOLD),true);
            return InteractionResult.FAIL;
        }
        @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> lines,TooltipFlag flag) {
            lines.add(FinalTrial.message("tip").withStyle(ChatFormatting.AQUA));
            lines.add(FinalTrial.message("tip_use").withStyle(ChatFormatting.GOLD));
        }
    }
}
