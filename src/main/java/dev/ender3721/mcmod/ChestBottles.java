package dev.ender3721.mcmod;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** One extra, mutually exclusive roll after the original chest contents have been chosen. */
final class ChestBottles extends LootModifier {
    private static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> MODIFIERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS,McMod.ID);
    private static final int ROLLS=10_000;
    private static final MapCodec<ChestBottles> CODEC=RecordCodecBuilder.mapCodec(instance ->
            codecStart(instance).and(instance.group(
                    Codec.intRange(0,ROLLS).fieldOf("small_per_10000").forGetter(b->b.small),
                    Codec.intRange(0,ROLLS).fieldOf("medium_per_10000").forGetter(b->b.medium)
            )).apply(instance, ChestBottles::new));

    private final int small, medium;

    private ChestBottles(LootItemCondition[] conditions,int small,int medium) {
        super(conditions);
        if (small+medium>ROLLS) throw new IllegalArgumentException("Total bottle chance exceeds 100%");
        this.small=small;
        this.medium=medium;
    }

    static void register(IEventBus bus) {
        MODIFIERS.register("chest_bottles",()->CODEC);
        MODIFIERS.register(bus);
    }

    static boolean eligible(ResourceLocation id) {
        // Trial vaults share the chests/ prefix. Exclude them and the optional starter chest.
        return id.getNamespace().equals("minecraft") && id.getPath().startsWith("chests/")
                && !id.equals(BuiltInLootTables.SPAWN_BONUS_CHEST.location())
                && !id.getPath().startsWith("chests/trial_chambers/reward")
                && !id.equals(BuiltInLootTables.TRIAL_CHAMBERS_INTERSECTION_BARREL.location());
    }

    @Override protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot,LootContext context) {
        if (loot.size()>=27 || !eligible(context.getQueriedLootTableId())) return loot;
        for (var stack : loot) if (stack.getItem() instanceof DustBottle) return loot;
        int roll=context.getRandom().nextInt(ROLLS);
        if (roll<medium) loot.add(new ItemStack(DustBottle.MEDIUM.get()));
        else if (roll<medium+small) loot.add(new ItemStack(DustBottle.SMALL.get()));
        return loot;
    }

    @Override public MapCodec<? extends IGlobalLootModifier> codec() { return CODEC; }
}
