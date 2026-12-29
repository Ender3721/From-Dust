package dev.ender3721.probe;

import dev.ender3721.mcmod.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.platform.InputConstants;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import org.lwjgl.glfw.GLFW;

@Mod("dust_verifier")
@EventBusSubscriber(modid = "dust_verifier",value = Dist.CLIENT)
public final class Visit {
    // Loaded only by tools/packagetest. Require the dedicated throwaway profile
    // before driving any GUI, including Minecraft's experimental-world dialog.
    private static boolean scratch;
    static long deadline = System.nanoTime() + 165_000_000_000L;
    static int elapsed, frames; static boolean hidden;
    static Minecraft mc;
    static long output0, dust0, firstInChests;
    static int mode, xpBefore;
    static boolean rally;
    static Vec3 initial;
    static BlockPos first,base=new BlockPos(-134,119,-141);
    static Creeper elite,normal;
    static void check(boolean b, String note) {
        if (!b) throw new AssertionError(note);
        System.out.println("PACKAGED ok " + note);
    }
    static void key(int code){ KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(code)); }
    static void capture(String name){ Screenshot.grab(mc.gameDirectory,name+".png",mc.getMainRenderTarget(),c->{}); }
    static void server(Consumer<ServerPlayer> action){
        var s=mc.getSingleplayerServer();var id=mc.player.getUUID();
        s.submit(()->action.accept(s.getPlayerList().getPlayer(id))).join();
    }
    static void finish(){
        System.out.println("PACKAGED PASS mode "+mode);frames=-1;mc.stop();
    }
    static void simulateHeld(boolean pressed) {
        try {
            // Only the hidden test client's input state. Do not touch the real system cursor.
            var f=net.minecraft.client.MouseHandler.class.getDeclaredField("mouseGrabbed");
            f.setAccessible(true);
            f.setBoolean(mc.mouseHandler,pressed);
            mc.options.keyAttack.setDown(pressed);
            if(pressed) KeyMapping.click(InputConstants.Type.MOUSE.getOrCreate(0));
        } catch(ReflectiveOperationException x){throw new IllegalStateException(x);}
    }
    static void checkNew() {
        var p=mc.player;var d=Progress.of(p);
        switch(frames){
            case 30 -> {
                check(d.stage()==0 && d.dust()==0 && p.getInventory().isEmpty(),"fresh character");
                check(!d.sandbox() && mc.level.getBlockState(p.blockPosition().below()).is(Blocks.GRASS_BLOCK),"normal seed on grass");
                first=p.blockPosition().below();
                p.setXRot(90f);
            }
            case 40 -> simulateHeld(true);
            case 63 -> {
                simulateHeld(false);
                check(Cuts.depth(mc.level, first, mc.level.getBlockState(first))==1 && d.dust()==1,"first real 1/64 with attack held");
                capture("first-chip");

            }
            case 85 -> {
                check(Cuts.depth(mc.level, first, mc.level.getBlockState(first))==1 && d.dust()==1,"release freezes first chip");
                key(GLFW.GLFW_KEY_G);
            }
            case 95 -> {
                check(mc.screen instanceof dev.ender3721.mcmod.client.WorkshopScreen,"G panel");
                mc.screen.keyPressed(GLFW.GLFW_KEY_6,0,0);
            }
            case 106 -> capture("begin");
            case 112 -> mc.screen.onClose();
            case 121 -> finish();
        }
    }
    static long boxes(ServerPlayer p) {
        var world=p.serverLevel();
        int total=0,count=0;
        for(int x:new int[]{-11,11})for(int z=-6;z<=6;z+=4) {
            var at=base.offset(x,2,z);
            if(world.getBlockEntity(at) instanceof MillEntity m && world.getBlockEntity(at.below()) instanceof ChestBlockEntity c){
                int n=c.countItem(Workshop.product(m.line));
                var tag=m.saveWithoutMetadata(world.registryAccess());
                if(n<32 || m.mode()!=Economy.Mode.PRODUCE || !tag.getUUID("owner").equals(p.getUUID()))throw new AssertionError("bad mill owner or stock "+m.line);
                count++;total+=n;
            }
        }
        check(count==8,"8 working lines and matching owners, "+total+" items");
        return total;
    }
    static Creeper spawn(ServerPlayer p, boolean strong){
        var w=p.serverLevel();
        var at=base.offset(strong?11:-11,1,15);
        for(Direction dir:Direction.Plane.HORIZONTAL)w.setBlockAndUpdate(at.relative(dir),Blocks.GLASS.defaultBlockState());
        var c=EntityType.CREEPER.create(w,null,at,strong?MobSpawnType.NATURAL:MobSpawnType.COMMAND,false,false);
        c.setNoAi(true);
        check(w.addFreshEntity(c),"test subject in scratch world");
        if(strong)check(c.getMaxHealth()>40 && c.getPersistentData().getInt("mcmod.power")==6,"new creeper scaled to threat 6");
        else check(c.getMaxHealth()==20 && !c.getPersistentData().contains("mcmod.power"),"command control remains vanilla");
        c.ignite();return c;
    }
    static void checkExplosion(ServerPlayer p){
        check(elite.isRemoved() && normal.isRemoved(),"both creepers detonated");
        int safe=0,control=0;
        for(Direction dir:Direction.Plane.HORIZONTAL){
            if(p.serverLevel().getBlockState(base.offset(11,1,15).relative(dir)).is(Blocks.GLASS))safe++;
            if(p.serverLevel().getBlockState(base.offset(-11,1,15).relative(dir)).is(Blocks.GLASS))control++;
        }
        check(safe==4 && control<4, "glass survived buffed blast "+safe+"/4, vanilla control "+control+"/4");
    }
    static void panelClick(int x,int y){
        var screen=mc.screen;
        int width=Math.min(382,screen.width-12);
        screen.mouseClicked((screen.width-width)/2+x,(screen.height-222)/2+y,0);
    }

    static void testPost(){
        var p=mc.player;var d=Progress.of(p);
        if(frames==32) {
            initial=p.position();
            check(initial.distanceTo(new Vec3(-133.5,123,-125.16))<.5,"player on outpost deck");
            check(d.stage()==5 && d.built()==8 && d.threat()==6 && !d.sandbox(),"saved arm and threat");
            check(p.getMaxHealth()==26 && p.getHealth()==26 && p.getMainHandItem().is(Relics.COMPASS.get()),"equipment and max HP");
            output0=d.output();dust0=d.dust();
            mc.getToasts().clear();mc.gui.getChat().clearMessages(true);
            server(s->{firstInChests=boxes(s);elite=spawn(s,true);normal=spawn(s,false);});
        }
        if(frames==36) {
            check(!d.learned(Talents.BLINK) && !d.learned(Talents.NIGHT) && d.upkeep()==0,"no free powers on old map");
            key(GLFW.GLFW_KEY_K);
        }
        if(frames==45)panelClick(50,61+16*Talents.BLINK);
        if(frames==50){capture("blink-offer");panelClick(242,178);}
        if(frames==61){
            check(d.learned(Talents.BLINK) && !d.learned(Talents.NIGHT) && d.blink()==0,"bought blink only");
            mc.screen.onClose();
        }
        if(frames==69)capture("arrival");
        if(frames==82){
            server(Visit::checkExplosion);
            key(GLFW.GLFW_KEY_R);
        }
        if(frames==115){
            check(initial.distanceTo(p.position())>10 && d.blink()>0 && d.has(Deed.BLINK),"R blinks from deck");
            check(p.isAlive() && p.onGround(),"gravity landed on arena");
        }
        if(frames==168){
            check(d.output()>output0 && d.dust()+AbilityCost.of(Talents.BLINK).unlock()+AbilityCost.of(Talents.BLINK).start()>dust0,"real production and dust after reload");
            server(s->check(boxes(s)>firstInChests,"stock rises after restart"));
        }
        if(frames >= 169 && !rally && d.pursuing()>0) {
            rally=true; elapsed=frames;
            mc.getToasts().clear();
            server(s->{
                var hunters=s.serverLevel().getEntitiesOfClass(Hunter.class,new AABB(s.blockPosition()).inflate(26),
                        h->h.getTarget()==s && h.rank()==6);
                check(!hunters.isEmpty(),"automatic pursuit after previous save import, rank 6, "+hunters.size()+" nearby");
                for (var h:hunters) System.out.println("PACKAGED distance "+h.distanceTo(s));
            });
        }
        if(!rally && frames>560)throw new AssertionError("no nearby hunters by 28s");
        if(!rally)return;
        switch(frames-elapsed){
            case 4 -> capture("pursuit");
            case 6 -> key(GLFW.GLFW_KEY_G);
            case 11 -> {
                check(mc.screen instanceof dev.ender3721.mcmod.client.WorkshopScreen,"G opens packaged jar");
                mc.screen.keyPressed(GLFW.GLFW_KEY_4,0,0);
            }
            case 14 -> {
                var screen=mc.screen;int width=Math.min(382,screen.width-12);
                screen.mouseClicked((screen.width-width)/2+46,(screen.height-222)/2+180,0);
            }
            case 20 -> capture("auto-chase");
            case 23 -> {
                mc.screen.onClose();
                server(s->{
                    var hunters=s.serverLevel().getEntitiesOfClass(Hunter.class,new AABB(s.blockPosition()).inflate(30),h->h.pursuing(s));
                    check(!hunters.isEmpty(),"hunters track THIS player without acceptance");
                    for (var h:hunters) h.discard();
                });
            }
            case 31 -> server(s->{
                var pos=base.offset(0,1,-13);
                check(s.serverLevel().getBlockState(pos).is(Blocks.NETHER_PORTAL),"live portal");
                s.teleportTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5);
            });
            case 182 -> {
                check(mc.level.dimension()==Level.NETHER&&d.has(Deed.NETHER),"used outpost portal");
                server(s->{s.setShiftKeyDown(true); s.getMainHandItem().use(s.level(),s,InteractionHand.MAIN_HAND); s.setShiftKeyDown(false);});
            }
            case 212 -> {
                check(d.exploration.score()==0 && !dev.ender3721.mcmod.Compass.available(mc.level,d,dev.ender3721.mcmod.Compass.FORTRESS),
                        "a built Nether portal does not skip exploration");
                check(Deed.gate(d)==null && d.stage()==5,"built portal opens the Stage 6 arm upgrade independently of survey");
                check(p.isAlive(),"safe Nether arrival");
                mc.getToasts().clear();mc.gui.getChat().clearMessages(true);
                capture("nether");
            }
            case 224 -> finish();
        }
    }
    static void testArmory(){
        var p=mc.player; var d=Progress.of(p);
        if(frames==32) {
            check(!d.sandbox() && d.built()==8 && Gear.worn(p).set()==2, "equipped full II armor + 8 production lines");
            check(p.getInventory().getItem(25).is(Backpacks.NORMAL.get())
                && p.getInventory().getItem(26).is(Backpacks.INFINITE.get())
                && p.getInventory().getItem(27).is(Backpacks.ADVANCED.get()),"3 backpack tiers");
            server(s->{
                firstInChests=boxes(s);
                var c=(ChestBlockEntity)s.serverLevel().getBlockEntity(base.offset(0,4,13));
                for (int t=1;t<=3;++t)for(var kind:Gear.Kind.values())
                    if(!c.getItem((t-1)*9+kind.ordinal()).is(Gear.item(kind,t)))throw new AssertionError("wrong gear "+kind+" "+t);
                check(c.getContainerSize()==27,"27 pieces of gear");
                var pos=base.offset(7,1,7);
                check(Cuts.depth(s.serverLevel(),pos,s.serverLevel().getBlockState(pos))==48,"server chunk still cut after import");
            });
            check(p.getInventory().getItem(7).is(Relics.DOMAIN.get()) && FoodCraft.count(p,0)==128
                && Workshop.packed(p,Economy.Material.DIAMOND)==16,"armory kit, key, food, bag page 8");
            key(GLFW.GLFW_KEY_M);
        }
        if(frames==55) {
            var at=base.offset(7,1,7);
            check(Cuts.depth(mc.level,at,mc.level.getBlockState(at))==48,"client sync stored cuts");
            check(d.wide(),"M switches 3 by 3");
            mc.getToasts().clear();mc.gui.getChat().clearMessages(true);
            capture("trial-kit");
            key(GLFW.GLFW_KEY_G);
        }
        if(frames==67) {
            check(mc.screen instanceof dev.ender3721.mcmod.client.WorkshopScreen,"G works in armory");
            mc.screen.onClose();
        }
        if(frames==75)key(GLFW.GLFW_KEY_K);
        if(frames==84) {
            check(mc.screen instanceof dev.ender3721.mcmod.client.WorkshopScreen,"K opens abilities");
            panelClick(50,61+16*Talents.NIGHT);
        }
        if(frames==88){capture("armory-powers");panelClick(215,178);}
        if(frames==93){
            check(d.learned(Talents.NIGHT) && !d.night(),"unlocked night vision starts off");
            mc.screen.onClose();
        }
        if(frames==95)key(GLFW.GLFW_KEY_LEFT_ALT);
        if(frames==101) {
            check(mc.screen!=null && mc.screen.getClass().getSimpleName().equals("AbilityWheel"),"Alt opens radial wheel");
            capture("trial-wheel");
            mc.screen.onClose();
        }
        if(frames==112) {
            key(GLFW.GLFW_KEY_G);
        }
        if(frames==119)mc.screen.keyPressed(GLFW.GLFW_KEY_3,0,0);
        if(frames==126) {
            var s=mc.screen;int width=Math.min(382,s.width-12);
            s.mouseClicked((s.width-width)/2+51,(s.height-222)/2+125,0);
        }
        if(frames==132) {
            xpBefore=p.totalExperience;
            capture("trial-forge");
            var s=mc.screen;int width=Math.min(382,s.width-12);
            s.mouseClicked((s.width-width)/2+212,(s.height-222)/2+180,0);
        }
        if(frames==145) {
            check(p.totalExperience==xpBefore+32,"one tier III batch credits exactly 32 XP in player HUD");
            capture("trial-xp");
            check(Workshop.packed(p,Economy.Material.DIAMOND)==14,"actual G recipe used two diamonds from last page");
            mc.screen.onClose();
        }
        if(frames==150) {
            server(s->{
                check(boxes(s)>firstInChests, "stock rises while wearing tier II");
                var at=base.offset(0,1,0);
                s.teleportTo(at.getX()+.5,at.getY(),at.getZ()+.5);
                s.getInventory().selected=7;
                s.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(7));
            });
        }
        if(frames==167) {
            check(p.getMainHandItem().is(Relics.DOMAIN.get()),"key equipped on client");
            p.setXRot(14);
            mc.gameMode.useItem(p,InteractionHand.MAIN_HAND);
        }
        if(frames==182) {
            mc.getToasts().clear();mc.gui.getChat().clearMessages(true);
            capture("trial-sweep-early");
        }
        if(frames==200) {
            server(s->{
                check(s.level().dimension()==Level.OVERWORLD && Progress.of(s).domainEntry()!=null,
                        "one use starts the moving boundary");
            });
            capture("trial-sweep");
        }
        if(frames==248) {
            check(mc.level.dimension()==Domain.KEY,"one use enters freshly added dimension");
            server(s->{
                int boxes=0;
                for(int x:new int[]{-11,11})for(int z=-6;z<=6;z+=4) {
                    var at=base.offset(x,2,z);
                    var from=s.server.overworld();
                    from.getChunkAt(at);
                    if(from.getBlockEntity(at)==null && from.getBlockEntity(at.below()) instanceof ChestBlockEntity)
                        boxes++;
                }
                check(boxes==8,"all 8 transferred and no original chest removed");
                check(s.server.getLevel(Domain.KEY)!=null,"dimension registered for old world");
            });
            int mills=0;
            for(int x=-16;x<32;x++)for(int z=-16;z<32;z++)
                if(mc.level.getBlockEntity(new BlockPos(x,66,z)) instanceof MillEntity) mills++;
            check(mills==8,"8 client-visible mills on new island");
            mc.getToasts().clear();mc.gui.getChat().clearMessages(true);
            p.setXRot(13);
        }
        if(frames==260)capture("trial-domain");
        if(frames==264)mc.gameMode.useItem(p,InteractionHand.MAIN_HAND);
        if(frames==310) {
            check(mc.level.dimension()==Level.OVERWORLD && p.position().distanceTo(base.getCenter())<2,"domain return from old save");
            finish();
        }
    }
    private static void testMeridian(){
        var d=Progress.of(mc.player);
        switch(frames){
            case 31 -> {
                check(mc.level.dimension()==Domain.KEY && d.domainSlot()==0 && d.level(Economy.Skill.DRIVE)==6,
                        "saved demo is inside its own factory");
                check(mc.player.getInventory().countItem(SummoningCore.METAL.get().asItem())==8 && mc.player.getMainHandItem().is(SummoningCore.CORE.get().asItem()),
                        "ready core and materials for a second attempt");
                server(p->{
                    int mills=0;
                    for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)
                        for(var b:p.serverLevel().getChunk(x,z).getBlockEntities().values()){
                            if (!(b instanceof MillEntity mill)) continue;
                            check(mill.saveWithoutMetadata(p.registryAccess()).getUUID("owner").equals(p.getUUID()),"owner "+mill.getBlockPos());
                            mills++;
                        }
                    check(mills==33 && Progress.of(p).forecast()>0,"33 active owned mills on nine chunks");
                    check(p.level().getBlockState(new BlockPos(8,64,8)).is(Blocks.SEA_LANTERN),"arrival lamp");
                });
                mc.getToasts().clear();mc.gui.getChat().clearMessages(true);
            }
            case 45 -> capture("summoning");
            case 50 -> {
                check(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult h && h.getBlockPos().equals(new BlockPos(8,64,8)),
                    "initial aim hits central floor");
                mc.options.keyUse.setDown(true);
                KeyMapping.click(InputConstants.Type.MOUSE.getOrCreate(1));
            }
            case 64 -> {
                mc.options.keyUse.setDown(false);
                check(!d.inTrial() && mc.player.getMainHandItem().isEmpty() &&
                        mc.level.getBlockState(new BlockPos(8,65,8)).is(SummoningCore.CORE.get()),"holding mouse places only, no accidental activation");
                capture("deployed-core");
            }
            case 72 -> KeyMapping.click(InputConstants.Type.MOUSE.getOrCreate(1));
            case 94 -> {
                check(d.inTrial() && d.phase()==1 && d.restTicks()>5900 && d.stage()==0,
                        "actual second click and first reset on the packed mod");
                check(d.machineYield()==1 && d.echoes()==0,"packed trial starts at x1 before the first wave");
                server(p->check(BlockPos.findClosestMatch(p.blockPosition(),8,4,pos->p.level().getBlockState(pos)
                        .is(Blocks.CRAFTING_TABLE)).isPresent(),"packed trial places a vanilla workbench"));
                check(mc.screen instanceof dev.ender3721.mcmod.client.WorkshopScreen && mc.player.getInventory().isEmpty(),
                        "workshop visible, equipment sealed");
                mc.screen.onClose();
                mc.gui.getChat().clearMessages(true);
                mc.getToasts().clear();
            }
            case 108 -> capture("first-clock");
            case 116 -> mc.player.connection.sendCommand("mcmod abandon");
            case 142 -> {
                check(!d.inTrial() && d.stage()==8 && mc.player.getInventory().countItem(Relics.III.get())==64 && mc.player.getInventory().countItem(SummoningCore.CORE.get().asItem())==0,
                        "exit restores original progress, exactly one core spent");
                check(mc.player.getInventory().getItem(1).isEnchanted() && mc.player.getInventory().getItem(1).getDamageValue()==200,
                        "renamed enchanted demo sword survived");
                finish();
            }
        }
    }
    // Compare a duplicate of an existing singleplayer world with its source
    // player tag. This test never opens the original save in the client.
    private static java.math.BigInteger oldBalance(net.minecraft.nbt.CompoundTag tag,String key) {
        return tag.contains(key,net.minecraft.nbt.Tag.TAG_BYTE_ARRAY)?new java.math.BigInteger(tag.getByteArray(key)):java.math.BigInteger.valueOf(tag.getLong(key));
    }
    private static void checkMigration() throws java.io.IOException {
        if(frames!=20)return;
        var root=net.minecraft.nbt.NbtIo.readCompressed(mc.gameDirectory.toPath().resolve("before.dat"),
                net.minecraft.nbt.NbtAccounter.create(64L*1024*1024)).getCompound("Data").getCompound("Player");
        var old=root.getCompound("neoforge:attachments").getCompound("mcmod:progress");
        check(old.contains("stage") && old.contains("dust"),"source contains incremental progress");
        server(p->{
            var d=Progress.of(p);
            var current=d.serializeNBT(p.registryAccess());
            for(String key:new String[]{"stage","drive","strike","guard","stride","focus","tempered",
                    "forged","abilities","milestones","hunted","built","exploration"}) {
                if(old.contains(key))check(old.get(key).equals(current.get(key)),"preserved "+key);
            }
            var income=d.lifetimeExact().subtract(oldBalance(old,"lifetime"));
            var spent=oldBalance(old,"dust").add(income).subtract(d.balance());
            check(income.signum()>=0 && spent.signum()>=0 && spent.longValue()<=Math.max(10000,3L*d.upkeep()),
                    "wallet matches carried balance plus new production after upkeep");
            var inv=new net.minecraft.world.entity.player.Inventory(p);
            inv.load(root.getList("Inventory",10));
            int verified=0,bags=0;
            for(int slot=0;slot<inv.getContainerSize();slot++) {
                var stack=inv.getItem(slot);
                if(stack.isEmpty())continue;
                if (!net.minecraft.world.item.ItemStack.matches(stack,p.getInventory().getItem(slot)))
                    throw new AssertionError("stack differs on load at slot "+slot);
                verified++;
                if (Backpacks.read(stack).used()>0)bags++;
            }
            check(verified==root.getList("Inventory",10).size(),"all "+verified+" inventory and gear stacks restored, "+bags+" populated packs");
            check(p.level().dimension().location().toString().equals(root.getString("Dimension")),"original dimension");
            check(!d.inTrial(),"old character outside of trial");
        });
        mode=-1;
        finish();
    }
    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        mc=Minecraft.getInstance();
        if(frames<0)return;
        try{
            if(!scratch) {
                var expected=System.getProperty("mcmod.probeDir");
                if(expected==null || !mc.gameDirectory.getCanonicalFile().equals(new java.io.File(expected).getCanonicalFile())
                        || !mc.gameDirectory.getCanonicalFile().getName().startsWith("packaged-probe-")
                        || !new java.io.File(mc.gameDirectory, ".mcmod-test").isFile()) {
                    frames=-1;
                    return;
                }
                scratch=true;
            }
            if(System.nanoTime()>deadline)throw new AssertionError("deadline "+mc.screen);
            if(!hidden){GLFW.glfwHideWindow(mc.getWindow().getWindow());hidden=true;}
            if(mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen confirm) {
                for(var child:confirm.children()) if (child instanceof net.minecraft.client.gui.components.Button b
                        && b.getMessage().getString().equals(net.minecraft.network.chat.Component
                            .translatable("selectWorld.backupJoinConfirmButton").getString())) {
                    System.out.println("PACKAGED confirm disposable old map backup and load");
                    b.onPress();
                    return;
                }
                throw new AssertionError("no backup button");
            }
            if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return;
            if(frames==0&&mc.screen!=null)return;
            if(Boolean.getBoolean("mcmod.verifyMigration")) { frames++;checkMigration();return; }
            if(++frames==20){
                check(mc.player.isAlive() && !mc.player.hasPermissions(2) && !mc.player.isCreative(),"non-op survival");
                mode=Progress.of(mc.player).stage();
                check(mode==5 || mode==6 || mode==0 || mode==8,"valid slot "+mode);
            }
            if(frames>=20){
                if (mode==0) checkNew();
                else if (mode==8) testMeridian();
                else if (mode==6) testArmory();
                else testPost();
            }
        }catch(Throwable t){
            t.printStackTrace();System.out.println("PACKAGED FAIL frame "+frames+" "+t);frames=-1;mc.stop();
        }
    }
}
