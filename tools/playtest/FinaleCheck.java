package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.TrialCheck.*;
import java.math.BigInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Uses the real server tick loop, actual mill production, the G screen and
 * unarmed player.attack. Only the wait is sped up by vanilla tick sprint. */
final class FinaleCheck {
    static BlockPos barrel,exposed;
    static int nextHit,shots,restart,paidSteps;
    static boolean guard,watch;
    static float initial;
    static int awakeAt, saved, waves, defeated, lastHit;
    static boolean playing;
    static void defend(ServerPlayer p) {
        if(boss==null || !boss.ownedBy(p) || !boss.isAlive())return;
        if (!playing && boss.phase()==2 && !boss.resting()) {
            var d=Progress.of(p);
            if(d.inTrial() && d.learned(Talents.TEMPER) && d.dust()>2_000_000L && boss.tickCount%10==0) {
                int amount=Tempering.affordable(d.tempered(),d.dust());
                if(amount>0)Workshop.process(p,new WorkshopNet.Order(WorkshopNet.TEMPER,amount,d.receipt()));
            }
            return;
        }
        if (!playing)return;
        var d=Progress.of(p);
        if (!d.inTrial() || d.restTicks()<=0) return;
        int w=TrialWaves.current(d.phase(),d.restTicks());
        if(w>waves) {
            waves=w;
            log("real spawn P"+d.phase()+" wave "+w+" at "+(boss.tickCount-restart)+", clock "+d.restTicks()+", health "+p.getHealth()+" balance "+d.dust());
            require(boss.tickCount-restart==600+(w-1)*TrialWaves.period(d.phase())-saved,"exact live spawn schedule");
        }
        if(w>0 && boss.tickCount%9==0 && d.dust()>=1000000) {
            boolean bought=false;
            for(var skill:new Economy.Skill[]{Economy.Skill.ARM,Economy.Skill.DRIVE,Economy.Skill.STRIKE,Economy.Skill.GUARD}) {
                if(Workshop.affordable(p,d.price(skill))) {
                    Workshop.process(p,new WorkshopNet.Order(WorkshopNet.TRIAL_QUICK,skill.ordinal(),d.level(skill)));
                    bought=true;break;
                }
            }
            if(!bought && d.learned(Talents.TEMPER)) {
                int amount=Tempering.affordable(d.tempered(),d.dust());
                if (amount>0)Workshop.process(p,new WorkshopNet.Order(WorkshopNet.TEMPER,amount,d.receipt()));
            }
        }
        if (d.echoes()==0 || boss.tickCount-lastHit<6) return;
        for (var echo:WavesCheck.echoes(p)) if (p.distanceTo(echo)<=2.92 && echo.hurtTime==0 && p.hasLineOfSight(echo)) {
            lastHit=boss.tickCount;
            int previous=d.restTicks();
            p.attack(echo);
            if (!echo.isAlive() && ++defeated==14) {
                require(d.phase()==1 ? !boss.resting() && d.restTicks()==0 && previous>0
                                : boss.resting() && previous-d.restTicks()==40 && d.restTicks()>0,
                        "final kill P"+d.phase()+" remaining "+previous+" -> "+d.restTicks()+" in same tick");
            }
            saved+=previous-d.restTicks();
            break;
        }
    }
    static void install(ServerPlayer p) {
        arrive(p);
        var world=p.serverLevel();
        for(int i=0;i<24;i++) DomainCheck.place(p,world,plot.at(i<12?14:33,1,18+i%12),
                Economy.Line.ANCIENT,0,"refine");
        for(int i=0;i<8;i++) DomainCheck.place(p,world,plot.at(19+i,1,12),Economy.Line.DIAMOND,0,"refine");
        // One vulnerable mill on the far side of the player's spawn. It must
        // survive phase I, but a stationary player will bait the first rush through it.
        exposed=plot.at(24,1,23);
        DomainCheck.place(p,world,exposed,Economy.Line.EMERALD,37,"refine");
        barrel=plot.at(15,1,16);
        world.setBlockAndUpdate(barrel,Blocks.CHEST.defaultBlockState());
        DomainCheck.place(p,world,barrel.above(),Economy.Line.IRON,0,"produce");
        summon(p);
    }
    static void speedThrough(ServerPlayer p,int left) {
        var d=Progress.of(p);
        require(d.restTicks()>left && boss.resting() && boss.getHealth()==(d.phase()==1?1000:500),"boss rests at HP "+boss.getHealth());
        require(d.stage()==0 && d.level(Economy.Skill.GUARD)==0 && d.tempered().signum()==0,"reset starts from zero");
        require(d.machineYield()==1,"both stages start with drive zero");
        waves=saved=defeated=lastHit=0; playing=true;
        p.server.tickRateManager().requestGameToSprint(d.restTicks()-5*TrialWaves.period(d.phase())-100);
    }
    static void quick(Economy.Skill skill) {
        var d=Progress.of(mc.player);
        PacketDistributor.sendToServer(new WorkshopNet.Order(WorkshopNet.TRIAL_QUICK,skill.ordinal(),d.level(skill)));
    }
    static void invest() {
        var d=Progress.of(mc.player);
        if (!guard && d.restTicks()>5*TrialWaves.period(d.phase())+104) return;
        if (!guard) {
            require(d.restTicks()>65 && d.phase()==(state==4?1:2) && d.dust()>10_000_000L && d.stage()==0,
                    "new factories cover upgrades with "+d.dust()+" in phase "+d.phase()+" at "+d.restTicks());
            require(mc.screen instanceof dev.ender3721.mcmod.client.WorkshopScreen,"G open automatically");
            require(d.price(Economy.Skill.ARM).parts().isEmpty(),"material exemption on panel");
            guard=true;
            ticks=0;
        }
        switch (ticks) {
            case 2->capture("v10-round-"+d.phase());
            case 4->click(250,179);
            case 10->{require(d.stage()==1,"normal G purchase");quick(Economy.Skill.ARM);}
            case 16->{require(d.stage()>=6,"G bulk with every material and gate waived");quick(Economy.Skill.DRIVE);}
            case 19->click(191,36);
            case 22->quick(Economy.Skill.GUARD);
            case 28->quick(Economy.Skill.STRIKE);
            case 34->{
                require(d.level(Economy.Skill.STRIKE)>=2 && d.level(Economy.Skill.GUARD)>=3
                        && d.level(Economy.Skill.DRIVE)>=3,"guard, strike and transmission repurchased from real output");
                click(348,36);
            }
            case 39->click(252,178);
            case 47->{require(d.tempered().equals(BigInteger.ONE),"unlock temporary tempering");click(333,171);}
            case 54->{
                require(d.tempered().intValue()>1,"actual G maximum purchase "+d.tempered());
                capture("v10-temper-"+d.phase());
            }
            case 63->{
                mc.screen.onClose();
                face();
                mc.player.setXRot(-18);
                server(p->{
                    require(permanent.balance().equals(oldBalance),"no changes to sealed balance");
                    require(p.serverLevel().getBlockEntity(barrel) instanceof ChestBlockEntity box
                            && box.getItem(0).is(Items.IRON_INGOT),"running factory still feeds a chest");
                    require(!boss.hurt(p.damageSources().playerAttack(p),999999F),"even full power cannot skip rest");
                    require(p.level().getBlockEntity(exposed) instanceof MillEntity,"exposed mill still runs through both rests");
                    var live=Progress.of(p);
                    if(live.phase()==1) {
                        // Return to normal tick rate before the last wave can wake the boss.
                        int untilLast=live.restTicks()-TrialWaves.period(1)-(TrialWaves.COUNT-1)*TrialWaves.bonus(1);
                        p.server.tickRateManager().requestGameToSprint(untilLast-20);
                    }
                });
                next();
                nextHit=0;shots=0;initial=mc.player.getHealth();watch=true;
                if(state==7)capture("v10-phase-two");
            }
        }
    }
    static void fight(ServerPlayer p) {
        var d=Progress.of(p);
        if (boss.resting() || !d.inTrial())return;
        if (watch) {
            watch=false;
            awakeAt=boss.tickCount;
            log("first active tick "+awakeAt+" restart="+restart);
            int duration=boss.tickCount-restart;
            playing=false;
            log("woke P"+d.phase()+" actual "+duration+" fast bonus "+saved+" killed "+defeated+" hp "+p.getHealth()+" temper "+d.tempered());
            require(waves==5 && defeated==14 && Math.abs(duration+saved - TrialWaves.duration(d.phase()))<=8,
                    "five waves and adjusted wakeup in server ticks "+duration);
            require(WavesCheck.echoes(p).isEmpty() && d.echoes()==0,"no minions survive wakeup");
            require(!boss.hurt(visitor.damageSources().playerAttack(visitor),500000) &&
                    !boss.hurt(p.damageSources().generic(),500000),"visitor and environment cannot steal fight");
            require(boss.getHealth()==(d.phase()==1?1000:500),"health on wake");
        }
        if (boss.spell()!=0 && (shots & (1<<boss.spell()))==0 && boss.count()<boss.windup()-9) {
            shots|=1<<boss.spell();
            log("telegraph "+boss.spell()+" HP "+p.getHealth());
        }
        if (p.getHealth()<initial)guard=false;
        // A high-output factory can clear the first half before the third cast.
        // Leave the boss alive through one complete rotation for this coverage run.
        if (state==5 && boss.getHealth()<=550 && boss.tickCount-awakeAt<278) return;
        if (boss.tickCount<nextHit || p.distanceTo(boss)>3.7) return;
        nextHit=boss.tickCount+11;
        var last=boss.getHealth();
        int ingots=p.getInventory().countItem(Relics.III.get());
        p.attack(boss);
        if (boss.isAlive()) {
            int steps=(int)((1000D-boss.getHealth())/100D);
            int received=p.getInventory().countItem(Relics.III.get())-ingots;
            if (steps>paidSteps) {
                require(steps==paidSteps+1 && received==2,"two III ingots at boss reward step "+steps);
                paidSteps=steps;
            } else if (received!=0) throw new AssertionError("extra III ingots outside a reward step");
        }
        if (last-boss.getHealth()>25.01F) throw new AssertionError("per hit mitigation");
        if (state==7 && !boss.isAlive()) {
            require(paidSteps==9 && p.getInventory().countItem(Relics.III.get())==0,
                    "all 18 bonus III ingots paid and cleared on victory");
            require(Progress.of(p)==permanent && permanent.balance().equals(oldBalance),"on kill exact original balance, no extra trial dust");
        }
        if (state==5 && Progress.of(p).phase()==2) {
            restart=boss.tickCount;
            require(Progress.of(p).level(Economy.Skill.DRIVE)==0 && Progress.of(p).machineYield()==1
                    && p.getInventory().countItem(Relics.III.get())==22,
                    "half health resets drive to x1 and keeps 12 wave plus 10 boss ingots");
            require(boss.getHealth()==500 && boss.resting() && Progress.of(p).restTicks()==1200,"exact half-health stop, second reset and 1200 tick clock");
            require(Progress.of(p).dust()==0 && Progress.of(p).stage()==0 && p.getMaxHealth()==20
                    && Progress.of(p).tempered().signum()==0,"phase two wipes the first trial wallet and purchases");
        }
    }
    // Use ordinary local movement inputs: take the opening star head on to
    // check damage, jump pulses, exit later targeting lines before impact.
    static void dodge() {
        boolean go=false, jump=false;
        if(boss!=null && boss.isAlive() && !boss.resting() && boss.phase()==2) {
            int spell=boss.spell(), t=boss.count();
            jump=spell==FinalBoss.PULSE && t<=8;
            if(spell==FinalBoss.CROSS && t<=16 || spell==FinalBoss.STAR && boss.tickCount-awakeAt>80 && t<=23) {
                mc.player.setYRot(spell==FinalBoss.CROSS?45:-22.5F);
                go=true;
            }
        }
        mc.options.keyUp.setDown(go);
        mc.options.keyJump.setDown(jump);
    }
    static int previous;
    static void tick() {
        var d=Progress.of(mc.player);
        if(ticks>6800)throw new AssertionError("timeout in "+state+" hp "+mc.player.getHealth()+" temp "+d.stage()+" "+d.restTicks());
        if (state==2) {
            if(ticks==1)server(TrialCheck::enter);
            if(ticks==30)server(FinaleCheck::install);
            if(ticks==79) {
                server(p->checkStart(p,false));
                require(mc.screen!=null,"auto panel");
                mc.getToasts().clear();mc.gui.getChat().clearMessages(true);
                capture("v10-trial-open");
                next();
            }
        } else if (state==3 && ticks==8) {
            server(p->speedThrough(p,188));
            guard=false;next();
        } else if (state==4 || state==6) {
            invest();
        } else if (state==5 || state==7) {
            if (state==7)dodge();
            if(!d.inTrial() && boss.isAlive())throw new AssertionError("unexpected defeat");
            if(d.restTicks()<=40 && ticks%4==0)mc.player.setXRot(12);
            if(state==5 && d.phase()==2) {
                require((shots&14)==14 && !guard,"first phase casts all spells and actually hurts the owner");
                server(p->speedThrough(p,185));
                guard=false;previous=0;next();
                return;
            }
            if(state==7 && !d.inTrial()) {
                require((shots&16)!=0 && !guard,"star spell and real incoming damage");
                server(p->{
                    require(permanent.has(Deed.FINALE),"owner killed the boss, outcome is victory");
                    restored(p,true,true);
                    require(!boss.isAlive() && permanent.balance().compareTo(oldBalance)>=0,"one victory, spare trial funds released from play");
                    require(p.serverLevel().getBlockEntity(barrel.above()) instanceof MillEntity
                            && p.serverLevel().getBlockEntity(barrel) instanceof ChestBlockEntity,"unrelated machine and chest undamaged");
                    require(p.level().isEmptyBlock(exposed) && p.getInventory().countItem(Machines.block(Economy.Line.EMERALD).asItem())==1
                            && p.getInventory().countItem(Items.EMERALD)==37,"real star rush returned exactly 1 mill and 37 emeralds on victory");
                    require(visitor.getHealth()==visitor.getMaxHealth(),"visitor safe");
                    FinalTrial.victory(p,boss);
                    require(p.getInventory().countItem(IncrementForge.BLOCK.get().asItem())==1,"no duplicate reward");
                });
                next();return;
            }
            server(FinaleCheck::fight);
            if(previous!=shots) {
                mc.player.setXRot(19);
                capture("v10-spell-"+boss.spell()+"-"+state);
                previous=shots;
            }
        } else if(state==8) {
            if(ticks==19) {capture("v10-win");mc.getToasts().clear();key(GLFW.GLFW_KEY_G);}
            if(ticks==28) {mc.screen.keyPressed(GLFW.GLFW_KEY_6,0,0);click(49,191);}
            if(ticks==39) {capture("v10-final-guide");click(48,149);}
            if(ticks==45) {capture("v10-bags-guide");click(48,135);}
            if(ticks==52) {capture("v10-gear-guide");mc.screen.onClose();}
            if(ticks==60)finish();
        }
    }
}
