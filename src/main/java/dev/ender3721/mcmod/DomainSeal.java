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

/** One deliberate summon in the owner's plot. Consume the seal only after the boss joins. */
public final class DomainSeal extends Item {
    public DomainSeal(Properties props) { super(props); }

    private void invoke(Player user, InteractionHand hand) {
        if (!(user instanceof ServerPlayer p)) return;
        var stack=p.getItemInHand(hand);
        if (!stack.is(this) || !Gathering.active(p)) return;
        if (!p.isShiftKeyDown()) { tell(p,"hint"); return; }
        String failure=DomainLord.summon(p);
        if (failure!=null) {tell(p,failure);return;}
        stack.shrink(1);
        p.getCooldowns().addCooldown(this,40);
    }

    private static void tell(ServerPlayer p,String key) {
        p.displayClientMessage(Component.translatable("mcmod.seal."+key).withStyle(ChatFormatting.GOLD),true);
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
        invoke(player,hand);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
    }
    @Override public InteractionResult useOn(UseOnContext context) {
        invoke(context.getPlayer(),context.getHand());
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context,List<Component> lines,TooltipFlag flag) {
        lines.add(Component.translatable("mcmod.seal.hint").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("mcmod.seal.terms").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("mcmod.seal.reward").withStyle(ChatFormatting.GOLD));
    }
}
