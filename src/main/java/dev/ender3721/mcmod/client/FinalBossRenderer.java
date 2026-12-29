package dev.ender3721.mcmod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.ender3721.mcmod.FinalBoss;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import static dev.ender3721.mcmod.FinalBoss.*;

/** A winged hourglass. All warnings are world-space geometry and remain visible with minimal particles. */
final class FinalBossRenderer extends ClockRenderer<FinalBoss> {
    FinalBossRenderer(EntityRendererProvider.Context context) { super(context,1.15F); }
    private void dial(PoseStack p,VertexConsumer out,float rotation,float radius,int color) {
        p.pushPose();
        p.mulPose(Axis.ZP.rotationDegrees(rotation));
        for (int i=0;i<24;i++) {
            p.mulPose(Axis.ZP.rotationDegrees(15));
            boolean main=i%6==0;
            part(p,out,0,radius,0,radius*.237F,.10F,.10F,i%2==0?BRASS:RIM);
            if (i%2==0) {
                part(p,out,0,radius-.13F,0,.073F,main?.31F:.16F,.095F,main?WHITE:LEMON);
                if (main) {
                    p.pushPose();
                    p.translate(0,radius+.07F,0);
                    p.mulPose(Axis.ZP.rotationDegrees(45));
                    part(p,out,0,0,0,.27F,.27F,.16F,INK);
                    part(p,out,0,0,0,.18F,.18F,.2F,color);
                    p.popPose();
                }
            }
        }
        p.popPose();
    }
    private void warning(FinalBoss b,float age,PoseStack p,VertexConsumer out) {
        if (b.spell()==0 || !b.isAlive()) return;
        var v=b.mark();
        p.pushPose();
        p.translate(v.x-b.getX(),v.y-b.getY()+.055,v.z-b.getZ());
        float progress=1F-Mth.clamp(b.count()/(float)b.windup(),0F,1F);
        int hot=b.count()<7 ? WHITE : PINK;
        if (b.spell()==FinalBoss.RING) {
            p.mulPose(Axis.YP.rotationDegrees(age*1.8F));
            for(float r:new float[]{INNER,OUTER}) ring(p,out,60,r,.062F,.16F,CYAN,.94F);
            ring(p,out,48,(INNER+OUTER)/2,.035F,.075F,CYAN,.92F);
            ring(p,out,36,INNER+(OUTER-INNER)*progress,.055F,.09F,WHITE,.52F);
            for(int i=0;i<12;i++) {
                p.mulPose(Axis.YP.rotationDegrees(30));
                part(p,out,0,.25F,OUTER,.08F,.5F,.08F,CYAN);
                part(p,out,0,.2F,INNER,.06F,.4F,.06F,CYAN);
                part(p,out,0,0,(INNER+OUTER)/2,.056F,.028F,OUTER-INNER,CYAN);
                part(p,out,0,0,INNER/2,.048F,.025F,INNER-.32F,PINK);
                part(p,out,0,0,OUTER+1.2F,.048F,.025F,2,PINK);
            }
        } else if (b.spell()==FinalBoss.PULSE) {
            ring(p,out,64,PULSE_RADIUS,.085F,.16F,BRASS,.95F);
            for(int j=1;j<=3;j++) ring(p,out,16*j,PULSE_RADIUS*j/4,.034F,.07F,BRASS,.92F);
            ring(p,out,64,PULSE_RADIUS*(1-progress)+.12F,.125F,.14F,LEMON,.9F);
            for(int i=0;i<18;i++) {
                p.mulPose(Axis.YP.rotationDegrees(20));
                part(p,out,0,0,PULSE_RADIUS/2,.048F,.026F,PULSE_RADIUS,BRASS);
                part(p,out,0,.27F*progress,PULSE_RADIUS,.12F,.62F*progress+.02F,.12F,LEMON);
            }
        } else {
            boolean star=b.spell()==FinalBoss.STAR;
            int arms=star?8:4;
            float width=(float)(star?STAR_WIDTH:CROSS_WIDTH);
            float edge=(float)Math.sqrt(REACH*REACH-width*width);
            for(int i=0;i<arms;i++) {
                p.mulPose(Axis.YP.rotationDegrees(360F/arms));
                for(int sign=-1;sign<=1;sign+=2)
                    part(p,out,sign*width,0,edge/2,.082F,.055F,edge,hot);
                part(p,out,0,0,REACH/2,.096F,.04F,REACH,hot);
                for(int j=1;j<REACH;j++)
                    part(p,out,0,0,j,width*1.85F,.028F,.065F,0xFFFF4876);
                float end=REACH*(1-progress);
                part(p,out,0,.01F,end,width*2,.073F,.19F,WHITE);
            }
            ring(p,out,20,.67F,.036F,.07F,hot,.8F);
        }
        p.popPose();
    }
    @Override public boolean shouldRender(FinalBoss boss,net.minecraft.client.renderer.culling.Frustum frustum,
                                          double x,double y,double z) {
        return boss.spell()!=0 || super.shouldRender(boss,frustum,x,y,z);
    }
    @Override public void render(FinalBoss b,float yaw,float partial,PoseStack p,MultiBufferSource buffers,int light) {
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
        float age=b.tickCount+partial;
        warning(b,age,p,out);
        float pulse=Mth.sin(age*.11F), speed=age*(b.resting()?.4F:b.phase()==1?1.6F:2.9F);
        int fire=switch(b.spell()) {
            case FinalBoss.CROSS,FinalBoss.STAR -> PINK;
            case FinalBoss.RING -> CYAN;
            case FinalBoss.PULSE -> LEMON;
            default -> b.resting()?LILAC:b.phase()==1?CYAN:PINK;
        };
        p.pushPose();
        p.translate(0,1.62F+.095F*pulse,0);
        p.mulPose(Axis.YP.rotationDegrees(-(float)Mth.atan2(entityRenderDispatcher.camera.getPosition().z-b.getZ(),
                entityRenderDispatcher.camera.getPosition().x-b.getX())*Mth.RAD_TO_DEG+90F));
        p.pushPose();
        p.translate(0,0,-.44F);
        dial(p,out,speed,1.51F,fire);
        if (b.phase()==2) dial(p,out,-speed*.6F,1.88F,LEMON);
        p.popPose();
        for (int side=-1;side<=1;side+=2) {
            // Five individually articulated wing blades on either side.
            p.pushPose();
            p.translate(side*.7F,0,-.57F);
            p.mulPose(Axis.YP.rotationDegrees(side*(b.resting()?41+6*pulse:12+8*pulse)));
            for(int j=0;j<5;j++) {
                p.pushPose();
                p.mulPose(Axis.ZP.rotationDegrees(side*(37-18*j+5*pulse)));
                float span=(2.1F-j*.17F)*(b.resting()?.68F:1F);
                p.translate(side*(span*.5F+.5F),0,0);
                part(p,out,0,0,0,span,.24F,.23F,INK);
                part(p,out,side*.04F,.038F,.09F,span-.12F,.14F,.13F,j%2==0?RIM:BRASS);
                part(p,out,side*(span*.5F-.17F),.012F,.14F,.24F,.12F,.09F,fire);
                p.popPose();
            }
            p.popPose();
        }
        p.mulPose(Axis.YP.rotationDegrees(speed));
        for(int s=-1;s<=1;s+=2) {
            p.pushPose();
            p.translate(0,s*1.04F,0);
            ring(p,out,12,.71F,.14F,.19F,BRASS,.93F);
            ring(p,out,12,.5F,.21F,.21F,INK,1);
            ring(p,out,12,.37F,.24F,.13F,fire,1);
            p.popPose();
            for(int i=0;i<5;i++) {
                float w=.29F+i*.146F;
                part(p,out,0,s*(.3F+.14F*i),0,w,.15F,w,i%2==0?RIM:INK);
                part(p,out,0,s*(.34F+.14F*i),0,w+.018F,.045F,w+.018F,i==4?BRASS:fire);
            }
        }
        for(int i=0;i<4;i++) {
            p.mulPose(Axis.YP.rotationDegrees(90));
            part(p,out,0,0,.69F,.09F,2.04F,.09F,BRASS);
            part(p,out,0,.22F*pulse,.7F,.12F,.29F,.12F,WHITE);
        }
        p.mulPose(Axis.ZP.rotationDegrees(45));
        float heart=b.spell()==0?.37F:.54F;
        part(p,out,0,0,0,heart,heart,heart,fire);
        part(p,out,0,0,0,heart*.53F,heart*1.25F,heart*1.2F,WHITE);
        p.popPose();
        super.render(b,yaw,partial,p,buffers,light);
    }
}
