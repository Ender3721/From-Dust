package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.Economy.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import org.lwjgl.glfw.GLFW;

final class Factory {
    static BlockPos spot;
    static long savedDust;
    static int oldId;
    static int line;
    static int expected;
    static int order;
    static void fund(ServerPlayer p, Price cost) {
        var data=Progress.of(p);
        data.earn(cost.dust());
        for (var part:cost.parts()) p.getInventory().add(new ItemStack(Workshop.sample(part.material()),part.count()));
    }
    static void upgrade(ServerPlayer p,Skill skill) {
        var data=Progress.of(p);
        var level=data.level(skill);
        var cost=skill.price(level);
        long initial=data.dust();
        fund(p,cost);
        Workshop.process(p,new WorkshopNet.Order(WorkshopNet.UPGRADE,skill.ordinal(),level));
        require(data.level(skill)==level+1 && data.dust()==initial,skill+" level "+(level+1)+" charged");
    }
    static void blockTest(ServerPlayer p) {
        var data=Progress.of(p);
        var inv=p.getInventory();
        var cost=Skill.ARM.price(2);
        data.earn(cost.dust());
        ItemStack named=new ItemStack(Items.BIRCH_LOG,12);
        named.set(DataComponents.CUSTOM_NAME,Component.literal("Keep"));
        inv.add(named);
        long before=data.dust();
        Workshop.process(p,new WorkshopNet.Order(WorkshopNet.UPGRADE,0,2));
        require(data.dust()==before && inv.countItem(Items.BIRCH_LOG)==12 && data.stage()==2,"named items and insufficient costs protected");
    }
    static void stone(ServerPlayer p) {
        var l=p.serverLevel();
        var pos=p.blockPosition().offset(2,0,2);
        var st=Blocks.STONE.defaultBlockState();
        l.setBlockAndUpdate(pos,st);
        p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        require(st.canHarvestBlock(l,pos,p),"stone head can harvest bare-handed");
        require(!Blocks.DIAMOND_ORE.defaultBlockState().canHarvestBlock(l,pos,p),"stone head cannot yield diamond");
        long before=Progress.of(p).dust();
        require(!p.gameMode.destroyBlock(pos),"stone is partial until last slice");
        Cuts.carve(l,pos,st,48);
        var d=Progress.of(p); d.earn(48); d.digging=pos;d.finishing=true;
        require(p.gameMode.destroyBlock(pos),"break stone");
        d.stopDigging();
        require(Progress.of(p).dust()==before+64,"stone dust +64");
        require(l.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(.3)).stream().anyMatch(e->e.getItem().is(Items.COBBLESTONE)),"real cobble drop");
    }
    static void mill(ServerPlayer p,Line type) {
        var data=Progress.of(p);
        var world=p.serverLevel();
        var inv=p.getInventory();
        var pos=p.blockPosition().offset(type.ordinal()*2-10,1,5);
        int built=data.built();
        var price=type.price;
        fund(p,price);
        Workshop.process(p,new WorkshopNet.Order(WorkshopNet.BUILD,type.ordinal(),0));
        var machine=Machines.block(type);
        int slot=inv.findSlotMatchingItem(new ItemStack(machine));
        require(slot>=0 && data.built()==built+1,"paid for "+type);
        inv.removeItem(slot,1);
        world.setBlockAndUpdate(pos.below(),Blocks.CHEST.defaultBlockState());
        world.setBlockAndUpdate(pos,machine.defaultBlockState());
        machine.setPlacedBy(world,pos,machine.defaultBlockState(),p,new ItemStack(machine));
        var mill=(MillEntity)world.getBlockEntity(pos);
        var chest=(ChestBlockEntity)world.getBlockEntity(pos.below());
        long old=data.dust(), output=data.output();
        int batch=data.machineYield();
        for (int i=0;i<20*type.seconds;i++) mill.tick();
        for (int i=0;i<40;i++) mill.tick();
        int cycles=1+40/(20*type.seconds);
        int count=chest.countItem(Workshop.product(type))+mill.stored();
        require(count==batch*cycles && data.dust()-old==(long)count*type.dust && data.output()-output==count
            && chest.countItem(Workshop.product(type))>=Math.min(batch,64),type+" batch "+batch+" saved and credited");
    }
    static void inventoryFull(ServerPlayer p) {
        var inv=p.getInventory();
        for(int i=0;i<inv.items.size();i++) inv.setItem(i,new ItemStack(Items.GRAVEL,64));
        var data=Progress.of(p);
        data.earn(100);
        long before=data.dust();
        Workshop.process(p,new WorkshopNet.Order(WorkshopNet.BUILD,Line.SOIL.ordinal(),0));
        require(data.dust()==before && data.built()==0,"full inventory refuses order without spending");
        inv.clearContent();
    }
    static void buffer(ServerPlayer p) {
        var data=Progress.of(p);
        var l=p.serverLevel();
        spot=p.blockPosition().offset(0,0,2);
        var state=Machines.block(Line.DIAMOND).defaultBlockState();
        l.setBlockAndUpdate(spot,state);
        var be=(MillEntity)l.getBlockEntity(spot);
        be.bind(p);
        long old=data.dust();
        for(int i=0;i<20*Line.DIAMOND.seconds*4;i++) be.tick();
        require(be.full() && be.stored()==STORAGE && be.running() && data.dust()==old+3L*STORAGE*Line.DIAMOND.dust,
                "512 items retained and the next 512 converted to double dust");
        var cap=l.getCapability(Capabilities.ItemHandler.BLOCK,spot,Direction.DOWN);
        require(cap!=null && cap.insertItem(0,new ItemStack(Items.DIAMOND),false).getCount()==1,"output port refuses insertion");
        require(cap.extractItem(0,100,true).getCount()==64 && be.stored()==512,"simulated extraction has no effect");
        require(cap.extractItem(0,24,false).getCount()==24 && be.stored()==488,"hopper extraction");
        var inv=p.getInventory();
        inv.clearContent();
        for(int i=0;i<inv.items.size();i++) inv.setItem(i,new ItemStack(Items.GRAVEL,64));
        inv.setItem(8,new ItemStack(Items.DIAMOND,50));
        be.use(p);
        require(inv.countItem(Items.DIAMOND)==64 && be.stored()==474,"partial room leaves rest in buffer");
        inv.clearContent();
        be.use(p);
        require(inv.countItem(Items.DIAMOND)==474 && be.stored()==0,"right-click collects remaining items");
        inv.clearContent();
        var hit=new BlockHitResult(Vec3.atCenterOf(spot),Direction.NORTH,spot,false);
        p.setShiftKeyDown(true);
        p.gameMode.useItemOn(p,l,ItemStack.EMPTY,InteractionHand.MAIN_HAND,hit);
        p.setShiftKeyDown(false);
        require(be.refining(),"empty-hand sneak use toggles refining");
        old=data.dust();
        for(int i=0;i<20*Line.DIAMOND.seconds;i++) be.tick();
        require(be.stored()==0 && data.dust()-old==2L*data.machineYield()*Line.DIAMOND.dust,"refining gives twice dust and no stock");
        l.setBlockAndUpdate(spot.east(),Blocks.REDSTONE_BLOCK.defaultBlockState());
    }

    static void tick() {
        if (ticks>310) throw new AssertionError("factory timeout "+state+" "+mc.screen);
        var d=Progress.of(mc.player);
        switch(state) {
            case 2 -> {
                if(ticks==1) server(p->upgrade(p,Skill.ARM));
                if(ticks==4) server(p->upgrade(p,Skill.ARM));
                if(ticks==7) server(Factory::blockTest);
                if(ticks==10) server(p->upgrade(p,Skill.ARM));
                if(ticks==13) server(Factory::stone);
                if(ticks==16) server(p->upgrade(p,Skill.FOCUS));
                if(ticks==19) server(p->upgrade(p,Skill.DRIVE));
                if(ticks==22) server(p->upgrade(p,Skill.ARM));
                if(ticks==24) server(p->{Progress.of(p).earn(100_000);PowerCheck.buy(p,Talents.BURST);});
                if(ticks==27) key(GLFW.GLFW_KEY_V);
                if(ticks==34) {
                    require(d.stage()==4 && d.handYield()==8 && d.machineYield()==8,"V boost multiplies both paths");
                    next();
                }
            }
            case 3 -> {
                if(ticks%3!=0) return;
                if(d.stage()<MAX_STAGE) server(p->upgrade(p,Skill.ARM));
                else if(d.level(Skill.DRIVE)<MAX_DRIVE) server(p->upgrade(p,Skill.DRIVE));
                else if(d.level(Skill.FOCUS)<MAX_FOCUS) server(p->upgrade(p,Skill.FOCUS));
                else {
                    require(d.machineYield()==256 && d.handYield()==44 && d.timer()>0 && d.boost()==4 && d.upkeep()==360,"sustained overdrive x256 machine x44 hand");
                    server(Factory::inventoryFull);
                    next();
                }
            }
            case 4 -> {
                if(ticks%3!=0) return;
                if(line==Line.values().length) {
                    server(Factory::buffer);
                    next();
                } else {
                    server(p->mill(p,Line.values()[line]));
                    line++;
                }
            }
            case 5 -> {
                if(ticks==15) {
                    server(p->{
                        var l=p.serverLevel();
                        var m=(MillEntity)l.getBlockEntity(spot);
                        require(m.paused(),"redstone stops mill");
                        long v=Progress.of(p).dust();
                        for(int i=0;i<20*Line.DIAMOND.seconds*2;i++) m.tick();
                        require(v==Progress.of(p).dust(),"paused mill cannot mint dust");
                        var saved=m.saveWithoutMetadata(l.registryAccess());
                        var copy=new MillEntity(spot,m.getBlockState());
                        copy.loadWithComponents(saved,l.registryAccess());
                        require(copy.paused() && copy.refining() && copy.stored()==m.stored(),"block NBT roundtrip");
                        l.removeBlock(spot.east(),false);
                    });
                }
                if(ticks==35) {
                    server(p->{
                        var l=p.serverLevel();
                        var m=(MillEntity)l.getBlockEntity(spot);
                        require(!m.paused(),"redstone removed restarts mill");
                        p.setShiftKeyDown(true);m.use(p);p.setShiftKeyDown(false);
                        for(int i=0;i<20*Line.DIAMOND.seconds;i++) m.tick();
                        require(m.mode()==Mode.PRODUCE && m.stored()==256,"overflow mode fills free space first");
                        var output=l.getCapability(Capabilities.ItemHandler.BLOCK,spot,Direction.DOWN);
                        output.extractItem(0,40,false);
                        long initial=Progress.of(p).dust();
                        for(int i=0;i<20*Line.DIAMOND.seconds*2;i++) m.tick();
                        require(m.stored()==512 && Progress.of(p).dust()-initial==(296+216*2)*Line.DIAMOND.dust,"partially full overflow mills only excess");
                        for(int i=0;i<20*Line.DIAMOND.seconds;i++) m.tick();
                        require(m.stored()==512 && Progress.of(p).dust()-initial==(296+472*2)*Line.DIAMOND.dust,"full overflow produces dust without touching stock");
                        for (int n=0;n<4;n++) output.extractItem(0,64,false);
                        require(m.stored()==256,"one batch stock before removal");
                        require(p.gameMode.destroyBlock(spot),"pick up machine");
                        var drops=l.getEntitiesOfClass(ItemEntity.class,new AABB(spot).inflate(.35));
                        int machines=0, diamonds=0;
                        for(ItemEntity e:drops){
                            if(e.getItem().is(Machines.block(Line.DIAMOND).asItem())) machines+=e.getItem().getCount();
                            if(e.getItem().is(Items.DIAMOND)) diamonds+=e.getItem().getCount();
                        }
                        require(machines==1 && diamonds==256,"machine and contents dropped once");
                    });
                    next();
                }
            }
            case 6 -> {
                if(ticks==1) {
                    mc.player.setXRot(-7);mc.player.setYRot(0);
                    mc.gui.getChat().clearMessages(true);
                    server(p->{
                        var l=p.serverLevel();
                        var at=p.blockPosition().offset(2,0,1);
                        spot=at;
                        l.setBlockAndUpdate(at,Machines.block(Line.GOLD).defaultBlockState());
                        var be=(MillEntity)l.getBlockEntity(at);
                        be.bind(p);
                        for(int i=0;i<20*Line.GOLD.seconds;i++) be.tick();
                        l.setBlockAndUpdate(at.east(),Blocks.REDSTONE_BLOCK.defaultBlockState());
                        p.setRespawnPosition(l.dimension(),p.blockPosition(),0,true,false);
                    });
                }
                if(ticks==16) {capture("factory-line"); key(GLFW.GLFW_KEY_G);}
                if(ticks==24) capture("factory-end");
                if(ticks==27) mc.screen.keyPressed(GLFW.GLFW_KEY_2,0,0);
                if(ticks==30) click(65,174);
                if(ticks==37) capture("factory-machine");
                if(ticks==42) mc.screen.keyPressed(GLFW.GLFW_KEY_3,0,0);
                if(ticks==44) click(44,177);
                if(ticks==50) capture("factory-stats");
                if(ticks==60) {
                    mc.screen.onClose();
                    oldId=mc.player.getId();savedDust=d.dust();
                    server(p->p.hurt(p.damageSources().genericKill(),Float.MAX_VALUE));
                    next();
                }
            }
            case 7 -> {
                if(mc.screen instanceof DeathScreen && ticks>10) {
                    mc.player.respawn();
                    mc.setScreen(null);
                    next();
                }
            }
            case 8 -> {
                if(mc.player.isAlive() && mc.screen==null && ticks>25) {
                    require(d.stage()==8 && d.built()==11 && d.dust()>=savedDust-360 && d.learned(Talents.BURST) && d.machineYield()==64,"death retained upgrades and production");
                    savedDust=d.dust();
                    server(p->p.getServer().saveEverything(true,true,false));
                    next();
                    mc.level.disconnect();
                    mc.disconnect(new TitleScreen());
                }
            }
            case 10 -> {
                if(ticks>30 && mc.screen==null) {
                    require(d.stage()==8 && d.built()==11 && d.dust()>=savedDust-360 && d.learned(Talents.BURST) && d.machineYield()==64,"world reopen retained player data");
                    server(p->{
                        var be=(MillEntity)p.serverLevel().getBlockEntity(spot);
                        require(be!=null && be.paused() && be.stored()==256,"world reopen retained real machine stock and state");
                    });
                    finish();
                }
            }
        }
    }
}
