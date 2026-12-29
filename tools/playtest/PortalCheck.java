package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import dev.ender3721.mcmod.client.CompassScreen;
import java.nio.file.Files;
import java.util.Properties;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.structures.RuinedPortalStructure;
import org.lwjgl.glfw.GLFW;

/** Tests only the terrain of a fresh scratch world. No live save access. */
final class PortalCheck {
    static final Properties options = new Properties();
    static BlockPos origin, frame, loot;
    static long seed() throws Exception {
        var path = mc.gameDirectory.toPath().resolve("portal-preview.properties");
        if (Files.exists(path)) try (var in=Files.newInputStream(path)) { options.load(in); }
        return Long.parseLong(options.getProperty("seed", "1337"));
    }
    private static boolean frame(ServerPlayer p, BlockPos pos) {
        var state = p.level().getBlockState(pos);
        return state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN);
    }
    static void prepare(ServerPlayer p) {
        var w=p.serverLevel();
        p.getInventory().clearContent();
        p.getInventory().setItem(0,new ItemStack(Relics.COMPASS.get()));
        p.inventoryMenu.broadcastChanges();
        var at = options.containsKey("x") ? new BlockPos(Integer.parseInt(options.getProperty("x")),80,
                Integer.parseInt(options.getProperty("z"))) : p.blockPosition();
        origin=w.findNearestMapStructure(StructureTags.RUINED_PORTAL,at,32,false);
        require(origin!=null, "structure locator provided a coarse position");
        if (options.containsKey("x")) require(origin.getX()==at.getX() && origin.getZ()==at.getZ(), "specified coarse marker reproduced");
        var d=Progress.of(p);
        require(Compass.select(p,d,Compass.MINE),"choose a real mine first");
        var mine=RouteTest.center(p,Compass.MINE);
        RouteTest.platform(p,w,mine);
        d.exploration.visit(p,d);
        require(d.exploration.score()==1,"portal navigation unlocked by real mine visit");
        d.searchCooldown=0;
        var old=d.serializeNBT(p.registryAccess());
        old.putString("dimension",w.dimension().location().toString());
        old.putInt("route",Compass.RUIN);
        old.putInt("selected_route",Compass.RUIN);
        old.putLong("target",origin.asLong());
        d.deserializeNBT(p.registryAccess(), old);
        require(d.portal().kind()==PortalSite.Kind.AREA && !Compass.knowsHeight(d),"legacy target has unknown elevation");
        w.getChunkAt(origin); // neighbors should load naturally as the player approaches
        int y=w.getHeight(Heightmap.Types.WORLD_SURFACE,origin.getX(),origin.getZ());
        p.teleportTo(origin.getX()+.5,y+.2,origin.getZ()+.5);
        w.setDayTime(6200L);
        WorkshopNet.sync(p,false);
        log("standing at "+p.blockPosition()+" on the locator X/Z "+origin);
    }

    static void tick() {
        if (ticks>260) throw new AssertionError("failed to refine "+Progress.of(mc.player).portal());
        if (state==2) {
            if(ticks==1) server(PortalCheck::prepare);
            if(ticks>10 && ticks<60) {mc.player.setYRot(-117f);mc.player.setXRot(12);}
            var d=Progress.of(mc.player);
            if(ticks>55 && d.portal()!=null && d.portal().kind()==PortalSite.Kind.FRAME) {
                mc.getToasts().clear();mc.gui.getChat().clearMessages(true);
                frame=d.destination();
                loot=d.portal().chest();
                require(Compass.knowsHeight(d) && loot!=null,"frame + nearby loot chest synced");
                int dist=CompassScreen.distance(mc.player,d);
                int dy=mc.player.getBlockY()-frame.getY();
                log("actual target "+frame+" chest "+loot+" height difference "+dy+" three-dimensional distance "+dist);
                if (options.containsKey("chest")) {
                    require(options.getProperty("chest").equals(loot.getX()+","+loot.getY()+","+loot.getZ()),"actual buried chest exactly matches expected coordinates");
                    require(dy>15 && dist>=dy && dist>CompassScreen.horizontal(mc.player,d)+10,"underground target no longer shows arrival on surface");
                }
                server(p->{
                    var a=Progress.of(p);
                    require(frame(p,frame) && p.level().getBlockState(loot).is(Blocks.CHEST),"both real target blocks verified");
                    var copy=new Progress();
                    copy.deserializeNBT(p.registryAccess(),a.serializeNBT(p.registryAccess()));
                    require(copy.destination().equals(frame) && copy.portal().origin().equals(origin)
                            && loot.equals(copy.portal().chest()),"exact frame, chest and coarse start survive save");
                });
                next();
            }
        } else if(state==3) switch(ticks){
            case 5 -> capture("v5-portal-height");
            case 10 -> key(GLFW.GLFW_KEY_N);
            case 16 -> {require(mc.screen instanceof CompassScreen,"N opens portal picker");capture("v5-portal-picker");}
            case 19 -> mc.screen.onClose();
            case 23 -> server(p->{
                var d=Progress.of(p);d.searchCooldown=0;
                require(Compass.select(p,d,Compass.RUIN) && frame.equals(d.destination()),"explicit nearby search also resolves directly");
                WorkshopNet.sync(p,false);
            });
            // Let the initial terrain around the distant teleport finish generating.
            case 220 -> PowerCheck.reload();
        } else if(state==10) switch(ticks) {
            case 62 -> server(p->{
                var d=Progress.of(p);
                require(d.destination().equals(frame) && d.portal().chest().equals(loot) && d.portal().origin().equals(origin),
                        "reopened the same world with exact coordinates still present");
                var w=p.serverLevel();
                for(var start:w.getChunkAt(origin).getAllStarts().values())
                    if(start.isValid() && start.getStructure() instanceof RuinedPortalStructure)
                        for(var piece:start.getPieces()) {
                            var box=piece.getBoundingBox();
                            for(var b:BlockPos.betweenClosed(box.minX(),box.minY(),box.minZ(),box.maxX(),box.maxY(),box.maxZ()))
                                if(frame(p,b)) w.setBlockAndUpdate(b,Blocks.AIR.defaultBlockState());
                        }
                Compass.tick(p,d);
                require(loot.equals(d.destination()) && d.portal().kind()==PortalSite.Kind.CHEST,"chest fallback on dismantled ruin");
                w.setBlockAndUpdate(loot,Blocks.AIR.defaultBlockState());
                Compass.tick(p,d);
                RouteTest.platform(p,w,frame);
                d.exploration.visit(p,d);
                require(d.exploration.score()==2,"entering the generated ruin grants a point even without obsidian, chest or eye");
                require(d.portal().kind()==PortalSite.Kind.EMPTY,"no false frame or chest on exhausted ruin");
                require(Compass.select(p,d,Compass.CLEAR) && d.destination()==null && d.portal()==null,"clear removes both markers");
                WorkshopNet.sync(p,false);
            });
            case 137 -> finish();
        }
    }
}
