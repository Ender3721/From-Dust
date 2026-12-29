package dev.ender3721.mcmod;
import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.Economy.*;
import static dev.ender3721.mcmod.Factory.upgrade;
import static dev.ender3721.mcmod.Factory.fund;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.minecraft.server.level.ServerPlayer;
import org.lwjgl.glfw.GLFW;
import java.util.UUID;
import java.util.List;

final class Arena {
    static int skillIndex=0;
    static Mob early;
    static java.util.UUID saved;
    static double hp;
    static BlockPos home;
    static int baseline;
    static void arm(ServerPlayer p) {
        var d=Progress.of(p);while(d.stage()<8)d.advance(Skill.ARM);
        d.earn(850_000_000);
        p.serverLevel().setDayTime(6000);
        WorkshopNet.sync(p,false);
    }
    static void spawn(ServerPlayer p) {
        var l=p.serverLevel();
        early=EntityType.ZOMBIE.create(l,null,p.blockPosition().offset(5,0,4),MobSpawnType.NATURAL,false,false);
        early.setNoAi(true);early.setInvulnerable(true);l.addFreshEntity(early);
        require(!early.getPersistentData().contains(Hunts.POWER),"no scaled enemies at spawn");
    }
    static void spawnMore(ServerPlayer p) {
        var d=Progress.of(p);var l=p.serverLevel();
        require(!early.getPersistentData().contains(Hunts.POWER),"existing monsters not retroactively buffed");
        int power=d.threat();require(power==10,"base threat is 10 before tempering");
        var mob=EntityType.SKELETON.create(l,null,p.blockPosition().offset(6,0,6),MobSpawnType.NATURAL,false,false);
        mob.setNoAi(true);mob.setInvulnerable(true);mob.setPersistenceRequired();
        l.addFreshEntity(mob);
        require(mob.getPersistentData().getInt(Hunts.POWER)==power,"natural skeleton assigned nearest player power");
        hp=mob.getMaxHealth();saved=mob.getUUID();
        require(hp>=55.9 && mob.getHealth()==hp && mob.getAttributeValue(Attributes.MOVEMENT_SPEED)>.27,"skeleton full health and speed scaled "+hp);
        var other=EntityType.SKELETON.create(l,null,p.blockPosition().offset(4,0,6),MobSpawnType.SPAWNER,false,false);
        other.setNoAi(true);l.addFreshEntity(other);
        require(!other.getPersistentData().contains(Hunts.POWER),"spawner remains vanilla");other.discard();
        var cow=EntityType.COW.create(l,null,p.blockPosition().offset(5,0,4),MobSpawnType.NATURAL,false,false);
        l.addFreshEntity(cow);require(!cow.getPersistentData().contains(Hunts.POWER),"passive mobs unchanged");cow.discard();
        var zombie=EntityType.ZOMBIE.create(l,null,p.blockPosition().offset(4,0,7),MobSpawnType.NATURAL,false,false);
        zombie.setNoAi(true);l.addFreshEntity(zombie);
        require(zombie.getAttributeValue(Attributes.ATTACK_DAMAGE)>=5.69,"natural zombie damage scales "+zombie.getAttributeValue(Attributes.ATTACK_DAMAGE));
        zombie.discard();
        early.discard();
    }
    static void tick() {
        var d=Progress.of(mc.player);
        if(ticks>380)throw new AssertionError("arena timeout "+state+" "+mc.screen);
        switch(state){
            case 2->{
                if(ticks==1)server(p->{spawn(p);arm(p);});
                if(ticks==4)server(p->{fund(p,Forge.I.price);p.inventoryMenu.broadcastChanges();WorkshopNet.sync(p,false);});
                if(ticks==8){mc.getToasts().clear();key(GLFW.GLFW_KEY_G);}
                if(ticks==14)mc.screen.keyPressed(51,0,0);
                if(ticks==19)capture("forge-open");
                if(ticks==21)click(247,179);
                if(ticks==29){
                    require(d.forged()==8 && mc.player.getInventory().countItem(Relics.I.get())==8 && d.has(Deed.I),"real UI crafts 8 tier I");
                    capture("forge-done");
                    mc.screen.onClose();next();
                }
            }
            case 3->{
                if(ticks%3!=0) return;
                int index=ticks/3;
                if(index<5){
                    server(p->{
                        var f=Forge.values()[index];
                        fund(p,f.price);
                        int before=p.getInventory().countItem(Relics.product(f));
                        Workshop.process(p,new WorkshopNet.Order(WorkshopNet.FORGE,index,0));
                        require(p.getInventory().countItem(Relics.product(f))==before+f.amount,"actual recipe "+f);
                    });return;
                }
                if (index==5) {
                    server(p->{
                        var f=Forge.I;
                        fund(p,f.cost(4));
                        long before=Progress.of(p).dust();
                        int owned=p.getInventory().countItem(Relics.I.get());
                        Workshop.process(p,new WorkshopNet.Order(WorkshopNet.FORGE,f.ordinal(),4));
                        require(p.getInventory().countItem(Relics.I.get())==owned+32 && Progress.of(p).resultQuantity()==32
                            && Progress.of(p).dust()==before-19200, "forge 4 batches and charge 19200");
                    });return;
                }
                if (index==6) {
                    server(p->{
                        fund(p,Forge.I.cost(4));
                        long before=Progress.of(p).dust();
                        int owned=p.getInventory().countItem(Relics.I.get());
                        Workshop.process(p,new WorkshopNet.Order(WorkshopNet.FORGE,0,5));
                        require(p.getInventory().countItem(Relics.I.get())==owned && Progress.of(p).dust()==before
                            && Workshop.count(p,Material.STONE)>=96, "reject illegal batch size, no debit");
                    });return;
                }
                if(skillIndex<18) {
                    Skill skill=Skill.values()[3+skillIndex/6];
                    server(p->upgrade(p,skill));skillIndex++;return;
                }
                server(p->{
                    Progress.of(p).earn(15_000);
                    PowerCheck.buy(p,Talents.BLINK);
                    Combat.apply(p);Combat.apply(p);
                    require(p.getMaxHealth()==40 && p.getArmorValue()==12,"defense and health applied exactly once");
                    require(p.getAttributeValue(Attributes.ATTACK_DAMAGE)==21,"effective 21 melee damage");
                    require(Math.abs(p.getAttributeValue(Attributes.MOVEMENT_SPEED)-.185)<.001,"stride speed");
                    require(p.getAttributeValue(Attributes.STEP_HEIGHT)>1,"automatic step up");
                    spawnMore(p);
                    p.teleportTo(p.serverLevel(),p.getX(),p.getY(),p.getZ(),0,0);
                    home=p.blockPosition();
                });next();
            }
            case 4->{
                if(ticks==5){mc.getToasts().clear();mc.gui.getChat().clearMessages(true);key(GLFW.GLFW_KEY_G);}
                if(ticks==10)mc.screen.keyPressed(52,0,0);
                if(ticks==15)capture("battle-max");
                if(ticks==18)click(60,150);
                if(ticks==21)capture("blink-panel");
                if(ticks==24)click(244,177);
                if(ticks==30){require(d.walking(),"walk toggle");server(p->require(p.getAttributeValue(Attributes.MOVEMENT_SPEED)<.11,"walk effective"));click(244,177);}
                if(ticks==37){require(!d.walking(),"restored stride");mc.screen.onClose();}
                if(ticks==44)key(GLFW.GLFW_KEY_R);
                if(ticks==54){
                    require(d.blink()>0 && d.has(Deed.BLINK),"blink via R and badge");
                    server(p->{double dist=Math.sqrt(home.distSqr(p.blockPosition()));
                        require(dist>=30 && dist<=32,"blink distance "+dist);
                        require(!Talents.use(p,Progress.of(p),Talents.BLINK),"cannot chain blink before cooldown");
                        p.teleportTo(p.serverLevel(),home.getX()+.5,home.getY(),home.getZ()+.5,0,0);
                    });
                }
                if(ticks==64) {
                    server(p->{
                        var l=p.serverLevel();
                        for(int i=0;i<=3;i++) for(int x=-2;x<=2;x++) l.setBlockAndUpdate(home.offset(x,i,1),Blocks.OBSIDIAN.defaultBlockState());
                        require(Combat.landing(p,32)==null,"blink blocked by wall");
                        for(int i=0;i<=3;i++)for(int x=-2;x<=2;x++)l.removeBlock(home.offset(x,i,1),false);
                        var at=home.offset(0,0,12);
                        l.setBlockAndUpdate(at.below(),Blocks.MAGMA_BLOCK.defaultBlockState());
                        require(!Combat.safe(l,at),"magma rejected");
                        l.setBlockAndUpdate(at.below(),Blocks.GRASS_BLOCK.defaultBlockState());
                        l.setBlockAndUpdate(at,Blocks.LAVA.defaultBlockState());
                        require(!Combat.safe(l,at),"lava rejected");
                        l.removeBlock(at,false);
                        var data=Progress.of(p);data.nextHunt=20;Hunts.tick(p,data);
                        require(data.pursuing()==3,"spawned automatically without a confirmation");
                        WorkshopNet.sync(p,false);
                    });next();
                }
            }
            case 5->{
                if(ticks==3)key(GLFW.GLFW_KEY_G);
                if(ticks==10)mc.screen.keyPressed(52,0,0);
                if(ticks==12)mc.getToasts().clear();
                if(ticks==14)capture("rally");
                if(ticks==17)click(329,179);
                if(ticks==26){require(d.pursuing()==3 && d.nextHunt()>5900,"combat screen cannot defer");mc.screen.onClose();}
                if(ticks==30)server(p->{
                    var data=Progress.of(p);
                    var l=p.serverLevel();
                    var hunters=l.getEntitiesOfClass(Hunter.class,new AABB(home).inflate(40));
                    require(hunters.size()==3,"3 high level hunters spawned");
                    for(var h:hunters){require(h.rank()==10 && h.getTarget()==p,"rank and target");h.discard();}
                    data.pursuits.clear();
                    p.getInventory().clearContent();p.inventoryMenu.broadcastChanges();
                    for(int i=0;i<3;i++){
                        var h=Hunter.TYPE.get().create(l,null,home.offset((i-1)*2,0,5),MobSpawnType.NATURAL,false,false);
                        h.setNoAi(true);h.setYRot(180);h.yBodyRot=180;h.yHeadRot=180;h.setSilent(true);
                        Hunts.enhance(h,1+i*4,true);l.addFreshEntity(h);
                    }
                    p.teleportTo(l,p.getX(),p.getY(),p.getZ(),0,6);
                });
                if(ticks==37){mc.getToasts().clear();mc.gui.getChat().clearMessages(true);mc.options.hideGui=true;}
                if(ticks==55)capture("hunters");
                if(ticks==65){
                    mc.options.hideGui=false;
                    server(p->{
                        var l=p.serverLevel();
                        int defeated=0;
                        for (Hunter h:l.getEntitiesOfClass(Hunter.class,new AABB(home).inflate(8))){
                            h.hurt(p.damageSources().playerAttack(p),2000f);
                            defeated++;
                        }
                        var data=Progress.of(p);
                        require(defeated==3 && data.hunted()==3 && data.has(Deed.HUNTER) && data.has(Deed.ELITE),"real hunter kills tracked");
                        var drops=l.getEntitiesOfClass(ItemEntity.class,new AABB(home).inflate(9));
                        for(var ingot:List.of(Relics.I.get(),Relics.II.get(),Relics.III.get())) {
                            require(drops.stream().anyMatch(item->item.getItem().is(ingot) && item.getItem().getCount()==2),"tiered hunter drops "+ingot);
                        }
                        l.setDayTime(18000);
                    });next();
                }
            }
            case 6->{
                if(ticks==12)key(GLFW.GLFW_KEY_G);
                if(ticks==19)mc.screen.keyPressed(53,0,0);
                if(ticks==23)capture("quest");
                if(ticks==26)click(60,181);
                if(ticks==30){mc.getToasts().clear();capture("album");}
                if(ticks==40)mc.screen.onClose();
                if(ticks==134){
                    server(p->{
                        var world=p.serverLevel();
                        int wild=0,special=0,scaled=0;
                        for(var entity:world.getAllEntities()) if(entity instanceof Mob mob && mob instanceof Enemy && mob.getSpawnType()==MobSpawnType.NATURAL && !mob.getUUID().equals(saved)) {
                            wild++;if(mob.getPersistentData().getInt(Hunts.POWER)>0)scaled++;if(mob instanceof Hunter)special++;
                        }
                        log("NATURAL wild="+wild+" scaled="+scaled+" hunters="+special);
                        require(scaled>0,"native night spawns scaled");
                        world.setDayTime(6000);
                        p.hurt(p.damageSources().genericKill(),Float.MAX_VALUE);
                    });
                    next();
                }
            }
            case 7->{if(mc.screen instanceof DeathScreen && ticks>10){mc.player.respawn();mc.setScreen(null);next();}}
            case 8->{
                if(mc.player.isAlive() && mc.screen==null && ticks>25){
                    require(d.level(Skill.STRIDE)==6 && d.hunted()>=3 && d.has(Deed.BLINK),"new progress after death");
                    server(p->{require(p.getArmorValue()==12&&p.getMaxHealth()==40,"modifiers after respawn");
                        p.getFoodData().setFoodLevel(10);p.setHealth(25);
                        p.server.saveEverything(true,true,false);});
                    next();mc.level.disconnect();mc.disconnect(new TitleScreen());
                }
            }
            case 10->{
                if(ticks==35){
                    require(d.stage()==8 && d.level(Skill.GUARD)==6 && d.hunted()>=3 && d.has(Deed.COMPASS),"player save roundtrip");
                    server(p->{
                        require(p.getMaxHealth()==40 && p.getArmorValue()==12,"player attributes not duplicated on reload");
                        require(p.getHealth()==25,"wounded 25/40 health persists on reload");
                        var skeleton=(Mob)p.serverLevel().getEntity(saved);
                        require(skeleton!=null && skeleton.getMaxHealth()==hp && skeleton.getPersistentData().getInt(Hunts.POWER)==10,"monster not stacked on reload");
                    });
                    finish();
                }
            }
        }
    }
}
