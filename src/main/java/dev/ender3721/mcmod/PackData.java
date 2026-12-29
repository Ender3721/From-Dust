package dev.ender3721.mcmod;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;

/**
 * Sparse, immutable component on the bag itself. Never put an oversized count
 * into an ItemStack or a vanilla slot. Save a single exact sample plus a decimal
 * quantity, including quantities above 2^63, in a length-bounded list of cells.
 */
public final class PackData {
    public static final int PAGE = 54;
    public static final int CAPACITY = PAGE * 8;
    private static final Codec<BigInteger> AMOUNT = Codec.STRING.comapFlatMap(s -> {
        try {
            var amount = new BigInteger(s);
            if (amount.signum() > 0) return DataResult.success(amount);
        } catch (NumberFormatException ignored) {}
        return DataResult.error(() -> "Invalid backpack quantity");
    }, BigInteger::toString);

    private record Cell(int slot, ItemStack sample, BigInteger amount) {
        private static final Codec<Cell> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(0,CAPACITY-1).fieldOf("slot").forGetter(Cell::slot),
                ItemStack.SINGLE_ITEM_CODEC.fieldOf("sample").forGetter(Cell::sample),
                AMOUNT.fieldOf("amount").forGetter(Cell::amount)
        ).apply(instance,Cell::new));

        @Override public boolean equals(Object obj) {
            return obj instanceof Cell other && slot==other.slot && amount.equals(other.amount)
                    && ItemStack.isSameItemSameComponents(sample, other.sample);
        }
        @Override public int hashCode() {
            return 31*(31*slot + ItemStack.hashItemAndComponents(sample)) + amount.hashCode();
        }
    }

    public static final PackData EMPTY = new PackData(Map.of());
    public static final Codec<PackData> CODEC = Cell.CODEC.listOf(0,CAPACITY).comapFlatMap(list -> {
        Map<Integer,Cell> cells = new HashMap<>();
        for (var item : list) {
            if (cells.put(item.slot,item)!=null) return DataResult.error(() -> "Duplicate backpack slot");
        }
        return DataResult.success(new PackData(cells));
    }, data -> data.cells.values().stream().sorted(java.util.Comparator.comparingInt(Cell::slot)).toList());

    private final Map<Integer,Cell> cells;

    private PackData(Map<Integer,Cell> cells) { this.cells = Map.copyOf(cells); }
    public int used() { return cells.size(); }
    public BigInteger total() {
        BigInteger total = BigInteger.ZERO;
        for (var cell : cells.values()) total = total.add(cell.amount);
        return total;
    }
    public BigInteger count(int index) {
        var cell = cells.get(index);
        return cell==null ? BigInteger.ZERO : cell.amount;
    }
    public boolean matches(int index, ItemStack stack) {
        var cell = cells.get(index);
        return cell!=null && ItemStack.isSameItemSameComponents(cell.sample,stack);
    }
    /** Return a vanilla-sized independent stack. The item inside the component cannot escape. */
    public ItemStack portion(int index) {
        var cell = cells.get(index);
        if (cell==null) return ItemStack.EMPTY;
        int n = cell.amount.min(BigInteger.valueOf(cell.sample.getMaxStackSize())).intValueExact();
        return cell.sample.copyWithCount(n);
    }

    // Trusted internal predicates only. Never expose or mutate a cell's sample.
    BigInteger matching(int capacity, Predicate<ItemStack> accepts) {
        var amount = BigInteger.ZERO;
        for (var cell : cells.values()) {
            if (cell.slot < capacity && accepts.test(cell.sample)) amount = amount.add(cell.amount);
        }
        return amount;
    }

    record Taken(PackData result,int amount) {}
    Taken take(int capacity, Predicate<ItemStack> accepts, int requested) {
        int remaining=requested;
        Map<Integer,Cell> copy=null;
        for(int index=0; index<capacity && remaining>0; index++) {
            var cell=cells.get(index);
            if(cell==null || !accepts.test(cell.sample)) continue;
            if(copy==null) copy=new HashMap<>(cells);
            int used=cell.amount.min(BigInteger.valueOf(remaining)).intValueExact();
            var after=cell.amount.subtract(BigInteger.valueOf(used));
            if(after.signum()==0) copy.remove(index);
            else copy.put(index,new Cell(index,cell.sample,after));
            remaining-=used;
        }
        return new Taken(copy==null ? this : copy.isEmpty() ? EMPTY : new PackData(copy),requested-remaining);
    }

    int depositSlot(ItemStack stack) {
        int match=CAPACITY;
        for(var e:cells.values()) {
            if (e.slot<match && ItemStack.isSameItemSameComponents(e.sample,stack)) match=e.slot;
        }
        if (match<CAPACITY) return match;
        for (int i=0;i<CAPACITY;i++) if(!cells.containsKey(i)) return i;
        return -1;
    }

    PackData replace(int slot, ItemStack sample, BigInteger amount) {
        if (slot<0 || slot>=CAPACITY || amount.signum()<0 || amount.signum()>0 && sample.isEmpty())
            throw new IllegalArgumentException("Invalid storage cell");
        var next = new HashMap<>(cells);
        if (amount.signum()==0) next.remove(slot);
        else next.put(slot,new Cell(slot,sample.copyWithCount(1),amount));
        return next.isEmpty() ? EMPTY : new PackData(next);
    }

    PackData remove(int slot, int n) {
        var cell = cells.get(slot);
        if (n<1 || cell==null) throw new IllegalArgumentException("Invalid extraction");
        return replace(slot,cell.sample,cell.amount.subtract(BigInteger.valueOf(n)));
    }

    @Override public boolean equals(Object obj) {
        return obj==this || obj instanceof PackData other && cells.equals(other.cells);
    }
    @Override public int hashCode() { return cells.hashCode(); }
}
