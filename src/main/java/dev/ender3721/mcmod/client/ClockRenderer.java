package dev.ender3721.mcmod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.world.entity.Entity;
import dev.ender3721.mcmod.McMod;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Shared full-bright clockwork geometry. */
abstract class ClockRenderer<T extends Entity> extends EntityRenderer<T> {
    protected static final ResourceLocation SKIN=McMod.id("textures/entity/lord.png");
    protected static final int BRASS=0xFFFFB353, INK=0xFF241B40, RIM=0xFF7952B6, WHITE=0xFFFFFADC;
    private final ModelPart cube;

    ClockRenderer(EntityRendererProvider.Context context,float shadow) {
        super(context);
        shadowRadius=shadow;
        var mesh=new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("plate",CubeListBuilder.create().texOffs(0,0)
                .addBox(-4,-4,-4,8,8,8),PartPose.ZERO);
        cube=LayerDefinition.create(mesh,32,16).bakeRoot().getChild("plate");
    }
    @Override public ResourceLocation getTextureLocation(T b) {return SKIN;}

    protected void part(PoseStack p,VertexConsumer out,float x,float y,float z,
                      float w,float h,float d,int color) {
        p.pushPose();
        p.translate(x,y,z);
        p.scale(2*w,2*h,2*d);
        cube.render(p,out,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,color);
        p.popPose();
    }

    protected static final int CYAN=0xFF53F2EB, PINK=0xFFFF649F, LILAC=0xFFC58BFF, LEMON=0xFFFFDE78;
    protected void ring(PoseStack p,VertexConsumer out,int count,float r,float thickness,float width,int color,float fill) {
        p.pushPose();
        for(int i=0;i<count;i++) {
            p.mulPose(Axis.YP.rotationDegrees(360F/count));
            part(p,out,0,0,r,6.2832F*r/count*fill,thickness,width,color);
        }
        p.popPose();
    }
}
