package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.Talents.*;
import static dev.ender3721.mcmod.PowerCheck.*;
import dev.ender3721.mcmod.client.WorkshopScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import org.lwjgl.glfw.GLFW;

/** Real player, real panel/keyboard packets, plus deterministic server-tick checks. */
final class AbilityCheck {
    static void learn() {
        var d=Progress.of(mc.player);
        if(state==2)switch(ticks) {
            case 1 -> {
                setup(8);
                server(p->{
                    var a=Progress.of(p);
                    for (int id=0;id<COUNT;id++) require(!a.learned(id) && !Talents.use(p,a,id),"not granted "+id);
                    require(!a.learn(BLINK,a.receipt()) && !a.learn(-1,a.receipt())
                            && !a.learn(33,a.receipt()) && !a.learn(NIGHT,a.receipt()-1),"invalid and stale purchases");
                    a.advance(Economy.Skill.STRIDE);
                    a.advance(Economy.Skill.STRIDE);
                    // Twelve soil mills at 5 dust / 5 seconds. None will pay out
                    // before the first estimate. A thirteenth is redstone-paused.
                    for(int i=0;i<13;i++) {
                        var pos=p.blockPosition().offset(i%5-2,0,-5-i/5);
                        var level=p.serverLevel();
                        level.setBlockAndUpdate(pos,Machines.block(Economy.Line.SOIL).defaultBlockState());
                        ((MillEntity)level.getBlockEntity(pos)).bind(p);
                        if(i==12)level.setBlockAndUpdate(pos.below(),net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState());
                    }
                    WorkshopNet.sync(p,false);
                });
            }
            case 6 -> key(GLFW.GLFW_KEY_R);
            case 11 -> key(GLFW.GLFW_KEY_V);
            case 16 -> key(GLFW.GLFW_KEY_Z);
            case 24 -> {
                require(d.receipt()==0 && d.dust()==d.lifetime() && d.boost()==1 && d.blink()==0 && d.flightTicks()==0,
                        "R, V, Z cannot bypass unlock at maximum stage");
                mc.gui.getChat().clearMessages(true);
                wheel();
            }
            case 29 -> choose(6,false);
            case 32 -> {capture("v6-wheel-locked");choose(6,true);}
            case 36 -> {
                require(mc.screen instanceof WorkshopScreen && d.receipt()==0 && !d.learned(NIGHT),"locked wheel only opens quote");
                require(d.forecast()==120 && d.forecast(true)==480 && d.recentProduction()==0,
                        "accurate 12/s forecast before the first payout, paused mill excluded");
                capture("v6-night-offer");
            }
            case 39 -> {press();press();}
            case 48 -> {
                require(d.receipt()==1 && d.learned(NIGHT) && !d.night() && d.upkeep()==0 && d.dust()==d.lifetime()-4800,
                        "double click buys once and does not switch on");
                require(!d.learned(TEMPER) && !d.learned(FIRE) && !d.learned(BURST),"purchases are independent");
                capture("v6-night-owned");
                press();
            }
            case 56 -> {
                require(d.night() && d.upkeep()==24 && d.netRate()==-120 && d.dust()==d.lifetime()-4800-24,"first second paid once");
                capture("v6-night-active");
                server(p->{
                    var a=Progress.of(p);
                    long dust=a.dust();
                    Workshop.process(p,new WorkshopNet.Order(WorkshopNet.TALENT,NIGHT,0));
                    require(a.dust()==dust && a.night(),"replayed toggle is ignored");
                });
            }
            case 60 -> mc.screen.onClose();
            case 64 -> capture("v6-upkeep-hud");
            case 73 -> {
                require(d.dust()==d.lifetime()-4800-48,"paid for exactly two seconds");
                wheel();
            }
            case 78 -> choose(6,true);
            case 85 -> {
                require(!d.night() && d.upkeep()==0 && d.dust()==d.lifetime()-4800-48,"stop is free");
                open();
            }
            case 91 -> row(BURST);
            case 95 -> {capture("v6-overdrive-offer");press();}
            case 106 -> {
                require(d.learned(BURST) && d.boost()==1 && !d.running(BURST),"Star Core purchase starts off");
                mc.screen.onClose();
            }
            case 110 -> key(GLFW.GLFW_KEY_V);
            case 116 -> {
                require(d.boost()==4 && d.upkeep()==360,"V starts paid overdrive");
                key(GLFW.GLFW_KEY_V);
            }
            case 126 -> {
                require(d.boost()==1 && d.timer()==0 && d.upkeep()==0,"V stops sustained overdrive");
                reload();
            }
        }
        if (state==10 && ticks==20) {
            require(d.learned(BURST) && d.learned(NIGHT) && !d.learned(FIRE) && !d.learned(BLINK)
                    && d.upkeep()==0 && d.dust()==d.lifetime()-4800-48-32000-360,"exact purchases and balance survive reload");
            finish();
        }
    }

    private static void step(ServerPlayer p,Progress d,int n) {
        for(int t=0;t<n;t++){Talents.tick(p,d);d.tick(t);}
    }
    private static void balance(Progress d,long amount) {
        if(d.dust()>amount)d.spend(d.dust()-amount);
        else d.earn(amount-d.dust());
    }
    private static void checkTicks(ServerPlayer p) {
        var d=Progress.of(p);
        for(int i=0;i<5;i++)d.advance(Economy.Skill.ARM);
        balance(d,4799);
        require(!d.learn(NIGHT,d.receipt()) && d.dust()==4799,"short purchase leaves wallet intact");
        balance(d,1_000_000);
        buy(p,NIGHT,FIRE,FLIGHT,BURST,SURFACE,HOME,TEMPER);
        require(!d.learn(NIGHT,d.receipt()) && !d.learn(TEMPER,d.receipt()),"duplicate unlock rejected");
        balance(d,191);
        require(Talents.use(p,d,NIGHT) && Talents.use(p,d,FIRE) && d.dust()==47 && d.upkeep()==144,"two separate prices");
        step(p,d,13);
        var tag=d.serializeNBT(p.registryAccess());
        var restored=new Progress();
        restored.deserializeNBT(p.registryAccess(),tag);
        step(p,restored,7);
        require(restored.dust()==47 && restored.fireproof() && restored.night(),"7 prepaid ticks remain after save");
        step(p,restored,1);
        require(restored.dust()==23 && !restored.fireproof() && restored.night() && restored.upkeep()==24
                && !p.hasEffect(MobEffects.FIRE_RESISTANCE),"only unaffordable power stops");
        step(p,restored,20);
        require(restored.dust()==23 && !restored.night() && !p.hasEffect(MobEffects.NIGHT_VISION),"final 23 dust untouched");
        restored.earn(4800);step(p,restored,50);
        require(restored.dust()==4823 && restored.upkeep()==0,"no silent restart");
        tag.remove("abilities");tag.remove("prepaid");tag.putInt("timer",1500);
        restored.deserializeNBT(p.registryAccess(),tag);
        require(restored.learned(TEMPER) && !restored.learned(FIRE) && !restored.learned(NIGHT) && restored.upkeep()==0
                && restored.boost()==1 && restored.timer()==0 && restored.dust()==47,"old automatic powers off and paid tempering retained");
        balance(d,120);
        step(p,d,8);
        require(d.fireproof() && !d.night() && d.dust()==0,"fire takes priority at identical billing time");
        require(Talents.use(p,d,FIRE) && d.dust()==0 && !d.fireproof(),"turn off even with zero dust");
        require(!Talents.use(p,d,BURST) && d.timer()==0 && !Talents.use(p,d,HOME) && d.homeCooldown()==0,
                "cannot begin expensive cast or cooldown without dust");
        balance(d,5400);
        require(Talents.use(p,d,BURST),"overdrive started");
        step(p,d,300);
        require(d.dust()==0 && d.upkeep()==0 && d.boost()==1 && d.timer()==1200,"15 overdrive charges, no extra at timeout");
        balance(d,5000);
        require(!Talents.use(p,d,BURST) && d.dust()==5000,"no spend during cooldown");
        require(!Talents.use(p,d,SURFACE) && d.dust()==5000 && d.surfaceCooldown()==0,"no charge on failed surface");
        while(d.stage()<Economy.MAX_STAGE)d.advance(Economy.Skill.ARM);
        require(!d.running(BURST) && d.timer()==0,"maximum stage cannot give a free effect");
        balance(d,16*360);
        require(Talents.use(p,d,BURST),"sustained overdrive started");
        step(p,d,320);
        require(d.dust()==0 && d.running(BURST),"sustained overdrive ran past 15s");
        step(p,d,1);
        require(d.timer()==0 && !d.running(BURST),"sustained overdrive stopped at empty wallet");
        balance(d,1200);
        p.teleportTo(p.getX(),p.getY()+4,p.getZ());
        require(Talents.use(p,d,FLIGHT) && p.mayFly(),"one second of flight");
        step(p,d,21);
        require(!p.mayFly() && !p.getAbilities().flying && p.hasEffect(MobEffects.SLOW_FALLING)
                && d.dust()==0 && d.upkeep()==0 && d.flightCooldown()>0,"out of fuel, safe glide and cooldown");
    }
    static void drain(){
        if(ticks==8){server(AbilityCheck::checkTicks);finish();}
    }
}
