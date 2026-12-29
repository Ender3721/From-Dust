package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;

final class LandscapeCheck {
    static BlockPos wall, shade, torch;

    static void setup() {
        var pos = mc.player.blockPosition();
        wall = pos.south(2);
        shade = pos.east(8);
        torch = shade.south(7);
        server(p -> {
            p.teleportTo(pos.getX()+.5, pos.getY(), pos.getZ()+.5);
            var w = p.serverLevel();
            w.setDayTime(6000);
            for (int x=-3; x<=3; ++x) for (int z=0; z<4; ++z) {
                var at = wall.offset(x,0,z);
                w.setBlockAndUpdate(at, Blocks.GRASS_BLOCK.defaultBlockState());
                if (x<0 || z>0) w.setBlockAndUpdate(at.above(),Blocks.SNOW.defaultBlockState());
            }
            for (var at : new BlockPos[]{shade,torch}) {
                for (var cell : BlockPos.betweenClosed(at.offset(-2,0,-2),at.offset(2,3,2)))
                    w.setBlockAndUpdate(cell, Blocks.DIRT.defaultBlockState());
                w.setBlockAndUpdate(at.above(), at==torch ? Blocks.GLOWSTONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
                Cuts.carve(w, at, w.getBlockState(at), 32);
            }
        });
        mc.options.hideGui = true;
    }

    static void light() {
        if (ticks==1) setup();
        if (ticks<10) { mc.player.setYRot(0); mc.player.setXRot(21); }
        if (ticks==28) capture("wall-whole");
        if (ticks==35) server(p -> Cuts.carve(p.serverLevel(),wall,p.level().getBlockState(wall),39));
        if (ticks==68) {
            capture("wall-part");
            int light = LevelRenderer.getLightColor(mc.level,wall.above());
            int inside = LevelRenderer.getLightColor(mc.level,shade);
            int lamp = LevelRenderer.getLightColor(mc.level,torch.above());
            log("light sky=" + (light>>20) + " enclosed=" + inside + " torch=" + (lamp>>4 & 15));
            require(Cuts.depth(mc.level,wall,mc.level.getBlockState(wall))==39, "39/64 cracks");
            require(mc.level.getBrightness(LightLayer.SKY,wall)==0, "world lighting is untouched");
            require(inside==0, "dark room stays dark");
            require((light>>20)==15 && (lamp>>4 & 15)>=14, "daylight and glowstone preserved");
        }
        if (ticks==78) server(p -> p.serverLevel().setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState()));
        if (ticks==112) {capture("wall-open");require(Cuts.get(mc.level,wall)==null,"cracks clear with the block");}
        if (ticks==120) finish();
    }

    static void snow() {
        if (ticks==1) {
            setup();
            server(p->{
                var w=p.serverLevel();
                var snow=Blocks.SNOW.defaultBlockState();
                w.setBlockAndUpdate(wall.above(), snow);
                require(Mining.step(p,wall.above(),snow)==64,"snow layer has no artificial digging cost");
                require(Mining.step(p,wall.above(),snow.setValue(SnowLayerBlock.LAYERS,6))==64,"stacked snow follows layer rules");
                require(Mining.step(p,wall,Blocks.SNOW_BLOCK.defaultBlockState())==1,"solid snow remains a soil block");
                Cuts.carve(w,wall,w.getBlockState(wall),1);
                require(w.getBlockState(wall.above()).is(Blocks.SNOW),"snow still rests on the intact surface");
                require(w.getBlockState(wall.west().above()).is(Blocks.SNOW),"adjacent snow preserved");
                require(snow.canSurvive(w,wall.above()),"no fresh floating snow");
                require(w.getBlockState(wall).getValue(net.minecraft.world.level.block.SnowyDirtBlock.SNOWY),"snowy grass remains snowy");
                require(!w.getBlockState(wall.west().above()).isAir(),"snow on intact neighbor");
            });
        }
        if (ticks<10) {mc.player.setYRot(0);mc.player.setXRot(21);}
        if (ticks==12) server(p->Cuts.carve(p.serverLevel(),wall,p.level().getBlockState(wall),39));
        if (ticks==38) {
            require(mc.level.getBlockState(wall.above()).is(Blocks.SNOW) && Cuts.depth(mc.level,wall,mc.level.getBlockState(wall))==39,"client sees clean snow rim");
            capture("snow-edge");
        }
        if (ticks==44) server(p->{
            p.serverLevel().destroyBlock(wall,true);
            require(!p.level().getBlockState(wall.above()).is(Blocks.SNOW),"support lost clears snow");
        });
        if (ticks==52) server(p->{
            var w=p.serverLevel();
            w.setBlockAndUpdate(wall,Blocks.SNOW_BLOCK.defaultBlockState());
            Cuts.carve(w,wall,w.getBlockState(wall),63);
            Materials.balance=Progress.of(p).dust();
            Materials.pos=wall;
        });
        if (ticks>=52 && ticks<=58) {mc.player.setYRot(0);mc.player.setXRot(26);}
        if (ticks==61) Materials.action(true);
        if (ticks==83) {
            Materials.action(false);
            server(p->{
                require(p.serverLevel().getBlockState(wall).isAir(),"bare hands finish a solid snow block");
                long delta=Progress.of(p).dust()-Materials.balance;
                require(delta==1,"final 1/64 of snow grants exactly one dust, actual "+delta);
            });
            finish();
        }
    }

    static void tick() {if ("snow".equals(phase)) snow(); else light();}
}
