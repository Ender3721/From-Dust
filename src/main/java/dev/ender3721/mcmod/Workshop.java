package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Economy.*;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class Workshop {
    public static Item sample(Material material) {
        return switch (material) {
            case LOG -> Items.OAK_LOG;
            case STONE -> Items.COBBLESTONE;
            case COAL -> Items.COAL;
            case IRON -> Items.IRON_INGOT;
            case REDSTONE -> Items.REDSTONE;
            case GOLD -> Items.GOLD_INGOT;
            case DIAMOND -> Items.DIAMOND;
            case SCRAP -> Items.NETHERITE_SCRAP;
            case INGOT_I -> Relics.I.get();
            case INGOT_II -> Relics.II.get();
            case INGOT_III -> Relics.III.get();
            case POWDER -> Items.BLAZE_POWDER;
        };
    }

    public static Item product(Line line) {
        return switch (line) {
            case SOIL -> Items.DIRT;
            case TIMBER -> Items.OAK_LOG;
            case WHEAT -> Items.WHEAT;
            case QUARRY -> Items.COBBLESTONE;
            case COAL -> Items.COAL;
            case IRON -> Items.IRON_INGOT;
            case REDSTONE -> Items.REDSTONE;
            case GOLD -> Items.GOLD_INGOT;
            case DIAMOND -> Items.DIAMOND;
            case EMERALD -> Items.EMERALD;
            case ANCIENT -> Items.NETHERITE_SCRAP;
        };
    }

    // Never spend a renamed or component-bearing stack, armor or a loose off-hand item.
    private static boolean matches(ItemStack stack, Material material) {
        if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) return false;
        return switch (material) {
            case LOG -> stack.is(ItemTags.LOGS);
            case STONE -> stack.is(Items.COBBLESTONE) || stack.is(Items.COBBLED_DEEPSLATE)
                    || stack.is(Items.STONE) || stack.is(Items.BLACKSTONE);
            case COAL -> stack.is(Items.COAL) || stack.is(Items.CHARCOAL);
            default -> stack.is(sample(material));
        };
    }

    public static int count(Player player, Material material) {
        return stock(player, material).count();
    }

    public static int packed(Player player, Material material) {
        return stock(player, material).packed().min(java.math.BigInteger.valueOf(Integer.MAX_VALUE)).intValue();
    }

    public static Supplies.Stock stock(Player player, Material material) {
        return Supplies.stock(player, material, stack -> matches(stack, material));
    }

    public static boolean affordable(Player player, Price price) {
        if (price == null) return false;
        Progress data = Progress.of(player);
        if (data.stage() < price.stage() || data.dust() < price.dust()) return false;
        if (price == Skill.ARM.price(data.stage()) && Deed.gate(data) != null) return false;
        for (Part part : price.parts()) {
            if (count(player, part.material()) < part.count()) return false;
        }
        return true;
    }

    private static boolean collect(Supplies plan, Price price) {
        for (Part part : price.parts()) {
            if (!plan.take(stack -> matches(stack, part.material()), part.count())) return false;
        }
        return true;
    }

    private static boolean pay(ServerPlayer player, Price price, ItemStack output) {
        var plan = new Supplies(player);
        if (!collect(plan, price)) return false;
        if (!output.isEmpty() && !plan.give(output)) {
            player.displayClientMessage(Component.translatable("mcmod.full"), true);
            return false;
        }
        plan.commit(price.dust());
        return true;
    }

    public static boolean fits(Player player, ItemStack item, Price price) {
        if (new Supplies(player).give(item)) return true;
        // A material stack can release the last slot while the panel is open.
        var plan = new Supplies(player);
        return price != null && collect(plan, price) && plan.give(item);
    }

    static void process(ServerPlayer player, WorkshopNet.Order order) {
        if (!player.isAlive() || player.isSpectator() || player.containerMenu != player.inventoryMenu) return;
        Progress data = Progress.of(player);
        if (!data.acceptOrder(player.level().getGameTime())) return;
        int index = order.index();
        switch (order.action()) {
            case WorkshopNet.UPGRADE,WorkshopNet.TRIAL_QUICK -> {
                boolean quick=order.action()==WorkshopNet.TRIAL_QUICK;
                if (quick && !data.inTrial()) return;
                if (index < 0 || index >= Skill.values().length) return;
                Skill skill = Skill.values()[index];
                int level = data.level(skill);
                Price price = data.price(skill);
                if (order.expectedLevel() != level || !affordable(player, price)) return;
                if (!pay(player, price, ItemStack.EMPTY)) return;
                data.advance(skill);
                if (quick) {
                    while (affordable(player,data.price(skill))) {
                        data.spend(data.price(skill).dust());
                        data.advance(skill);
                    }
                }
                Combat.apply(player);
                if (skill == Skill.ARM && data.stage() == 2) Deed.WOOD.award(player);
                if (skill == Skill.ARM && data.stage() == MAX_STAGE) Deed.STAR.award(player);
                if (skill == Skill.DRIVE && data.level(skill) == MAX_DRIVE) Deed.DRIVE.award(player);
                if (skill.ordinal() >= Skill.STRIKE.ordinal()) Deed.ARMED.award(player);
                player.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, .55F, 1.25F);
                player.serverLevel().sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.2,
                        player.getZ(), 16, .4, .5, .4, .02);
                if (skill == Skill.ARM && !data.inTrial()) {
                    player.sendSystemMessage(Component.translatable("mcmod.unlock",
                            Component.translatable("mcmod.stage." + data.stage()),
                            Component.translatable("mcmod.effect." + data.stage())).withStyle(ChatFormatting.GOLD));
                }
            }
            case WorkshopNet.BUILD -> {
                if (index < 0 || index >= Line.values().length) return;
                Line line = Line.values()[index];
                if (!affordable(player, line.price)) return;
                ItemStack machine = new ItemStack(Machines.block(line));
                if (!pay(player, line.price, machine)) return;
                if (data.built() == 0) player.sendSystemMessage(Component.translatable("mcmod.first_machine").withStyle(ChatFormatting.AQUA));
                data.machineBuilt();
                Deed.MILL.award(player);
                player.playNotifySound(SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, .5F, 1.2F);
            }
            case WorkshopNet.FORGE -> {
                if (index < 0 || index >= Forge.values().length) return;
                Forge blueprint = Forge.values()[index];
                // The order's third field is the exact batch count for the displayed quote.
                int batches = order.expectedLevel() == 0 ? 1 : order.expectedLevel();
                Price cost = blueprint.cost(batches);
                if (!affordable(player, cost)) return;
                int quantity = blueprint.amount * batches;
                var stack = new ItemStack(Relics.product(blueprint), quantity);
                if (!pay(player, cost, stack)) return;
                data.resultQuantity = quantity;
                switch (blueprint) {
                    case COMPASS -> Deed.COMPASS.award(player);
                    case EYES -> Deed.EYES.award(player);
                    default -> {
                        data.forge(quantity);
                        // The transaction already succeeded. Award the smith directly,
                        // so a nearby player cannot collect this order's experience.
                        player.giveExperiencePoints(blueprint.experience(batches));
                        Deed.valueOf(blueprint.name()).award(player);
                    }
                }
                player.playNotifySound(SoundEvents.ANVIL_USE, SoundSource.PLAYERS, .35F, 1.45F);
            }
            case WorkshopNet.EXTEND, WorkshopNet.RECOVER -> {
                if (!Gathering.benefits(player) || !data.tuning.improve(data,index,
                        order.action()==WorkshopNet.EXTEND,order.expectedLevel())) return;
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,.75F,1.8F);
            }
            case WorkshopNet.ZERO -> {
                if (!data.tuning.bind(player,index,order.expectedLevel())) return;
                player.playNotifySound(SoundEvents.BEACON_ACTIVATE,SoundSource.PLAYERS,.85F,1.55F);
                player.serverLevel().sendParticles(ParticleTypes.END_ROD,player.getX(),player.getY()+1,
                        player.getZ(),48,.55,.75,.55,.08);
            }
            case WorkshopNet.UNLOCK -> {
                if (!Gathering.benefits(player) || !data.learn(index, order.expectedLevel())) return;
                player.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, .55F, 1.45F);
            }
            case WorkshopNet.TEMPER -> {
                if (!Gathering.benefits(player) || !data.learned(Talents.TEMPER)
                        || !data.temper(index, order.expectedLevel())) return;
                player.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, .45F, 1.55F);
                player.serverLevel().sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getY()+1.4,
                        player.getZ(), 24, .4, .35, .4, .35);
            }
            case WorkshopNet.TALENT -> {
                if (index < Talents.NIGHT || index == Talents.FOOD || !AbilityCost.valid(index) || order.expectedLevel() != data.receipt()) return;
                if (!Talents.use(player, data, index)) {
                    data.receipt(WorkshopNet.TALENT_FAILED, index);
                    if (!data.learned(index))
                        player.displayClientMessage(Component.translatable("mcmod.talent.buy_first",
                                Component.translatable("mcmod.talent." + index)), true);
                    else if (data.dust() < data.useCost(index))
                        player.displayClientMessage(Component.translatable("mcmod.talent.short",
                                data.useCost(index) - data.dust()), true);
                    else if (data.cooldown(index) > 0)
                        player.displayClientMessage(Component.translatable("mcmod.talent.cool",
                                (data.cooldown(index) + 19) / 20), true);
                    else if (index != Talents.BLINK)
                        player.displayClientMessage(Component.translatable("mcmod.talent.failed." + index), true);
                    WorkshopNet.sync(player, false);
                    return;
                }
            }
            case WorkshopNet.COOK -> {
                if (!FoodCraft.convert(player, index, order.expectedLevel())) return;
                player.playNotifySound(SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, .65F, 1.18F);
            }
            case WorkshopNet.NAVIGATE -> {
                if (!Compass.select(player,data,index)) return;
            }
            case WorkshopNet.ATTUNE -> {
                if (!FinalEnchantments.cycle(player,index,order.expectedLevel())) return;
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,.7F,1.25F);
            }
            case WorkshopNet.AREA -> {
                if (data.stage() < AREA_STAGE) {
                    player.displayClientMessage(Component.translatable("mcmod.area.lock"), true);
                    return;
                }
                data.toggleArea(player);
                player.displayClientMessage(Component.translatable(switch(data.miningMode(player)) {
                    case 1 -> "mcmod.area.on";
                    case 2 -> "mcmod.area.large";
                    case 3 -> "mcmod.area.vein";
                    default -> "mcmod.area.off";
                }),true);
                player.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, .45F, data.wide()?1.3F:.9F);
            }
            case WorkshopNet.WALK -> {
                if (data.level(Skill.STRIDE) == 0) return;
                data.toggleWalk();
                Combat.apply(player);
            }
            default -> { return; }
        }
        data.receipt(order.action(), index);
        player.inventoryMenu.broadcastChanges();
        WorkshopNet.sync(player, false);
    }

    private Workshop() {}
}
