package dev.ender3721.mcmod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ender3721.mcmod.ClockEcho;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Small floating dials. Advancing waves grow additional brass points.
 * The eye and its clock hands turn red at higher ranks. */
final class ClockEchoRenderer extends ClockRenderer<ClockEcho> {
    ClockEchoRenderer(EntityRendererProvider.Context context) { super(context,.32F); }

    @Override public boolean shouldRender(ClockEcho echo,net.minecraft.client.renderer.culling.Frustum frustum,
                                          double x,double y,double z) {
        // A bolt may still be in view after the shooter has moved off screen.
        return echo.shot()!=0 || super.shouldRender(echo,frustum,x,y,z);
    }

    @Override public void render(ClockEcho echo,float yaw,float partial,PoseStack p,MultiBufferSource buffers,int light) {
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
        float age=echo.tickCount+partial;
        int rank=echo.rank();
        int glow=echo.hurtTime>0?WHITE:echo.ranged()?0xFFFF804A:rank<=2?CYAN:rank<=4?LILAC:rank<=6?LEMON:rank<=8?0xFFFF9650:PINK;
        if (echo.shot()!=0 && echo.isAlive() && echo.aim().lengthSquared()>.001F) {
            var direction=new Vector3f(echo.aim()).normalize();
            p.pushPose();
            p.translate(0,.55,0);
            p.mulPose(new Quaternionf().rotationTo(new Vector3f(0,0,1),direction));
            if(echo.shot()<0) {
                float width=.021F+.04F*(1F+echo.shot()/(float)ClockEcho.WINDUP);
                for(float z=.5F;z<echo.aim().length();z+=.48F)
                    part(p,out,0,0,z,width,width,.29F,glow);
            } else {
                float z=(echo.shot()-1+partial)*ClockEcho.BOLT_SPEED;
                part(p,out,0,0,z-.38F,.09F,.09F,.85F,glow);
                part(p,out,0,0,z,.19F,.19F,.29F,WHITE);
            }
            p.popPose();
        }
        float turn=age*(1.4F+rank*.32F);
        p.pushPose();
        p.translate(0,.55F+.045F*Mth.sin(age*.19F),0);
        var eye=entityRenderDispatcher.camera.getPosition().subtract(echo.position());
        p.mulPose(Axis.YP.rotationDegrees(90F-(float)Mth.atan2(eye.z,eye.x)*Mth.RAD_TO_DEG));
        p.mulPose(Axis.ZP.rotationDegrees(turn));
        int points=echo.ranged()?4:rank<=3?3:rank<=6?4:rank<=8?5:6;
        for(int i=0;i<points;i++) {
            p.mulPose(Axis.ZP.rotationDegrees(360F/points));
            part(p,out,0,.37F,-.02F,.115F,.27F,.15F,INK);
            part(p,out,0,.41F,.015F,.065F,.22F,.11F,BRASS);
            part(p,out,0,.51F,.025F,.055F,.095F,.12F,glow);
        }
        for(int i=0;i<12;i++) {
            p.mulPose(Axis.ZP.rotationDegrees(30));
            if (echo.ranged() && i%3==1) continue;
            part(p,out,0,.29F,0,.152F,.087F,.15F,i%3==0?WHITE:BRASS);
            part(p,out,0,.23F,0,.13F,.065F,.12F,i%3==0?glow:RIM);
        }
        p.mulPose(Axis.ZP.rotationDegrees(45F-turn));
        part(p,out,0,0,0,.312F,.312F,.31F,INK);
        part(p,out,0,0,.025F,.225F,.225F,.345F,glow);
        part(p,out,0,0,.03F,.118F,.118F,.36F,WHITE);
        p.mulPose(Axis.ZP.rotationDegrees(-45F-turn*1.6F));
        if(echo.ranged()) {
            for(int side:new int[]{-1,1})
                part(p,out,side*.4F,0,.12F,.14F,.14F,.24F,echo.shot()<0?WHITE:glow);
        }
        part(p,out,0,.132F,.225F,.032F,.26F,.034F,WHITE);
        part(p,out,.083F,0,.225F,.16F,.041F,.034F,LEMON);
        p.popPose();
        super.render(echo,yaw,partial,p,buffers,light);
    }
}
