package dev.ender3721.mcmod;

import com.mojang.authlib.GameProfile;
import java.math.BigInteger;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Tests in the dedicated distribution. No local client classes or network accounts. */
@GameTestHolder("mcmod")
@PrefixGameTestTemplate(false)
public final class ServerChecks {
    private static ServerPlayer player(ServerLevel level, String name, BlockPos at) {
        var profile = new GameProfile(UUID.randomUUID(), name);
        var server = level.getServer();
        var player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND), player,
                CommonListenerCookie.createInitial(profile, false));
        player.setPos(at.getCenter());
        return player;
    }

    private static void pass(GameTestHelper helper, String label) {
        System.out.println("DUST_SERVER PASS " + label);
        helper.succeed();
    }

    // GameTest players lack an actual socket. Count the player-specific sync
    // payloads here. The loopback client scenario verifies their contents.
    private static final class BottleRecipient extends ServerGamePacketListenerImpl {
        int updates;
        BottleRecipient(ServerPlayer p) {
            super(p.server,new Connection(PacketFlow.SERVERBOUND),p,CommonListenerCookie.createInitial(p.getGameProfile(),false));
        }
        @Override public void send(net.minecraft.network.protocol.Packet<?> packet, net.minecraft.network.PacketSendListener listener) {
            if (packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket message
                    && message.payload().type().id().equals(McMod.id("snapshot"))) updates++;
        }
    }

    @GameTest(template="empty")
    public static void personalBottles(GameTestHelper h) {
        var pos=h.absolutePos(new BlockPos(2,1,2));
        var a=player(h.getLevel(),"Ada",pos);
        var b=player(h.getLevel(),"Bo",pos.east());
        var first=new BottleRecipient(a);
        var second=new BottleRecipient(b);
        var subject=Progress.of(a);
        var neighbor=Progress.of(b);
        subject.earn(Long.MAX_VALUE);
        neighbor.earn(123);
        a.setGameMode(GameType.CREATIVE);
        var main=InteractionHand.MAIN_HAND;
        var off=InteractionHand.OFF_HAND;
        var large=DustBottle.LARGE.get();
        var small=DustBottle.SMALL.get();
        a.setItemInHand(main,new ItemStack(large));
        b.setItemInHand(off,new ItemStack(small,2));
        h.assertTrue(large.use(h.getLevel(),a,main).getResult().consumesAction()
                && !large.use(h.getLevel(),a,main).getResult().consumesAction(),"duplicate use blocked by cooldown");
        var expected=BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.valueOf(1_000_000_000L));
        h.assertTrue(subject.balance().equals(expected) && a.getMainHandItem().getCount()==1
                && neighbor.dust()==123 && b.getOffhandItem().getCount()==2,"exact, private creative deposit past long");
        h.assertTrue(first.updates==1 && second.updates==0,"only Ada gets the first balance update");
        small.use(h.getLevel(),b,off);
        h.assertTrue(subject.balance().equals(expected) && neighbor.dust()==1123 && b.getOffhandItem().getCount()==1,
                "survival consumes only the neighbor's own stack");
        var medium=DustBottle.MEDIUM.get();
        for (int phase=1;phase<=2;phase++) {
            b.setItemInHand(main,new ItemStack(medium));
            b.getCooldowns().removeCooldown(medium);
            var trial=neighbor.beginRound(phase,1,TrialWaves.duration(phase));
            h.assertTrue(medium.use(h.getLevel(),b,main).getResult().consumesAction()
                    && trial.dust()==1_000_000 && neighbor.dust()==1123 && b.getMainHandItem().isEmpty(),
                    "drink a real bottle into the current trial wallet only");
            neighbor.live=null;
        }
        b.setItemInHand(main,new ItemStack(medium));
        b.setGameMode(GameType.SPECTATOR);
        h.assertTrue(!medium.use(h.getLevel(),b,main).getResult().consumesAction() && neighbor.dust()==1123,
                "spectators cannot redeem bottles");
        h.assertTrue(first.updates==1 && second.updates==3,"a single private update for each use");
        pass(h,"creative and survival wallets, cooldown, overflow, both trial phases and spectators");
    }

    @GameTest(template="empty")
    public static void trialSeparation(GameTestHelper h) {
        var pos=h.absolutePos(new BlockPos(2,1,2));
        var a=player(h.getLevel(),"Ada",pos);
        var b=player(h.getLevel(),"Bo",pos.east());
        var old=Progress.of(a);
        var other=Progress.of(b);
        old.earn(5000);other.earn(7400);
        for (int i=0;i<6;i++)old.advance(Economy.Skill.DRIVE);
        var d=old.beginRound(1,1,6000);
        d.produce(32,1300);
        h.assertTrue(Progress.of(a)==d && d.dust()==1300 && d.frozen().longValue()==5000
                && other.dust()==7400 && d.machineYield()==1,"temporary production starts at x1; wallets separate");
        d.advance(Economy.Skill.DRIVE);
        h.assertTrue(d.machineYield()==2 && old.machineYield()==64,"trial transmission independent of frozen x64");
        d.advance(Economy.Skill.ARM);d.advance(Economy.Skill.ARM);
        h.assertTrue(d.price(Economy.Skill.ARM).parts().isEmpty() &&
                !Economy.Skill.ARM.price(2).parts().isEmpty(),"temporary cost never mutates normal prices");
        var again=old.beginRound(2,1,1200);
        h.assertTrue(again!=d && again.dust()==0 && again.stage()==0 && again.restTicks()==1200 && again.machineYield()==1
                && old.dust()==5000 && other.dust()==7400,"second reset never touches either real wallet");
        TrialReturns.reward(old);
        h.assertTrue(TrialReturns.claim(a)==0 && TrialReturns.claim(b)==0 && other.unclaimed.isEmpty(),
                "sealed salvage cannot be spent by challenger or visitor");
        old.live=null;
        h.assertTrue(old.machineYield()==64 && TrialReturns.claim(a)==13 && TrialReturns.claim(a)==0 && a.getInventory().countItem(Relics.FINAL.get())==12
                && b.getInventory().countItem(Relics.FINAL.get())==0,"reward personal and idempotent");
        var pack=new ItemStack(Backpacks.FINAL.get());
        TrialReturns.reward(old);
        h.assertTrue(TrialReturns.claim(a,true)==0 && !old.unclaimed.isEmpty(),"missing pack retains rewards");
        a.setItemInHand(InteractionHand.OFF_HAND,pack);
        a.setShiftKeyDown(true);
        pack.use(a.level(),a,InteractionHand.OFF_HAND);
        a.setShiftKeyDown(false);
        h.assertTrue(!Backpacks.automatic(pack),"manual collection disabled auto-export");
        var full=PackData.EMPTY;
        for(int i=0;i<PackData.CAPACITY;i++) full=full.replace(i,new ItemStack(Items.DIRT),BigInteger.ONE);
        pack.set(Backpacks.CONTENTS.get(),full);
        h.assertTrue(TrialReturns.claim(a,true)==0 && old.unclaimed.size()==2,"full pack leaves both rewards");
        var huge=BigInteger.TEN.pow(50);
        pack.set(Backpacks.CONTENTS.get(),full.replace(431,new ItemStack(Relics.FINAL.get()),huge));
        h.assertTrue(TrialReturns.claim(a,true)==12 && Backpacks.read(pack).count(431).equals(huge.add(BigInteger.valueOf(12)))
                && old.unclaimed.size()==1,"merge with page eight even with no free cell");
        var second=new ItemStack(Backpacks.FINAL.get());
        a.getInventory().setItem(9,second);
        old.unclaimed.putLong("minecraft:iron_ingot",3_000_000_000L);
        h.assertTrue(TrialReturns.claim(a,true)==Integer.MAX_VALUE && old.unclaimed.isEmpty()
                && Backpacks.read(second).total().longValueExact()==3_000_000_001L
                && TrialReturns.claim(a,true)==0 && a.getInventory().countItem(Relics.FINAL.get())==12,
                "claim large amounts and remaining forge once, without touching loose items");
        a.setGameMode(GameType.CREATIVE);
        for(int slot=0;slot<36;slot++)a.getInventory().setItem(slot,new ItemStack(Items.STONE,64));
        a.getInventory().setItem(1,new ItemStack(Items.IRON_INGOT,63));
        old.unclaimed.putLong("minecraft:iron_ingot",64);
        h.assertTrue(TrialReturns.claim(a)==1 && old.unclaimed.getLong("minecraft:iron_ingot")==63
                && a.getInventory().countItem(Items.IRON_INGOT)==64,"a single free space in creative cannot destroy the remainder");
        pass(h,"personal trial wallets, phase reset, manual full offhand pack and bulk rewards");
    }

    @GameTest(template="empty")
    public static void trialGeometry(GameTestHelper h) {
        h.assertTrue(FinalBoss.hits(FinalBoss.CROSS,0,0,9) && !FinalBoss.hits(FinalBoss.CROSS,2,0,2),"diagonal dodge");
        h.assertTrue(FinalBoss.hits(FinalBoss.RING,1,0,0) && !FinalBoss.hits(FinalBoss.RING,3,0,0)
                && FinalBoss.hits(FinalBoss.RING,7,0,0),"inside cyan annulus");
        h.assertTrue(FinalBoss.hits(FinalBoss.PULSE,1,0,1) && !FinalBoss.hits(FinalBoss.PULSE,1,.9,1)
                && !FinalBoss.hits(FinalBoss.PULSE,9,0,0),"jump shockwave or leave");
        h.assertTrue(FinalBoss.hits(FinalBoss.STAR,-4,0,4) && !FinalBoss.hits(FinalBoss.STAR,3,0,6),"star gaps");
        pass(h,"four server-authoritative telegraphs");
    }

    @GameTest(template="empty")
    public static void independentPowers(GameTestHelper h) {
        var pos=h.absolutePos(new BlockPos(2,1,2));
        var a=player(h.getLevel(),"Ela",pos);
        var b=player(h.getLevel(),"Lee",pos.east());
        var x=Progress.of(a);
        var y=Progress.of(b);
        for(var data:List.of(x,y)) {
            for(int i=0;i<5;i++) data.advance(Economy.Skill.ARM);
            data.earn(5000);
        }
        h.assertTrue(x.learn(Talents.NIGHT,x.receipt()) && !y.learned(Talents.NIGHT)
                && !Talents.use(b,y,Talents.NIGHT),"buying a power cannot unlock it for a neighbor");
        h.assertTrue(Talents.use(a,x,Talents.NIGHT),"activation");
        for(int i=0;i<41;i++) {
            Talents.tick(a,x);
            Talents.tick(b,y);
        }
        h.assertTrue(x.dust()==128 && y.dust()==5000 && x.upkeep()==24 && y.upkeep()==0,
                "three seconds billed only to the buyer");
        x.spend(128);
        for(int i=0;i<20;i++) Talents.tick(a,x);
        h.assertTrue(!x.night() && y.dust()==5000 && !y.night(),"no shared fuel or effects");
        pass(h,"individual unlocks and upkeep");
    }

    @GameTest(template="empty")
    public static void individualJourney(GameTestHelper h) {
        var at=h.absolutePos(new BlockPos(2,1,2));
        var a=player(h.getLevel(),"Aster",at);
        var b=player(h.getLevel(),"Pine",at.east());
        var alice=Progress.of(a);
        var bob=Progress.of(b);
        for (var journal:List.of(alice,bob)) {
            for(int i=0;i<5;i++) journal.advance(Economy.Skill.ARM);
            journal.earn(160_000);
            journal.mark(Deed.STRONGHOLD);
            journal.mark(Deed.EYES);
            h.assertTrue(journal.learn(Talents.FLIGHT,journal.receipt()),"purchase flight");
        }
        // Demonstrate separate navigation histories on the same server. The
        // integrated terrain tests exercise the physical entries for each step.
        var saved=alice.serializeNBT(a.registryAccess());
        saved.putInt("first_site",Compass.TEMPLE);
        saved.putInt("exploration",3);
        alice.deserializeNBT(a.registryAccess(),saved);
        h.assertTrue(Compass.available(h.getLevel(),alice,Compass.STRONGHOLD) &&
                !Compass.available(h.getLevel(),bob,Compass.STRONGHOLD) && bob.exploration.score()==0,
                "co-located players cannot borrow survey progress from one another or from advancement bits");
        a.getInventory().add(new ItemStack(Relics.CORE.get(),2));
        h.assertTrue(!alice.tuning.bind(a,Talents.FLIGHT,alice.receipt()) && Tuning.cores(a)==2,
                "owned core is not spendable before a personal dragon victory");
        alice.mark(Deed.DRAGON);
        h.assertTrue(!alice.tuning.bind(b,Talents.FLIGHT,alice.receipt()) &&
                !alice.tuning.bind(a,Talents.FLIGHT,alice.receipt()+1) && Tuning.cores(a)==2,
                "wrong player or stale confirmation does not spend a core");
        h.assertTrue(alice.tuning.bind(a,Talents.FLIGHT,alice.receipt()) &&
                !alice.tuning.bind(a,Talents.FLIGHT,alice.receipt()) && Tuning.cores(a)==1 &&
                alice.recovery(Talents.FLIGHT)==0 && bob.recovery(Talents.FLIGHT)>0 &&
                alice.useCost(Talents.FLIGHT)==1200,
                "only this owner and skill get zero cooldown, still billed");
        pass(h,"independent compass history and core binding");
    }

    @GameTest(template="empty")
    public static void neighboringMills(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2,1,2));
        var alice = player(level,"Alice",pos.north());
        var bob = player(level,"Bob",pos.south());
        h.setBlock(2,1,2, Machines.block(Economy.Line.IRON));
        h.setBlock(3,1,2, Machines.block(Economy.Line.TIMBER));
        var a = (MillEntity) level.getBlockEntity(pos);
        var b = (MillEntity) level.getBlockEntity(pos.east());
        a.bind(alice);
        b.bind(bob);
        h.assertTrue(a.permits(alice) && !a.permits(bob) && !b.permits(alice) && b.permits(bob), "mill ownership");
        h.assertTrue(DomainMove.nearby(alice).equals(List.of(a)) && DomainMove.nearby(bob).equals(List.of(b)),
                "migration list must only include one's own nearby mills");
        var aliceBag=new ItemStack(Backpacks.FINAL.get());
        var bobBag=new ItemStack(Backpacks.FINAL.get());
        alice.getInventory().setItem(0,aliceBag);
        bob.getInventory().setItem(0,bobBag);
        h.assertTrue(!Backpacks.collect(bob,a,21) && Backpacks.collect(alice,a,21)
                && Backpacks.read(aliceBag).total().intValue()==21 && Backpacks.read(bobBag).used()==0,
                "auto-collection cannot steal another player's stock");
        alice.setPos(pos.getCenter().add(17,0,0));
        h.assertTrue(!Backpacks.collect(alice,a,1),"collection radius");
        h.assertTrue(DomainMove.nearby(alice).isEmpty(),"migration radius");
        pass(h,"machine ownership, final pack collection and radius");
    }

    @GameTest(template="empty")
    public static void localThreat(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2,1,2));
        var a = player(level,"Miner",pos);
        var b = player(level,"Explorer",pos.east(95));
        var power = Progress.of(a);
        for(int i=0;i<4;i++) power.advance(Economy.Skill.ARM);
        power.earn(Economy.MAX_DUST);
        h.assertTrue(power.temper(900,power.receipt()) && power.threat()>10, "pre-dragon scaling");
        h.assertTrue(Hunts.localPlayer(List.of(b,a),pos)==a, "nearest expert");
        h.assertTrue(Hunts.localPlayer(List.of(a,b),pos.east(47))==b
                && Hunts.localPlayer(List.of(b,a),pos.east(47))==b, "protect newcomer regardless of player order");
        h.assertTrue(Hunts.localPlayer(List.of(a,b),pos.west(129))==null, "no global scaling");
        h.assertTrue(Progress.of(b).threat()==0 && Progress.of(b).dust()==0, "separate player data");
        pass(h,"personal monster scaling");
    }

    @GameTest(template="empty")
    public static void bagTransaction(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2,1,2));
        var a = player(level,"Smith",pos);
        var b = player(level,"Neighbor",pos);
        var qa = BigInteger.TEN.pow(30);
        var pack = new ItemStack(Backpacks.ADVANCED.get());
        pack.set(Backpacks.CONTENTS.get(),PackData.EMPTY.replace(431,new ItemStack(Items.DIAMOND),qa));
        a.getInventory().setItem(10,pack);
        b.getInventory().setItem(10,pack.copy());
        Progress.of(a).earn(1000);
        var debit = new Supplies(a);
        h.assertTrue(debit.take(s->s.is(Items.DIAMOND),2),"page 8");
        h.assertTrue(debit.give(new ItemStack(Relics.III.get(),2)),"give output");
        h.assertTrue(Backpacks.read(a.getInventory().getItem(10)).count(431).equals(qa),"stage first");
        debit.commit(500);
        h.assertTrue(Backpacks.read(a.getInventory().getItem(10)).count(431).equals(qa.subtract(BigInteger.TWO))
                && Progress.of(a).dust()==500 && a.getInventory().countItem(Relics.III.get())==2, "committed once");
        h.assertTrue(Backpacks.read(b.getInventory().getItem(10)).count(431).equals(qa)
                && Progress.of(b).dust()==0 && b.getInventory().countItem(Relics.III.get())==0, "second bag unaffected");
        pass(h,"independent inventory transactions");
    }

    @GameTest(template="empty")
    public static void plotBoundaries(GameTestHelper h) {
        var occupied = new HashSet<Long>();
        for(int i=0;i<DomainPlots.CAPACITY;i++) {
            var plot = new DomainPlots.Plot(i);
            for(int x=0;x<3;x++) for(int z=0;z<3;z++) {
                var p = plot.at(x*16,1,z*16);
                h.assertTrue((p.getX()&15)==0 && (p.getZ()&15)==0 && occupied.add(new ChunkPos(p).toLong()),
                        "overlapping or misaligned chunk");
            }
            h.assertTrue(plot.contains(plot.at(47,1,47)) && !plot.contains(plot.at(48,1,47))
                    && !plot.contains(plot.at(1,1,-1)) && plot.canEdit(plot.landing()) && plot.acceptsCore(plot.at(45,9,4)) && !plot.acceptsCore(plot.at(49,9,4))
                    && !plot.canEdit(plot.at(4,0,4)) && plot.canEdit(plot.at(4,2,4)), "protected floor, free center and plot-wide placement");
        }
        h.assertTrue(occupied.size()==4096*9,"4096 independent plots, nine chunks each");
        pass(h,"36864 unique plot chunks");
    }

    @GameTest(template="empty")
    public static void fallenPortal(GameTestHelper h) {
        var p = h.absolutePos(new BlockPos(1,1,1));
        var level = h.getLevel();
        var box = BoundingBox.fromCorners(p,p.offset(2,1,2));
        var chest = p.offset(2,0,2);
        level.setBlockAndUpdate(p,Blocks.CRYING_OBSIDIAN.defaultBlockState());
        level.setBlockAndUpdate(p.south(),Blocks.OBSIDIAN.defaultBlockState());
        level.setBlockAndUpdate(p.south(2),Blocks.OBSIDIAN.defaultBlockState());
        level.setBlockAndUpdate(chest,Blocks.CHEST.defaultBlockState());
        var origin = p.above(50);
        var hit = PortalSite.inspect(level,origin,box);
        h.assertTrue(hit!=null && hit.site().kind()==PortalSite.Kind.FRAME
                && hit.target().equals(p.south()) && hit.site().chest().equals(chest), "true XYZ in a horizontal frame");
        for(int n=0;n<3;n++) level.removeBlock(p.south(n),false);
        hit=PortalSite.inspect(level,origin,box);
        h.assertTrue(hit.site().kind()==PortalSite.Kind.CHEST && hit.target().equals(chest), "remaining chest");
        level.removeBlock(chest,false);
        h.assertTrue(PortalSite.inspect(level,origin,box).site().kind()==PortalSite.Kind.EMPTY, "no ghost target");
        pass(h,"ruined portal exact target and fallbacks");
    }
}
