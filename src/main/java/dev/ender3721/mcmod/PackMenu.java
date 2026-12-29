package dev.ender3721.mcmod;

import java.math.BigInteger;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** The 54 slots are views. Only the bound stack ever owns the contents. */
public final class PackMenu extends AbstractContainerMenu {
    public static final int DEPOSIT = 10;
    private static final int PAGE = PackData.PAGE;
    private static final int PLAYER_END = PAGE+36;
    private final Inventory inventory;
    private final int held;
    private final ItemStack original;
    public final Backpacks.Bag kind;
    private final SimpleContainer display = new SimpleContainer(PAGE);
    private final DataSlot page = DataSlot.standalone();

    public PackMenu(int id, Inventory inv, int held) {
        super(Backpacks.MENU.get(),id);
        this.inventory=inv;
        this.held=held;
        this.original=inv.getItem(held);
        this.kind=original.getItem() instanceof Backpacks.Bag bag ? bag : Backpacks.NORMAL.get();
        addDataSlot(page);
        for(int i=0;i<PAGE;i++) {
            addSlot(new Slot(display,i,8+i%9*18,22+i/9*18) {
                @Override public boolean mayPickup(Player player) { return false; }
                @Override public boolean mayPlace(ItemStack item) { return false; }
            });
        }
        for(int i=0;i<27;i++) playerSlot(9+i,8+i%9*18,151+i/9*18);
        for(int i=0;i<9;i++) playerSlot(i,8+i*18,209);
        // Include the offhand in the inventory protocol when it owns the open bag.
        if (held==Inventory.SLOT_OFFHAND) playerSlot(held,-1000,-1000);
        refresh();
    }

    private void playerSlot(int index,int x,int y) {
        if (index!=held) addSlot(new Slot(inventory,index,x,y));
        else addSlot(new Slot(inventory,index,x,y) {
            @Override public boolean mayPickup(Player player) { return false; }
            @Override public boolean mayPlace(ItemStack item) { return false; }
            @Override public boolean isActive() { return held!=Inventory.SLOT_OFFHAND; }
        });
    }
    public int pages() { return kind.size/PAGE; }
    public int page() { return page.get(); }
    public boolean locked(Slot slot) { return slot.container==inventory && slot.getContainerSlot()==held; }
    private ItemStack bag() { return inventory.getItem(held); }
    public PackData data() { return Backpacks.read(bag()); }
    public BigInteger count(int visible) { return data().count(page()*PAGE+visible); }

    @Override public boolean stillValid(Player p) {
        return p==inventory.player && p.isAlive() && !p.isSpectator() && bag().is(kind)
                && (p.level().isClientSide || bag()==original);
    }

    private void refresh() {
        PackData data = data();
        int base=page()*PAGE;
        for (int i=0;i<PAGE;i++) display.setItem(i,data.portion(base+i));
    }
    @Override public void setData(int id,int value) {
        super.setData(id,value);
        if(id==0) refresh();
    }

    // The normal stack limit applies to the player's cursor and inventory in every mode.
    private static boolean allowed(ItemStack stack) {
        return !stack.isEmpty() && !(stack.getItem() instanceof Backpacks.Bag)
                && stack.getItem().canFitInsideContainerItems();
    }

    static boolean syncable(Player player,PackData data) {
        var ops=player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        return PackData.CODEC.encodeStart(ops,data).result().filter(n->n.sizeInBytes()<=900_000).isPresent();
    }
    void externalChange(ItemStack stack) {
        if (stack==original && bag()==stack) refresh();
    }

    private boolean commit(PackData next, boolean addingNewType) {
        if (addingNewType) {
            // An item with very large custom NBT must not make the bag impossible to synchronize.
            if (!syncable(inventory.player,next)) {
                if (!inventory.player.level().isClientSide)
                    inventory.player.displayClientMessage(Component.translatable("mcmod.pack.heavy"),true);
                return false;
            }
        }
        if (next.used()==0) bag().remove(Backpacks.CONTENTS.get());
        else bag().set(Backpacks.CONTENTS.get(),next);
        inventory.setChanged();
        refresh();
        return true;
    }

    private int capacity(PackData data, int index, ItemStack source) {
        if (kind.unlimited) return source.getCount();
        return Math.max(0,source.getMaxStackSize()-data.count(index).min(BigInteger.valueOf(Integer.MAX_VALUE)).intValue());
    }

    private void pickup(int index, int button) {
        var data = data();
        var heldStack = getCarried();
        var stored = data.portion(index);
        if (heldStack.isEmpty()) {
            if (stored.isEmpty()) return;
            int take = button==0 ? stored.getCount() : (stored.getCount()+1)/2;
            if (commit(data.remove(index,take),false)) setCarried(stored.copyWithCount(take));
        } else if (allowed(heldStack)) {
            if (stored.isEmpty() || data.matches(index,heldStack)) {
                int n = Math.min(button==0?heldStack.getCount():1,capacity(data,index,heldStack));
                if (n>0 && commit(data.replace(index,heldStack,data.count(index).add(BigInteger.valueOf(n))),stored.isEmpty())) {
                    setCarried(heldStack.copyWithCount(heldStack.getCount()-n));
                }
            } else if (button==0 && data.count(index).equals(BigInteger.valueOf(stored.getCount()))) {
                if (commit(data.replace(index,heldStack,BigInteger.valueOf(heldStack.getCount())),true)) setCarried(stored);
            }
        }
    }

    // Merge all identical samples first, then allocate an empty slot starting on this page.
    private void deposit(Slot slot, boolean matchingOnly) {
        var source = slot.getItem();
        if (locked(slot) || !slot.mayPickup(inventory.player) || !allowed(source)) return;
        var next = data();
        int left = source.getCount();
        boolean extra = false;
        boolean exists = false;
        for(int i=0;i<kind.size && left>0;i++) {
            int index=(page()*PAGE+i)%kind.size;
            if (!next.matches(index,source)) continue;
            exists=true;
            int n = Math.min(left,capacity(next,index,source));
            if (n<=0) continue;
            next = next.replace(index,source,next.count(index).add(BigInteger.valueOf(n)));
            left-=n;
        }
        if (left>0 && (!matchingOnly || exists)) {
            for(int i=0;i<kind.size && left>0;i++) {
                int index=(page()*PAGE+i)%kind.size;
                if (next.count(index).signum()!=0) continue;
                next = next.replace(index,source,BigInteger.valueOf(left));
                extra=true;
                left=0;
            }
        }
        if (left<source.getCount() && commit(next,extra)) slot.setByPlayer(source.copyWithCount(left));
    }

    @Override public ItemStack quickMoveStack(Player player,int id) {
        if (!stillValid(player) || id<0 || id>=PLAYER_END) return ItemStack.EMPTY;
        if (id>=PAGE) deposit(getSlot(id),false);
        else {
            var data = data();
            int index = page()*PAGE+id;
            var out = data.portion(index);
            int before = out.getCount();
            if (before>0 && moveItemStackTo(out,PAGE,PLAYER_END,false)) {
                int moved=before-out.getCount();
                if (moved>0) commit(data.remove(index,moved),false);
            }
        }
        // One click withdraws at most one legal stack, never a loop over the entire reserve.
        return ItemStack.EMPTY;
    }

    @Override public void clicked(int id,int button,ClickType click,Player player) {
        if (!stillValid(player) || id>=slots.size()) return;
        if (id>=0 && locked(getSlot(id)) || click==ClickType.SWAP && button==held) return;
        if (click==ClickType.QUICK_MOVE) {
            quickMoveStack(player,id);
        } else if (id>=0 && id<PAGE) {
            if (click==ClickType.PICKUP && (button==0 || button==1)) pickup(page()*PAGE+id,button);
        } else {
            super.clicked(id,button,click,player);
        }
    }
    @Override public boolean canDragTo(Slot slot) { return slot.index>=PAGE && !locked(slot); }
    @Override public boolean canTakeItemForPickAll(ItemStack stack,Slot slot) {
        return slot.index>=PAGE && !locked(slot) && super.canTakeItemForPickAll(stack,slot);
    }
    @Override public boolean clickMenuButton(Player player,int id) {
        if (!stillValid(player)) return false;
        if (id==DEPOSIT) {
            for (int n=PAGE;n<PAGE+27;n++) deposit(getSlot(n),true);
        } else {
            if (id<0 || id>=pages()) return false;
            page.set(id);
            refresh();
        }
        broadcastChanges();
        return true;
    }
}
