package dev.ender3721.mcmod;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class MillBlock extends Block implements EntityBlock {
    public final Economy.Line line;

    MillBlock(Properties props, Economy.Line line) {
        super(props);
        this.line = line;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MillEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != Machines.TYPE.get()) return null;
        return (world, pos, current, be) -> ((MillEntity) be).tick();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof MillEntity mill) mill.bind(player);
    }

    // Preserve deliberate block placement. A pickaxe or a shield alone must not swallow Shift + use.
    static void rightClick(PlayerInteractEvent.RightClickBlock event) {
        Player p = event.getEntity();
        if (event.getItemStack().is(Relics.DOMAIN.get())) return;
        if (!p.isSecondaryUseActive() || p.isSpectator()
                || !(event.getLevel().getBlockState(event.getPos()).getBlock() instanceof MillBlock)) return;
        if (event.getUseBlock().isFalse()) return;
        if (p.getMainHandItem().getItem() instanceof BlockItem || p.getOffhandItem().getItem() instanceof BlockItem) {
            event.setUseBlock(TriState.FALSE);
        } else if (event.getHand() == InteractionHand.MAIN_HAND) {
            event.setUseBlock(TriState.TRUE);
            event.setUseItem(TriState.FALSE);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && !player.isSpectator() && level.getBlockEntity(pos) instanceof MillEntity mill) {
            mill.use(server);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!level.isClientSide && !state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof MillEntity mill) {
            mill.spill();
        }
        super.onRemove(state, level, pos, next, moving);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("mcmod.tooltip.rate", line.seconds, Workshop.product(line).getDescription(), line.dust)
                .withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("mcmod.tooltip.chest").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("mcmod.tooltip.mode").withStyle(ChatFormatting.AQUA));
    }
}
