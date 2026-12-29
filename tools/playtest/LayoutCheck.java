package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Independent full site and stacked factory migration check. */
final class LayoutCheck {
    static void check(ServerPlayer p) {
        var realm=p.server.getLevel(Domain.KEY);
        var plot=DomainPlots.get(realm).claim(realm,p.getUUID());
        var from=p.serverLevel();
        var anchor=p.blockPosition().offset(-6,0,-5);
        var positions=List.of(anchor,anchor.above(),anchor.above(2),anchor.east(4),
                anchor.south(8).above(1),anchor.south(9).east(13).above(3),anchor.east(11).south(3));
        var items=new ArrayList<MillEntity>();
        var tags=new ArrayList<net.minecraft.nbt.CompoundTag>();
        for (int i=0;i<positions.size();i++) {
            var mill=DomainCheck.place(p,from,positions.get(i),Economy.Line.values()[i],7+i,i%2==1?"refine":"produce");
            items.add(mill);
            tags.add(mill.saveWithoutMetadata(p.registryAccess()));
        }
        var busy=new ArrayList<BlockPos>();
        // More gaps than machines, but no translation leaves enough free space.
        for (int x=1;x<=46;x++)for(int z=1;z<=46;z++) {
            var at=plot.at(x,2,z);
            if (!plot.canEdit(at) || x%7==0 && z%7==0 || !realm.isEmptyBlock(at)) continue;
            realm.setBlock(at,Blocks.BLUE_CONCRETE.defaultBlockState(),Block.UPDATE_CLIENTS);
            busy.add(at);
        }
        require(DomainMove.move(p,realm,plot,items)==DomainMove.FULL,"refused to scatter machines into unrelated gaps");
        for (int i=0;i<items.size();i++) {
            var mill=items.get(i);
            require(from.getBlockEntity(positions.get(i))==mill && tags.get(i).equals(mill.saveWithoutMetadata(p.registryAccess())),
                    "failed preflight left stack member "+i+" intact");
        }
        for (BlockPos at:busy)realm.setBlock(at,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
        // Obstruct the preferred site; the whole build must slide around it.
        var obstacle=plot.at(17,2,32);
        realm.setBlockAndUpdate(obstacle,Blocks.DIAMOND_BLOCK.defaultBlockState());
        var refuse=new java.util.concurrent.atomic.AtomicBoolean(true);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e)->{
                    if (refuse.get() && e.getPos().equals(positions.get(5))) e.setCanceled(true);
                });
        require(DomainMove.move(p,realm,plot,items)==DomainMove.FAILED && !from.isEmptyBlock(anchor),
                "ordinary protection hook can veto the whole transfer");
        refuse.set(false);
        var nearby=DomainMove.nearby(p);
        int moved=DomainMove.move(p,realm,plot,nearby);
        require(moved==items.size(),"one transaction migrates seven mills, result "+moved+" from "+nearby.size());
        var results=new HashMap<Integer,MillEntity>();
        for (int x=0;x<3;x++)for(int z=0;z<3;z++)
            for(var be:realm.getChunk((plot.x>>4)+x,(plot.z>>4)+z).getBlockEntities().values())
                if(be instanceof MillEntity m) results.put(m.line.ordinal(),m);
        require(results.size()==items.size() && realm.getBlockState(obstacle).is(Blocks.DIAMOND_BLOCK),"seven mills, obstacle unchanged");
        var shift=results.get(0).getBlockPos().subtract(anchor);
        for (int i=0;i<positions.size();i++) {
            var dest=results.get(i);
            require(dest.getBlockPos().equals(positions.get(i).offset(shift)) && from.isEmptyBlock(positions.get(i))
                && dest.ownedBy(p) && tags.get(i).equals(dest.saveWithoutMetadata(p.registryAccess())),"identity, payload and XYZ vector "+i);
        }
        require(realm.isEmptyBlock(results.get(0).getBlockPos().below()),"clear output below bottom row");
    }
    static void tick() {
        if(ticks==1)server(LayoutCheck::check);
        if(ticks==12)finish();
    }
}
