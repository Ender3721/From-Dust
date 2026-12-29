package dev.ender3721.mcmod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.world.chunk.TicketController;

/** A single finite dimension with one fixed 3x3-chunk allotment per UUID.
 * There is a full chunk of void between neighbors. Only owners online have tickets. */
final class DomainPlots extends SavedData {
    static final int SIDE=64, CAPACITY=SIDE*SIDE, SIZE=48, FLOOR=64;
    static final TicketController TICKETS=new TicketController(McMod.id("domain_workers"),
            (level,helper)->List.copyOf(helper.getEntityTickets().keySet()).forEach(helper::removeAllTickets));
    private static final Factory<DomainPlots> FACTORY=new Factory<>(DomainPlots::new, DomainPlots::load);
    private final Map<UUID,Plot> owners=new HashMap<>();
    private final Map<Integer,UUID> occupied=new HashMap<>();
    private final HashSet<UUID> active=new HashSet<>();

    static DomainPlots get(ServerLevel level) {
        if (level.dimension()!=Domain.KEY) throw new IllegalArgumentException("Not a workshop domain");
        return level.getDataStorage().computeIfAbsent(FACTORY,"mcmod_domain");
    }
    static int axis(int index) { return (index%2==0 ? index/2 : -(index+1)/2)*64-16; }

    static final class Plot {
        final int slot;
        final int x,z;
        boolean ready;
        BlockPos returnTo;

        Plot(int slot) {
            this.slot=slot;
            x=axis(slot%SIDE);
            z=axis(slot/SIDE);
        }
        BlockPos at(int dx,int dy,int dz) { return new BlockPos(x+dx,FLOOR+dy,z+dz); }
        BlockPos landing() { return at(24,1,24); }
        boolean contains(BlockPos pos) {
            int i=pos.getX()-x,j=pos.getZ()-z;
            return i>=0 && i<SIZE && j>=0 && j<SIZE;
        }
        // Arrival is an anchor, never a building reservation. Check nearby
        // floor space first, then an open roof if the factory fills the plot.
        BlockPos safeLanding(ServerLevel world) {
            var anchor=landing();
            for (int radius=0;radius<=SIZE/2;radius++) {
                for (int dx=-radius;dx<=radius;dx++) for (int dz=-radius;dz<=radius;dz++) {
                    if (Math.max(Math.abs(dx),Math.abs(dz))!=radius) continue;
                    var at=anchor.offset(dx,0,dz);
                    if(contains(at) && Combat.safe(world,at)) return at;
                }
            }
            for (int radius=0;radius<=SIZE/2;radius++) {
                for (int dx=-radius;dx<=radius;dx++) for (int dz=-radius;dz<=radius;dz++) {
                    if(Math.max(Math.abs(dx),Math.abs(dz))!=radius) continue;
                    var at=anchor.offset(dx,0,dz);
                    if(!contains(at) || !world.hasChunkAt(at)) continue;
                    var roof=world.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,at);
                    if(roof.getY()>FLOOR && Combat.safe(world,roof)) return roof;
                }
            }
            return null;
        }
        boolean acceptsCore(BlockPos pos) { return contains(pos) && pos.getY()>FLOOR; }
        boolean canEdit(BlockPos pos) {
            if(!contains(pos) || pos.getY()<=FLOOR) return false;
            int i=pos.getX()-x, j=pos.getZ()-z;
            return pos.getY()>FLOOR+1 || i>0 && i<SIZE-1 && j>0 && j<SIZE-1;
        }
    }
    Plot plot(UUID id) { return owners.get(id); }
    Plot claim(ServerLevel level, UUID id) {
        var plot=owners.get(id);
        if(plot==null) {
            int slot=0;
            while(occupied.containsKey(slot)) slot++;
            if(slot>=CAPACITY) return null;
            plot=new Plot(slot);
            owners.put(id,plot);
            occupied.put(slot,id);
            setDirty();
        }
        tickets(level,id,true);
        if(!plot.ready) {
            DomainFloor.build(level,plot);
            plot.ready=true;
            setDirty();
        }
        return plot;
    }

    void tickets(ServerLevel world,UUID owner,boolean add) {
        var plot=owners.get(owner);
        if(plot==null || (add ? !active.add(owner) : !active.remove(owner))) return;
        for(int x=0;x<3;x++) for(int z=0;z<3;z++)
            TICKETS.forceChunk(world,owner,(plot.x>>4)+x,(plot.z>>4)+z,add,true);
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var plots=new ListTag();
        owners.forEach((uuid,plot)->{
            CompoundTag record=new CompoundTag();
            record.putUUID("owner",uuid);
            record.putInt("slot",plot.slot);
            record.putBoolean("ready",plot.ready);
            if(plot.returnTo!=null) record.putLong("return",plot.returnTo.asLong());
            plots.add(record);
        });
        tag.put("plots",plots);
        return tag;
    }

    private static DomainPlots load(CompoundTag tag, HolderLookup.Provider registries) {
        var result=new DomainPlots();
        ListTag entries=tag.getList("plots",Tag.TAG_COMPOUND);
        for(int i=0;i<entries.size();i++) {
            var record=entries.getCompound(i);
            if(!record.hasUUID("owner")) continue;
            UUID owner=record.getUUID("owner");
            int slot=record.getInt("slot");
            if(slot<0 || slot>=CAPACITY || result.owners.containsKey(owner) || result.occupied.containsKey(slot)) continue;
            var plot=new Plot(slot);
            plot.ready=record.getBoolean("ready");
            if(record.contains("return")) plot.returnTo=BlockPos.of(record.getLong("return"));
            result.owners.put(owner,plot);
            result.occupied.put(slot,owner);
        }
        return result;
    }
}
