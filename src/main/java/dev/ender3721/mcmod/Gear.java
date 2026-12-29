package dev.ender3721.mcmod;

import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.SimpleTier;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Each forged tier has its own tools, equipment material, repair ingredient and four-piece bonus. */
public final class Gear {
    public enum Kind {
        SWORD, PICKAXE, AXE, SHOVEL, HOE, HELMET, CHESTPLATE, LEGGINGS, BOOTS;
        public final String key = name().toLowerCase(Locale.ROOT);
        public boolean armor() { return ordinal() >= HELMET.ordinal(); }
    }

    public record Piece(int rank, Kind kind) {
        public int bonus() {
            return switch(kind) {
                case SWORD -> 50 << (rank-1);
                case PICKAXE, AXE, SHOVEL -> 25 << (rank-1);
                case HOE -> 24 << (rank-1);
                case HELMET, CHESTPLATE -> 10 * rank;
                case LEGGINGS -> 15 * rank;
                case BOOTS -> 4 * rank;
            };
        }
    }
    public record Worn(int helmet, int chest, int legs, int boots) {
        public int set() { return helmet == chest && helmet == legs && helmet == boots ? helmet : 0; }
        public int mining() { return helmet * 10 + set() * 20; }
        public int production() { return chest * 10 + set() * 20; }
        public int combat() { return legs * 15 + set() * 20; }
        public int speed() { return boots * 4; }
        public int protection() {
            int parts=count(4);
            return parts==4?80:parts*10;
        }
        public int count(int tier) {
            return (helmet==tier ? 1:0)+(chest==tier ? 1:0)+(legs==tier ? 1:0)+(boots==tier ? 1:0);
        }
    }

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(McMod.ID);
    private static final DeferredRegister<ArmorMaterial> ARMOR = DeferredRegister.create(Registries.ARMOR_MATERIAL, McMod.ID);
    private static final Map<Item, Piece> TYPES = new IdentityHashMap<>();
    private static final Map<Kind, Map<Integer, DeferredItem<Item>>> INDEX = new EnumMap<>(Kind.class);
    private static final int[] COLORS = {0,0x54A6FF,0xC18AFF,0xFF9B38,0x64FFD5};

    public static String numeral(int rank) { return rank==4?"Ω":"I".repeat(rank); }
    public static int color(int rank) { return COLORS[rank]; }
    public static Item ingot(int rank) {
        return switch(rank) {
            case 1 -> Relics.I.get();
            case 2 -> Relics.II.get();
            case 3 -> Relics.III.get();
            case 4 -> Relics.FINAL.get();
            default -> throw new IllegalArgumentException("Unknown ingot tier " + rank);
        };
    }
    static Item.Properties named(Item.Properties props, String key, int rank) {
        if (rank==4) return props.fireResistant().rarity(Rarity.EPIC).component(DataComponents.ITEM_NAME,
                Component.translatable("item.mcmod.final_"+key).withStyle(s->s.withColor(color(rank))));
        Component name = Component.translatable("mcmod.gear.name." + key)
                .append(Component.literal(" "+numeral(rank)).withStyle(s -> s.withColor(color(rank))));
        return props.component(DataComponents.ITEM_NAME,name);
    }
    public static Item item(Kind kind,int rank) { return INDEX.get(kind).get(rank).get(); }

    static void register(IEventBus bus) {
        for (int i=1; i<=4; ++i) registerTier(i);
        Reforging.register(bus);
        ARMOR.register(bus);
        ITEMS.register(bus);
        bus.addListener(Gear::tab);
        NeoForge.EVENT_BUS.addListener(Gear::tooltip);
        NeoForge.EVENT_BUS.addListener(Gear::equipped);
        NeoForge.EVENT_BUS.addListener(FinalEnchantments::tick);
    }

    private static void registerTier(int rank) {
        String suffix = rank==4?"final":numeral(rank).toLowerCase(Locale.ROOT);
        java.util.function.Supplier<Ingredient> repair = () -> Ingredient.of(ingot(rank));
        Tier tier = new SimpleTier(switch(rank) {
            case 1 -> BlockTags.INCORRECT_FOR_IRON_TOOL;
            case 2 -> BlockTags.INCORRECT_FOR_DIAMOND_TOOL;
            default -> BlockTags.INCORRECT_FOR_NETHERITE_TOOL;
        }, switch(rank) { case 1 -> 480; case 2 -> 1650; case 3 -> 3200; default -> 9600; },
                rank==4?18F:5F + 2*rank, rank==4?9F:1F+rank, rank==4?32:12+rank*2, repair);
        String material = "increment_" + suffix;
        var armor = ARMOR.register(material, () -> new ArmorMaterial(
                Map.of(ArmorItem.Type.HELMET,rank==1 ? 2 : 3,
                        ArmorItem.Type.CHESTPLATE,rank==1 ? 6 : 8,
                        ArmorItem.Type.LEGGINGS,rank==1 ? 5 : 6,
                        ArmorItem.Type.BOOTS,rank==1 ? 2 : 3),
                12+2*rank, SoundEvents.ARMOR_EQUIP_IRON, repair,
                List.of(new ArmorMaterial.Layer(McMod.id(material))),rank==1 ? 0 : rank,rank==4 ? .15F : rank==3 ? .1F : 0F));
        for (var kind : Kind.values()) {
            String id = rank==4 ? "final_"+kind.key : "increment_" + kind.key + "_" + suffix;
            var piece = new Piece(rank,kind);
            var holder = ITEMS.registerItem(id, properties -> {
                var p = named(properties,kind.key,rank);
                Item result = switch (kind) {
                    case SWORD -> new SwordItem(tier,p.attributes(SwordItem.createAttributes(tier,3,-2.4F)));
                    case PICKAXE -> new PickaxeItem(tier,p.attributes(PickaxeItem.createAttributes(tier,1,-2.8F)));
                    case AXE -> new AxeItem(tier,p.attributes(AxeItem.createAttributes(tier,6,-3.0F)));
                    case SHOVEL -> new ShovelItem(tier,p.attributes(ShovelItem.createAttributes(tier,1.5F,-3.0F)));
                    case HOE -> new HoeItem(tier,p.attributes(HoeItem.createAttributes(tier,-tier.getAttackDamageBonus(),-1F)));
                    default -> {
                        var type = ArmorItem.Type.valueOf(kind.name());
                        int durability = type.getDurability(rank==1 ? 18 : rank==2 ? 34 : rank==3 ? 48 : 96);
                        yield new ArmorItem(armor,type,p.durability(durability));
                    }
                };
                TYPES.put(result,piece);
                return result;
            });
            INDEX.computeIfAbsent(kind,ignored -> new java.util.HashMap<>()).put(rank,holder);
        }
    }

    private static void tab(BuildCreativeModeTabContentsEvent event) {
        for (int rank=1;rank<=4;rank++) for (var kind : Kind.values()) {
            boolean combat = kind.armor() || kind==Kind.SWORD;
            if (event.getTabKey() == (combat ? CreativeModeTabs.COMBAT : CreativeModeTabs.TOOLS_AND_UTILITIES))
                event.accept(item(kind,rank));
        }
    }

    public static Piece piece(ItemStack stack) { return stack.isEmpty() ? null : TYPES.get(stack.getItem()); }
    private static int slot(Player player, EquipmentSlot slot, Kind kind) {
        var entry = piece(player.getItemBySlot(slot));
        return entry != null && entry.kind()==kind ? entry.rank() : 0;
    }

    public static Worn worn(Player player) {
        return new Worn(slot(player,EquipmentSlot.HEAD,Kind.HELMET),slot(player,EquipmentSlot.CHEST,Kind.CHESTPLATE),
                slot(player,EquipmentSlot.LEGS,Kind.LEGGINGS),slot(player,EquipmentSlot.FEET,Kind.BOOTS));
    }

    public static boolean finalTool(ItemStack tool) {
        var piece=piece(tool);
        return piece!=null && piece.rank()==4 && Reforging.digger(piece.kind());
    }
    static int miningPower(ItemStack stack, BlockState state) {
        if (stack.getDestroySpeed(state) <= 1) return 1;
        var piece = piece(stack);
        return piece == null ? 2 : 1 << piece.rank();
    }

    static long miningDust(Player player, BlockState state, ItemStack stack) {
        var piece = piece(stack);
        int base = Mining.dust(state);
        int extra = worn(player).mining();
        if (piece != null) {
            boolean effective = switch (piece.kind()) {
                case PICKAXE -> Gathering.rock(state) || state.is(Tags.Blocks.ORES);
                case AXE -> state.is(BlockTags.LOGS);
                case SHOVEL -> Gathering.soil(state);
                default -> false;
            };
            if (effective) extra += piece.bonus();
            if (piece.kind()==Kind.HOE && state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state))
                base = piece.bonus();
        }
        return (long)base * Progress.of(player).handYield() * (100+extra) / 100;
    }

    static long killDust(ServerPlayer player, long base, boolean melee) {
        var held = piece(player.getMainHandItem());
        int sword = melee && held!=null && held.kind()==Kind.SWORD ? held.bonus() : 0;
        int multiplier = Progress.of(player).handYield() * (100+worn(player).combat()+sword);
        return base > Long.MAX_VALUE / multiplier ? Economy.MAX_DUST : base * multiplier / 100;
    }

    private static void equipped(LivingEquipmentChangeEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner) Progress.of(owner).refreshEquipment(owner);
        if (event.getEntity() instanceof ServerPlayer p && event.getSlot()==EquipmentSlot.FEET
                && (piece(event.getFrom())!=null || piece(event.getTo())!=null)) Combat.apply(p);
    }

    private static void tooltip(ItemTooltipEvent event) {
        var piece = piece(event.getItemStack());
        if (piece==null || event.getToolTip().isEmpty()) return;
        int rank = piece.rank();
        var lines = event.getToolTip();
        if (rank==4) {
            lines.add(1,Component.translatable(event.getItemStack().isEnchanted()?"mcmod.final.enchanted":"mcmod.final.enchant", Component.keybind("key.mcmod.enchant"))
                    .withStyle(ChatFormatting.AQUA));
            if (!piece.kind().armor() && piece.kind()!=Kind.SWORD)
                lines.add(2,Component.translatable("mcmod.final.modes",Component.keybind("key.mcmod.area")).withStyle(ChatFormatting.GOLD));
        }
        var level=Reforging.level(event.getItemStack());
        if (level.signum()>0) lines.add(1,Component.translatable("mcmod.anvil.level",level.bitLength()>63?"∞":level.toString()).withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(1,Component.translatable("mcmod.gear.effect."+piece.kind().key,piece.bonus())
                .withStyle(s -> s.withColor(color(rank))));
        if (piece.kind().armor()) {
            int matched = event.getEntity()==null ? 0 : worn(event.getEntity()).count(rank);
            if (rank==4) lines.add(2,Component.translatable("mcmod.final.reduction",matched==4?80:matched*10)
                    .withStyle(ChatFormatting.AQUA));
            lines.add(2,Component.translatable("mcmod.gear.set",numeral(rank),matched,20*rank)
                    .withStyle(matched==4 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        } else if (piece.kind()!=Kind.SWORD) {
            lines.add(2,Component.translatable("mcmod.gear.power",1<<rank).withStyle(ChatFormatting.GRAY));
        }
    }
    private Gear() {}
}
