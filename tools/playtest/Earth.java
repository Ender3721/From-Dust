package dev.ender3721.mcmod;
import static dev.ender3721.mcmod.Playtest.*;
import static net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.lwjgl.glfw.GLFW;

final class Earth {
    static BlockPos target;
    static int held;
    static void dig(ServerboundPlayerActionPacket.Action action){
        mc.player.setXRot(90);
        mc.getConnection().send(new ServerboundMovePlayerPacket.Rot(mc.player.getYRot(),90,mc.player.onGround()));
        mc.getConnection().send(new ServerboundPlayerActionPacket(action,target,Direction.UP));
    }
    static void tick(){
        var p=Progress.of(mc.player);
        if(ticks>1070) throw new AssertionError("timeout "+state+" dust "+p.dust()+" pos "+mc.player.position()+" block "+mc.level.getBlockState(target));
        switch(state){
            case 2->{
                if(ticks==1){
                    target=mc.player.blockPosition().below();
                    server(player->{
                        var l=player.serverLevel();
                        require(Progress.of(player).stage()==0 && Progress.of(player).dust()==0,"fresh survival");
                        require(!player.gameMode.destroyBlock(target),"cannot skip 64 stages by instant break");
                        require(l.getBlockState(target).is(Blocks.GRASS_BLOCK),"grass stays unbroken");
                        var wood=target.offset(2,1,0);
                        l.setBlockAndUpdate(wood,Blocks.OAK_LOG.defaultBlockState());
                        require(!player.gameMode.destroyBlock(wood),"early wood locked");
                        for(var plant:new net.minecraft.world.level.block.Block[]{Blocks.SHORT_GRASS,Blocks.DANDELION,Blocks.POPPY,Blocks.TALL_GRASS,Blocks.FERN,Blocks.WHEAT}) {
                            var test=target.offset(-2,1,0);
                            if(plant==Blocks.WHEAT)l.setBlockAndUpdate(test.below(),Blocks.FARMLAND.defaultBlockState());
                            l.setBlockAndUpdate(test,plant.defaultBlockState());
                            require(l.getBlockState(test).is(plant)&&plant.defaultBlockState().getDestroyProgress(player,l,test)>0&&player.gameMode.destroyBlock(test)&&l.isEmptyBlock(test),"plant breakable "+plant);
                        }
                        require(Progress.of(player).dust()==0,"plants never grant mining dust");
                    });
                }
                if(ticks==6) dig(START_DESTROY_BLOCK);
                if(p.dust()>=4){
                    dig(ABORT_DESTROY_BLOCK);
                    held=(int)p.dust();
                    require(held==4,"earned exactly 4 dust");
                    next();
                }
            }
            case 3->{
                if(ticks==8) capture("earth-pause");
                if(ticks==22){
                    require(p.dust()==held && Cuts.depth(mc.level,target,mc.level.getBlockState(target))==held,"saved cut and no mining when released");
                    server(player->{
                        var l=player.serverLevel();
                        var s=l.getBlockState(target);
                        require(Math.abs(s.getCollisionShape(l,target).max(Direction.Axis.Y)-1)<.0001,"full collision at 4/64");
                        require(l.getBlockState(target).is(Blocks.GRASS_BLOCK) && Cuts.get(l,target)!=null,"original grass data retained");
                        player.server.saveEverything(true,true,false);
                    });
                    state=9;ticks=0;
                    mc.level.disconnect();
                    mc.disconnect(new TitleScreen());
                }
            }
            case 10->{
                if(ticks==26 && mc.screen==null){
                    require(p.dust()==held && Cuts.depth(mc.level,target,mc.level.getBlockState(target))==held,"real world reload retains dust and crack");
                    require(mc.level.getBlockState(target).is(Blocks.GRASS_BLOCK) && Cuts.get(mc.level,target)!=null,"client has original state after reload");
                    dig(START_DESTROY_BLOCK);next();
                }
            }
            case 11->{
                if(ticks==140||ticks==660) capture("earth-hold-"+ticks);
                if(ticks%160==0)log("earth progress "+p.dust()+" "+mc.level.getBlockState(target)+" "+mc.player.position());
                if(p.dust()>=64 && mc.level.getBlockState(target).isAir()) {
                    require(ticks>=886 && ticks<=924,"resumed for the remaining 60 * 15 ticks: "+ticks);
                    next();
                }
            }
            case 12->{
                if(ticks==20){
                    require(p.dust()==64 && p.has(Deed.FIRST) && p.has(Deed.BLOCK),"exact credit and advancement");
                    require(mc.player.getInventory().countItem(Items.DIRT)==1,"one real dirt item");
                    key(GLFW.GLFW_KEY_G);
                }
                if(ticks==26) capture("earth-upgrade");
                if(ticks==28) click(250,180);
                if(ticks==40){
                    require(p.stage()==1 && p.dust()==0,"real click spends 64");
                    mc.screen.onClose();
                    target=mc.player.blockPosition().below();
                    dig(START_DESTROY_BLOCK);
                }
                if(ticks==88) {
                    require(p.dust()==6,"scraper takes 2/64 every 13 ticks");
                    dig(ABORT_DESTROY_BLOCK);
                    finish();
                }
            }
        }
    }
}
