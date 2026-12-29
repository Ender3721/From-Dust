package dev.ender3721.mcmod;

import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Single-use in survival. Only the server knows how much a denomination is worth. */
public final class DustBottle extends Item {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(McMod.ID);
    public static final DeferredItem<DustBottle> SMALL = bottle("small", 1_000, "1K", ChatFormatting.AQUA, .95F);
    public static final DeferredItem<DustBottle> MEDIUM = bottle("medium", 1_000_000, "1M", ChatFormatting.LIGHT_PURPLE, 1.25F);
    public static final DeferredItem<DustBottle> LARGE = bottle("large", 1_000_000_000, "1B", ChatFormatting.GOLD, 1.55F);

    static void register(IEventBus bus) {
        ITEMS.register(bus);
        ChestBottles.register(bus);
    }

    private static DeferredItem<DustBottle> bottle(String size, int amount, String units, ChatFormatting color, float pitch) {
        return ITEMS.registerItem(size + "_dust_bottle", props -> new DustBottle(props, amount, units, color, pitch));
    }

    private final int amount;
    private final String units;
    private final ChatFormatting color;
    private final float pitch;
    private final String formatted;

    private DustBottle(Properties props, int amount, String units, ChatFormatting color, float pitch) {
        super(props);
        this.amount=amount;
        this.units=units;
        this.color=color;
        this.pitch=pitch;
        this.formatted=String.format(Locale.ROOT, "%,d", amount);
    }

    public int amount() { return amount; }

    @Override public Component getName(ItemStack stack) {
        return Component.translatable(getDescriptionId(stack)).append(Component.literal(" · " + units).withStyle(color));
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("mcmod.bottle.use",formatted).withStyle(color));
        lines.add(Component.translatable("mcmod.bottle.fixed").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(this == LARGE.get() ? "mcmod.bottle.creative" :
                this == MEDIUM.get() ? "mcmod.bottle.rare" : "mcmod.bottle.chest").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack=player.getItemInHand(hand);
        if (stack.isEmpty() || !stack.is(this) || !player.isAlive() || player.isSpectator()
                || player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
        if (player instanceof ServerPlayer p) {
            Progress.of(p).redeem(this);
            stack.consume(1,p);
            p.awardStat(Stats.ITEM_USED.get(this));
            p.getCooldowns().addCooldown(this,8);
            Deed.FIRST.award(p);
            WorkshopNet.sync(p,false);
            p.displayClientMessage(Component.translatable("mcmod.bottle.received",units).withStyle(color),true);
            p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,.65F,pitch);
            p.serverLevel().sendParticles(ParticleTypes.END_ROD,p.getX(),p.getY()+1,p.getZ(),8,.22,.28,.22,.025);
        }
        return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
    }
}
