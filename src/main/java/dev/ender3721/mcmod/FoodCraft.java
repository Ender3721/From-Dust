package dev.ender3721.mcmod;

import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Convert only the selected, plain food. Include carried bags, never containers inside a bag. */
public final class FoodCraft {
    private static final List<Item> INPUTS = List.of(
            Items.BREAD, Items.APPLE, Items.CARROT, Items.POTATO, Items.BAKED_POTATO, Items.BEETROOT,
            Items.MELON_SLICE, Items.SWEET_BERRIES, Items.GLOW_BERRIES, Items.DRIED_KELP,
            Items.BEEF, Items.PORKCHOP, Items.CHICKEN, Items.MUTTON, Items.RABBIT, Items.COD, Items.SALMON,
            Items.COOKED_BEEF, Items.COOKED_PORKCHOP, Items.COOKED_CHICKEN, Items.COOKED_MUTTON,
            Items.COOKED_RABBIT, Items.COOKED_COD, Items.COOKED_SALMON, Items.COOKIE, Items.PUMPKIN_PIE);
    public record Dish(Item output, int stage, int amount, long dust) {}
    public static final List<Dish> DISHES = List.of(
            new Dish(Items.COOKED_BEEF, 3, 1, 240),
            new Dish(Items.GOLDEN_APPLE, 4, 4, 12_000),
            new Dish(Items.ENCHANTED_GOLDEN_APPLE, 5, 16, 240_000));
    public enum Status { READY, LOCKED, SAME, FOOD, DUST, FULL, INVALID }

    public static int code(int input, int dish) { return input * DISHES.size() + dish; }
    public static Item input(int i) { return INPUTS.get(i); }
    public static Dish output(int code) { return DISHES.get(code % DISHES.size()); }

    private static boolean plain(ItemStack stack, Item item) {
        return !stack.isEmpty() && stack.is(item) && stack.getComponentsPatch().isEmpty();
    }
    public static int count(Player p, int input) {
        return stock(p, input).count();
    }
    public static Supplies.Stock stock(Player p, int input) {
        var source = input(input);
        return Supplies.stock(p, source, stack -> plain(stack, source));
    }
    public static int cycle(Player p, int from, int delta) {
        for (int i = 1; i <= INPUTS.size(); i++) {
            int k = Math.floorMod(from + i * delta, INPUTS.size());
            if (count(p, k) > 0) return k;
        }
        return Math.max(0, from);
    }
    public static int initial(Player p) {
        int k = INPUTS.indexOf(p.getMainHandItem().getItem());
        return k >= 0 && plain(p.getMainHandItem(), input(k)) ? k : cycle(p, -1, 1);
    }

    private static boolean prepare(Supplies plan, Item source, Dish dish, int quantity) {
        return plan.take(stack -> plain(stack, source), dish.amount * quantity)
                && plan.give(new ItemStack(dish.output, quantity));
    }

    public static Status preview(Player p, int code, int quantity) {
        if (code < 0 || code >= INPUTS.size() * DISHES.size() || quantity < 1 || quantity > 64) return Status.INVALID;
        var data = Progress.of(p);
        var dish = output(code);
        int source = code / DISHES.size();
        int amount = dish.amount * quantity;
        if (!data.learned(Talents.FOOD) || data.stage() < dish.stage) return Status.LOCKED;
        if (input(source) == dish.output) return Status.SAME;
        if (count(p, source) < amount) return Status.FOOD;
        if (data.dust() < dish.dust * quantity) return Status.DUST;
        if (new Supplies(p).give(new ItemStack(dish.output, quantity))) return Status.READY;
        return prepare(new Supplies(p), input(source), dish, quantity) ? Status.READY : Status.FULL;
    }

    static boolean convert(ServerPlayer p, int code, int quantity) {
        if (!Gathering.benefits(p) || preview(p, code, quantity) != Status.READY) return false;
        var data = Progress.of(p);
        var dish = output(code);
        var food = input(code / DISHES.size());
        var plan = new Supplies(p);
        if (!prepare(plan, food, dish, quantity)) return false;
        plan.commit(dish.dust * quantity);
        data.resultQuantity = quantity;
        return true;
    }

    private FoodCraft() {}
}
