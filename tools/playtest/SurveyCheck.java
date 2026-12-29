package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.Compass.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdStructure;
import org.lwjgl.glfw.GLFW;

/** Visit a future site first and exercise the other two starter branches on real terrain. */
final class SurveyCheck {
    private static BlockPos home;
    private static void first(ServerPlayer p, int route) {
        var d=Progress.of(p);
        d.searchCooldown=0;
        require(Compass.select(p,d,route), "selected "+route);
        var real=RouteTest.center(p,route);
        RouteTest.platform(p,p.serverLevel(),real);
        Compass.tick(p,d);
        require(Compass.knowsHeight(d), "real structure Y for "+route);
        WorkshopNet.sync(p,false);
    }
    private static void start(ServerPlayer p) {
        RouteTest.init(p);
        var d=Progress.of(p);
        home=p.blockPosition();
        p.getInventory().add(new ItemStack(Items.ENDER_EYE));
        Compass.discoverEyes(p,d);
        var w=p.serverLevel();
        var at=w.findNearestMapStructure(StructureTags.EYE_OF_ENDER_LOCATED,home,32,false);
        var start=w.getChunkAt(at).getAllStarts().values().stream()
                .filter(st->st.isValid() && st.getStructure() instanceof StrongholdStructure).findFirst().orElseThrow();
        RouteTest.platform(p,w,start.getPieces().getFirst().getBoundingBox().getCenter());
    }
    static void tick() {
        switch (ticks) {
            case 1 -> server(SurveyCheck::start);
            case 47 -> server(p->{
                var d=Progress.of(p);
                require(d.has(Deed.STRONGHOLD) && d.has(Deed.EYES),"actual early stronghold and eye achievement");
                Deed.attach(p);
                require(d.exploration.score()==0 && !Compass.available(p.level(),d,RUIN)
                    && !Compass.available(p.level(),d,STRONGHOLD) && !Compass.available(p.server.getLevel(Level.END),d,CRYSTAL),
                    "early stronghold and eyes do not unlock any future destinations, even after reattachment");
                RouteTest.platform(p,p.server.getLevel(Level.NETHER),new BlockPos(0,100,0));
            });
            case 85 -> server(p->{
                var d=Progress.of(p);
                require(d.has(Deed.NETHER) && d.exploration.score()==0 && Deed.gate(d)==null,"Nether without any exploration still opens arm 6");
                require(!Compass.select(p,d,AUTO) && !Compass.select(p,d,FORTRESS),"Nether auto and manual search both locked");
                Workshop.process(p,new WorkshopNet.Order(WorkshopNet.UPGRADE,0,5));
                require(d.stage()==6 && d.exploration.score()==0,"purchased arm 6 independently");
                RouteTest.platform(p,p.server.overworld(),home.above(5));
            });
            case 125 -> server(p->first(p,TEMPLE));
            case 168 -> server(p->{
                var d=Progress.of(p);
                require(d.exploration.completed(TEMPLE) && d.exploration.score()==1 && !d.exploration.completed(MANSION),
                        "temple alone grants point one");
                first(p,MANSION);
            });
            case 210 -> server(p->{
                var d=Progress.of(p);
                require(d.exploration.score()==1 && d.exploration.completed(TEMPLE),"parallel sites do not skip portal");
                // Replay a migration of the same character without a journal.
                var tag=d.serializeNBT(p.registryAccess());
                tag.remove("first_site");tag.remove("exploration");
                d.deserializeNBT(p.registryAccess(),tag);
                Deed.attach(p);
                require(d.exploration.score()==0,"legacy vanilla milestones never synthesize visits");
                WorkshopNet.sync(p,false);
            });
            case 241 -> {
                var d=Progress.of(mc.player);
                require(d.exploration.score()==1 && d.exploration.completed(MANSION) && d.stage()==6,
                        "mansion alone grants point one, keeps purchased arm");
                mc.gui.getChat().clearMessages(true);
                mc.getToasts().clear();
                key(GLFW.GLFW_KEY_N);
            }
            case 250 -> capture("v6-explore-mansion");
            case 257 -> mc.screen.onClose();
            // Finish remote terrain generation before unloading the scratch save.
            case 515 -> server(p->p.server.saveEverything(true,true,true));
            case 540 -> finish();
        }
    }
}
