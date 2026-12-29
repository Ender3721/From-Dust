package dev.ender3721.mcmod.client;

import dev.ender3721.mcmod.Hunter;
import dev.ender3721.mcmod.McMod;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

final class HunterRenderer extends HumanoidMobRenderer<Hunter, HumanoidModel<Hunter>> {
    private static final ResourceLocation[] SKINS = {
        McMod.id("textures/entity/copper.png"), McMod.id("textures/entity/rift.png"),
        McMod.id("textures/entity/eclipse.png"), McMod.id("textures/entity/charge.png")
    };
    HunterRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.ZOMBIE)), .48F);
    }
    @Override public ResourceLocation getTextureLocation(Hunter hunter) {
        return SKINS[hunter.charging() ? 3 : hunter.rank() >= 7 ? 2 : hunter.rank() >= 3 ? 1 : 0];
    }
    @Override protected int getBlockLightLevel(Hunter hunter, net.minecraft.core.BlockPos pos) {
        return Math.max(hunter.charging() ? 15 : 7, super.getBlockLightLevel(hunter, pos));
    }
}
