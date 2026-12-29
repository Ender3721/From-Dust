package dev.ender3721.mcmod;
import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.Economy.*;
import static dev.ender3721.mcmod.Factory.fund;
import static dev.ender3721.mcmod.Factory.upgrade;
import net.minecraft.core.BlockPos;
import dev.ender3721.mcmod.client.CompassScreen;
import net.minecraft.client.renderer.item.ItemProperties;
import org.lwjgl.glfw.GLFW;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

final class RouteTest {
    static BlockPos portal;
    static float before;
    static float direction(){
        var stack=mc.player.getMainHandItem();
        return ItemProperties.getProperty(stack,McMod.id("bearing")).call(stack,mc.level,mc.player,0);
    }
    static java.util.List<BlockPos> ring=new java.util.ArrayList<>();
    static void forgeEyes(ServerPlayer p,int n){
        var f=Forge.EYES;
        fund(p,f.cost(n));
        int was=p.getInventory().countItem(Items.ENDER_EYE);
        Workshop.process(p,new WorkshopNet.Order(WorkshopNet.FORGE,f.ordinal(),n));
        require(p.getInventory().countItem(Items.ENDER_EYE)==was+n*2,"forged "+(n*2)+" Eyes");
    }
    static void activate(ServerPlayer p){
        var l=p.serverLevel(); var inv=p.getInventory();
        require(inv.countItem(Items.ENDER_EYE)==12,"12 forged eyes available");
        inv.pickSlot(inv.findSlotMatchingItem(new ItemStack(Items.ENDER_EYE)));
        int used=0;
        for (var at:ring) {
            if (l.getBlockState(at).getValue(net.minecraft.world.level.block.EndPortalFrameBlock.HAS_EYE))continue;
            var hit=new BlockHitResult(at.getCenter(),net.minecraft.core.Direction.UP,at,false);
            var action=p.gameMode.useItemOn(p,l,p.getMainHandItem(),InteractionHand.MAIN_HAND,hit);
            if(!action.consumesAction())throw new AssertionError("eye on frame "+action);
            used++;
        }
        require(inv.countItem(Items.ENDER_EYE)==12-used,"filled natural frame, used "+used);
        int count=0;
        for(var at:BlockPos.betweenClosed(portal.offset(-1,0,-1),portal.offset(1,0,1)))
            if(l.getBlockState(at).is(Blocks.END_PORTAL))count++;
        require(count==9,"actually activated the 3x3 portal");
        inv.pickSlot(inv.findSlotMatchingItem(new ItemStack(Relics.COMPASS.get())));
        p.inventoryMenu.broadcastChanges();
    }
    static void platform(ServerPlayer p,ServerLevel l,BlockPos pos) {
        l.getChunkAt(pos);
        for (int x=-1;x<2;x++)for(int z=-1;z<2;z++) {
            l.setBlockAndUpdate(pos.offset(x,-1,z), Blocks.OBSIDIAN.defaultBlockState());
            for(int y=0;y<3;y++)l.setBlockAndUpdate(pos.offset(x,y,z),Blocks.AIR.defaultBlockState());
        }
        p.teleportTo(l,pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
        p.resetFallDistance();
    }
    static void checkAdv(ServerPlayer p, Deed deed){
        var holder=p.server.getAdvancements().get(McMod.id(deed.id()));
        require(holder!=null && p.getAdvancements().getOrStartProgress(holder).isDone() && Progress.of(p).has(deed),"actual advancement "+deed);
    }
    static void init(ServerPlayer p) {
        var d=Progress.of(p);
        require(!d.sandbox(),"vanilla seed has real objectives");
        for(var deed:Deed.values()) if(p.server.getAdvancements().get(McMod.id(deed.id()))==null)throw new AssertionError(deed.id());
        log(Deed.values().length+" adv definitions present");
        while(d.stage()<5)d.advance(Skill.ARM);
        while(d.level(Skill.STRIDE)<4)d.advance(Skill.STRIDE);
        Combat.apply(p);
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Relics.COMPASS.get()));
        var cost=Skill.ARM.price(5);
        fund(p,cost);
        require(Deed.gate(d)==Deed.NETHER && !Workshop.affordable(p,cost),"gate 6 requires Nether");
        long before=d.dust();
        Workshop.process(p,new WorkshopNet.Order(WorkshopNet.UPGRADE,0,5));
        require(d.dust()==before && d.stage()==5,"no bypass and no debit");
        p.inventoryMenu.broadcastChanges();
        WorkshopNet.sync(p,false);
    }
    static void use(int target) {
        server(p->{
            var d=Progress.of(p);d.searchCooldown=0;
            long start=System.nanoTime();
            Workshop.process(p,new WorkshopNet.Order(WorkshopNet.NAVIGATE,target,0));
            log("scan "+target+" = "+d.route()+" "+d.destination()+" ms="+((System.nanoTime()-start)/1000000));
            require(d.selectedRoute()==target && d.destination()!=null,"target acquired from in-game item");
        });
    }
    /** Move into the real generated structure picked by the compass. */
    static BlockPos center(ServerPlayer p, int tag) {
        var d = Progress.of(p);
        var world = p.serverLevel();
        var origin = d.portal() == null ? d.destination() : d.portal().origin();
        var chunk = world.getChunkAt(origin);
        var registry = world.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        for (var start : chunk.getAllStarts().values()) {
            if (start.isValid() && Exploration.identify(registry.wrapAsHolder(start.getStructure())) == tag)
                return start.getPieces().getFirst().getBoundingBox().getCenter();
        }
        if (d.siteLocated) return d.destination();
        throw new AssertionError("no real site "+tag+" at "+origin);
    }
    static BlockPos mine;
    static void tick(){
        var d=Progress.of(mc.player);
        if(ticks>620)throw new AssertionError("timeout "+state+" "+mc.screen);
        switch(state){
            case 2->{
                if(ticks==2)server(RouteTest::init);
                if(ticks==8){
                    server(p->{var data=Progress.of(p);
                        require(data.exploration.score()==0 && !Compass.select(p,data,Compass.STRONGHOLD) && data.destination()==null,"stage 1 server rejects premature stronghold");});
                    mc.getToasts().clear(); mc.gui.getChat().clearMessages(true);
                    mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND);
                }
                if(ticks==13) {
                    require(mc.screen instanceof CompassScreen && Compass.options(mc.level,d).length==6,"right click opens first batch");
                    capture("v6-explore-start");
                }
                if(ticks==16) mc.screen.keyPressed(GLFW.GLFW_KEY_1,0,0);
                if(ticks==29){
                    require(d.route()==Compass.MINE && d.destination()!=null,"first auto target is a mine");
                    mc.getToasts().clear();mc.gui.getChat().clearMessages(true);
                    before=direction();require(before>0,"needle property registered "+before);
                    capture("v6-auto-mine");
                }
                if(ticks==34)mc.player.setYRot(mc.player.getYRot()+90);
                if(ticks==40){
                    float change=Math.abs(direction()-before);
                    require(change==.25F||change==.75F,"90 degree turn changes needle "+before+" -> "+direction());
                    capture("v4-turned");
                }
                if(ticks==44)use(Compass.VILLAGE);
                if(ticks==51) {
                    require(d.route()==Compass.VILLAGE,"village located");
                    key(GLFW.GLFW_KEY_N);
                }
                if(ticks==56){require(mc.screen instanceof CompassScreen,"N opens menu");mc.screen.keyPressed(GLFW.GLFW_KEY_6,0,0);}
                if(ticks==64){
                    require(d.route()==Compass.HOME,"home located");
                    server(p->{
                        checkAdv(p,Deed.COMPASS);
                        var data=Progress.of(p);
                        require(!Compass.select(p,data,Compass.RUIN) && !Compass.select(p,data,Compass.STRONGHOLD),
                            "client cannot request locked searches");
                    });
                    use(Compass.MINE);
                    server(p->{
                        var w=p.serverLevel();
                        mine=center(p,Compass.MINE);
                        var above=w.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,mine);
                        platform(p,w,above.above(25));
                    });
                }
                if(ticks==111) {
                    require(d.exploration.score()==0 && Compass.knowsHeight(d) && d.destination().equals(mine),
                            "standing above the true mine detects Y but does not grant a visit");
                    capture("v6-mine-height");
                    server(p->{
                        p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
                        require(!p.isHolding(Relics.COMPASS.get()),"not holding compass");
                        platform(p,p.serverLevel(),mine);
                    });
                }
                if(ticks==136) {
                    require(d.exploration.score()==1 && d.exploration.completed(Compass.MINE),"mine grants exactly one point without holding compass");
                    server(p->{
                        var data=Progress.of(p);
                        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Relics.COMPASS.get()));
                        p.inventoryMenu.broadcastChanges();
                        require(Compass.available(p.level(),data,Compass.RUIN) && !Compass.available(p.level(),data,Compass.STRONGHOLD),"only next route unlocked");
                    });
                }
                if(ticks==143) key(GLFW.GLFW_KEY_N);
                if(ticks==150) {
                    require(mc.screen instanceof CompassScreen,"exploration picker updated");
                    capture("v6-explore-ruin");mc.screen.onClose();
                }
                if(ticks==153) use(Compass.AUTO);
                if(ticks==162) {
                    require(d.route()==Compass.RUIN,"ruin is second stop");
                    server(p->{var c=center(p,Compass.RUIN);platform(p,p.serverLevel(),c);});
                }
                if(ticks==190) {
                    require(d.exploration.score()==2 && d.exploration.completed(Compass.RUIN),"ruin reached, no ender eyes");
                    key(GLFW.GLFW_KEY_N);
                }
                if(ticks==199) {
                    require(mc.screen instanceof CompassScreen,"next step visible");
                    capture("v6-explore-fortress");mc.screen.onClose();
                    server(p->{platform(p,p.server.getLevel(Level.NETHER),new BlockPos(0,65,0));});
                    next();
                }
            }
            case 3->{
                if(ticks==40){
                    require(mc.level.dimension()==Level.NETHER,"in the Nether");
                    server(p->{
                        checkAdv(p,Deed.NETHER);var progress=Progress.of(p);
                        require(Deed.gate(progress)==null,"gate 6 now open");
                        require(progress.exploration.score()==2 && Compass.available(p.level(),progress,Compass.FORTRESS) && !Compass.available(p.server.overworld(),progress,Compass.STRONGHOLD),"stage 2 fortress only");
                        Workshop.process(p,new WorkshopNet.Order(WorkshopNet.UPGRADE,0,5));
                        require(progress.stage()==6 && Deed.gate(progress)==Deed.STRONGHOLD,"level 6 charged, stronghold required");
                    });
                }
                if(ticks==46) use(Compass.AUTO);
                if(ticks==55){
                    require(d.route()==Compass.FORTRESS && d.destination()!=null,"fortress found");
                    capture("route-fortress");
                    server(p->{
                        var here=Progress.of(p).destination();var world=p.serverLevel();
                        world.getChunkAt(here);
                        var starts=world.structureManager().startsForStructure(new ChunkPos(here),s->s instanceof net.minecraft.world.level.levelgen.structure.structures.NetherFortressStructure);
                        require(!starts.isEmpty(),"locator corresponds to an actual fortress");
                        platform(p,world,starts.getFirst().getPieces().getFirst().getBoundingBox().getCenter());
                    });
                }
                if(ticks==104){
                    server(p->{
                        checkAdv(p,Deed.FORTRESS);
                        var progress=Progress.of(p);
                        require(progress.exploration.score()==3 && !progress.has(Deed.EYES)
                                && Compass.available(p.server.overworld(),progress,Compass.STRONGHOLD),"actual fortress area unlocks stronghold without eyes");
                        require(Compass.knowsHeight(progress),"fortress resolves actual height");
                        var ow=p.server.overworld();
                        var start=ow.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,ow.getSharedSpawnPos());
                        platform(p,ow,start.above(4));
                    });next();
                }
            }
            case 4->{
                if(ticks==21)server(p->forgeEyes(p,4));
                if(ticks==30){require(d.exploration.score()==3,"eyes preserve score");key(GLFW.GLFW_KEY_N);}
                if(ticks==36){require(mc.screen instanceof CompassScreen && Compass.options(mc.level,d).length==8,"expanded list");
                    mc.getToasts().clear();mc.gui.getChat().clearMessages(true);capture("v6-explore-stronghold");}
                if(ticks==39)mc.screen.onClose();
                if(ticks==42) use(Compass.AUTO);
                if(ticks==57){
                    require(d.route()==Compass.STRONGHOLD || d.route()==Compass.ROOM,"auto stronghold");
                    server(p->{
                        var pos=Progress.of(p).destination();var ow=p.serverLevel();ow.getChunkAt(pos);
                        var surface=ow.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos);
                        platform(p,ow,surface.above(4));
                    });
                }
                if(ticks==112){
                    require(d.route()==Compass.ROOM && d.destination()!=null,"portal room automatic refinement");
                    server(p->{
                        var pos=Progress.of(p).destination();var ow=p.serverLevel();
                        int frames=0;
                        for(var at:BlockPos.betweenClosed(pos.offset(-11,-6,-11),pos.offset(11,6,11)))
                            if(ow.getBlockState(at).is(Blocks.END_PORTAL_FRAME)){frames++;ring.add(at.immutable());}
                        require(frames==12,"all 12 portal frames found at marker");
                        portal=new BlockPos(ring.stream().mapToInt(BlockPos::getX).sum()/12,ring.get(0).getY(),ring.stream().mapToInt(BlockPos::getZ).sum()/12);
                        log("frames centered at "+portal);
                        var entry=portal.offset(0,1,4);
                        // Place the camera in the room without touching the frames.
                        platform(p,ow,entry);
                        p.teleportTo(ow,entry.getX()+.5,entry.getY(),entry.getZ()+.5,180,29);
                        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,3000,0,false,false));

                    });
                }
                if(ticks==124)server(p->forgeEyes(p,2));
                if(ticks==137)server(RouteTest::activate);
                if(ticks==145){mc.gui.getChat().clearMessages(true);mc.getToasts().clear();}
                if(ticks==158)capture("route-room");
                if(ticks==170){
                    server(p->{
                        checkAdv(p,Deed.STRONGHOLD);
                        require(Progress.of(p).exploration.score()==4,"entered natural stronghold before opening End gate");
                        require(Deed.gate(Progress.of(p))==null,"gate 7 now open");
                        upgrade(p,Skill.ARM);
                        require(Deed.gate(Progress.of(p))==Deed.DRAGON,"star needs dragon");
                        p.teleportTo(portal.getX()+.5,portal.getY()+.25,portal.getZ()+.5);
                    });next();
                }
            }
            case 5->{
                if(ticks==45){
                    require(mc.level.dimension()==Level.END,"went through activated End portal");
                    server(p->{
                        var at=new BlockPos(20,94,0);
                        platform(p,p.serverLevel(),at);
                        p.teleportTo(p.serverLevel(),20.5,94,.5,-90,-13);
                    });
                }
                if(ticks==75){
                    require(mc.level.dimension()==Level.END && d.exploration.score()==5,"exploration complete with End options");
                    server(p->{checkAdv(p,Deed.END);var l=p.serverLevel();
                        var dragons=l.getDragons();
                        log("end dragons="+dragons.size()+" crystals="+l.getEntitiesOfClass(EndCrystal.class,new AABB(p.blockPosition()).inflate(160)).size());});
                    use(Compass.AUTO);
                }
                if(ticks==95) {mc.getToasts().clear();mc.gui.getChat().clearMessages(true);}
                if(ticks==110){
                    require(d.route()==Compass.CRYSTAL,"End prioritizes crystals");
                    mc.getToasts().clear();mc.gui.getChat().clearMessages(true);
                    capture("route-crystal");
                }
                if(ticks==119){
                    server(p->{
                        var l=p.serverLevel();
                        for(var e:l.getEntitiesOfClass(EndCrystal.class,new AABB(p.blockPosition()).inflate(160))) e.discard();
                        require(!l.getDragons().isEmpty(),"natural Ender Dragon present");
                    });
                }
                if(ticks==155){
                    require(d.route()==Compass.DRAGON,"compass switched to dragon");
                    server(p->{
                        var dragons=p.serverLevel().getDragons(); var dragon=dragons.getFirst();
                        dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_SCANNING);
                        require(dragon.hurt(dragon.head,p.damageSources().playerAttack(p),10000f),"final hit landed");
                        log("dragon health "+dragon.getHealth());
                    });
                }
                if(ticks==420) {
                    server(p->{
                        checkAdv(p,Deed.DRAGON);
                        require(p.getInventory().countItem(Relics.III.get())==8,"one-time dragon bonus");
                        checkAdv(p,Deed.ONE_STRIKE);
                        require(Tuning.cores(p)==2,"first dragon plus one-time one-strike bonus");
                        Deed.attach(p);Deed.DRAGON.award(p);
                        require(Tuning.cores(p)==2,"no duplicate first reward on attach");
                        require(Deed.gate(Progress.of(p))==null,"no gate after dragon");
                        upgrade(p,Skill.ARM);
                        checkAdv(p,Deed.STAR);
                    });
                    next();
                }
            }
            case 6->{
                if(ticks==9){
                    require(d.stage()==8 && d.boost()==1 && !d.learned(Talents.BURST) && d.has(Deed.DRAGON),"synced completion");
                    finish();
                }
            }
        }
    }
}
