package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.Economy.*;

import java.math.BigInteger;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import org.lwjgl.glfw.GLFW;

/** Real panel, packet, bag components, offhand syncing and server-side failure paths. */
final class SuppliesCheck {
    private static final BigInteger HUGE = BigInteger.TEN.pow(30);
    private static final int HAND = Inventory.SLOT_OFFHAND;
    private static final int END = PackData.CAPACITY-1;
    private static long before;
    private static int xp;
    private static ItemStack bag(Item item, PackData data) {
        var stack = new ItemStack(item);
        stack.set(Backpacks.CONTENTS.get(), data);
        return stack;
    }

    private static PackData read(Inventory inv, int index) {
        return Backpacks.read(inv.getItem(index));
    }
    private static void start(ServerPlayer p) {
        var inv = p.getInventory();
        var d = Progress.of(p);
        d.advance(Skill.ARM);
        d.advance(Skill.ARM);
        d.earn(1_000_000);
        inv.clearContent();
        inv.setItem(10, new ItemStack(Items.OAK_LOG, 2));
        inv.setItem(2, new ItemStack(Items.BIRCH_LOG));
        inv.setItem(12, bag(Backpacks.NORMAL.get(), PackData.EMPTY.replace(53, new ItemStack(Items.DARK_OAK_LOG), BigInteger.TWO)));
        inv.setItem(1, bag(Backpacks.INFINITE.get(), PackData.EMPTY.replace(0, new ItemStack(Items.MANGROVE_LOG), BigInteger.TWO)));
        var named = new ItemStack(Items.OAK_LOG);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("keepsake"));
        var modified = new ItemStack(Items.ACACIA_LOG);
        modified.set(DataComponents.CUSTOM_MODEL_DATA, new net.minecraft.world.item.component.CustomModelData(1));
        var contents = PackData.EMPTY.replace(0, named, BigInteger.valueOf(7))
                .replace(99, modified, BigInteger.valueOf(50))
                .replace(END, new ItemStack(Items.SPRUCE_LOG), BigInteger.valueOf(5))
                .replace(END-1, new ItemStack(Items.BREAD), BigInteger.TEN)
                .replace(END-2, new ItemStack(Items.ENDER_EYE), BigInteger.ONE);
        inv.setItem(HAND, bag(Backpacks.ADVANCED.get(), contents));
        Compass.discoverEyes(p,d);
        require(d.has(Deed.EYES) && read(inv,HAND).count(END-2).intValueExact()==1,
                "compass discovers the eye in an advanced pack without consuming it");
        p.inventoryMenu.broadcastChanges();
        WorkshopNet.sync(p,false);
    }

    private static void checkUpgrade(Inventory inv) {
        require(inv.getItem(10).isEmpty() && inv.getItem(2).isEmpty(),"loose materials used");
        require(read(inv,12).used()==0 && read(inv,1).used()==0 && read(inv,HAND).count(END).signum()==0,
                "normal, infinite and advanced page 8 offhand all paid");
        require(read(inv,HAND).count(0).intValueExact()==7 && read(inv,HAND).count(99).intValueExact()==50,
                "named and custom-data ingredients protected");
    }

    static void tick() {
        var d = Progress.of(mc.player);
        var inv = mc.player.getInventory();
        switch(ticks) {
            case 1 -> server(SuppliesCheck::start);
            case 8 -> {
                require(Workshop.count(mc.player,Material.LOG)==12 && Workshop.packed(mc.player,Material.LOG)==9,
                        "client sees 3 loose plus 9 packed logs");
                mc.getToasts().clear();
                key(GLFW.GLFW_KEY_G);
            }
            case 14 -> {capture("v5-supplies"); click(250,179);}
            case 24 -> {
                require(d.stage()==3 && d.dust()==996_800,"real G upgrade debits exactly once");
                checkUpgrade(inv);
                server(p -> checkUpgrade(p.getInventory()));
                mc.screen.onClose();
            }
            case 26 -> server(p->PowerCheck.buy(p,Talents.FOOD));
            case 28 -> key(GLFW.GLFW_KEY_K);
            case 33 -> PowerCheck.row(Talents.FOOD);
            case 39 -> {capture("v5-packed-food"); PowerCheck.press();}
            case 47 -> {
                require(inv.countItem(Items.COOKED_BEEF)==1 && read(inv,HAND).count(END-1).intValueExact()==9
                        && d.dust()==990_160,"K food conversion uses bag-only food");
                mc.screen.onClose();
                server(p -> {
                    var i = p.getInventory();
                    i.setItem(9,new ItemStack(Items.BLACKSTONE,3));
                    i.setItem(3,bag(Backpacks.INFINITE.get(), PackData.EMPTY
                            .replace(37,new ItemStack(Items.COBBLED_DEEPSLATE), HUGE)
                            .replace(52,new ItemStack(Items.CHARCOAL),BigInteger.valueOf(16))));
                    require(Workshop.count(p,Material.STONE)==Integer.MAX_VALUE && Workshop.stock(p,Material.STONE).packed().equals(HUGE),
                            "preview counts exact packed stock beyond long without overflow");
                    xp = p.totalExperience;
                    Workshop.process(p,new WorkshopNet.Order(WorkshopNet.FORGE, Forge.I.ordinal(),4));
                    require(p.totalExperience==xp+32,"tier I four batches award 32 vanilla XP");
                    xp=p.totalExperience;
                    require(i.getItem(9).isEmpty() && read(i,3).count(37).equals(HUGE.subtract(BigInteger.valueOf(93)))
                            && read(i,3).count(52).signum()==0 && i.countItem(Relics.I.get())==32,
                            "four batches use loose stone first, exact subtraction beyond 64-bit, charcoal substitute");
                    before = Progress.of(p).dust();
                });
            }
            case 54 -> server(p -> {
                var i = p.getInventory();
                Workshop.process(p,new WorkshopNet.Order(WorkshopNet.FORGE, Forge.I.ordinal(),1));
                require(p.totalExperience==xp,"not enough coal, no free XP");
                require(before==Progress.of(p).dust() && read(i,3).count(37).equals(HUGE.subtract(BigInteger.valueOf(93)))
                        && i.countItem(Relics.I.get())==32,"missing coal does not debit stone or wallet");
                for (int j=0;j<36;j++) if(j!=3) i.setItem(j,new ItemStack(Items.DIRT,64));
            });
            case 60 -> server(p -> {
                var i=p.getInventory();
                var line=Line.COAL;
                var item = new ItemStack(Machines.block(line));
                require(!Workshop.fits(p,item,line.price),"full inventory with bag-only ingredients correctly blocked");
                Workshop.process(p,new WorkshopNet.Order(WorkshopNet.BUILD,line.ordinal(),0));
                require(before==Progress.of(p).dust() && read(i,3).count(37).equals(HUGE.subtract(BigInteger.valueOf(93)))
                        && i.countItem(item.getItem())==0,"no loss if no room for machine");
                require(!FoodCraft.convert(p,0,1) && read(i,HAND).count(END-1).intValueExact()==9
                        && before==Progress.of(p).dust(),"bag food safe when no room");
                i.setItem(31,new ItemStack(Items.COBBLESTONE,6));
                require(Workshop.fits(p,item,line.price),"spending six loose items frees machine slot");
            });
            case 66 -> server(p -> {
                var i=p.getInventory();
                Workshop.process(p,new WorkshopNet.Order(WorkshopNet.BUILD,Line.COAL.ordinal(),0));
                require(i.getItem(31).is(Machines.block(Line.COAL).asItem()) && before-4800==Progress.of(p).dust()
                        && read(i,3).count(37).equals(HUGE.subtract(BigInteger.valueOf(103))),
                        "machine uses six loose and ten packed cobblestones, slot="+i.getItem(31)
                                +" dust cost="+(before-Progress.of(p).dust())+" packed cost="+HUGE.subtract(read(i,3).count(37))
                                +" time="+p.level().getGameTime());
            });
            case 75 -> {
                require(read(inv,3).count(37).equals(HUGE.subtract(BigInteger.valueOf(103))),
                        "client agrees after large transaction");
                require(mc.player.totalExperience==xp,"vanilla XP bar updated on client");
                server(p -> {
                    var i = p.getInventory();
                    var d0 = Progress.of(p);
                    for (int n=d0.stage(); n<6; n++) d0.advance(Skill.ARM);
                    d0.earn(50_000_000L);
                    i.setItem(3,bag(Backpacks.INFINITE.get(),PackData.EMPTY
                            .replace(0,new ItemStack(Relics.I.get()),BigInteger.valueOf(18))
                            .replace(1,new ItemStack(Items.IRON_INGOT),BigInteger.valueOf(36))
                            .replace(2,new ItemStack(Items.DIAMOND),BigInteger.valueOf(8))
                            .replace(3,new ItemStack(Items.BLAZE_POWDER),BigInteger.ONE)
                            .replace(4,new ItemStack(Relics.II.get()),BigInteger.ONE)));
                    long old = d0.dust();
                    Workshop.process(p,new WorkshopNet.Order(WorkshopNet.FORGE,Forge.II.ordinal(),4));
                    require(p.totalExperience==xp && d0.dust()==old && read(i,3).count(0).intValueExact()==18,
                            "no space for ingots, no free XP or debit");
                    for(int j=4;j<12;j++) i.setItem(j,ItemStack.EMPTY);
                });
            }
            case 82 -> server(p -> {
                Workshop.process(p,new WorkshopNet.Order(WorkshopNet.FORGE,Forge.II.ordinal(),4));
                require(p.totalExperience==xp+64 && p.getInventory().countItem(Relics.II.get())==16,
                        "four tier II batches award 64 points");
                xp=p.totalExperience;
            });
            case 89 -> server(p -> {
                Workshop.process(p,new WorkshopNet.Order(WorkshopNet.FORGE,Forge.III.ordinal(),4));
                require(p.totalExperience==xp+128 && p.getInventory().countItem(Relics.III.get())==8,
                        "four tier III batches award 128 points");
                xp=p.totalExperience;
            });
            case 96 -> server(p -> {
                Workshop.process(p,new WorkshopNet.Order(WorkshopNet.FORGE,Forge.COMPASS.ordinal(),1));
                require(p.totalExperience==xp && p.getInventory().countItem(Relics.COMPASS.get())==1,
                        "compass has no ingot XP");
            });
            case 103 -> server(p -> {
                Workshop.process(p,new WorkshopNet.Order(WorkshopNet.FORGE,Forge.EYES.ordinal(),1));
                require(p.totalExperience==xp && p.getInventory().countItem(Items.ENDER_EYE)==2,
                        "eyes have no ingot XP");
            });
            case 110 -> {
                require(mc.player.totalExperience==xp,"vanilla XP sync after mixed orders");
                finish();
            }
        }
    }
}
