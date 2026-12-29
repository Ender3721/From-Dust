package dev.ender3721.mcmod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.HashSet;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Server-thread transaction. Reserve every destination before detaching a single original. */
final class DomainMove {
    static final int RADIUS=DomainEntry.RADIUS;
    static final int FULL=-1, FAILED=-2;
    // Let all claim and protection listeners inspect the proposed removal,
    // without requiring a second player's mining level to move their own mill.
    static final class Transfer extends BlockEvent.BreakEvent {
        private Transfer(ServerLevel from,BlockPos pos,BlockState state,ServerPlayer owner) {
            super(from,pos,state,owner);
        }
    }
    private record Move(MillEntity source, BlockState state, CompoundTag payload, int progress, BlockPos dest) {}

    static List<MillEntity> nearby(ServerPlayer player) {
        var from=player.serverLevel();
        List<MillEntity> result=new ArrayList<>();
        if (from.dimension()!=Level.OVERWORLD) return result;
        var c=player.chunkPosition();
        for(int x=c.x-1;x<=c.x+1;x++) for(int z=c.z-1;z<=c.z+1;z++) {
            var chunk=from.getChunkSource().getChunkNow(x,z);
            if(chunk==null) continue;
            for(var be:chunk.getBlockEntities().values()) {
                if (!(be instanceof MillEntity mill) || mill.isRemoved() || !mill.ownedBy(player)) continue;
                BlockPos pos=mill.getBlockPos();
                if (pos.getCenter().distanceToSqr(player.position())<=RADIUS*RADIUS && from.mayInteract(player,pos))
                    result.add(mill);
            }
        }
        result.sort(Comparator.comparingInt((MillEntity m)->m.line.ordinal()).thenComparing(MillEntity::getBlockPos));
        return result;
    }

    // Translate the whole build by a single XYZ vector. Never rotate, mirror, compact
    // or scatter it. The bottom row still leaves one free block for a chest.
    private static List<BlockPos> layout(ServerLevel world,DomainPlots.Plot plot,List<MillEntity> sources,BlockPos landing) {
        int x0=Integer.MAX_VALUE,y0=Integer.MAX_VALUE,z0=Integer.MAX_VALUE;
        int x1=Integer.MIN_VALUE,z1=Integer.MIN_VALUE;
        for (var m:sources) {
            var p=m.getBlockPos();
            x0=Math.min(x0,p.getX()); x1=Math.max(x1,p.getX());
            z0=Math.min(z0,p.getZ()); z1=Math.max(z1,p.getZ());
            y0=Math.min(y0,p.getY());
        }
        var base=new BlockPos(x0,y0,z0);
        int dx=x1-x0, dz=z1-z0;
        var origins=new ArrayList<BlockPos>();
        for(int x=1;x+dx<=46;x++) for(int z=1;z+dz<=46;z++) origins.add(plot.at(x,2,z));
        // Prefer a complete site in front of the entrance and leave central combat space.
        double cx=plot.x+23.5-dx*.5, cz=plot.z+Math.min(42,32+dz*.5)-dz*.5;
        origins.sort(Comparator.comparingDouble(o->o.distToLowCornerSqr(cx,DomainPlots.FLOOR+2,cz)));
        var local=sources.stream().map(m->m.getBlockPos().subtract(base)).toList();
        var cells=new ArrayList<BlockPos>(sources.size());
        var cache=new java.util.HashMap<BlockPos,Boolean>();
        if (landing!=null) {
            cache.put(landing,false);
            cache.put(landing.above(),false);
        }
        for (var origin:origins) {
            cells.clear();
            for (var delta:local) {
                var to=origin.offset(delta);
                if (!cache.computeIfAbsent(to,pos->free(world,pos,plot))) break;
                cells.add(to);
            }
            if (cells.size()==sources.size()) return cells;
        }
        return List.of();
    }

    private static boolean free(ServerLevel world,BlockPos at,DomainPlots.Plot plot) {
        if (!plot.canEdit(at) || !plot.canEdit(at.below()) || !world.isInWorldBounds(at.above())
                || !world.getWorldBorder().isWithinBounds(at)) return false;
        return world.getBlockState(at).isAir() && world.getBlockState(at.above()).isAir()
                && world.getBlockState(at.below()).isAir()
                && world.isUnobstructed(null,net.minecraft.world.phys.shapes.Shapes.create(new AABB(at)));
    }

    static int move(ServerPlayer player, ServerLevel world, DomainPlots.Plot plot, List<MillEntity> sources) {
        return move(player,world,plot,sources,null,()->true);
    }

    // Keep the rollback data until the owner's dimension change has also succeeded.
    static int move(ServerPlayer player, ServerLevel world, DomainPlots.Plot plot, List<MillEntity> sources,
                    BlockPos landing, BooleanSupplier enter) {
        var from=player.serverLevel();
        if (from.dimension()!=Level.OVERWORLD || world.dimension()!=Domain.KEY
                || plot==null || plot!=DomainPlots.get(world).plot(player.getUUID())) return FAILED;
        if(sources.isEmpty()) return enter.getAsBoolean()?0:FAILED;
        if(sources.size()>(2*RADIUS+1)*(2*RADIUS+1)*(2*RADIUS+1)) return FULL;
        var unique=new HashSet<BlockPos>();
        for (var mill:sources) {
            if (!unique.add(mill.getBlockPos()) || mill.getLevel()!=from || !mill.ownedBy(player)
                    || mill.getBlockPos().getCenter().distanceToSqr(player.position())>RADIUS*RADIUS) return FAILED;
        }
        var slots=layout(world,plot,sources,landing);
        if(slots.size()!=sources.size()) return FULL;

        var moves=new ArrayList<Move>();
        for (var mill:sources) {
            var pos=mill.getBlockPos();
            if(!mill.ownedBy(player) || mill.getLevel()!=from || from.getBlockEntity(pos)!=mill
                    || !from.mayInteract(player,pos) || pos.getCenter().distanceToSqr(player.position())>RADIUS*RADIUS)
                return FAILED;
            var state=mill.getBlockState();
            if(NeoForge.EVENT_BUS.post(new Transfer(from,pos,state,player)).isCanceled()) return FAILED;
            moves.add(new Move(mill,state,mill.saveWithoutMetadata(from.registryAccess()),
                    Cuts.depth(from,pos,state),slots.get(moves.size())));
        }

        var placed=new ArrayList<Move>();
        var removed=new ArrayList<Move>();
        boolean committed=false;
        try {
            // Check all three-block clearances while the destination is still empty.
            // Neighboring rows in a vertical stack intentionally share those clearances.
            for (var move:moves) if (!free(world,move.dest,plot)) return FAILED;
            for(var move:moves) {
                if(!world.isEmptyBlock(move.dest) || !world.setBlock(move.dest,move.state,Block.UPDATE_CLIENTS)) return FAILED;
                placed.add(move);
                if(!(world.getBlockEntity(move.dest) instanceof MillEntity)) return FAILED;
            }
            for(var move:moves) {
                if(!move.source.takeForMove()) return FAILED;
                removed.add(move);
            }
            for(var move:moves) restore(world,move.dest,move);
            if (!enter.getAsBoolean()) return FAILED;
            committed=true;
            return moves.size();
        } finally {
            if(!committed) {
                for(var move:placed) {
                    if(world.getBlockEntity(move.dest) instanceof MillEntity mill) mill.takeForMove();
                    else if(world.getBlockState(move.dest).is(move.state.getBlock())) world.removeBlock(move.dest,false);
                }
                for(var move:removed) {
                    var pos=move.source.getBlockPos();
                    from.setBlock(pos,move.state,Block.UPDATE_ALL);
                    restore(from,pos,move);
                }
            }
        }
    }

    private static void restore(ServerLevel world,BlockPos pos,Move move) {
        if(!(world.getBlockEntity(pos) instanceof MillEntity target))
            throw new IllegalStateException("Missing mill at "+pos);
        target.restoreAfterMove(move.payload);
        if(move.progress>0) Cuts.carve(world,pos,move.state,move.progress);
    }

    private DomainMove() {}
}
