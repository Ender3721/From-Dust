package dev.ender3721.mcmod;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

public final class MillEntity extends BlockEntity {
    public final Economy.Line line;
    private UUID owner;
    private boolean moving;
    private int stored;
    private int work;
    private int multiplier = 1;
    private int productionBonus;
    private int hundredths;
    private Economy.Mode mode = Economy.Mode.PRODUCE;
    private boolean paused;
    private boolean changed;
    private long lastSwitch = Long.MIN_VALUE;
    private BlockCapabilityCache<IItemHandler, Direction> below;

    // A single extraction window onto the buffer. Automation can take but never insert.
    private final IItemHandler port = new IItemHandler() {
        public int getSlots() { return 1; }
        public ItemStack getStackInSlot(int slot) { return extractItem(slot, 64, true); }
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { return stack; }
        public int getSlotLimit(int slot) { return 64; }
        public boolean isItemValid(int slot, ItemStack stack) { return false; }
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (slot != 0 || amount <= 0 || stored == 0 || isRemoved()) return ItemStack.EMPTY;
            int n = Math.min(64, Math.min(amount, stored));
            if (!simulate && level instanceof ServerLevel) removeStock(n);
            return new ItemStack(Workshop.product(line), n);
        }
    };

    MillEntity(BlockPos pos, BlockState state) {
        super(Machines.TYPE.get(), pos, state);
        line = ((MillBlock) state.getBlock()).line;
    }

    IItemHandler outputPort() { return port; }
    public int stored() { return stored; }
    public Economy.Mode mode() { return mode; }
    public boolean refining() { return mode == Economy.Mode.REFINE; }
    public boolean paused() { return paused; }
    public int multiplier() { return multiplier; }
    public int productionBonus() { return productionBonus; }
    public Economy.Batch nextBatch() {
        var raw = Economy.batch(line,mode,multiplier,stored);
        return new Economy.Batch(raw.items(), (int)((raw.dust() * (100L+productionBonus) + hundredths) / 100));
    }
    public boolean full() { return mode == Economy.Mode.PRODUCE && stored >= Economy.STORAGE; }
    public boolean running() { return !paused; }

    boolean ownedBy(net.minecraft.world.entity.player.Player player) {
        return owner!=null && owner.equals(player.getUUID());
    }

    boolean permits(net.minecraft.world.entity.player.Player player) {
        return (owner==null || ownedBy(player)) && (!(level instanceof ServerLevel world)
                || Domain.canEdit(world,worldPosition,player));
    }

    boolean takeForMove() {
        if (!(level instanceof ServerLevel world) || world.getBlockEntity(worldPosition)!=this) return false;
        moving=true;
        try {
            return world.setBlock(worldPosition, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
                Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        } finally { moving=false; }
    }

    void restoreAfterMove(CompoundTag tag) {
        loadWithComponents(tag,level.registryAccess());
        sync();
    }

    void bind(ServerPlayer player) {
        owner = player.getUUID();
        refresh(player);
        sync();
    }

    private void refresh(ServerPlayer player) {
        int next = player==null ? 1 : Progress.of(player).machineYield();
        int bonus = player==null ? 0 : Gear.worn(player).production();
        if (multiplier!=next || bonus!=productionBonus) {
            changed = true;
            multiplier = next;
            productionBonus = bonus;
        }
    }

    void tick() {
        if (!(level instanceof ServerLevel world)) return;
        long tick = world.getGameTime();
        if (world.dimension()==Domain.KEY && (owner==null || world.getServer().getPlayerList().getPlayer(owner)==null)) return;
        ServerPlayer player = null;
        if (tick % 10 == 0 || work + 1 >= line.seconds * 20) {
            player = owner == null ? null : world.getServer().getPlayerList().getPlayer(owner);
            refresh(player);
            boolean powered = world.hasNeighborSignal(worldPosition);
            if (powered != paused) {
                paused = powered;
                changed = true;
            }
            if (!paused && stored > 0) export(world,player);
            if (!paused && player != null && tick % 10 == 0)
                Progress.of(player).sampleMill(line, mode, stored, productionBonus);
        }
        if (running() && ++work >= line.seconds * 20) {
            // Refining only converts NEW output. Old inventory is always safe to collect.
            var batch = Economy.batch(line, mode, multiplier, stored);
            stored += batch.items();
            if (player != null) {
                // Bank fractional dust so 10% of a five-dust batch isn't lost on every cycle.
                long accrued = batch.dust() * (100L+productionBonus) + hundredths;
                Progress.of(player).produce(batch.items(), accrued / 100);
                hundredths = (int)(accrued % 100);
            }
            work = 0;
            if (batch.items() > 0) export(world,player);
            changed = true;
        }
        if (changed) sync();
        else if (running() && tick % 20 == 0) world.blockEntityChanged(worldPosition);
    }

    private void export(ServerLevel world,ServerPlayer player) {
        if (stored==0) return;
        if (Backpacks.collect(player,this,stored)) {
            removeStock(stored);
            return;
        }
        if (worldPosition.getY()<=world.getMinBuildHeight()) return;
        if (below == null) {
            below = BlockCapabilityCache.create(Capabilities.ItemHandler.BLOCK, world, worldPosition.below(), Direction.UP,
                    () -> !isRemoved(), () -> {});
        }
        var handler = below.getCapability();
        if (handler == null) return;
        int batch = Math.min(64, stored);
        ItemStack rest = ItemHandlerHelper.insertItemStacked(handler, new ItemStack(Workshop.product(line), batch), false);
        int accepted = batch - rest.getCount();
        if (accepted > 0 && accepted <= batch) removeStock(accepted);
    }

    private void removeStock(int amount) {
        stored -= amount;
        changed = true;
        setChanged();
    }

    void switchMode(ServerPlayer player) {
        if (!(level instanceof ServerLevel world) || !player.isAlive() || player.isSpectator()
                || player.level() != world || !player.canInteractWithBlock(worldPosition, 0)
                || !world.mayInteract(player, worldPosition)) return;
        if (world.getGameTime() == lastSwitch) return;
        if (!permits(player)) {
            player.displayClientMessage(Component.translatable("mcmod.owner"), true);
            return;
        }
        lastSwitch = world.getGameTime();
        refresh(owner == null ? null : world.getServer().getPlayerList().getPlayer(owner));
        mode = mode.next();
        sync();
        player.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, .5F, refining() ? 1.4F : .8F);
        player.displayClientMessage(Component.translatable("mcmod.mode." + mode.key), true);
    }

    void use(ServerPlayer player) {
        if (!permits(player)) {
            player.displayClientMessage(Component.translatable("mcmod.owner"), true);
            return;
        }
        if (player.isSecondaryUseActive()) {
            switchMode(player);
            return;
        }
        int before = stored;
        while (stored > 0) {
            int amount = Math.min(stored, 64);
            ItemStack stack = new ItemStack(Workshop.product(line), amount);
            player.getInventory().add(stack);
            int taken = amount - stack.getCount();
            if (taken <= 0) break;
            removeStock(taken);
        }
        if (before > stored) {
            player.inventoryMenu.broadcastChanges();
            sync();
            player.playNotifySound(SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, .5F, 1.2F);
            player.displayClientMessage(Component.translatable("mcmod.collect", before - stored,
                    Workshop.product(line).getDescription(), stored), true);
        } else {
            String key = stored > 0 ? "mcmod.full" : paused ? "mcmod.paused" :
                    mode != Economy.Mode.PRODUCE ? "mcmod.mode." + mode.key : "mcmod.empty";
            player.displayClientMessage(Component.translatable(key), true);
        }
    }

    void spill() {
        if (moving) return;
        while (stored > 0) {
            int n = Math.min(64, stored);
            stored -= n;
            Block.popResource(level, worldPosition, new ItemStack(Workshop.product(line), n));
        }
    }

    private void sync() {
        changed = false;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) tag.putUUID("owner", owner);
        tag.putInt("work", work);
        writeVisible(tag);
    }

    private void writeVisible(CompoundTag tag) {
        tag.putInt("stored", stored);
        tag.putInt("multiplier", multiplier);
        tag.putInt("bonus", productionBonus);
        tag.putInt("fraction", hundredths);
        tag.putString("mode", mode.key);
        tag.putBoolean("paused", paused);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        work = Math.clamp(tag.getInt("work"), 0, line.seconds * 20 - 1);
        stored = Math.clamp(tag.getInt("stored"), 0, Economy.STORAGE);
        multiplier = Math.clamp(tag.getInt("multiplier"), 1, 256);
        productionBonus = Math.clamp(tag.getInt("bonus"),0,120);
        hundredths = Math.clamp(tag.getInt("fraction"),0,99);
        mode = Economy.Mode.fromSave(tag.getString("mode"));
        paused = tag.getBoolean("paused");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag data = new CompoundTag();
        writeVisible(data);
        return data;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
