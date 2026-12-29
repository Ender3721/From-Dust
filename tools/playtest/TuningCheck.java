package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.PowerCheck.*;
import static dev.ender3721.mcmod.Talents.*;

import java.math.BigInteger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

final class TuningCheck {
    static long before;
    static void setupPlayer(ServerPlayer p) {
        var d=Progress.of(p);
        while(d.stage()<5)d.advance(Economy.Skill.ARM);
        d.earn(1_000_000_000);
        d.advance(Economy.Skill.STRIDE);d.advance(Economy.Skill.STRIDE);
        var core=new ItemStack(Relics.CORE.get());
        var bag=new ItemStack(Backpacks.ADVANCED.get());
        bag.set(Backpacks.CONTENTS.get(),PackData.EMPTY.replace(431,core,BigInteger.TWO));
        p.setItemInHand(InteractionHand.OFF_HAND,bag);
        buy(p,FLIGHT,BLINK,HOME,SURFACE,BURST);
        require(!d.tuning.bind(p,FLIGHT,d.receipt()) && Tuning.cores(p)==2,"dragon gate checks even traded cores");
        require(!d.tuning.improve(d,HOME,true,d.receipt()) && !d.tuning.improve(d,45,false,d.receipt())
                && !d.tuning.improve(d,FLIGHT,true,-1),"malformed or stale upgrades");
        d.mark(Deed.DRAGON);d.coreGift=true;
        require(!d.tuning.bind(p,FIRE,d.receipt()) && !d.tuning.bind(p,-1,d.receipt()) && Tuning.cores(p)==2,
                "cannot bind passive, unknown or unlearned powers");
        before=d.dust();
        p.inventoryMenu.broadcastChanges();
        WorkshopNet.sync(p,false);
    }
    static void tick(){
        var d=Progress.of(mc.player);
        if (state==2)switch(ticks) {
            case 1 -> server(TuningCheck::setupPlayer);
            case 7 -> open();
            case 12 -> row(FLIGHT);
            case 17 -> {capture("v6-flight");click(330,177);}
            case 23 -> {capture("v6-time");click(210,107);}
            case 30 -> {
                require(d.tuning.duration(FLIGHT)==400 && d.recovery(FLIGHT)==660 && d.dust()==before-96_000,
                        "12 to 20 seconds via K");
                click(210,107);
            }
            case 38 -> {
                require(d.tuning.duration(FLIGHT)==560 && d.dust()==before-576_000,"next duration costs five times more");
                click(210,141);
            }
            case 46 -> {
                require(d.recovery(FLIGHT)==560 && d.dust()==before-672_000,"recovery has separate cost ladder");
                capture("v6-time-up");
                click(284,177);click(284,177);
            }
            case 51 -> {
                require(Tuning.cores(mc.player)==2 && !d.tuning.zero(FLIGHT),"confirmation cannot be double clicked");
                capture("v6-time-confirm");
            }
            case 58 -> click(284,177);
            case 67 -> {
                require(Tuning.cores(mc.player)==1 && d.tuning.zero(FLIGHT) && d.recovery(FLIGHT)==0,
                        "permanent flight zero from page 8 with levels remaining");
                require(!d.tuning.zero(HOME) && !d.tuning.zero(BLINK) && d.dust()==before-672_000,
                        "binding affects only selected power and no dust");
                capture("v6-zero");
                mc.screen.onClose();
                server(p->{
                    var a=Progress.of(p);
                    require(!a.tuning.bind(p,FLIGHT,a.receipt()) && !a.tuning.improve(a,FLIGHT,false,a.receipt())
                            && Tuning.cores(p)==1,"cannot double bind or pay past zero");
                    for(int i=2;i<6;i++)require(a.tuning.improve(a,FLIGHT,true,a.receipt()),"duration tier "+(i+1));
                    require(a.tuning.duration(FLIGHT)==1200 && !a.tuning.improve(a,FLIGHT,true,a.receipt()),"60s max");
                    long wallet=a.dust();
                    require(Talents.use(p,a,FLIGHT) && a.flightTicks()==1200 && a.flightCooldown()==0,"actual zero cooldown flight");
                    require(Talents.use(p,a,FLIGHT) && Talents.use(p,a,FLIGHT) && a.dust()==wallet-2400,
                            "immediate takeoff still costs dust");
                    Talents.endFlight(p,a);
                    a.blinkUsed();
                    require(a.blink()==240 && a.tuning.bind(p,BLINK,a.receipt()) && a.blink()==0 && Tuning.cores(p)==0,
                            "bind blink at rank zero, reset a running cooldown");
                    require(!a.tuning.bind(p,HOME,a.receipt()),"no core cannot bind");
                    for(int i=0;i<6;i++)require(a.tuning.improve(a,HOME,false,a.receipt()),"home tier "+(i+1));
                    require(a.recovery(HOME)==120 && !a.tuning.improve(a,HOME,false,a.receipt()),"home recovery minimum");
                    require(a.tuning.improve(a,BURST,true,a.receipt()) && a.tuning.improve(a,BURST,false,a.receipt())
                            && Talents.use(p,a,BURST),"overdrive tracks");
                    for(int t=0;t<400;t++){Talents.tick(p,a);a.tick(t);}
                    require(a.boost()==1 && a.timer()==1020,"20s on and 51s recovery");
                    WorkshopNet.sync(p,false);
                });
            }
            case 80 -> reload();
        }
        if(state==10 && ticks==24) {
            require(d.tuning.zero(FLIGHT) && d.tuning.zero(BLINK) && !d.tuning.zero(HOME) && d.tuning.duration(FLIGHT)==1200
                    && d.recovery(HOME)==120 && Tuning.cores(mc.player)==0,"permanent tracks survive reload");
            finish();
        }
    }
}
