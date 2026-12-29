package dev.ender3721.mcmod;
import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.Gear.Kind.*;
import static dev.ender3721.mcmod.Economy.Skill.*;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import org.lwjgl.glfw.GLFW;
final class GearCheck {
    static ItemStack piece(Gear.Kind part,int rank){return new ItemStack(Gear.item(part,rank));}
    static void wear(ServerPlayer p,int rank) {
        for(var kind:Gear.Kind.values())if(kind.armor())p.setItemSlot(ArmorItem.Type.valueOf(kind.name()).getSlot(),piece(kind,rank));
    }
    static void bench(ServerPlayer p){
        String[] shapes={"I/I/S","III/ S / S ","II/IS/ S","I/S/S","II/ S/ S","III/I I","I I/III/III","III/I I/I I","I I/I I"};
        var w=p.serverLevel();int checked=0;
        for(int r=1;r<=3;r++) {
            for(var kind:Gear.Kind.values()){
                String[] rows=shapes[kind.ordinal()].split("/");
                var slots=new java.util.ArrayList<ItemStack>();
                for(var row:rows)for(char key:row.toCharArray())
                    slots.add(key=='S'?new ItemStack(Items.STICK):key=='I'?new ItemStack(Gear.ingot(r)):ItemStack.EMPTY);
                var input=CraftingInput.of(rows[0].length(),rows.length,slots);
                var recipe=w.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,input,w).orElseThrow();
                var result=recipe.value().assemble(input,w.registryAccess());
                if(!result.is(Gear.item(kind,r))||result.getCount()!=1||!result.isDamageableItem()||
                   !result.getItem().isValidRepairItem(result,new ItemStack(Gear.ingot(r)))||
                   !p.getRecipeBook().contains(recipe.id())) throw new AssertionError("bad "+kind+" tier "+r+" recipe="+recipe.id()+" known="+p.getRecipeBook().contains(recipe.id()));
                checked++;
            }
        }
        require(checked==27,"craft, unlock and repair 27/27");
        require(!piece(SWORD,1).getItem().isValidRepairItem(piece(SWORD,1),new ItemStack(Gear.ingot(3))),"wrong tier repair blocked");
    }
    static void test(ServerPlayer p){
        var d=Progress.of(p);var w=p.serverLevel();
        while(d.stage()<6)d.advance(ARM);
        var pos=p.blockPosition().south(2);
        var tool=new Gear.Kind[]{PICKAXE,AXE,SHOVEL,HOE};
        var base=new int[]{64,96,64,0};
        var soils= new net.minecraft.world.level.block.state.BlockState[]{Blocks.STONE.defaultBlockState(),Blocks.OAK_LOG.defaultBlockState(),Blocks.DIRT.defaultBlockState(),((CropBlock)Blocks.WHEAT).getStateForAge(7)};
        for(int r=1;r<=3;r++) {
            long before=d.dust();
            for(int i=0;i<4;i++){
                p.setItemInHand(InteractionHand.MAIN_HAND,piece(tool[i],r));
                if(i==3)w.setBlockAndUpdate(pos.below(),Blocks.FARMLAND.defaultBlockState());
                w.setBlockAndUpdate(pos,soils[i]);
                long orig=d.dust();
                require(p.gameMode.destroyBlock(pos),"tool "+tool[i]+" "+r);
                long expected=i==3 ? (24<<(r-1)) : base[i]*(100+(25<<(r-1)))/100;
                if(d.dust()-orig!=expected)throw new AssertionError(tool[i]+" dust "+(d.dust()-orig)+" expected "+expected);
            }
            require(Gear.miningDust(p,soils[0],piece(SHOVEL,r))==64,"mismatched tool does not boost");
            require(Gear.miningDust(p,Blocks.WHEAT.defaultBlockState(),piece(HOE,r))==0,"immature wheat does not pay");
            p.setItemInHand(InteractionHand.MAIN_HAND,piece(SWORD,r));var target=new Zombie(w);
            target.setPos(p.getX(),p.getY(),p.getZ()+2);Hunts.enhance(target,2,false);
            w.addFreshEntity(target);long orig=d.dust();
            target.hurt(p.damageSources().playerAttack(p),5000F);
            require(d.dust()-orig==256*(100+(50<<(r-1)))/100,"sword "+r+" dust "+(d.dust()-orig));
        }
        wear(p,1);
        p.setItemSlot(EquipmentSlot.LEGS,piece(LEGGINGS,2));
        var suit=Gear.worn(p);
        require(suit.set()==0 && suit.mining()==10 && suit.combat()==30 && suit.speed()==4 && suit.production()==10,"mixed armor individual bonuses");
        w.setBlockAndUpdate(pos,Machines.block(Economy.Line.SOIL).defaultBlockState());
        var mill=(MillEntity)w.getBlockEntity(pos);mill.bind(p);
        long orig=d.dust();
        for(int i=0;i<200;i++)mill.tick();
        require(d.dust()-orig==11 && mill.stored()==2,"machine remainder preserved "+(d.dust()-orig));
        for(int r=1;r<=3;r++){
            wear(p,r);suit=Gear.worn(p);
            require(suit.set()==r && suit.mining()==30*r && suit.combat()==35*r && suit.production()==30*r && suit.speed()==4*r,"full set "+r);
        }
        mill.bind(p);orig=d.dust();for(int i=0;i<200;i++)mill.tick();
        require(d.dust()-orig==19 && mill.stored()==4,"set only affects machine dust");
        require(Gear.miningDust(p,soils[0],piece(PICKAXE,3))==185,"max gear effective gathering");
        require(Gear.killDust(p,256,true)==1036,"set and melee bonus stack");
        Combat.apply(p);WorkshopNet.sync(p,false);p.inventoryMenu.broadcastChanges();
    }

    static void clear(){mc.getToasts().clear();mc.gui.getChat().clearMessages(true);}
    static void tick(){
        switch(ticks){
            case 1->server(p->{
                for(int r=1;r<=3;r++)p.getInventory().add(new ItemStack(Gear.ingot(r),24));
                p.inventoryMenu.broadcastChanges();
            });
            case 9->server(p->{bench(p);test(p);});
            case 18->{
                clear();require(Gear.worn(mc.player).set()==3,"full set synced");
                require(mc.player.getAttributeValue(Attributes.MOVEMENT_SPEED)>.111,"wearing boots boosts movement");
                mc.setScreen(new InventoryScreen(mc.player));
            }
            case 25->capture("v4-inventory");
            case 30->{mc.screen.onClose();key(GLFW.GLFW_KEY_G);}
            case 36->mc.screen.keyPressed(GLFW.GLFW_KEY_3,0,0);
            case 40->clear();
            case 42->capture("v4-forging");
            case 45->mc.screen.keyPressed(GLFW.GLFW_KEY_6,0,0);
            case 51->{clear();click(54,152);}
            case 55->capture("v4-gear");
            case 60->click(54,134);
            case 66->capture("v4-guide");
            case 68->click(54,170);
            case 71->capture("v4-bag-manual");
            case 72->click(54,188);
            case 77->capture("v5-domain-guide");
            case 78->{
                mc.screen.onClose();
                server(p->{p.setItemSlot(EquipmentSlot.FEET,ItemStack.EMPTY);p.inventoryMenu.broadcastChanges();});
            }
            case 90->{
                require(Gear.worn(mc.player).set()==0 && mc.player.getAttributeValue(Attributes.MOVEMENT_SPEED)<.101,"set and boots removed");
                finish();
            }
        }
    }
}
