package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import dev.ender3721.mcmod.client.AbilityWheel;
import dev.ender3721.mcmod.client.WorkshopScreen;
import java.math.BigInteger;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;

final class PowerCheck {
    static final long INITIAL=7_000_000L;
    static int bought;
    static BlockPos home;
    static void setup(int stage) {
        server(p->{
            var d=Progress.of(p);
            while(d.stage()<stage) d.advance(Economy.Skill.ARM);
            d.earn(INITIAL);
            p.getInventory().clearContent();
            p.inventoryMenu.broadcastChanges();
            WorkshopNet.sync(p,false);
        });
    }
    static void buy(ServerPlayer p,int... ids) {
        var d=Progress.of(p);
        for(int id:ids) {
            long before=d.dust();
            require(d.learn(id,d.receipt()) && d.learned(id) && !d.running(id)
                    && d.dust()==before-AbilityCost.of(id).unlock(),"purchased only "+id);
        }
        WorkshopNet.sync(p,false);
    }
    static void row(int r) {click(50,61+144*r/Talents.COUNT);}
    static void open(){ key(GLFW.GLFW_KEY_K); }
    static void press(){ click(255,178); }
    static void reload(){
        state=9;ticks=0;
        mc.level.disconnect();
        mc.disconnect(new TitleScreen());
    }
    static void powers(){
        var d=Progress.of(mc.player);
        if(state==2)switch(ticks){
            case 1 -> {
                server(p->{
                    var a=Progress.of(p);
                    require(!a.temper(1,a.receipt()),"early temper locked");
                    require(!Talents.use(p,a,Talents.FLIGHT),"early flight locked");
                    var copy=new Progress();
                    copy.deserializeNBT(p.registryAccess(),new net.minecraft.nbt.CompoundTag());
                    require(copy.tempered().signum()==0 && copy.pursuing()==0,"legacy defaults");
                    var tag=a.serializeNBT(p.registryAccess());
                    String large="1"+"0".repeat(45);
                    tag.putString("tempered",large);
                    tag.putInt("stage",3);
                    tag.putLong("dust",Economy.MAX_DUST);
                    copy.deserializeNBT(p.registryAccess(),tag);
                    require(copy.temper(1,copy.receipt()) && copy.tempered().equals(new BigInteger(large).add(BigInteger.ONE)),
                            "arbitrary precision step after a huge saved level");
                });
                setup(3);
            }
            case 5 -> open();
            case 10 -> {require(mc.screen instanceof WorkshopScreen,"K opens abilities");capture("talents-start");}
            case 12 -> press();
            case 23 -> {
                require(d.tempered().intValueExact()==1 && d.dust()==INITIAL-16_000,"paid 16k with the real first button");
                server(p->{
                    var a=Progress.of(p);
                    require(!a.temper(10,a.receipt()-1) && !a.temper(-1,a.receipt()),"stale or malicious quotes rejected");
                });
                click(256,171);
            }
            case 31 -> {
                require(d.tempered().intValueExact()==11 && d.dust()==INITIAL-Tempering.quote(BigInteger.ZERO,11),"10 step quote");
                capture("talents-up");
                bought=Tempering.affordable(BigInteger.ZERO,INITIAL);
                click(338,171);
            }
            case 39 -> {
                require(d.tempered().intValueExact()==bought && d.dust()==INITIAL-Tempering.quote(BigInteger.ZERO,bought),
                        "buy max "+bought);
                require(!d.has(Deed.DRAGON) && d.threat()==2+Tempering.extraThreat(d.tempered()).intValueExact(),"threat linked before dragon");
                mc.screen.onClose();
            }
            case 44 -> reload();
        }
        if(state==10 && ticks==20){
            require(d.tempered().intValueExact()==bought && d.dust()==INITIAL-Tempering.quote(BigInteger.ZERO,bought),
                    "reloaded levels and exact wallet");
            finish();
        }
    }

    static void foods(){
        var data=Progress.of(mc.player);
        var inventory=mc.player.getInventory();
        switch(ticks){
            case 1 -> {
                setup(5);
                server(p->{
                    var inv=p.getInventory();
                    var collection=new ItemStack(Items.BREAD,3);
                    collection.set(DataComponents.CUSTOM_NAME,Component.literal("Do not spend"));
                    inv.setItem(9,collection);
                    inv.setItem(10,new ItemStack(Items.BREAD,21));
                    inv.setItem(11,new ItemStack(Items.CARROT,2));
                    p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,new ItemStack(Items.BREAD,32));
                    require(!FoodCraft.convert(p,0,1),"food cannot bypass purchase");
                    buy(p,Talents.FOOD);
                    require(FoodCraft.count(p,0)==21,"named and offhand food excluded");
                    require(!FoodCraft.convert(p,-1,1)&&!FoodCraft.convert(p,0,65)&&!FoodCraft.convert(p,Integer.MAX_VALUE,1),"bad orders rejected");
                    p.inventoryMenu.broadcastChanges();
                });
            }
            case 6 -> open();
            case 11 -> row(Talents.FOOD);
            case 14 -> {capture("talents-food"); press();}
            case 21 -> {
                require(inventory.countItem(Items.COOKED_BEEF)==1 && data.dust()==INITIAL-6400-240,"converted regular food to cooked beef");
                click(250,109);
            }
            case 24 -> press();
            case 30 -> {
                require(inventory.countItem(Items.GOLDEN_APPLE)==1 && data.dust()==INITIAL-6400-12_240,"four breads and dust make a golden apple");
                click(335,109);
            }
            case 35 -> {capture("talents-food-enchanted");press();}
            case 42 -> {
                require(inventory.countItem(Items.ENCHANTED_GOLDEN_APPLE)==1 && data.dust()==INITIAL-6400-252_240,"enchanted apple paid once");
                require(FoodCraft.count(mc.player,0)==0 && inventory.getItem(9).getCount()==3
                        && mc.player.getOffhandItem().getCount()==32,"no extra ingredient consumed");
                click(362,72);
            }
            case 46 -> {click(180,105);press();}
            case 55 -> {
                require(inventory.countItem(Items.CARROT)==1 && inventory.countItem(Items.COOKED_BEEF)==2,"right arrow changed to carrots");
                mc.screen.onClose();
                server(p->{
                    var inv=p.getInventory();
                    for(int i=0;i<36;i++) inv.setItem(i,new ItemStack(Items.STONE,64));
                    inv.setItem(10,new ItemStack(Items.BREAD,18));
                    long dust=Progress.of(p).dust();
                    require(FoodCraft.preview(p,2,1)==FoodCraft.Status.FULL && !FoodCraft.convert(p,2,1)
                            && inv.getItem(10).getCount()==18 && Progress.of(p).dust()==dust,"no loss when inventory full");
                    inv.setItem(10,new ItemStack(Items.BREAD,16));
                    require(FoodCraft.convert(p,2,1) && inv.getItem(10).is(Items.ENCHANTED_GOLDEN_APPLE),"consuming the last stack can free the result slot");
                    inv.setItem(11,new ItemStack(Items.BREAD,8));
                    require(FoodCraft.convert(p,0,8) && inv.getItem(11).getCount()==8 && inv.getItem(11).is(Items.COOKED_BEEF),"bulk conversion");
                });
                finish();
            }
        }
    }

    static void wheel(){ key(GLFW.GLFW_KEY_LEFT_ALT); }
    static void choose(int i,boolean release) {
        var s=mc.screen;
        require(s instanceof AbilityWheel,"Alt opens radial selector");
        double a=i*Math.PI/4;
        int r=i<0?0:64;
        s.mouseMoved(s.width/2.0+r*Math.sin(a),s.height/2.0-4-r*Math.cos(a));
        if (release) s.keyReleased(GLFW.GLFW_KEY_LEFT_ALT,0,0);
    }

    static void night(){
        var d=Progress.of(mc.player);
        if(state==2)switch(ticks) {
            case 1 -> {
                setup(5);
                server(p->buy(p,Talents.NIGHT,Talents.FIRE,Talents.FOOD));
            }
            case 6 -> wheel();
            case 10 -> choose(-1,true);
            case 12 -> {require(mc.screen==null && d.receipt()==0,"center cancels");wheel();}
            case 17 -> choose(6,false);
            case 20 -> {capture("ability-wheel");choose(6,true);}
            case 26 -> {
                require(d.night() && mc.player.hasEffect(MobEffects.NIGHT_VISION),"wheel toggles night");
                wheel();
            }
            case 32 -> choose(5,true);
            case 40 -> {
                require(d.fireproof() && mc.player.hasEffect(MobEffects.FIRE_RESISTANCE),"wheel toggles fireproof");
                server(p->{
                    require(!p.hurt(p.damageSources().lava(),4F),"actual lava resistance");
                    p.removeEffect(MobEffects.NIGHT_VISION);
                });
            }
            case 59 -> {require(mc.player.hasEffect(MobEffects.NIGHT_VISION),"renewed after removal");wheel();}
            case 64 -> {choose(4,true); require(mc.screen instanceof WorkshopScreen,"food shortcut opens food page");}
            case 70 -> {mc.screen.onClose();reload();}
        }
        if(state==10)switch(ticks){
            case 32 -> {
                require(d.night() && d.fireproof() && mc.player.hasEffect(MobEffects.NIGHT_VISION)
                    && mc.player.hasEffect(MobEffects.FIRE_RESISTANCE),"toggles survive world restart");
                wheel();
            }
            case 38 -> choose(6,true);
            case 47 -> {
                require(!d.night() && !mc.player.hasEffect(MobEffects.NIGHT_VISION),"owned effect removed");
                server(p->{
                    var a=Progress.of(p);
                    p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,2400));
                    Talents.use(p,a,Talents.NIGHT);
                    Talents.use(p,a,Talents.NIGHT);
                    require(p.hasEffect(MobEffects.NIGHT_VISION) && p.getEffect(MobEffects.NIGHT_VISION).getDuration()>2000,
                            "does not delete another potion");
                });
                finish();
            }
        }
    }

    static void wings() {
        var d=Progress.of(mc.player);
        switch(ticks) {
            case 1 -> {
                setup(5);
                server(p->{
                    buy(p,Talents.FLIGHT,Talents.SURFACE,Talents.HOME);
                    home=p.blockPosition();
                    var w=p.serverLevel();
                    require(!Talents.use(p,Progress.of(p),Talents.SURFACE) && Progress.of(p).surfaceCooldown()==0,
                            "surface failure costs no cooldown");
                    p.setRespawnPosition(Level.OVERWORLD,home,0,true,false);
                    for(int x=-3;x<=3;x++) for(int z=-3;z<=3;z++)
                        w.setBlockAndUpdate(home.offset(x+9,7,z),Blocks.STONE.defaultBlockState());
                    p.teleportTo(home.getX()+9.5,home.getY(),home.getZ()+.5);
                });
            }
            case 17 -> wheel();
            case 22 -> choose(2,true);
            case 31 -> {
                require(mc.player.getBlockY()==home.getY()+8 && d.surfaceCooldown()>0,"teleported through roof to open surface");
                wheel();
            }
            case 36 -> choose(3,true);
            case 44 -> {
                require(mc.player.blockPosition().equals(home) && d.homeCooldown()>0,"returned to personal respawn point");
                key(GLFW.GLFW_KEY_Z);
            }
            case 52 -> {
                log("flight client ticks="+d.flightTicks()+" flying="+mc.player.getAbilities().flying+" may="+mc.player.mayFly()+" pos="+mc.player.position()+" result="+d.resultCode());
                server(p->log("flight server ticks="+Progress.of(p).flightTicks()+" flying="+p.getAbilities().flying+" may="+p.mayFly()+" pos="+p.position()));
                require(d.flightTicks()>0 && mc.player.getAbilities().flying && mc.player.getAbilities().mayfly,"Z grants active flight");
                capture("talents-flying");
            }
            case 65 -> {wheel();}
            case 70 -> choose(0,true);
            case 78 -> {
                require(d.flightTicks()==0 && !mc.player.getAbilities().mayfly && d.flightCooldown()>0,"radial landing revokes grant");
                server(p->{
                    var a=Progress.of(p);
                    require(!Talents.use(p,a,Talents.FLIGHT),"cannot bypass cooldown");
                    a.flightCooldown=0;
                    p.teleportTo(p.getX(),p.getY()+7,p.getZ());
                    require(Talents.use(p,a,Talents.FLIGHT),"can fly again after cooldown");
                    a.flightTicks=5;
                });
            }
            case 90 -> {
                require(!mc.player.getAbilities().mayfly && !mc.player.getAbilities().flying && mc.player.hasEffect(MobEffects.SLOW_FALLING),
                        "expires in air with slow falling");
                server(p->{
                    var a=Progress.of(p);
                    a.flightCooldown=0;
                    require(Talents.use(p,a,Talents.FLIGHT),"test disconnect during flight");
                });
            }
            case 96 -> reload();
        }
    }
    static void tick() {
        if(ticks>450) throw new AssertionError("timeout "+phase+" "+state);
        switch(phase) {
            case "powers" -> powers();
            case "foods" -> foods();
            case "night" -> night();
            case "wings" -> {
                if(state==2) wings();
                else if(state==10 && ticks==25){
                    require(!mc.player.getAbilities().mayfly && Progress.of(mc.player).flightTicks()==0
                            && Progress.of(mc.player).flightCooldown()>0,"flight cannot leak through logout");
                    finish();
                }
            }
        }
    }
}
