package dev.ender3721.mcmod.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ender3721.mcmod.DomainEntry;
import dev.ender3721.mcmod.McMod;
import dev.ender3721.mcmod.Progress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** The moving boundary is continuous geometry, independent of particle settings. */
@EventBusSubscriber(modid = McMod.ID, value = Dist.CLIENT)
public final class DomainEntryRenderer {
    private static final int STEPS = 128;
    private static final float ARC = Mth.TWO_PI / STEPS;

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != Level.OVERWORLD || mc.player == null) return;
        var entry = Progress.of(mc.player).domainEntry();
        if (entry == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float age = (mc.level.getGameTime() - entry.start()) + partial;
        float radius = entry.radius(age);
        if (radius < .05F) return;

        var relative = mc.player.getPosition(partial).subtract(event.getCamera().getPosition());
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(relative.x, relative.y + .065, relative.z);
        var buffers = mc.renderBuffers().bufferSource();
        var type = RenderType.debugStructureQuads();
        var out = buffers.getBuffer(type);
        var m = pose.last().pose();
        boolean closing = age >= DomainEntry.EXPAND;
        int light = closing ? 0xFFFFFAD8 : 0xFFAAFFFC;
        int accent = entry.moveMills() ? 0xFF55EAF5 : 0xFFD59AFF;
        float sweep = age * .016F;
        float height = Math.min(1, radius / 2) * (closing ? 2.1F : 1.42F);
        float width = Math.min(.15F, radius * .08F);
        float inner = radius * .24F;
        for (int i = 0; i < STEPS; i++) {
            float a = i * ARC;
            // A bright ground trace, a fading wall and a broken counter-rotating inner ring.
            band(m,out,a,a+ARC,radius-width,radius,0,0,light,light);
            band(m,out,a,a+ARC,radius,radius,0,height,accent & 0x50FFFFFF,accent & 0x00FFFFFF);
            if (i % 8 < 6) {
                band(m,out,a-sweep,a+ARC-sweep,radius*.88F-width*.55F,radius*.88F,.018F,.018F,accent,accent);
                band(m,out,a+sweep,a+ARC+sweep,radius,radius,height*.63F,height*.63F+.045F,accent,light);
            }
            if (i % 4 == 0) {
                float size = i % 16 == 0 ? 1F : .43F;
                float half = Math.min(.03F,.046F / radius);
                band(m,out,a-half,a+half,radius,radius,0,height*size,light,accent);
                band(m,out,a-half,a+half,radius*(1-.19F*size),radius,.03F,.03F,light,accent);
            }
            // In a factory the 16-block boundary can disappear behind a wall.
            // Eight short trails keep the same motion readable at arm's length.
            float turn = a + sweep * 2.5F;
            float trail = (i % 16) / 15F;
            float y = height * (.42F + .07F*Mth.sin(4*turn + age*.12F));
            int fade = ((int)(205 * trail) << 24) | (accent & 0xFFFFFF);
            band(m,out,turn,turn+ARC,inner,inner,y-.28F*trail,y,accent & 0x00FFFFFF,fade);
            band(m,out,turn,turn+ARC,inner,inner,y,y+.05F*trail,fade,fade);
            if (i % 16 == 15) {
                band(m,out,turn,turn+ARC*.48F,inner,inner,y-.075F,y+.13F,light,light);
                band(m,out,turn-ARC*.36F,turn+ARC*.84F,inner,inner,y,y+.05F,light,light);
            }
        }
        buffers.endBatch(type);
        pose.popPose();
    }

    // One angular segment. Equal radii give a vertical ribbon, equal heights a ground stripe.
    private static void band(Matrix4f m, VertexConsumer out, float a, float b, float r, float s,
                             float y, float top, int base, int edge) {
        float ax=Mth.cos(a), az=Mth.sin(a), bx=Mth.cos(b), bz=Mth.sin(b);
        out.addVertex(m,ax*r,y,az*r).setColor(base);
        out.addVertex(m,bx*r,y,bz*r).setColor(base);
        out.addVertex(m,bx*s,top,bz*s).setColor(edge);
        out.addVertex(m,ax*s,top,az*s).setColor(edge);
    }

    private DomainEntryRenderer() {}
}
