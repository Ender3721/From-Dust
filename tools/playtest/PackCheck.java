package dev.ender3721.mcmod;
import static dev.ender3721.mcmod.Playtest.*;
import net.minecraft.world.item.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.network.chat.Component;
import net.minecraft.core.component.DataComponents;
import java.math.BigInteger;
import net.minecraft.client.gui.screens.TitleScreen;
import dev.ender3721.mcmod.client.PackScreen;
final class PackCheck {
    static final BigInteger MANY = new BigInteger("10000000000000000000005");
    static ItemStack item(Item item,int n){return new ItemStack(item,n);}
    static ItemStack named(Item item,String text){
        var stack=item(item,1);stack.set(DataComponents.CUSTOM_NAME,Component.literal(text));return stack;
    }
    static ItemStack craft(ServerPlayer p,Item ingot, ItemStack center){
        var list=new java.util.ArrayList<ItemStack>();
        for(int i=0;i<9;i++)list.add(i==4?center:new ItemStack(ingot));
        var input=CraftingInput.of(3,3,list);
        var rec=p.level().getRecipeManager().getRecipeFor(RecipeType.CRAFTING,input,p.level());
        return rec.isEmpty()?ItemStack.EMPTY:rec.get().value().assemble(input,p.registryAccess());
    }
    static void verify(ServerPlayer p) {
        var inv=p.getInventory();
        var base=craft(p,Gear.ingot(1),new ItemStack(Items.CHEST));
        require(base.is(Backpacks.NORMAL.get()),"correct chest recipe");
        base.set(DataComponents.CUSTOM_NAME,Component.literal("青石"));
        inv.setItem(0,base);
        var single=new PackMenu(101,inv,0);
        require(single.pages()==1 && !single.kind.unlimited,"54 normal slots");
        for(int i=0;i<54;i++){
            inv.setItem(9,item(Items.DIRT,64));single.quickMoveStack(p,54);
            if(!inv.getItem(9).isEmpty())throw new AssertionError("normal capacity "+i);
        }
        inv.setItem(9,item(Items.DIRT,64));single.quickMoveStack(p,54);
        require(single.data().used()==54 && single.data().total().intValue()==3456 && inv.getItem(9).getCount()==64,"ordinary cap with no loss");
        single.clicked(0,1,ClickType.PICKUP,p);
        require(single.getCarried().getCount()==32 && single.count(0).intValue()==32,"right click takes half");
        single.clicked(0,0,ClickType.PICKUP,p);
        require(single.getCarried().isEmpty() && single.count(0).intValue()==64,"returns exact count");
        var second=craft(p,Gear.ingot(2),base);
        var third=craft(p,Gear.ingot(3),second);
        var last=craft(p,Gear.ingot(4),third);
        require(second.is(Backpacks.INFINITE.get())&&third.is(Backpacks.ADVANCED.get()),"tier III requires tier II");
        require(craft(p,Gear.ingot(3),base).isEmpty() && craft(p,Gear.ingot(4),second).isEmpty() &&
            craft(p,Gear.ingot(4),base).isEmpty(),"no skipping tiers");
        require(last.is(Backpacks.FINAL.get()) && last.getHoverName().getString().equals("青石") &&
                Backpacks.read(last).total().intValue()==3456 && Backpacks.automatic(last),"final pack preserves all contents");
        require(second.getHoverName().getString().equals("青石")&&Backpacks.read(second).total().intValue()==3456 &&
            Backpacks.read(third).total().intValue()==3456 && Backpacks.read(third).used()==54,"contents and name survive both upgrades");
        inv.setItem(0,second);
        var infinite=new PackMenu(102,inv,0);
        require(infinite.pages()==1 && infinite.kind.unlimited,"54 unlimited slots");
        for(int i=0;i<100;i++){inv.setItem(9,item(Items.DIRT,64));infinite.quickMoveStack(p,54);}
        require(infinite.count(0).intValue()==6464 && infinite.data().total().intValue()==9856,"unbounded same-item merge at full capacity");
        for(int i=1;i<36;i++)inv.setItem(i,item(Items.GRAVEL,64));
        infinite.quickMoveStack(p,0);
        require(infinite.count(0).intValue()==6464,"no extraction to full inventory");
        inv.setItem(9,item(Items.DIRT,57));
        infinite.quickMoveStack(p,0);
        require(infinite.count(0).intValue()==6457 && inv.getItem(9).getCount()==64,"7 item remainder");
        inv.clearContent();inv.selected=0;
        inv.setItem(0,new ItemStack(Backpacks.ADVANCED.get()));
        var wide=new PackMenu(103,inv,0);
        require(wide.pages()==8 && wide.kind.unlimited && !wide.clickMenuButton(p,8),"8 pages and page 9 refused");
        for(int i=0;i<432;i++){
            inv.setItem(9,named(Items.PAPER,"票据 "+i));
            wide.quickMoveStack(p,54);
            if(!inv.getItem(9).isEmpty())throw new AssertionError("capacity "+i);
        }
        require(wide.data().used()==432 && wide.data().total().intValue()==432,"432 different names in 432 slots");
        wide.clickMenuButton(p,7);
        require(wide.getSlot(53).getItem().getHoverName().getString().equals("票据 431"),"432nd slot address");
        inv.setItem(9,named(Items.PAPER,"票据 432"));wide.quickMoveStack(p,54);
        require(!inv.getItem(9).isEmpty(),"433rd item retained");
        inv.setItem(9,named(Items.PAPER,"票据 0"));wide.quickMoveStack(p,54);
        require(wide.data().count(0).intValue()==2 && inv.getItem(9).isEmpty(),"page 8 matches page 1");
        wide.clicked(53,0,ClickType.PICKUP,p);require(wide.getCarried().getHoverName().getString().equals("票据 431"),"last item withdraw");
        wide.setCarried(ItemStack.EMPTY);
        inv.setItem(9,new ItemStack(Backpacks.NORMAL.get()));wide.quickMoveStack(p,54);
        require(!inv.getItem(9).isEmpty() && wide.data().used()==431,"nesting blocked");
        wide.clicked(81,0,ClickType.PICKUP,p);wide.clicked(54,0,ClickType.SWAP,p);
        require(wide.getCarried().isEmpty() && wide.stillValid(p),"active pack locked");
        inv.setItem(0,new ItemStack(Items.STICK));require(!wide.stillValid(p),"menu expires on replacement");
        inv.clearContent();
        inv.setItem(0,new ItemStack(Backpacks.ADVANCED.get()));
        var pop=new PackMenu(104,inv,0);
        Item[] items={Items.DIRT,Items.STONE,Items.OAK_LOG,Items.IRON_INGOT,Items.COAL,Items.DIAMOND,Items.REDSTONE,Items.EMERALD,Items.GOLD_INGOT,
                Gear.ingot(1),Gear.ingot(2),Gear.ingot(3),Items.APPLE,Items.COBBLESTONE,Items.COPPER_INGOT};
        int[] counts={1000,2468,256,64,988,123,256,18,8192,128,96,64,11,1024,15};
        PackData data=PackData.EMPTY;
        for(int i=0;i<items.length;i++)data=data.replace(i,new ItemStack(items[i]),BigInteger.valueOf(counts[i]));
        data=data.replace(431,new ItemStack(Items.DIAMOND),MANY);
        inv.getItem(0).set(Backpacks.CONTENTS.get(),data);
        inv.setItem(9,item(Items.DIRT,14)); inv.setItem(10,item(Items.WHEAT,4)); inv.setItem(1,item(Items.DIRT,55));
        inv.setItem(2,new ItemStack(Backpacks.NORMAL.get()));inv.setItem(3,new ItemStack(Backpacks.INFINITE.get()));
        p.inventoryMenu.broadcastChanges();
    }
    static PackMenu menu(){return (PackMenu)mc.player.containerMenu;}
    static void transfer(int slot,int button,ClickType mode){mc.gameMode.handleInventoryMouseClick(menu().containerId,slot,button,mode,mc.player);}
    static void press(int dx) {
        int x=mc.screen.width/2-88+dx, y=mc.screen.height/2-116+138;
        mc.screen.mouseClicked(x,y,0);
        mc.screen.mouseReleased(x,y,0);
    }
    private static int waitTicks;
    static void tick(){
        // Filling all 432 slots can occupy the integrated server through several client catch-up
        // ticks. Wait for the corresponding inventory/menu packet, with a bounded deadline.
        if (state == 2) {
            boolean ready = switch (ticks) {
                case 9 -> mc.player.getMainHandItem().is(Backpacks.ADVANCED.get());
                case 17, 81 -> mc.screen instanceof PackScreen;
                case 39 -> menu().count(0).intValue() == 1014;
                case 47 -> menu().page() == 7;
                case 61 -> menu().page() == 6;
                case 74 -> mc.player.getOffhandItem().is(Backpacks.ADVANCED.get());
                default -> true;
            };
            if (!ready) {
                if (waitTicks++ == 0) log("awaiting inventory sync at step " + ticks);
                if (waitTicks > 100) throw new AssertionError("sync timed out at " + ticks + " " + mc.screen);
                --ticks;
                return;
            }
            waitTicks = 0;
        }
        if(ticks>255)throw new AssertionError("timeout "+state+" "+mc.screen);
        if(state==2)switch(ticks){
            case 1->server(PackCheck::verify);
            case 9->{GearCheck.clear();require(mc.player.getMainHandItem().is(Backpacks.ADVANCED.get()),"bag on client");
                mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND);}
            case 17->{
                require(mc.screen instanceof PackScreen && menu().data().count(0).intValue()==1000,"open full pack");
                GearCheck.clear();capture("v4-pack");
            }
            case 21->transfer(0,0,ClickType.PICKUP);
            case 26->{require(menu().getCarried().getCount()==64 && menu().count(0).intValue()==936,"real cursor takes one stack");transfer(0,0,ClickType.PICKUP);}
            case 32->press(142);
            case 39->{
                require(menu().count(0).intValue()==1014 && mc.player.getInventory().getItem(1).getCount()==55 && mc.player.getInventory().getItem(10).getCount()==4,"matching button skips hotbar and unmatched");
                press(7+7*14+5);
            }
            case 47->{
                require(menu().page()==7 && menu().count(53).equals(MANY),"client beyond long 8/8");
                capture("v4-pack8");transfer(53,0,ClickType.QUICK_MOVE);
            }
            case 54->{require(menu().count(53).equals(MANY.subtract(BigInteger.valueOf(64))),"giant stack withdraw exact");
                server(p->{require(((PackMenu)p.containerMenu).page()==7 && Backpacks.read(p.getMainHandItem()).count(431).equals(MANY.subtract(BigInteger.valueOf(64))),"server matches page and count");});
                mc.screen.mouseScrolled(120,120,0,1);}
            case 61->{require(menu().page()==6,"wheel switches");mc.screen.onClose();}
            case 69->server(p->{var inv=p.getInventory();var main=inv.getItem(0);inv.setItem(0,ItemStack.EMPTY);inv.setItem(Inventory.SLOT_OFFHAND,main);p.inventoryMenu.broadcastChanges();});
            case 74->mc.gameMode.useItem(mc.player,InteractionHand.OFF_HAND);
            case 81->{
                require(mc.screen instanceof PackScreen,"offhand works");
                transfer(0,1,ClickType.PICKUP);
            }
            case 87->{require(menu().getCarried().getCount()==32 && menu().count(0).intValue()==982,"offhand transfer");
                mc.screen.onClose();}
            case 96->{server(p->p.server.saveEverything(true,true,false));state=9;ticks=0;mc.level.disconnect();mc.disconnect(new TitleScreen());}
        }
        if(state==10 && ticks==32){
            var contents=Backpacks.read(mc.player.getOffhandItem());
            require(contents.count(0).intValue()==982 && contents.count(431).equals(MANY.subtract(BigInteger.valueOf(64))),"reload retains both pages and huge quantity");
            require(mc.player.getInventory().countItem(Items.DIRT)==87,"close returns carried stack");
            finish();
        }
    }
}
