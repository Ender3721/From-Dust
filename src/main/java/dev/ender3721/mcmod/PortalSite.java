package dev.ender3721.mcmod;

import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.structures.RuinedPortalStructure;

/**
 * A structure locator returns a chunk anchor. Once its pieces are in view, check
 * the blocks in that specific ruin, including underground, rotated and fallen
 * portals. Never force distant chunks, search an entire column or open loot.
 */
public record PortalSite(BlockPos origin, Kind kind, BlockPos chest) {
    public enum Kind { AREA, FRAME, CHEST, EMPTY }
    record Hit(BlockPos target, PortalSite site) {}

    static PortalSite area(BlockPos origin) { return new PortalSite(origin, Kind.AREA, null); }

    void save(CompoundTag tag) {
        tag.putLong("ruin_origin", origin.asLong());
        tag.putInt("ruin_kind", kind.ordinal());
        if (chest != null) tag.putLong("ruin_chest", chest.asLong());
    }

    static PortalSite read(CompoundTag tag, BlockPos old) {
        if (!tag.contains("ruin_origin")) return area(old); // Existing 0.4 route.
        int index = tag.getInt("ruin_kind");
        var kind = index >= 0 && index < Kind.values().length ? Kind.values()[index] : Kind.AREA;
        var chest = tag.contains("ruin_chest") ? BlockPos.of(tag.getLong("ruin_chest")) : null;
        return new PortalSite(BlockPos.of(tag.getLong("ruin_origin")), kind, chest);
    }

    private static boolean frame(BlockState state) {
        return state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN);
    }

    // Null means that the relevant chunks are not ready yet. Retry on the normal
    // compass tick, without requesting terrain generation or displaying a false Y.
    Hit refine(ServerPlayer player, BlockPos current) {
        if (Math.abs(origin.getX()-player.getX()) > 128 || Math.abs(origin.getZ()-player.getZ()) > 128) return null;
        var world = player.serverLevel();
        var source = world.getChunkSource();
        var start = new ChunkPos(origin);
        var chunk = source.getChunkNow(start.x, start.z);
        if (chunk == null) return null;
        if (kind != Kind.AREA) {
            if (kind == Kind.EMPTY || source.getChunkNow(current.getX() >> 4, current.getZ() >> 4) == null) return null;
            if (chest != null && source.getChunkNow(chest.getX() >> 4, chest.getZ() >> 4) == null) return null;
            if ((kind != Kind.FRAME || frame(world.getBlockState(current))) &&
                    (chest == null || world.getBlockState(chest).is(Blocks.CHEST))) return null;
        }
        for (var structure : chunk.getAllStarts().values()) {
            if (!structure.isValid() || !(structure.getStructure() instanceof RuinedPortalStructure)) continue;
            for (var piece : structure.getPieces()) {
                var box = piece.getBoundingBox();
                if (box.getXSpan() > 40 || box.getYSpan() > 40 || box.getZSpan() > 40) continue;
                return inspect(world, origin, box);
            }
        }
        return null;
    }

    static Hit inspect(ServerLevel world, BlockPos origin, BoundingBox box) {
        for (int x=box.minX() >> 4; x <= box.maxX() >> 4; x++)
            for (int z=box.minZ() >> 4; z <= box.maxZ() >> 4; z++)
                if (world.getChunkSource().getChunkNow(x, z) == null) return null;
        var blocks = new ArrayList<BlockPos>();
        BlockPos chest = null;
        for (var pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            var state = world.getBlockState(pos);
            if (frame(state)) blocks.add(pos.immutable());
            else if (state.is(Blocks.CHEST)) chest = pos.immutable();
        }
        if (blocks.isEmpty()) {
            if (chest != null) return new Hit(chest, new PortalSite(origin, Kind.CHEST, chest));
            return new Hit(box.getCenter(), new PortalSite(origin, Kind.EMPTY, null));
        }
        // Use the actual frame block closest to the centroid, never the empty
        // midpoint. A floor-level target also works for horizontal portal ruins.
        double x=0, y=0, z=0;
        for (var b : blocks) {
            x+=b.getX();
            y+=b.getY();
            z+=b.getZ();
        }
        var center = new net.minecraft.world.phys.Vec3(x/blocks.size()+.5, y/blocks.size()+.5, z/blocks.size()+.5);
        var best = blocks.stream().min(Comparator.comparingDouble(b -> b.distToCenterSqr(center))).orElseThrow();
        return new Hit(best, new PortalSite(origin, Kind.FRAME, chest));
    }
}
