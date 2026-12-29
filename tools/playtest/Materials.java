package dev.ender3721.mcmod;
import static dev.ender3721.mcmod.Playtest.*;
import net.minecraft.core.*;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import static net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import org.lwjgl.glfw.GLFW;
final class Materials{
    static BlockPos pos;
    static long balance;
    static void action(boolean on) {
        mc.getConnection().send(new ServerboundPlayerActionPacket(on?START_DESTROY_BLOCK:ABORT_DESTROY_BLOCK,pos,Direction.NORTH));
    }
    static void set(ServerPlayer p,Block b){
        p.serverLevel().setBlockAndUpdate(pos,b.defaultBlockState());balance=Progress.of(p).dust();
        p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        p.inventoryMenu.broadcastChanges();
    }
    static int depth(ServerPlayer p){return Cuts.depth(p.level(),pos,p.level().getBlockState(pos));}
    static void stage(ServerPlayer p,int k){
        while(Progress.of(p).stage()<k)Progress.of(p).advance(Economy.Skill.ARM);
        WorkshopNet.sync(p,false);
    }
    static void grid(ServerPlayer p,boolean horizontal){
        var l=p.serverLevel();
        for(int i=-2;i<=2;i++)for(int k=-2;k<=2;k++)
            l.setBlockAndUpdate(pos.offset(i,horizontal?0:k,horizontal?k:0),Blocks.STONE.defaultBlockState());
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.DIAMOND_PICKAXE));
        balance=Progress.of(p).dust();
    }
    static void area(ServerPlayer p,boolean horizontal,boolean shift,int count){
        var l=p.serverLevel();var d=Progress.of(p);
        p.setShiftKeyDown(shift);d.face=horizontal?Direction.UP:Direction.NORTH;d.aimed=pos;
        require(p.gameMode.destroyBlock(pos),"main break");
        int air=0;
        for(int i=-2;i<=2;i++)for(int k=-2;k<=2;k++)
           if(l.getBlockState(pos.offset(i,horizontal?0:k,horizontal?k:0)).isAir())air++;
        require(air==count,"area horizontal="+horizontal+" sneak="+shift+" blocks="+air);
        require(d.dust()-balance==64*count,"area dust accurate "+(d.dust()-balance));
        require(p.getMainHandItem().getDamageValue()==count,"tool damage "+count);
        p.setShiftKeyDown(false);
    }
    static void tick(){
        if(ticks>300) throw new AssertionError("timeout "+state);
        switch(ticks){
            case 1->server(p->{
                var at=p.blockPosition();pos=at.offset(0,0,3);
                p.teleportTo(p.serverLevel(),at.getX()+.5,at.getY(),at.getZ()+.5,0,18);
                var d=Progress.of(p);
                Workshop.process(p,new WorkshopNet.Order(WorkshopNet.AREA,0,0));
                require(!d.wide(),"M locked at start");
                stage(p,2);set(p,Blocks.OAK_LOG);
                require(Mining.step(p,pos,Blocks.GRASS_BLOCK.defaultBlockState())==8 &&
                    Mining.step(p,pos,Blocks.OAK_LOG.defaultBlockState())==4,"stage 2 soil faster than wood");
                require(!p.gameMode.destroyBlock(pos),"wood cannot skip");
            });
            case 7->action(true);
            case 34->{
                action(false);
                server(p->{require(depth(p)==8 && Progress.of(p).dust()==12,"2 wood slices yield "+Progress.of(p).dust()+" cut="+depth(p));});
                capture("v4-wood");
            }
            case 38->server(p->{stage(p,3);require(Mining.step(p,pos,Blocks.STONE.defaultBlockState())==16 &&
                Mining.step(p,pos,Blocks.GRASS_BLOCK.defaultBlockState())==32,"stage 3 earth > stone");});
            case 42->action(true);
            case 75->server(p->{
                require(p.level().getBlockState(pos).isAir() && Progress.of(p).dust()==96,"log completed exactly 96");
                set(p,Blocks.STONE);
            });
            case 80->action(true);
            case 97->{action(false);server(p->{require(depth(p)==32 && Progress.of(p).dust()-balance==32,"half stone");
                      require(!p.gameMode.destroyBlock(pos),"cannot force stone at half");});capture("v4-stone");}
            case 103->server(p->{
                stage(p,4);
                require(Mining.step(p,pos,Blocks.GRASS_BLOCK.defaultBlockState())==64 && Mining.step(p,pos,Blocks.STONE.defaultBlockState())==32,"whole grass; half rock");
                require(Blocks.DIRT.defaultBlockState().getDestroyProgress(p,p.level(),pos)>0,"dirt vanilla speed");
                p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.STONE_PICKAXE));
                require(Mining.step(p,pos,Blocks.STONE.defaultBlockState())==64 && p.gameMode.destroyBlock(pos)
                    && Progress.of(p).dust()-balance==64,"tool crosses threshold, credits remaining 32");
                set(p,Blocks.DIAMOND_ORE);
            });
            case 110->action(true);
            case 139->server(p->{
                require(p.level().getBlockState(pos).isAir() && Progress.of(p).dust()-balance==180,"diamond exact 180");
                set(p,Blocks.DIRT);
                Cuts.carve(p.serverLevel(),pos,Blocks.DIRT.defaultBlockState(),47);
                require(p.gameMode.destroyBlock(pos) && Progress.of(p).dust()-balance==17,"native final break of old cut only grants 17");
                stage(p,6);grid(p,false);
            });
            case 145->key(GLFW.GLFW_KEY_M);
            case 153->{
                require(Progress.of(mc.player).wide(),"M toggles wide on client");
                server(p->{area(p,false,false,9);grid(p,false);area(p,false,true,1);grid(p,true);area(p,true,false,9);});
            }
            case 158->server(p->{
                grid(p,false);p.serverLevel().setBlockAndUpdate(pos.east(),Blocks.CHEST.defaultBlockState());
                p.serverLevel().setBlockAndUpdate(pos.west(),Blocks.DIAMOND_ORE.defaultBlockState());
                area(p,false,false,7);
                require(p.level().getBlockState(pos.east()).is(Blocks.CHEST)&&p.level().getBlockState(pos.west()).is(Blocks.DIAMOND_ORE),"skips chest and unrelated ore");
                var d=new Progress();d.deserializeNBT(p.registryAccess(),Progress.of(p).serializeNBT(p.registryAccess()));
                require(d.wide(),"saves wide mode");
            });
            case 163->key(GLFW.GLFW_KEY_M);
            case 169->server(p->{require(!Progress.of(p).wide(),"M returns to single");grid(p,false);area(p,false,false,1);});
            case 174->finish();
        }
    }
}
