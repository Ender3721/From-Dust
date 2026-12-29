package dev.ender3721.mcmod;
import static dev.ender3721.mcmod.Playtest.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerPlayer;
import org.lwjgl.glfw.GLFW;
final class BlinkTest {
    static BlockPos origin;
    static Vec3 calculated;
    static void setup(ServerPlayer p) {
        var d=Progress.of(p);
        d.advance(Economy.Skill.STRIDE);d.advance(Economy.Skill.STRIDE);
        while(d.stage()<3)d.advance(Economy.Skill.ARM);
        d.earn(9920);
        PowerCheck.buy(p,Talents.BLINK);
        Combat.apply(p);WorkshopNet.sync(p,false);
        origin=p.blockPosition().above(9);var w=p.serverLevel();
        w.setBlockAndUpdate(origin.below(),Blocks.STONE.defaultBlockState());
        p.teleportTo(w,origin.getX()+.5,origin.getY(),origin.getZ()+.5,0,0);
        var at=origin.south(6);
        for(int i=-4;i<=5;i++) for(int j=-1;j<=1;j++) w.setBlockAndUpdate(at.offset(j,i,0),Blocks.STONE.defaultBlockState());
        var rightAbove=origin.above(5);
        w.setBlockAndUpdate(rightAbove,Blocks.STONE.defaultBlockState());
        p.setXRot(-90);
        var up=Combat.landing(p,8);
        require(up!=null&&up.y+p.getBbHeight()<rightAbove.getY()&&Math.abs(up.y+p.getBbHeight()-rightAbove.getY())<.03,"ceiling at head "+up);
        w.setBlockAndUpdate(origin.south(3).below(),Blocks.STONE.defaultBlockState());
        Cuts.carve(w,origin.south(3).below(),Blocks.STONE.defaultBlockState(),32);
        p.setXRot(35);
        var side=Combat.landing(p,8);
        require(side!=null && side.z<origin.getZ()+2.7 && side.y<origin.getY(),"steep aim lands outside the side face");
        p.setXRot((float)Math.toDegrees(Math.atan(p.getEyeHeight()/3.0)));
        var down=Combat.landing(p,8);
        require(down!=null&&Math.abs(down.y-origin.getY())<.01,"cracked floor keeps its height "+down);
        p.setXRot(-15);p.setYRot(180);
        var sky=Combat.landing(p,8);
        require(sky!=null && Math.abs(sky.distanceTo(p.position())-8)<.01 && sky.y>origin.getY()+2,"free air to range "+sky);
        p.setYRot(0);p.setXRot(0);
        calculated=Combat.landing(p,8);
        require(calculated!=null && calculated.z<at.getZ()-.3 && calculated.z>at.getZ()-.36
            && Math.abs(calculated.y-origin.getY())<.01,"wall face over open pit "+calculated);
    }
    static void tick() {
        if(ticks==1)server(BlinkTest::setup);
        if(ticks==7){mc.player.setYRot(0);mc.player.setXRot(0);}
        if(ticks==14)key(GLFW.GLFW_KEY_R);
        if(ticks==20)server(p->{
            require(Progress.of(p).dust()==0 && Progress.of(p).blink()>0 && p.serverLevel().noCollision(p,p.getBoundingBox()),"R outside wall");
            require(Math.abs(p.getZ()-calculated.z)<.05 && p.getY()<origin.getY() && p.getY()>origin.getY()-7,"airborne falling "+p.position());
        });
        if(ticks==40)server(p->{require(p.onGround() && p.getY()==origin.getY()-9 && p.getHealth()<20,"landed under gravity "+p.getY()+" hp "+p.getHealth());});
        if(ticks==46)finish();
    }
}
