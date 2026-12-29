package dev.ender3721.mcmod;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Pale factory bays with copper seams at chunk boundaries. Keep the arrival pad clear. */
final class DomainFloor {
    private static final Block EDGE=Blocks.POLISHED_DEEPSLATE;
    private static final Block DARK=Blocks.DEEPSLATE_TILES;
    private static final Block MINT=Blocks.WAXED_OXIDIZED_CUT_COPPER;
    private static final Block COPPER=Blocks.WAXED_CUT_COPPER;
    private static final Block LIGHT=Blocks.SEA_LANTERN;

    static void build(ServerLevel level, DomainPlots.Plot plot) {
        for(int x=0;x<48;x++)for(int z=0;z<48;z++) {
            int a=Math.min(x,47-x), b=Math.min(z,47-z);
            int e=Math.min(a,b);
            int dx=x%16, dz=z%16;
            int seam=Math.min(Math.min(dx,15-dx),Math.min(dz,15-dz));
            int r=Math.max(23-a,23-b), manhattan=46-a-b;
            Block tile=Blocks.SMOOTH_STONE;
            if (dx==7 || dx==8 || dz==7 || dz==8) tile=Blocks.POLISHED_ANDESITE;
            if (seam==1) tile=Blocks.STONE_BRICKS;
            if (seam==0) tile=(x%16==0 || z%16==0) ? EDGE : DARK;
            if ((dx==0 || dx==15) && (dz==0 || dz==15)) tile=LIGHT;
            if ((dx==7 || dx==8) && (dz==7 || dz==8)) tile=LIGHT;
            if (r<=5) tile=manhattan==5 ? MINT : manhattan==6 ? COPPER : EDGE;
            if (manhattan<=4) tile=manhattan==4 ? LIGHT : DARK;
            if (manhattan==0) tile=LIGHT;
            if (r==4 && (a==23 || b==23)) tile=Blocks.GOLD_BLOCK;
            if (e==0) tile=DARK;
            if (e==1) tile=(a+b)%8<2 ? LIGHT : MINT;
            put(level,plot.at(x,0,z),tile);
            if (e==0) {
                put(level,plot.at(x,-1,z),MINT);
                put(level,plot.at(x,-2,z),(a+b)%8<2 ? LIGHT : EDGE);
                put(level,plot.at(x,1,z),Blocks.CYAN_STAINED_GLASS);
            }
        }
        for(int sx : new int[]{0,47}) for(int sz:new int[]{0,47}) {
            int ix=sx==0?1:-1, iz=sz==0?1:-1;
            var root=plot.at(sx+ix,0,sz+iz);
            for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++) {
                put(level,root.offset(x,1,z),EDGE);
                put(level,root.offset(x,2,z),COPPER);
                put(level,root.offset(x,-3,z),DARK);
            }
            for(int i=3;i<=7;i++) {
                put(level,root.above(i),i==7?COPPER:LIGHT);
                put(level,root.offset(-ix,i,0),i==6?MINT:EDGE);
                put(level,root.offset(0,i,-iz),i==6?MINT:EDGE);
            }
            put(level,root.above(8),Blocks.AMETHYST_BLOCK);
            put(level,root.above(9),Blocks.END_ROD);
            put(level,root.below(4),LIGHT);
        }
        for(int side=0;side<=47;side+=47) for(int at:new int[]{7,16,23,31,40}) {
            for(var pos:new BlockPos[]{plot.at(side,1,at),plot.at(at,1,side)}) {
                put(level,pos,EDGE);
                put(level,pos.above(),LIGHT);
                put(level,pos.above(2),COPPER);
            }
        }
    }

    private static void put(ServerLevel level,BlockPos pos,Block block) {
        level.setBlock(pos,block.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
    }
    private DomainFloor() {}
}
