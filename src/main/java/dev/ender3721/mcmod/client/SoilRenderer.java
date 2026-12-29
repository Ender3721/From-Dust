package dev.ender3721.mcmod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ender3721.mcmod.SoilBlock;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

final class SoilRenderer implements BlockEntityRenderer<SoilBlock.Layer> {
    private final BlockRenderDispatcher blocks;
    SoilRenderer(BlockEntityRendererProvider.Context context) { blocks = context.getBlockRenderDispatcher(); }

    @Override
    public void render(SoilBlock.Layer layer, float partial, PoseStack pose, MultiBufferSource out, int light, int overlay) {
        blocks.renderSingleBlock(layer.base(), pose, out, light, overlay);
    }
}
