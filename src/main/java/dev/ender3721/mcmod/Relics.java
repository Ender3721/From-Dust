package dev.ender3721.mcmod;

import net.minecraft.ChatFormatting;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Relics {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(McMod.ID);
    public static final DeferredItem<Item> I = ingot("increment_i", 1);
    public static final DeferredItem<Item> II = ingot("increment_ii", 2);
    public static final DeferredItem<Item> III = ingot("increment_iii", 3);
    public static final DeferredItem<Item> FINAL = ITEMS.registerItem("final_ingot",props->new Item(props) {
        @Override public void appendHoverText(ItemStack stack, TooltipContext context,List<Component> lines,TooltipFlag flag) {
            lines.add(Component.translatable("mcmod.final.ingot").withStyle(ChatFormatting.AQUA));
        }
    },new Item.Properties().rarity(Rarity.EPIC).fireResistant());
    public static final DeferredItem<Compass> COMPASS =
            ITEMS.registerItem("increment_compass", Compass::new, new Item.Properties().rarity(Rarity.RARE).stacksTo(1));

    public static final DeferredItem<DomainKey> DOMAIN = ITEMS.registerItem("increment_domain",
            DomainKey::new, new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC));

    public static final DeferredItem<Item> CORE = ITEMS.registerItem("zero_core", props -> new Item(props) {
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("mcmod.core.tip").withStyle(net.minecraft.ChatFormatting.AQUA));
            lines.add(Component.translatable("mcmod.core.cost").withStyle(net.minecraft.ChatFormatting.GOLD));
        }
        @Override public boolean isFoil(ItemStack stack) { return true; }
    }, new Item.Properties().fireResistant().rarity(Rarity.EPIC));
    public static final DeferredItem<DomainSeal> SEAL = ITEMS.registerItem("domain_seal",
            DomainSeal::new, new Item.Properties().rarity(Rarity.EPIC).fireResistant());

    static void giveCore(net.minecraft.server.level.ServerPlayer player) { giveCore(player,true); }

    static void giveCore(net.minecraft.server.level.ServerPlayer player,boolean notify) {
        var gift=new ItemStack(CORE.get());
        if (!player.getInventory().add(gift) && !gift.isEmpty()) {
            var drop=player.drop(gift,false);
            if(drop!=null) {
                drop.setTarget(player.getUUID());
                drop.setExtendedLifetime();
                drop.setNoPickUpDelay();
            }
        }
        player.inventoryMenu.broadcastChanges();
        if (notify) player.sendSystemMessage(Component.translatable("mcmod.core.got").withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
    }

    private static DeferredItem<Item> ingot(String id, int rank) {
        return ITEMS.registerItem(id, props -> new Item(props) {
            @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
                lines.add(Component.translatable("mcmod.gear.ingot",Gear.numeral(rank)).withStyle(s -> s.withColor(Gear.color(rank))));
                lines.add(Component.translatable("mcmod.tip." + id).withStyle(net.minecraft.ChatFormatting.GRAY));
            }
        }, Gear.named(new Item.Properties(),"ingot",rank));
    }

    public static Item product(Economy.Forge blueprint) {
        return switch (blueprint) {
            case I -> I.get();
            case II -> II.get();
            case III -> III.get();
            case COMPASS -> COMPASS.get();
            case EYES -> Items.ENDER_EYE;
        };
    }

    static void register(IEventBus bus) {
        ITEMS.register(bus);
        bus.addListener(Relics::tab);
    }
    private static void tab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(I.get()); event.accept(II.get()); event.accept(III.get()); event.accept(FINAL.get());
        }
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(COMPASS.get());
            event.accept(DOMAIN.get());
            event.accept(CORE.get());
            event.accept(SEAL.get());
        }
    }
    private Relics() {}
}
