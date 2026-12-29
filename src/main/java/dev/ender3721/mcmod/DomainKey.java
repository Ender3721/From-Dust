package dev.ender3721.mcmod;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public final class DomainKey extends Item {
    public DomainKey(Properties props) { super(props); }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer p) Domain.use(p);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
    }
    @Override public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer p) Domain.use(p);
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context,List<Component> lines,TooltipFlag flag) {
        lines.add(Component.translatable("mcmod.domain.size").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("mcmod.domain.use",DomainMove.RADIUS).withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("mcmod.domain.visit").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("mcmod.domain.back").withStyle(ChatFormatting.GRAY));
    }
}
