package dev.ender3721.mcmod;
import static dev.ender3721.mcmod.Playtest.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.server.level.ServerPlayer;
import java.util.List;

final class Pursuit {
    static BlockPos c;
    static List<Hunter> group;
    static Hunter tracked;
    static void start(ServerPlayer p) {
        var w=p.serverLevel();
        c=p.blockPosition();p.teleportTo(w,c.getX()+.5,c.getY(),c.getZ()+.5,0,0);
        w.setDayTime(6000);
        var d=Progress.of(p);
        while(d.stage()<4)d.advance(Economy.Skill.ARM);
        d.pursuits.clear();
        if(state==3){
            for(int x=-4;x<=4;x++)for(int y=0;y<5;y++)
                w.setBlockAndUpdate(c.offset(x,y,5),Blocks.STONE.defaultBlockState());
            for(int x=5;x<15;x++)for(int z=4;z<=14;z++)for(int y=0;y<Math.min(3,(x-3)/3);y++)
                w.setBlockAndUpdate(c.offset(x,y,z),Blocks.GRASS_BLOCK.defaultBlockState());
        }
        if(state==4) for(int dx=-16;dx<=16;dx++)for(int dz=-16;dz<=16;dz++)
            w.setBlockAndUpdate(c.offset(dx,3,dz),Blocks.STONE.defaultBlockState());
        d.nextHunt=20;
        Hunts.tick(p,d);
        require(d.pursuing()>0,"spawned automatically "+state);
        group=w.getEntitiesOfClass(Hunter.class,new AABB(c).inflate(20));
        require(group.size()==2,"two reachables "+group.size());
        for(var h:group){
            require(p.hasLineOfSight(h) && h.hasEffect(MobEffects.GLOWING) && h.distanceTo(p)<=14 && h.distanceTo(p)>7, "visible and glowing "+h.blockPosition());
            require(h.pursuing(p)&&h.getTarget()==p,"rival's target");
        }
        if(state==2)require(group.stream().allMatch(h->h.getZ()>p.getZ()),"forward spawns");
        if(state==4) {
            tracked=group.getFirst();
            d.pursuits.died(group.getLast().getUUID());
            group.getLast().discard();
            require(w.getBlockState(c.above(3)).is(Blocks.STONE) && tracked.getY() + tracked.getBbHeight() <= c.getY()+3 &&
                    w.getBlockState(new BlockPos(tracked.getBlockX(),c.getY()+3,tracked.getBlockZ())).is(Blocks.STONE),"both under stone ceiling");
            var saved=d.pursuits.find(tracked.getUUID());
            require(saved.remaining==3600,"fresh 3 minute timer");
            for(int t=0;t<3599;++t) d.pursuits.elapse();
            d.pursuits.maintain(p);
            require(saved.remaining==1,"no early warp at 3599 ticks");
            var wall=tracked.blockPosition();
            for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)if(x!=0||z!=0)for(int y=0;y<4;y++)
                w.setBlockAndUpdate(wall.offset(x,y,z),Blocks.GLASS.defaultBlockState());
            d.pursuits.elapse();
            d.pursuits.maintain(p);
            require(!tracked.blockPosition().equals(wall) && tracked.distanceTo(p)>6 && tracked.distanceTo(p)<14
                    && saved.remaining==3600,"random relocation at 3600 ticks, outside 6 blocks");
        }
        WorkshopNet.sync(p,false);
    }
    static void tick(){
        if(ticks==3)server(Pursuit::start);
        if(ticks==5){mc.gui.getChat().clearMessages(true);mc.getToasts().clear();}
        if(ticks==12) {
            if(state==4) require(!mc.level.canSeeSky(c),"settled world has no exposed sky");
            require(!mc.level.getEntitiesOfClass(Hunter.class,new AABB(c).inflate(20),h->h.pursuing(mc.player)).isEmpty(),"client sees active rivals");
            capture("pursuit-"+state);
        }
        if(ticks>14&&mc.player.getHealth()<20){
            int timer=ticks;
            server(p->{
                require(p.getLastHurtByMob() instanceof Hunter,"landed hit after "+timer+" ticks, hp "+p.getHealth());
                var d=Progress.of(p);
                var active=d.pursuits.find(p.getLastHurtByMob().getUUID());
                require(active!=null && active.remaining>3590,"only a successful hit resets the timer");
                for(var h:group)h.discard();
                p.setHealth(20);
                p.invulnerableTime=0;
                p.setDeltaMovement(0,0,0);
                p.hurtMarked=true;
            });
            if(state==4)finish();else next();
        }
        if(ticks>335)throw new AssertionError("hunters never landed a hit");
    }
}
