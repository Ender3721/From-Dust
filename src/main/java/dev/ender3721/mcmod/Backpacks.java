package dev.ender3721.mcmod;

import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Backpacks {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(McMod.ID);
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE,McMod.ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU,McMod.ID);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER,McMod.ID);
    static final Supplier<DataComponentType<PackData>> CONTENTS = COMPONENTS.register("pack_contents",
            () -> DataComponentType.<PackData>builder().persistent(PackData.CODEC).build());
    private static final Supplier<DataComponentType<Boolean>> MANUAL = COMPONENTS.register("pack_manual",
            () -> DataComponentType.<Boolean>builder().persistent(com.mojang.serialization.Codec.BOOL).build());
    public static final int RANGE = 16;
    public static final Supplier<MenuType<PackMenu>> MENU = MENUS.register("increment_pack", () ->
            IMenuTypeExtension.create((id,inv,buf) -> new PackMenu(id,inv,buf.readVarInt())));
    private static final Supplier<RecipeSerializer<Upgrade>> UPGRADE =
            SERIALIZERS.register("upgrade_pack",UpgradeSerializer::new);
    public static final DeferredItem<Bag> NORMAL = bag("increment_pack",1);
    public static final DeferredItem<Bag> INFINITE = bag("infinite_pack",2);
    public static final DeferredItem<Bag> ADVANCED = bag("advanced_pack",3);

    public static final DeferredItem<Bag> FINAL = bag("final_pack",4);

    static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        ITEMS.register(bus);
        MENUS.register(bus);
        SERIALIZERS.register(bus);
        bus.addListener(Backpacks::tab);
    }

    private static DeferredItem<Bag> bag(String id,int rank) {
        return ITEMS.registerItem(id,props -> new Bag((rank==4 ? props.fireResistant().rarity(Rarity.EPIC):props).stacksTo(1),rank));
    }
    private static void tab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey()==CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(NORMAL.get());event.accept(INFINITE.get());event.accept(ADVANCED.get());event.accept(FINAL.get());
        }
    }
    public static PackData read(ItemStack stack) {
        return stack.getOrDefault(CONTENTS.get(),PackData.EMPTY);
    }

    public static boolean isUpgrade(RecipeHolder<?> recipe) {
        return recipe != null && recipe.value() instanceof Upgrade;
    }

    /** Preserve vanilla's preference for empty bags. Only the contents may differ. */
    public static ItemStack bookIngredient(Inventory inventory, ItemStack template) {
        if ((!template.is(NORMAL.get()) && !template.is(INFINITE.get()) && !template.is(ADVANCED.get())) || inventory.findSlotMatchingUnusedItem(template) >= 0) return template;
        for (var stack : inventory.items) {
            if (!stack.is(template.getItem()) || !stack.has(CONTENTS.get())) continue;
            var plain = stack.copy();
            plain.remove(CONTENTS.get());
            if (ItemStack.isSameItemSameComponents(template, plain)) return stack;
        }
        return template;
    }

    public static boolean automatic(ItemStack bag) {
        return bag.is(FINAL.get()) && !bag.getOrDefault(MANUAL.get(),false);
    }
    static Component collectStatus(ItemStack bag) {
        return Component.translatable(automatic(bag)?"mcmod.final.auto":"mcmod.final.manual",RANGE)
                .withStyle(automatic(bag)?ChatFormatting.AQUA:ChatFormatting.GOLD);
    }

    /** A mill offers its actual stock to its owner before trying a chest.
     * Called from the normal export path. No block scans or chunk tickets. */
    static boolean collect(ServerPlayer p,MillEntity mill,int amount) {
        if (amount<=0 || p==null || !p.isAlive() || p.isSpectator() || mill.getLevel()!=p.level()
                || !mill.ownedBy(p) || !mill.permits(p)
                || mill.getBlockPos().getCenter().distanceToSqr(p.position())>RANGE*RANGE) return false;
        return deposit(p,Workshop.product(mill.line),amount,true);
    }

    // A manual trial claim can use a bag even when automatic mill collection is off.
    static boolean deposit(ServerPlayer p,net.minecraft.world.level.ItemLike item,long amount,boolean automaticOnly) {
        if (amount<=0 || !item.asItem().canFitInsideContainerItems()) return false;
        var inv=p.getInventory();
        var sample=new ItemStack(item);
        for(int slot=0;slot<=Inventory.INVENTORY_SIZE;slot++) {
            var stack=inv.getItem(slot==Inventory.INVENTORY_SIZE ? Inventory.SLOT_OFFHAND : slot);
            if (automaticOnly ? !automatic(stack) : !stack.is(FINAL.get())) continue;
            var data=read(stack);
            int target=data.depositSlot(sample);
            if (target<0) continue;
            var before=data.count(target);
            var next=data.replace(target,sample,before.add(java.math.BigInteger.valueOf(amount)));
            if ((!automaticOnly || before.signum()==0) && !PackMenu.syncable(p,next)) continue;
            stack.set(CONTENTS.get(),next);
            inv.setChanged();
            if (p.containerMenu instanceof PackMenu open) open.externalChange(stack);
            return true;
        }
        return false;
    }

    public static final class Bag extends Item {
        public final int rank;
        public final int size;
        public final boolean unlimited;
        Bag(Properties props,int rank) {
            super(props);
            this.rank = rank;
            this.size = rank>=3 ? PackData.CAPACITY : PackData.PAGE;
            this.unlimited = rank>=2;
        }

        @Override public boolean canFitInsideContainerItems() { return false; }
        @Override public InteractionResultHolder<ItemStack> use(Level level,Player user,InteractionHand hand) {
            ItemStack pack = user.getItemInHand(hand);
            if (user instanceof ServerPlayer player && user.isAlive() && !user.isSpectator()) {
                if (rank==4 && player.isShiftKeyDown()) {
                    if (automatic(pack)) pack.set(MANUAL.get(),true); else pack.remove(MANUAL.get());
                    player.getInventory().setChanged();
                    player.displayClientMessage(collectStatus(pack),true);
                    return InteractionResultHolder.consume(pack);
                }
                int slot = hand==InteractionHand.MAIN_HAND ? user.getInventory().selected : Inventory.SLOT_OFFHAND;
                player.openMenu(new SimpleMenuProvider((id,inv,p) -> new PackMenu(id,inv,slot),
                        pack.getHoverName()),buf -> buf.writeVarInt(slot));
            }
            return InteractionResultHolder.sidedSuccess(pack,level.isClientSide);
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            var data = read(stack);
            lines.add(Component.translatable("mcmod.pack.info",data.used(),size,
                    Component.translatable(unlimited?"mcmod.pack.unlimited":"mcmod.pack.normal"))
                    .withStyle(s -> s.withColor(Gear.color(rank))));
            lines.add(Component.translatable("mcmod.pack.open",data.total().toString()).withStyle(ChatFormatting.GRAY));
            if (rank==4) {
                lines.add(collectStatus(stack));
                lines.add(Component.translatable("mcmod.final.toggle").withStyle(ChatFormatting.GRAY));
            }
            if (rank<4) lines.add(Component.translatable(rank==1?"mcmod.pack.upgrade":"mcmod.pack.upgrade."+rank).withStyle(ChatFormatting.GRAY));
        }
    }

    // Still a true shaped recipe. Recipe book, auto-fill and the crafting table all use the same pattern.
    private static final class Upgrade extends ShapedRecipe {
        Upgrade(ShapedRecipe source) {
            super(source.getGroup(),source.category(),source.pattern,source.getResultItem(null),source.showNotification());
        }
        @Override public RecipeSerializer<?> getSerializer() { return UPGRADE.get(); }
        @Override public ItemStack assemble(CraftingInput input, HolderLookup.Provider registry) {
            if (input.width()!=3 || input.height()!=3) return ItemStack.EMPTY;
            var original = input.getItem(1,1);
            var result=getResultItem(registry);
            var previous=result.is(FINAL.get())?ADVANCED.get():result.is(ADVANCED.get())?INFINITE.get():NORMAL.get();
            if (!original.is(previous)) return ItemStack.EMPTY;
            // Preserve the exact item components, including contents and custom anvil names.
            return original.transmuteCopy(getResultItem(registry).getItem(),1);
        }
    }

    private static final class UpgradeSerializer implements RecipeSerializer<Upgrade> {
        private final MapCodec<Upgrade> codec = RecipeSerializer.SHAPED_RECIPE.codec().xmap(Upgrade::new,r->r);
        private final StreamCodec<RegistryFriendlyByteBuf, Upgrade> stream =
                RecipeSerializer.SHAPED_RECIPE.streamCodec().map(Upgrade::new,r->r);
        @Override public MapCodec<Upgrade> codec() { return codec; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, Upgrade> streamCodec() { return stream; }
    }
    private Backpacks() {}
}
