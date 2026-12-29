package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.Talents.*;
import static net.minecraft.world.entity.ai.attributes.Attributes.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import org.lwjgl.glfw.GLFW;

final class BenefitsCheck {
    private record Stats(double hit,double armor,double speed,float max,float hp,double step) {
        static Stats read(ServerPlayer p) {
            return new Stats(p.getAttributeValue(ATTACK_DAMAGE),p.getAttributeValue(ARMOR),
                    p.getAttributeValue(MOVEMENT_SPEED),p.getMaxHealth(),p.getHealth(),p.getAttributeValue(STEP_HEIGHT));
        }
    }
    static Stats survival;
    static int startFlight, switched;
    static long startDust, startEarned;
    static MillEntity mill;

    static void setup(ServerPlayer p) {
        var d=Progress.of(p);
        d.advance(Economy.Skill.DRIVE);
        for(int i=0;i<3;i++) {
            d.advance(Economy.Skill.STRIDE);
            d.advance(Economy.Skill.GUARD);
            d.advance(Economy.Skill.STRIKE);
        }
        PowerCheck.buy(p,NIGHT,FIRE,BURST,FLIGHT,BLINK,TEMPER);
        p.setItemSlot(EquipmentSlot.CHEST,Reforging.improve(new ItemStack(Gear.item(Gear.Kind.CHESTPLATE,2)),25));
        p.setItemSlot(EquipmentSlot.FEET,new ItemStack(Gear.item(Gear.Kind.BOOTS,3)));
        d.refreshEquipment(p);
        Combat.apply(p);
        p.serverLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_NATURAL_REGENERATION).set(false,p.server);
        p.setHealth(p.getMaxHealth()-2);
        require(Talents.use(p,d,NIGHT) && Talents.use(p,d,FIRE) && Talents.use(p,d,BURST)
                && Talents.use(p,d,FLIGHT),"paid powers started in survival");
        mill=DomainCheck.place(p,p.serverLevel(),p.blockPosition().east(3),Economy.Line.IRON,0,"produce");
        var save=mill.saveWithoutMetadata(p.registryAccess());
        save.putInt("work",100);
        mill.restoreAfterMove(save);
        p.inventoryMenu.broadcastChanges();
        WorkshopNet.sync(p,false);
    }
    static void creative(ServerPlayer p) {
        var d=Progress.of(p);
        startDust=d.dust();
        startEarned=d.lifetime();
        startFlight=d.flightTicks();
        switched=p.tickCount;
        survival=Stats.read(p);
        require(survival.hit()>1 && survival.max()>20 && survival.hp()==survival.max()-2 && survival.speed()>.1 && survival.step()>=1,
                "upgraded and injured "+survival);
        require(startFlight>0 && d.upkeep()==1704 && startEarned>startDust,"paid abilities before switching");
        p.setGameMode(GameType.CREATIVE);
    }
    static void verify(ServerPlayer p) {
        var d=Progress.of(p);
        require(Gathering.benefits(p) && !Gathering.active(p) && p.isCreative(),"creative bonuses without survival mining");
        require(Stats.read(p).equals(survival),"attack, armor, max HP, wounded HP, speed and step retained "+Stats.read(p));
        require(d.upkeep()==504 && d.night() && d.fireproof() && p.hasEffect(MobEffects.NIGHT_VISION)
                && p.hasEffect(MobEffects.FIRE_RESISTANCE) && d.boost()==4,"ongoing abilities kept at ordinary price");
        require(d.flightPaused && d.flightTicks()==startFlight && p.mayFly() && !Talents.use(p,d,FLIGHT),
                "survival flight timer and fees paused during creative flight");
        require(d.machineYield()==8 && d.dustBonus().intValue()==25 && mill.stored()==8 && d.output()==8,
                "drive and overdrive preserved across actual eight-item production cycle");
        require(d.lifetime()==startEarned+7680 && d.forecast()==9600 && d.netRate()==4560,
                "mill credits 640 x 8 x 1.20 x 1.25 once, earns 960/s gross and 456/s net");
        int elapsed=p.tickCount-switched;
        long bills=startDust+7680-d.dust();
        require(elapsed>60 && bills%504==0 && Math.abs(bills/504-elapsed/20.0)<1.1,
                "single upkeep charge per second in creative, ticks="+elapsed+" spent="+bills);
        require(d.learned(TEMPER) && d.tempered().intValue()==1,"tempering retained");
        Workshop.process(p,new WorkshopNet.Order(WorkshopNet.TEMPER,1,d.receipt()));
        require(d.tempered().intValue()==2,"creative player can buy an upgrade");
        WorkshopNet.sync(p,false);
    }
    static void resume(ServerPlayer p) {
        var d=Progress.of(p);
        require(Gathering.active(p) && !d.flightPaused && d.flightTicks()>0 && d.flightTicks()<startFlight && p.mayFly(),
                "survival flight resumes with remaining time");
        require(Stats.read(p).equals(survival) && d.boost()==4 && d.fireproof() && d.night() && d.tempered().intValue()==2,
                "no losses or duplicate stats after round trip");
        require(Talents.use(p,d,FLIGHT) && !p.getAbilities().mayfly,"survival flight ends normally");
        for(int i=0;i<5;i++) {
            p.setGameMode(GameType.CREATIVE);
            Talents.tick(p,d);
            Combat.apply(p);
            p.setGameMode(GameType.SURVIVAL);
            Talents.tick(p,d);
            Combat.apply(p);
        }
        require(!p.mayFly() && Stats.read(p).equals(survival) && d.upkeep()==504,"five more switches without flight leak or stacked modifiers");
    }
    static void tick() {
        if(state!=2) return;
        var d=Progress.of(mc.player);
        switch(ticks) {
            case 1 -> {PowerCheck.setup(8);server(BenefitsCheck::setup);}
            case 13 -> server(BenefitsCheck::creative);
            case 36 -> {
                require(mc.player.isCreative() && Gathering.benefits(mc.player) && d.boost()==4 && d.upkeep()==504,
                        "creative client receives paid effects and can draw HUD");
                mc.gui.getChat().clearMessages(true);
            }
            case 42 -> PowerCheck.wheel();
            case 47 -> PowerCheck.choose(0,false);
            case 52 -> {capture("v9-free-flight");PowerCheck.choose(0,true);}
            case 58 -> require(mc.screen==null && d.upkeep()==504 && mc.player.mayFly(),
                    "creative flight selector does not spend dust or suppress vanilla flying");
            case 91 -> {capture("v9-benefits");server(BenefitsCheck::verify);}
            case 94 -> PowerCheck.wheel();
            case 98 -> PowerCheck.choose(6,false);
            case 103 -> {capture("v9-wheel");PowerCheck.choose(6,true);}
            case 112 -> {require(!d.night() && d.upkeep()==480,"creative wheel turns off night vision");PowerCheck.wheel();}
            case 117 -> PowerCheck.choose(6,true);
            case 127 -> {require(d.night() && d.upkeep()==504,"creative wheel reactivates night vision");key(GLFW.GLFW_KEY_G);}
            case 134 -> {
                require(mc.screen instanceof dev.ender3721.mcmod.client.WorkshopScreen,"workshop stays accessible");
                mc.screen.onClose();
            }
            case 140 -> server(p->p.setGameMode(GameType.SURVIVAL));
            case 155 -> server(BenefitsCheck::resume);
            case 166 -> finish();
        }
    }
}
