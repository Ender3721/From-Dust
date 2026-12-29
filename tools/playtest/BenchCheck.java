package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Exercise the real recipe book and the crafting screen in a disposable survival world. */
final class BenchCheck {
    private static BlockPos table;

    private static void open(ServerPlayer player) {
        var level = player.serverLevel();
        table = player.blockPosition().east(2);
        var state = Blocks.CRAFTING_TABLE.defaultBlockState();
        level.setBlockAndUpdate(table, state);
        var inventory = player.getInventory();
        inventory.setItem(9, new ItemStack(Items.CHEST, 2));
        inventory.setItem(10, new ItemStack(Gear.ingot(1), 16));
        inventory.setItem(11, new ItemStack(Gear.ingot(2), 8));
        inventory.setItem(12, new ItemStack(Gear.ingot(3), 8));
        inventory.setItem(13, new ItemStack(Gear.ingot(4), 8));
        player.inventoryMenu.broadcastChanges();
        player.openMenu(state.getMenuProvider(level, table));
    }

    private static void book(String name, boolean all) {
        var id = McMod.id(name);
        var recipe = mc.level.getRecipeManager().byKey(id).orElseThrow();
        require(mc.player.getRecipeBook().contains(id), name + " unlocked in client book");
        mc.gameMode.handlePlaceRecipe(mc.player.containerMenu.containerId, recipe, all);
    }

    private static void click(int slot, int button, ClickType type) {
        mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, slot, button, type, mc.player);
    }

    private static int find(ServerPlayer player, Item item) {
        for (int i = 0; i < 36; i++) if (player.getInventory().getItem(i).is(item)) return i;
        throw new AssertionError("Missing " + item);
    }

    private static void prepare(ServerPlayer player) {
        var inv = player.getInventory();
        require(inv.countItem(Backpacks.NORMAL.get()) == 2 && inv.countItem(Items.CHEST) == 0
                && inv.countItem(Gear.ingot(1)) == 0, "shift craft two bags spends two chests and 16 I");
        for (int i = 0; i < 36; i++) {
            var bag = inv.getItem(i);
            if (!bag.is(Backpacks.NORMAL.get())) continue;
            var stack = new ItemStack(Items.IRON_PICKAXE);
            stack.setDamageValue(23);
            var bagMenu = new PackMenu(180+i, inv, i);
            bagMenu.setCarried(stack);
            bagMenu.clicked(1, 0, ClickType.PICKUP, player);
            bagMenu.setCarried(new ItemStack(Items.DIAMOND, 41));
            bagMenu.clicked(53, 0, ClickType.PICKUP, player);
            require(bagMenu.getCarried().isEmpty() && bagMenu.data().used() == 2, "loaded bag before crafting");
        }
        player.containerMenu.broadcastChanges();
    }

    private static void checkBag(ItemStack bag, Item item) {
        var data = Backpacks.read(bag);
        require(bag.is(item) && data.total().intValueExact() == 42 &&
                data.portion(1).getDamageValue() == 23 && data.portion(53).getCount() == 41,
                "contents, last slot and durability intact for " + item);
    }

    private static void manual(Item previous,int tier) {
        var menu = mc.player.containerMenu;
        int center = menu.slots.stream().filter(s -> s.getItem().is(previous)).findFirst().orElseThrow().index;
        int ingots = menu.slots.stream().filter(s -> s.getItem().is(Gear.ingot(tier))).findFirst().orElseThrow().index;
        click(center, 0, ClickType.PICKUP);
        click(5, 0, ClickType.PICKUP);
        click(ingots, 0, ClickType.PICKUP);
        for (int i = 1; i <= 9; i++) if (i != 5) click(i, 1, ClickType.PICKUP);
    }

    static void tick() {
        switch (ticks) {
            case 1 -> server(BenchCheck::open);
            case 13 -> {
                require(mc.player.containerMenu instanceof CraftingMenu, "crafting table opened");
                book("increment_pack", true);
            }
            case 25 -> {
                require(mc.player.containerMenu.getSlot(0).getItem().is(Backpacks.NORMAL.get()), "ordinary recipe appears");
                click(0, 0, ClickType.QUICK_MOVE);
            }
            case 35 -> server(BenchCheck::prepare);
            case 44 -> book("infinite_pack", false);
            case 54 -> {
                server(p -> {
                    var menu = p.containerMenu;
                    log("grid " + menu.getSlot(1).getItem() + " center=" + menu.getSlot(5).getItem() +
                        " result=" + menu.getSlot(0).getItem() + " normal bags in player inventory=" +
                        p.getInventory().countItem(Backpacks.NORMAL.get()));
                });
                checkBag(mc.player.containerMenu.getSlot(0).getItem(), Backpacks.INFINITE.get());
                click(0, 0, ClickType.QUICK_MOVE);
            }
            case 66 -> server(p -> {
                var inv = p.getInventory();
                require(inv.countItem(Gear.ingot(2)) == 0 && inv.countItem(Backpacks.NORMAL.get()) == 1, "II payment exact");
                checkBag(inv.getItem(find(p, Backpacks.INFINITE.get())), Backpacks.INFINITE.get());
                inv.getItem(find(p, Backpacks.INFINITE.get())).set(DataComponents.CUSTOM_NAME, Component.literal("远行"));
                p.containerMenu.broadcastChanges();
            });
            case 76 -> manual(Backpacks.NORMAL.get(),3);
            case 80 -> {
                var menu = mc.player.containerMenu;
                require(menu.getSlot(0).getItem().isEmpty(),"ordinary cannot be upgraded directly to III");
                int loaded = menu.slots.stream().filter(s -> s.getItem().is(Backpacks.INFINITE.get())).findFirst().orElseThrow().index;
                click(loaded,0,ClickType.PICKUP);
                click(5,0,ClickType.PICKUP);
                click(loaded,0,ClickType.PICKUP);
            }
            case 85 -> {
                GearCheck.clear();
                checkBag(mc.player.containerMenu.getSlot(0).getItem(), Backpacks.ADVANCED.get());
            }
            case 91 -> capture("pack-crafting");
            case 94 -> click(0, 0, ClickType.QUICK_MOVE);
            case 104 -> manual(Backpacks.ADVANCED.get(),4);
            case 109 -> {
                checkBag(mc.player.containerMenu.getSlot(0).getItem(), Backpacks.FINAL.get());
                click(0, 0, ClickType.QUICK_MOVE);
            }
            case 112 -> mc.screen.onClose();
            case 121 -> {
                server(p -> {
                    var inv = p.getInventory();
                    var upgraded = inv.getItem(find(p,Backpacks.FINAL.get()));
                    require(upgraded.getHoverName().getString().equals("远行"), "name survived two manual crafts");
                    checkBag(upgraded, Backpacks.FINAL.get());
                    checkBag(inv.getItem(find(p, Backpacks.NORMAL.get())), Backpacks.NORMAL.get());
                    require(inv.countItem(Gear.ingot(3)) == 0 && inv.countItem(Gear.ingot(4)) == 0 &&
                            inv.countItem(Backpacks.NORMAL.get()) == 1 && inv.countItem(Backpacks.INFINITE.get()) == 0 &&
                            inv.countItem(Backpacks.ADVANCED.get()) == 0 && inv.countItem(Backpacks.FINAL.get()) == 1,
                            "upgrade path I-II-III-Final, total no duplicates");
                    log("I cannot skip to III, II upgraded to III and Final retaining custom name, 41 diamonds and damaged pickaxe");
                });
                finish();
            }
        }
    }
}
