package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.TrialCheck.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

final class TrialCraftCheck {
    static BlockPos table;
    static MillEntity wheat;
    static int remaining;

    static void batch(ServerPlayer p,int expected) {
        var d=Progress.of(p);
        var tag=wheat.saveWithoutMetadata(p.registryAccess());
        tag.putInt("work",wheat.line.seconds*20-1);
        wheat.restoreAfterMove(tag);
        int stored=wheat.stored();
        var balance=d.balance();
        wheat.tick();
        long dust=((long)expected*wheat.line.dust*(100+Gear.worn(p).production())+tag.getInt("fraction"))/100;
        long gain=d.balance().subtract(balance).longValue();
        long preview=d.afterBonus(dust).longValue();
        require(wheat.multiplier()==expected && wheat.stored()==stored+expected &&
                gain>=preview && gain<=preview+(d.dustBonus().signum()==0?0:1),
                "mill x"+expected+" measured "+(wheat.stored()-stored)+" wheat and "+gain+" dust (expected "+preview+
                        ", equipment "+Gear.worn(p).production()+"%, forging "+d.dustBonus()+"%)");
    }

    static void setUp(ServerPlayer p) {
        arrive(p);
        summon(p);
        checkStart(p,true);
        table=BlockPos.findClosestMatch(plot.landing(),8,4,pos->p.level().getBlockState(pos).is(Blocks.CRAFTING_TABLE)).orElseThrow().immutable();
        var near=plot.landing().east();
        wheat=DomainCheck.place(p,p.serverLevel(),near,Economy.Line.WHEAT,36,"produce");
        require(!wheat.permits(visitor) && wheat.permits(p),"only the owner can take factory products");
        batch(p,1);
        useAt(p,near);
        require(wheat.stored()==0 && p.getInventory().countItem(Items.WHEAT)==37,"ordinary use collects real wheat");
        var d=Progress.of(p);
        d.earn(5_000_000);
        for(int i=0;i<4;i++)d.advance(Economy.Skill.ARM);
        Workshop.process(p,new WorkshopNet.Order(WorkshopNet.TRIAL_QUICK,Economy.Skill.DRIVE.ordinal(),0));
        require(d.level(Economy.Skill.DRIVE)==2,"can re-buy transmission without iron and redstone");
        batch(p,4);
        approachFirst(p);
    }
    static void approachFirst(ServerPlayer p) {
        var d=Progress.of(p);
        d.restTicks=TrialWaves.duration(1)-TrialWaves.GRACE+1;
    }
    static void ingredient(ServerPlayer p,Item item,int... slots) {
        var m=p.containerMenu;
        int src=-1;
        for(int i=10;i<46;i++) if(m.getSlot(i).getItem().is(item)){src=i;break;}
        require(src!=-1,"found ingredient "+item);
        m.clicked(src,0,ClickType.PICKUP,p);
        for(int dst:slots) m.clicked(dst,1,ClickType.PICKUP,p);
        if(!m.getCarried().isEmpty())m.clicked(src,0,ClickType.PICKUP,p);
    }
    static void take(ServerPlayer p,Item output) {
        var m=p.containerMenu;
        require(m.getSlot(0).getItem().is(output),"ordinary 3x3 recipe result "+output);
        m.clicked(0,0,ClickType.QUICK_MOVE,p);
        require(p.getInventory().countItem(output)>0,"crafted "+output);
    }
    static void tick() {
        if (state!=2)return;
        switch(ticks) {
            case 1->server(TrialCheck::enter);
            case 34->server(TrialCraftCheck::setUp);
            case 47->{
                if(mc.screen!=null)mc.screen.onClose();
                server(p->{
                    WavesCheck.clear(p,1);
                    useAt(p,table);
                    require(p.containerMenu instanceof CraftingMenu,"owner opens actual Minecraft workbench");
                    ingredient(p,Relics.I.get(),2,5);
                    ingredient(p,Items.STICK,8);
                });
            }
            case 53->{mc.getToasts().clear();mc.gui.getChat().clearMessages(true);}
            case 57->{
                capture("v10-crafting");
                server(p->{
                    take(p,Gear.item(Gear.Kind.SWORD,1));
                    ingredient(p,Items.WHEAT,4,5,6);
                    take(p,Items.BREAD);
                    p.closeContainer();
                });
            }
            case 66->server(p->{
                var d=Progress.of(p);
                Workshop.process(p,new WorkshopNet.Order(WorkshopNet.UNLOCK,Talents.FOOD,d.receipt()));
                require(d.learned(Talents.FOOD),"purchase food conversion inside trial");
            });
            case 71->server(p->{
                Workshop.process(p,new WorkshopNet.Order(WorkshopNet.COOK,FoodCraft.code(0,0),1));
                require(p.getInventory().countItem(Items.COOKED_BEEF)==1 && p.getInventory().countItem(Items.BREAD)==0,
                        "new bread converted to steak with trial dust");
                boss.setHealth(500);
                FinalTrial.round(p,boss,2);
                var d=Progress.of(p);
                require(d.level(Economy.Skill.DRIVE)==0 && d.stage()==0 && d.dust()==0 && !d.learned(Talents.FOOD),
                        "phase two resets transmission, dust and temporary unlocks");
                require(p.getInventory().countItem(Gear.item(Gear.Kind.SWORD,1))==1 && p.getInventory().countItem(Relics.I.get())==4
                        && p.getInventory().countItem(Items.COOKED_BEEF)==1,"crafted gear, food and ingots persist into second phase");
                batch(p,1);
                remaining=p.getInventory().countItem(Items.WHEAT);
            });
            case 81->server(p->{
                useAt(p,table);
                ingredient(p,Relics.I.get(),2,5);
                ingredient(p,Items.STICK,8);
                require(p.containerMenu.getSlot(0).hasItem(),"unclaimed crafting result during exit");
                require(FinalTrial.abort(p),"exit with workbench open");
                require(p.containerMenu==p.inventoryMenu && p.getInventory().countItem(Gear.item(Gear.Kind.SWORD,1))==0 &&
                        p.getInventory().countItem(Relics.I.get())==0 && p.getInventory().countItem(Items.COOKED_BEEF)==0,
                        "no trial kit or workbench cursor leaks to restored backpack");
                require(p.getInventory().countItem(Items.WHEAT)==remaining && remaining==34,"unused machine output returned");
                restored(p,false,true);
                batch(p,64);
            });
            case 98->finish();
        }
    }
}
