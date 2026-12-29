package dev.ender3721.mcmod.client;

import dev.ender3721.mcmod.Machines;
import dev.ender3721.mcmod.McMod;
import dev.ender3721.mcmod.MeridianMusic;
import dev.ender3721.mcmod.Progress;
import dev.ender3721.mcmod.Talents;
import dev.ender3721.mcmod.WorkshopNet;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.SelectMusicEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = McMod.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class FromDustClient {
    static final KeyMapping PANEL = key("workshop", GLFW.GLFW_KEY_G);
    static final KeyMapping BLINK = key("blink", GLFW.GLFW_KEY_R);
    static final KeyMapping BURST = key("overdrive", GLFW.GLFW_KEY_V);
    static final KeyMapping AREA = key("area", GLFW.GLFW_KEY_M);
    static final KeyMapping NAV = key("navigate", GLFW.GLFW_KEY_N);
    static final KeyMapping MILL = key("mill", GLFW.GLFW_KEY_B);
    static final KeyMapping WHEEL = key("wheel", GLFW.GLFW_KEY_LEFT_ALT);
    static final KeyMapping TALENT = key("abilities", GLFW.GLFW_KEY_K);
    static final KeyMapping FLIGHT = key("flight", GLFW.GLFW_KEY_Z);
    static final KeyMapping ATTUNE = key("enchant", GLFW.GLFW_KEY_J);
    static final KeyMapping HUD = key("display", GLFW.GLFW_KEY_H);
    static boolean hidden;

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.mcmod." + name, code, "key.categories.mcmod");
    }

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent event) {
        event.register(PANEL);
        event.register(BLINK);
        event.register(BURST);
        event.register(HUD);
        event.register(TALENT);
        event.register(WHEEL);
        event.register(FLIGHT);
        event.register(MILL);
        event.register(NAV);
        event.register(AREA);
        event.register(ATTUNE);
    }

    @SubscribeEvent
    public static void setup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(CompassScreen::registerNeedle);
    }

    @SubscribeEvent
    public static void menus(net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) {
        event.register(dev.ender3721.mcmod.Backpacks.MENU.get(),PackScreen::new);
        event.register(dev.ender3721.mcmod.IncrementForge.MENU.get(),ForgeScreen::new);
    }

    @SubscribeEvent
    public static void gui(RegisterGuiLayersEvent event) {
        event.registerBelow(net.neoforged.neoforge.client.gui.VanillaGuiLayers.TITLE, McMod.id("workshop"), WorkshopHud::render);
    }

    @SubscribeEvent
    public static void renderer(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(dev.ender3721.mcmod.Hunter.LORD.get(), DomainLordRenderer::new);
        event.registerEntityRenderer(dev.ender3721.mcmod.Hunter.ECHO.get(), ClockEchoRenderer::new);
        event.registerEntityRenderer(dev.ender3721.mcmod.Hunter.SHARD.get(), ClockEchoRenderer::new);
        event.registerEntityRenderer(dev.ender3721.mcmod.Hunter.TRIAL_HUNTER.get(), HunterRenderer::new);
        event.registerEntityRenderer(dev.ender3721.mcmod.Hunter.FINAL.get(), FinalBossRenderer::new);
        event.registerEntityRenderer(dev.ender3721.mcmod.Hunter.TYPE.get(), HunterRenderer::new);
        event.registerBlockEntityRenderer(Machines.TYPE.get(), MillRenderer::new);
        event.registerBlockEntityRenderer(Machines.LAYER.get(), SoilRenderer::new);
    }

    static void use(Progress data, int id) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || !dev.ender3721.mcmod.Gathering.benefits(mc.player)) return;
        if (id == Talents.FLIGHT && mc.player.isCreative()) {
            mc.player.displayClientMessage(Component.translatable("mcmod.talent.creative_flight"), true);
        } else if (!data.learned(id)) {
            mc.player.displayClientMessage(Component.literal(Ui.tr("talent." + id) + " · "
                    + Ui.tr("talent.visit", Ui.abilityKey())), true);
        } else if (data.cooldown(id) > 0) {
            mc.player.displayClientMessage(Component.translatable("mcmod.talent.cool", (data.cooldown(id)+19)/20), true);
        } else if (data.useCost(id) > data.dust()) {
            mc.player.displayClientMessage(Component.translatable("mcmod.talent.short", data.useCost(id)-data.dust()), true);
        } else {
            PacketDistributor.sendToServer(new WorkshopNet.Order(WorkshopNet.TALENT, id, data.receipt()));
        }
    }

    @EventBusSubscriber(modid = McMod.ID, value = Dist.CLIENT)
    public static final class Input {
        private static int refreshTicks;
        private static boolean releaseAfterPlacing;

        // Use Minecraft's single music player. A null selection ends the old
        // stream before the next tick starts a new cue, including on logout.
        @SubscribeEvent
        public static void selectMusic(SelectMusicEvent event) {
            var mc = Minecraft.getInstance();
            var current = event.getPlayingMusic();
            var cue = mc.player != null && mc.level != null && mc.level.dimension() == dev.ender3721.mcmod.Domain.KEY
                    ? MeridianMusic.forPlayer(Progress.of(mc.player)) : null;
            if (cue == null) {
                if (current != null && MeridianMusic.owns(current.getLocation())) event.overrideMusic(null);
                return;
            }
            boolean muted = mc.options.getSoundSourceVolume(SoundSource.MASTER) == 0
                    || mc.options.getSoundSourceVolume(SoundSource.MUSIC) == 0;
            boolean switching = current != null && !current.getLocation().equals(cue.getEvent().value().getLocation());
            event.overrideMusic(muted || switching ? null : cue);
        }

        // Minecraft repeats use every few ticks while a button stays down. A
        // deployment and an activation must be two distinct player actions.
        @SubscribeEvent
        public static void useCore(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
            if (!event.isUseItem()) return;
            var mc=Minecraft.getInstance();
            if (mc.player==null || mc.level==null || !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit)) return;
            var core=dev.ender3721.mcmod.SummoningCore.CORE.get();
            if (mc.level.getBlockState(hit.getBlockPos()).is(core)) {
                if (releaseAfterPlacing) {
                    event.setCanceled(true);
                    event.setSwingHand(false);
                }
            } else if (mc.player.isHolding(core.asItem())) releaseAfterPlacing=true;
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            var mc = Minecraft.getInstance();
            if (!mc.options.keyUse.isDown() || mc.level==null) releaseAfterPlacing=false;
            if (mc.player == null || mc.level == null) return;
            if (++refreshTicks >= 180) {
                refreshTicks = 0;
                dev.ender3721.mcmod.Cuts.refresh(mc.level);
            }
            var data = Progress.of(mc.player);
            boolean navigation = data.openCompass;
            data.openCompass = false;
            while (NAV.consumeClick()) navigation = true;
            if (navigation && mc.screen == null && mc.player.isAlive() && !mc.player.isSpectator()
                    && mc.player.isHolding(dev.ender3721.mcmod.Relics.COMPASS.get())) mc.setScreen(new CompassScreen());
            while (WHEEL.consumeClick()) {
                if (mc.screen == null && dev.ender3721.mcmod.Gathering.benefits(mc.player))
                    mc.setScreen(new AbilityWheel());
            }
            while (ATTUNE.consumeClick()) {
                if (mc.screen==null && mc.player.isAlive() && !mc.player.isSpectator())
                    mc.setScreen(new AttuneScreen());
            }
            while (TALENT.consumeClick()) {
                if (mc.screen == null && mc.player.isAlive() && !mc.player.isSpectator())
                    mc.setScreen(new WorkshopScreen(true));
            }
            while (FLIGHT.consumeClick()) {
                if (mc.screen == null) use(data, Talents.FLIGHT);
            }
            boolean open = data.openRequested;
            data.openRequested = false;
            while (PANEL.consumeClick()) open = true;
            while (HUD.consumeClick()) {
                if (mc.screen == null) hidden = !hidden;
            }
            while (BLINK.consumeClick()) {
                if (mc.screen == null) use(data, Talents.BLINK);
            }
            while (AREA.consumeClick()) {
                if (mc.screen == null && mc.player.isAlive() && !mc.player.isSpectator())
                    PacketDistributor.sendToServer(new WorkshopNet.Order(WorkshopNet.AREA, 0, 0));
            }
            while (MILL.consumeClick()) {
                if (mc.screen == null && mc.player.isAlive() && !mc.player.isSpectator()) {
                    if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                            && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                            && mc.level.getBlockEntity(hit.getBlockPos()) instanceof dev.ender3721.mcmod.MillEntity) {
                        PacketDistributor.sendToServer(new WorkshopNet.SetMill(hit.getBlockPos()));
                    } else mc.player.displayClientMessage(Component.translatable("mcmod.mill.aim"), true);
                }
            }
            while (BURST.consumeClick()) {
                if (mc.screen == null) use(data, Talents.BURST);
            }
            if (open && mc.screen == null && !mc.player.isSpectator() && mc.player.isAlive()) {
                mc.setScreen(new WorkshopScreen());
            }
        }
    }

    private FromDustClient() {}
}
