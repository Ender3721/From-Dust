package dev.ender3721.mcmod;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Partial work belongs to a position and a block type in a chunk. Keep the real
 * block (including inventories, orientation, drops, XP and scheduled ticks) intact.
 * Client-only virtual breakers let vanilla draw persistent, resource-pack-aware cracks.
 */
public final class Cuts {
    private static final Map<Level, Map<Long, Slice>> INDEX = new ConcurrentHashMap<>();
    // Vanilla bundles block changes until the chunk tick. Coalesce our updates and
    // send them just after that tick, including when a block is placed and cut at once.
    private static final Map<ServerLevel, Map<BlockPos, Long>> PENDING = new HashMap<>();
    // A different negative id per loaded block keeps the player's own break animation
    // independent. Vanilla displays the furthest progress when several breakers overlap.
    private static int nextBreaker = Integer.MIN_VALUE;
    public record Slice(Block block, int cut, int breaker) {}
    public static int crackStage(int cut) {
        return cut < 1 || cut >= Economy.FRAGMENTS ? -1 : cut * 10 / Economy.FRAGMENTS;
    }

    // Vanilla expires an unattended overlay after 400 ticks. Renew only loaded marks.
    public static void refresh(Level level) {
        var map = INDEX.get(level);
        if (!level.isClientSide || map == null) return;
        map.forEach((key, mark) -> level.destroyBlockProgress(mark.breaker, BlockPos.of(key), crackStage(mark.cut)));
    }

    private static void clear(Level level, BlockPos pos, Slice mark) {
        if (level.isClientSide && mark != null) level.destroyBlockProgress(mark.breaker, pos, -1);
    }

    private record Entry(Block block, int cut) {}
    public static final class Journal implements INBTSerializable<CompoundTag> {
        private final Map<Long, Entry> entries = new HashMap<>();

        @Override public CompoundTag serializeNBT(HolderLookup.Provider provider) {
            var tag = new CompoundTag();
            var list = new ListTag();
            entries.forEach((pos, entry) -> {
                var e = new CompoundTag();
                e.putLong("pos",pos);
                e.putString("block", BuiltInRegistries.BLOCK.getKey(entry.block).toString());
                e.putByte("cut",(byte)entry.cut);
                list.add(e);
            });
            tag.put("work",list);
            return tag;
        }
        @Override public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
            entries.clear();
            var list = tag.getList("work", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); ++i) {
                var data = list.getCompound(i);
                int cut = data.getByte("cut");
                var id = ResourceLocation.tryParse(data.getString("block"));
                if (id == null || cut < 1 || cut >= Economy.FRAGMENTS) continue;
                BuiltInRegistries.BLOCK.getOptional(id).ifPresent(b ->
                        entries.put(data.getLong("pos"), new Entry(b,cut)));
            }
        }
    }

    private record Update(BlockPos pos, int state, int cut) implements CustomPacketPayload {
        static final Type<Update> TYPE = new Type<>(McMod.id("cut"));
        static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Update::pos, ByteBufCodecs.VAR_INT, Update::state,
                ByteBufCodecs.VAR_INT, Update::cut, Update::new);
        @Override public Type<Update> type() { return TYPE; }
    }

    static void register(IEventBus bus) {
        bus.addListener(Cuts::load);
        bus.addListener(Cuts::flush);
        bus.addListener(Cuts::unload);
        bus.addListener(Cuts::leave);
        bus.addListener(Cuts::sent);
    }

    static void packets(RegisterPayloadHandlersEvent event) {
        event.registrar(WorkshopNet.PROTOCOL).playToClient(Update.TYPE, Update.CODEC, (pkt, context) -> {
            Level level = context.player().level();
            if (!level.isClientSide || !level.hasChunkAt(pkt.pos) || pkt.cut < 0 || pkt.cut >= Economy.FRAGMENTS) return;
            if (pkt.cut == 0) {
                var existing = get(level,pkt.pos);
                if (existing != null) {
                    replaced(level.getChunkAt(pkt.pos), pkt.pos, existing.block.defaultBlockState(), Blocks.AIR.defaultBlockState());
                }
                return;
            }
            var state = Block.stateById(pkt.state);
            if (state.isAir() || !level.getBlockState(pkt.pos).is(state.getBlock())) return;
            put(level.getChunkAt(pkt.pos), pkt.pos, state, pkt.cut);
        });
    }

    public static Slice get(BlockGetter getter, BlockPos pos) {
        if (INDEX.isEmpty()) return null;
        var index = getter instanceof Level level ? INDEX.get(level)
                : getter instanceof LevelChunk chunk ? INDEX.get(chunk.getLevel()) : null;
        return index == null || index.isEmpty() ? null : index.get(pos.asLong());
    }

    public static int depth(BlockGetter world, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof SoilBlock) return SoilBlock.cut(state);
        var slice = get(world, pos);
        return slice == null || !state.is(slice.block) ? 0 : slice.cut;
    }

    private static void index(Level level, BlockPos key, BlockState state, int cut) {
        var map = INDEX.computeIfAbsent(level, ignored -> new ConcurrentHashMap<>());
        int id = 0;
        var old = map.get(key.asLong());
        if (level.isClientSide) {
            id = old == null ? nextBreaker++ : old.breaker;
            if (nextBreaker >= -1) nextBreaker = Integer.MIN_VALUE;
            if (old == null || crackStage(old.cut) != crackStage(cut))
                level.destroyBlockProgress(id, key.immutable(), crackStage(cut));
        }
        map.put(key.asLong(), new Slice(state.getBlock(), cut, id));
    }

    private static void put(LevelChunk chunk, BlockPos pos, BlockState state, int cut) {
        index(chunk.getLevel(), pos, state, cut);
        chunk.getData(McMod.CUTS).entries.put(pos.asLong(),new Entry(state.getBlock(),cut));
        if (!chunk.getLevel().isClientSide) chunk.setUnsaved(true);
    }

    static void carve(ServerLevel level, BlockPos pos, BlockState state, int cut) {
        if (cut <= 0 || cut >= Economy.FRAGMENTS || state.is(Blocks.SNOW) || level.getBlockState(pos) != state) return;
        var chunk = level.getChunkAt(pos);
        put(chunk, pos, state, cut);
        enqueue(level, pos);
    }

    private static void enqueue(ServerLevel level, BlockPos pos) {
        PENDING.computeIfAbsent(level, l -> new HashMap<>()).putIfAbsent(pos.immutable(),level.getGameTime());
    }

    private static void flush(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var updates = PENDING.get(level);
        if (updates == null || updates.isEmpty()) return;
        updates.entrySet().removeIf(entry -> {
            if (entry.getValue() >= level.getGameTime()) return false;
            var pos = entry.getKey();
            if (level.hasChunkAt(pos)) {
                var state = level.getBlockState(pos);
                PacketDistributor.sendToPlayersTrackingChunk(level,new ChunkPos(pos),
                        new Update(pos,Block.getId(state),depth(level,pos,state)));
            }
            return true;
        });
    }

    // Both the server and the client drop work when the original block is replaced.
    public static void replaced(LevelChunk chunk, BlockPos pos, BlockState previous, BlockState next) {
        if (previous == null || INDEX.isEmpty()) return;
        var map = INDEX.get(chunk.getLevel());
        if (map == null || map.isEmpty()) return;
        long id = pos.asLong();
        var slice = map.get(id);
        if (slice == null) return;
        if (next.is(slice.block)) return;
        clear(chunk.getLevel(), pos, map.remove(id));
        if (chunk.getLevel() instanceof ServerLevel server) enqueue(server,pos);
        if (chunk.hasData(McMod.CUTS)) {
            var journal = chunk.getData(McMod.CUTS);
            journal.entries.remove(id);
            if (journal.entries.isEmpty()) chunk.removeData(McMod.CUTS);
            else chunk.setUnsaved(true);
        }
    }

    private static void load(ChunkEvent.Load event) {
        if (!(event.getChunk() instanceof LevelChunk chunk) || chunk.getLevel().isClientSide
                || !chunk.hasData(McMod.CUTS)) return;
        var journal = chunk.getData(McMod.CUTS);
        boolean migrated = journal.entries.entrySet().removeIf(e -> {
            var pos = BlockPos.of(e.getKey());
            if (!chunk.getPos().equals(new ChunkPos(pos)) || chunk.getLevel().isOutsideBuildHeight(pos)) return true;
            var state = chunk.getBlockState(pos);
            if (!state.is(e.getValue().block) || state.is(Blocks.SNOW)) return true;
            index(chunk.getLevel(), pos, state, e.getValue().cut);
            return false;
        });
        if (migrated) chunk.setUnsaved(true);
    }

    private static void sent(ChunkWatchEvent.Sent event) {
        var chunk = event.getChunk();
        if (!chunk.hasData(McMod.CUTS)) return;
        chunk.getData(McMod.CUTS).entries.forEach((key,e) -> {
            var pos = BlockPos.of(key);
            PacketDistributor.sendToPlayer(event.getPlayer(), new Update(pos, Block.getId(chunk.getBlockState(pos)), e.cut));
        });
    }

    private static void unload(ChunkEvent.Unload event) {
        if (!(event.getChunk() instanceof LevelChunk chunk) || !chunk.hasData(McMod.CUTS)) return;
        var map = INDEX.get(chunk.getLevel());
        if (map != null) chunk.getData(McMod.CUTS).entries.keySet().forEach(key ->
                clear(chunk.getLevel(), BlockPos.of(key), map.remove(key)));
    }

    private static void leave(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof Level level)) return;
        if (level instanceof ServerLevel server) PENDING.remove(server);
        var index = INDEX.remove(level);
        if (index != null && level.isClientSide) index.forEach((key, entry) -> clear(level, BlockPos.of(key), entry));
    }

    private Cuts() {}
}
