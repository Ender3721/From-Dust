package dev.ender3721.mcmod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.ender3721.mcmod.DomainLord;
import dev.ender3721.mcmod.McMod;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** A suspended clockwork iris with two counter-rotating crowns. */
final class DomainLordRenderer extends EntityRenderer<DomainLord> {
    private static final ResourceLocation SKIN=McMod.id("textures/entity/lord.png");
    private static final int BRASS=0xFFFFB353, INK=0xFF241B40, RIM=0xFF7952B6, WHITE=0xFFFFFADC;
    private final ModelPart cube;

    DomainLordRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius=.87F;
        var mesh=new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("plate",CubeListBuilder.create().texOffs(0,0)
                .addBox(-4,-4,-4,8,8,8),PartPose.ZERO);
        cube=LayerDefinition.create(mesh,32,16).bakeRoot().getChild("plate");
    }
    @Override public ResourceLocation getTextureLocation(DomainLord b) {return SKIN;}

    private void part(PoseStack p,VertexConsumer out,float x,float y,float z,
                      float w,float h,float d,int color) {
        p.pushPose();
        p.translate(x,y,z);
        p.scale(2*w,2*h,2*d);
        cube.render(p,out,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,color);
        p.popPose();
    }

    @Override public void render(DomainLord boss,float yaw,float partial,PoseStack p,MultiBufferSource buffers,int light) {
        float age=boss.tickCount+partial;
        int cast=boss.cast();
        int gem=cast==1?0xFFFF413D:cast==2?0xFF42FFF1:0xFFD68BFF;
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
        float speed=age*(cast==0?1.2F:3.6F);
        float pulse=Mth.sin(age*.12F);
        p.pushPose();
        p.translate(0,1.23F+.07F*pulse,0);
        p.mulPose(Axis.YP.rotationDegrees(-yaw));
        p.pushPose();
        p.mulPose(Axis.ZP.rotationDegrees(45));
        part(p,out,0,0,0,1.12F,1.12F,.85F,INK);
        for (int side:new int[]{-1,1}) {
            part(p,out,0,0,side*.441F,.94F,.94F,.09F,BRASS);
            part(p,out,0,0,side*.505F,.81F,.81F,.09F,INK);
            part(p,out,0,0,side*.56F,.58F,.58F,.06F,gem);
            part(p,out,0,0,side*.605F,.34F,.34F,.05F,WHITE);
        }
        p.popPose();
        for (int s=-1;s<=1;s+=2) {
            part(p,out,0,0,s*.65F,.135F,cast==0?.44F:.25F,.08F,INK);
            part(p,out,0,.078F,s*.706F,.065F,.1F,.035F,WHITE);
            p.pushPose();
            p.translate(0,s*(.88F+.05F*pulse),0);
            p.mulPose(Axis.YP.rotationDegrees(s*speed));
            for(int i=0;i<12;i++) {
                p.mulPose(Axis.YP.rotationDegrees(30));
                part(p,out,0,0,.63F,.28F,.095F,.14F,BRASS);
                if(i%3==0) part(p,out,0,s*.12F,.63F,.13F,.22F,.13F,gem);
            }
            p.popPose();
        }
        p.pushPose();
        p.mulPose(Axis.ZP.rotationDegrees(12*Mth.sin(age*.05F)));
        p.mulPose(Axis.YP.rotationDegrees(90+speed*.65F));
        for(int i=0;i<4;i++) {
            p.mulPose(Axis.YP.rotationDegrees(90));
            p.pushPose();
            p.translate(0,.11F*Mth.sin(age*.13F+i*1.57F),cast==0?.99F:1.19F);
            p.mulPose(Axis.ZP.rotationDegrees(i%2==0?10:-10));
            part(p,out,0,0,0,.27F,.85F,.29F,INK);
            part(p,out,0,0,0,.29F,.56F,.31F,RIM);
            part(p,out,0,0,0,.33F,.24F,.34F,gem);
            for(int s=-1;s<=1;s+=2) part(p,out,0,.45F*s,0,.18F,.17F,.19F,BRASS);
            p.popPose();
        }
        p.popPose();
        p.popPose();
        super.render(boss,yaw,partial,p,buffers,light);
    }
}
