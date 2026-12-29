package dev.ender3721.mcmod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ender3721.mcmod.Economy;
import dev.ender3721.mcmod.MillEntity;
import dev.ender3721.mcmod.Workshop;
import java.util.EnumMap;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

/** A moving output sample makes each working line identifiable at a glance. */
public final class MillRenderer implements BlockEntityRenderer<MillEntity> {
    private final ItemRenderer renderer;
    private final EnumMap<Economy.Line, ItemStack> samples = new EnumMap<>(Economy.Line.class);
    private final ItemStack dust = new ItemStack(Items.GLOWSTONE_DUST);

    public MillRenderer(BlockEntityRendererProvider.Context context) {
        renderer = context.getItemRenderer();
        for (var line : Economy.Line.values()) samples.put(line, new ItemStack(Workshop.product(line)));
    }

    @Override
    public void render(MillEntity mill, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (mill.getLevel() == null || !mill.getLevel().getBlockState(mill.getBlockPos().above()).isAir()) return;
        float tick = mill.getLevel().getGameTime() % 7200 + partialTick;
        boolean running = mill.running();
        boolean grinding = mill.refining() || mill.full();
        pose.pushPose();
        pose.translate(.5, running ? 1.32 + .045 * Math.sin(tick * .13) : 1.16, .5);
        pose.mulPose(Axis.YP.rotationDegrees(running ? tick * (grinding ? 5 : 2) : 45));
        pose.scale(.72F, .72F, .72F);
        renderer.renderStatic(grinding ? dust : samples.get(mill.line), ItemDisplayContext.GROUND,
                running ? LightTexture.FULL_BRIGHT : light, overlay, pose, buffers, mill.getLevel(), 0);
        pose.popPose();
    }

    @Override public int getViewDistance() { return 28; }
    @Override public AABB getRenderBoundingBox(MillEntity mill) {
        return new AABB(mill.getBlockPos()).expandTowards(0, .75, 0);
    }
}
