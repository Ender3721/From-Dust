package dev.ender3721.mcmod;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A single, short-lived plan for a panel transaction. The server stages every
 * debit and output on copies before touching either the wallet or the inventory.
 * Include the offhand only when it is a bag, never consume an offhand ingredient.
 */
public final class Supplies {
    private static final int BAG_HAND=Inventory.SLOT_OFFHAND;
    private final Inventory inventory;
    private final ItemStack[] edited=new ItemStack[BAG_HAND+1];

    Supplies(Player player) { inventory=player.getInventory(); }

    private ItemStack item(int slot) {
        return edited[slot]==null ? inventory.getItem(slot) : edited[slot];
    }

    private ItemStack edit(int slot) {
        if(edited[slot]==null) edited[slot]=inventory.getItem(slot).copy();
        return edited[slot];
    }

    public record Stock(BigInteger total, BigInteger packed) {
        public int count() { return total.bitLength() > 31 ? Integer.MAX_VALUE : total.intValue(); }
    }

    // The HUD and multiple widgets on the same screen share a one-tick preview.
    // The server always checks the live inventory for every individual transaction.
    static final class Preview {
        private int tick;
        private final Map<Object, Stock> counts = new HashMap<>();
    }

    static Stock stock(Player player, Object key, Predicate<ItemStack> accepts) {
        if (!player.level().isClientSide) return scan(player.getInventory(), accepts);
        var preview = Progress.of(player).preview;
        if (preview.tick != player.tickCount) {
            preview.tick = player.tickCount;
            preview.counts.clear();
        }
        return preview.counts.computeIfAbsent(key, ignored -> scan(player.getInventory(), accepts));
    }

    private static Stock scan(Inventory inv, Predicate<ItemStack> accepts) {
        int loose = 0;
        var packed = BigInteger.ZERO;
        for (int i = 0; i <= inv.items.size(); ++i) {
            boolean offhand = i == inv.items.size();
            var stack = inv.getItem(offhand ? BAG_HAND : i);
            if (stack.isEmpty()) continue;
            if (stack.getItem() instanceof Backpacks.Bag bag) {
                if (stack.getCount() == 1)
                    packed = packed.add(Backpacks.read(stack).matching(bag.size, accepts));
            } else if (!offhand && accepts.test(stack)) loose += stack.getCount();
        }
        return new Stock(packed.add(BigInteger.valueOf(loose)), packed);
    }

    boolean take(Predicate<ItemStack> accepts,int quantity) {
        if (quantity<=0) return false;
        var size=inventory.items.size();
        // Consume loose stacks in main inventory before hotbar. When full, prefer
        // a small enough stack to free an output slot in the same transaction.
        boolean full=inventory.getFreeSlot()<0;
        for(int pass=full?0:1;pass<2;pass++) for(int i=0;i<size && quantity>0;i++) {
            int j=(i+9)%size;
            var stack=item(j);
            if(stack.isEmpty() || !accepts.test(stack) || pass==0 && stack.getCount()>quantity) continue;
            int n=Math.min(quantity,stack.getCount());
            edit(j).shrink(n);
            quantity-=n;
        }
        for(int i=0;i<=size && quantity>0;i++) {
            int j=i==size ? BAG_HAND : (i+9)%size;
            var stack=item(j);
            if(!(stack.getItem() instanceof Backpacks.Bag bag) || stack.getCount()!=1) continue;
            var take=Backpacks.read(stack).take(bag.size,accepts,quantity);
            if(take.amount()==0) continue;
            if(take.result().used()==0) edit(j).remove(Backpacks.CONTENTS.get());
            else edit(j).set(Backpacks.CONTENTS.get(),take.result());
            quantity-=take.amount();
        }
        return quantity==0;
    }

    boolean give(ItemStack output) {
        int n=output.getCount();
        for(int pass=0;pass<2;pass++) for(int i=0;i<inventory.items.size() && n>0;i++) {
            var stack=item(i);
            if(pass==0) {
                if(stack.isEmpty() || !ItemStack.isSameItemSameComponents(stack,output)) continue;
                int add=Math.max(0,Math.min(n,stack.getMaxStackSize()-stack.getCount()));
                if(add>0) { edit(i).grow(add); n-=add; }
            } else if(stack.isEmpty()) {
                int add=Math.min(n,output.getMaxStackSize());
                edited[i]=output.copyWithCount(add);
                n-=add;
            }
        }
        return n==0;
    }

    void commit(long dust) {
        Progress.of(inventory.player).spend(dust);
        for(int i=0;i<edited.length;i++) if(edited[i]!=null)
            inventory.setItem(i,edited[i].isEmpty()?ItemStack.EMPTY:edited[i]);
        inventory.setChanged();
    }
}
