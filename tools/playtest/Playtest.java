package dev.ender3721.mcmod;

import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;
import com.mojang.blaze3d.platform.InputConstants;

@EventBusSubscriber(modid = "mcmod", value = Dist.CLIENT)
public final class Playtest {
    private static final long DEADLINE = System.nanoTime() + 900_000_000_000L;
    static int state, ticks;
    static final String phase = System.getProperty("mcmod.check");
    static String worldName;
    static Minecraft mc;
    static boolean hidden;
    @SubscribeEvent
    public static void trialTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if ("finale".equals(phase) && event.getEntity() instanceof ServerPlayer p) FinaleCheck.defend(p);
    }
    static void log(String message) { System.out.println("DUST_CHECK " + message); }
    static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        log("ok " + message);
    }
    static void next() { state++; ticks=0; log("stage "+state); }
    static void key(int k) {
        KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(k));
    }
    static void click(int dx, int dy) {
        var s=mc.screen;
        int w=Math.min(382,s.width-12);
        s.mouseClicked((s.width-w)/2+dx, (s.height-222)/2+dy,0);
    }
    static void capture(String id) {
        Screenshot.grab(mc.gameDirectory,id+".png",mc.getMainRenderTarget(),msg->log("picture "+id));
    }
    static void server(Consumer<ServerPlayer> action) {
        var integrated = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        integrated.submit(() -> action.accept(integrated.getPlayerList().getPlayer(uuid))).join();
    }
    static void finish() {
        log("PASS "+phase);
        state=-1;
        mc.stop();
    }
    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if(phase==null || state<0) return;
        mc=Minecraft.getInstance();
        if(!hidden){GLFW.glfwHideWindow(mc.getWindow().getWindow());hidden=true;}
        try {
            if (System.nanoTime()>DEADLINE) throw new AssertionError("timeout "+state+" "+mc.screen);
            if (state==0) {
                if (mc.screen instanceof TitleScreen && mc.getOverlay()==null) {
                    next();
                    boolean normal=phase.equals("strike") || phase.equals("survey") || phase.equals("route") || phase.equals("portal");
                    boolean enemies=phase.equals("score") || phase.equals("trialcraft") || phase.equals("waves") || phase.equals("outcome") || phase.equals("collision") || phase.equals("meridian") || phase.equals("finale") || phase.equals("trial") || phase.equals("lord") || phase.equals("personal") || phase.equals("pursuit") || phase.equals("arena") || phase.equals("wild");
                    worldName="check-"+phase+"-"+System.currentTimeMillis();
                    log("world " + worldName);
                    var level=new LevelSettings(phase.equals("meridian")?"寸土工坊 · 终焉试炼":"Dust QA",GameType.SURVIVAL,false,
                            enemies ? Difficulty.NORMAL : Difficulty.PEACEFUL,false,new GameRules(),WorldDataConfiguration.DEFAULT);
                    mc.createWorldOpenFlows().createFreshLevel(worldName,level,new WorldOptions(phase.equals("portal") ? PortalCheck.seed() : 1337L,normal,false),
                        registry->registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(normal ? WorldPresets.NORMAL : WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);
                }
                return;
            }
            if (state == 9 && (phase.equals("creative") || phase.equals("collision") || phase.equals("ledger") || phase.equals("trial") || phase.equals("layout") || phase.equals("reforge") || phase.equals("portal") || phase.equals("domain") || phase.equals("powers") || phase.equals("tuning") || phase.equals("learn") || phase.equals("wings") || phase.equals("night") || phase.equals("packs") || phase.equals("slices") || phase.equals("factory") || phase.equals("earth") || phase.equals("arena")) && mc.screen instanceof TitleScreen && mc.getOverlay()==null) {
                next();
                mc.createWorldOpenFlows().openWorld(worldName, () -> {throw new AssertionError("reopen failed");});
                return;
            }
            if (state==10 && worldName!=null && worldName.startsWith("check-")
                    && mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen confirm) {
                log("experimental dimension confirmation in scratch world "+worldName);
                for(var child:confirm.children()) if (child instanceof net.minecraft.client.gui.components.Button b
                        && b.getMessage().getString().equals(net.minecraft.network.chat.Component
                            .translatable("selectWorld.backupJoinConfirmButton").getString())) {
                    b.onPress();
                    return;
                }
                throw new AssertionError("missing back up and load button");
            }
            if (mc.player == null || mc.level == null || mc.getOverlay() != null) return;
            if(state==1) {
                if(mc.screen==null && mc.player.onGround() && ++ticks > 22) {
                    log("ready "+mc.player.blockPosition()+" gui "+mc.getWindow().getGuiScaledWidth()+"x"+mc.getWindow().getGuiScaledHeight()+" grabbed "+mc.mouseHandler.isMouseGrabbed());
                    next();
                }
                return;
            }
            ++ticks;
            switch(phase) {
                case "loot" -> ChestCheck.tick();
                case "benefits" -> BenefitsCheck.tick();
                case "creative" -> CreativeCheck.tick();
                case "strike" -> StrikeCheck.tick();
                case "ledger" -> LedgerCheck.tick();
                case "meridian" -> MeridianMap.tick();
                case "finale" -> FinaleCheck.tick();
                case "export" -> ExportCheck.tick();
                case "finalgear" -> FinalGearCheck.tick();
                case "collision" -> CollisionCheck.tick();
                case "outcome" -> OutcomeCheck.tick();
                case "waves" -> WavesCheck.tick();
                case "score" -> ScoreCheck.tick();
                case "trialcraft" -> TrialCraftCheck.tick();
                case "trial" -> TrialCheck.tick();
                case "layout" -> LayoutCheck.tick();
                case "reforge" -> RefinementCheck.tick();
                case "survey" -> SurveyCheck.tick();
                case "tuning" -> TuningCheck.tick();
                case "lord" -> LordCheck.tick();
                case "learn" -> AbilityCheck.learn();
                case "drain" -> AbilityCheck.drain();
                case "powers","foods","wings","night" -> PowerCheck.tick();
                case "domain" -> DomainCheck.tick();
                case "supplies" -> SuppliesCheck.tick();
                case "personal" -> PersonalCheck.tick();
                case "light", "snow" -> LandscapeCheck.tick();
                case "bench" -> BenchCheck.tick();
                case "earth" -> Earth.tick();
                case "arena" -> Arena.tick();
                case "wild" -> Wild.tick();
                case "slices" -> Slices.tick();
                case "blink" -> BlinkTest.tick();
                case "materials" -> Materials.tick();
                case "gear" -> GearCheck.tick();
                case "packs" -> PackCheck.tick();
                case "modes" -> ModeTest.tick();
                case "pursuit" -> Pursuit.tick();
                case "route" -> RouteTest.tick();
                case "portal" -> PortalCheck.tick();
                case "factory" -> Factory.tick();
                default -> throw new AssertionError("unknown "+phase);
            }
        } catch(Throwable t) {
            t.printStackTrace();
            log("FAIL "+state+" "+t);
            state=-1;
            mc.stop();
        }
    }
}
