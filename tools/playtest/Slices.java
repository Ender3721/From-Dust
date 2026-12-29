package dev.ender3721.mcmod;
import static dev.ender3721.mcmod.Playtest.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.client.gui.screens.TitleScreen;
final class Slices {
    static BlockPos start;
    static Block[] series={Blocks.GRASS_BLOCK,Blocks.GRASS_BLOCK,Blocks.OAK_LOG,Blocks.STONE,Blocks.DIAMOND_ORE,Blocks.CHEST,Blocks.OAK_SLAB};
    static int[] parts={0,48,32,24,40,32,16};
    static int overlay(BlockPos pos) {
        try {
            var field = mc.levelRenderer.getClass().getDeclaredField("destructionProgress");
            field.setAccessible(true);
            var map = (java.util.Map<?,?>)field.get(mc.levelRenderer);
            var set = (java.util.SortedSet<?>)map.get(pos.asLong());
            return set==null ? -1 : ((net.minecraft.server.level.BlockDestructionProgress)set.last()).getProgress();
        } catch(ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }
    static void check(boolean reloaded){
        for(int i=0;i<series.length;i++) {
            var pos=start.east(i);
            var state=mc.level.getBlockState(pos);
            require(overlay(pos)==Cuts.crackStage(parts[i]),"real renderer stage "+overlay(pos)+" after reload="+reloaded);
            var shape=state.getCollisionShape(mc.level,pos,CollisionContext.of(mc.player));
            double h=shape.max(Direction.Axis.Y);
            require(state.is(series[i]) && Cuts.depth(mc.level,pos,state)==parts[i] && Math.abs(h-(i==5?.875:i==6?.5:1))<.001,"client "+i+" depth="+Cuts.depth(mc.level,pos,state)+" y="+h+" reload="+reloaded);
        }
        server(p->{
            require(((ChestBlockEntity)p.level().getBlockEntity(start.east(5))).getItem(0).getCount()==11,"chest survived");
            var pos=start.east();
            require(Cuts.get(p.level(),pos).cut()==48 && p.level().getBlockState(pos).getCollisionShape(p.level(),pos).max(Direction.Axis.Y)==1,"server collision");
        });
    }
    static void tick(){
        if(ticks>700) throw new AssertionError("timeout "+state);
        if(state==2){
            if(ticks==1){
                server(p->{
                    start=p.blockPosition().offset(-3,0,5);var w=p.serverLevel();
                    for(int i=0;i<series.length;i++){
                        var pos=start.east(i);
                        w.setBlockAndUpdate(pos,series[i].defaultBlockState());
                        if(i==5)((ChestBlockEntity)w.getBlockEntity(pos)).setItem(0,new ItemStack(Items.DIAMOND,11));
                        if(parts[i]>0)Cuts.carve(w,pos,w.getBlockState(pos),parts[i]);
                    }
                    p.teleportTo(p.blockPosition().getX()+.5,p.getY(),p.blockPosition().getZ()+.5);
                });
                mc.player.setYRot(0);mc.player.setXRot(12);
            }
            if(ticks==12){mc.player.setYRot(0);mc.player.setXRot(12);}
            if(ticks==27)check(false);
            if(ticks==45)capture("v5-cracks");
            if(ticks==50){
                server(p->{var w=p.serverLevel(); var pos=start.east(3);
                    w.setBlockAndUpdate(pos,Blocks.SANDSTONE.defaultBlockState());require(Cuts.get(w,pos)==null,"changed type clears");
                    w.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());require(Cuts.get(w,pos)==null,"new block is whole");
                    Cuts.carve(w,pos,w.getBlockState(pos),24);
                });
            }
            if(ticks==73){ mc.level.disconnect();mc.disconnect(new TitleScreen());state=9;ticks=0; }
        } else if(state==10 && ticks==40){check(true);capture("v5-reloaded");}
        else if(state==10&&ticks==460) {
            check(true);
            capture("v5-after-23s");
            server(p->p.serverLevel().destroyBlock(start.east(2),false));
        } else if(state==10&&ticks==479) {
            require(overlay(start.east(2))==-1,"destroyed block no longer has cracks");
            finish();
        }
    }
}
