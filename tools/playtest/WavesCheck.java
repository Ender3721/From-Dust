package dev.ender3721.mcmod;

import java.util.List;
import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.TrialCheck.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;

/** Force only the long quiet intervals. All spawns, damage, death callbacks,
 * rewards, packet synchronization and phase transitions are real. */
final class WavesCheck {
    static float hp,damage;
    static ClockEcho shard;
    static void aimTest(ServerPlayer p) {
        FinalTrial.round(p,boss,1);
        approach(p,2);
        p.invulnerableTime=0;
    }
    static void isolateShooter(ServerPlayer p) {
        var group=echoes(p);
        shard=(ClockEcho)group.stream().filter(e->e instanceof ClockEcho c && c.ranged()).findFirst().orElseThrow();
        group.stream().filter(e->e!=shard).forEach(e->kill(p,e));
        require(shard.distanceTo(p)>4 && !visitor.hurt(p.damageSources().mobAttack(shard),10F),"shard targets challenger only");
    }
    static List<Monster> echoes(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(Monster.class,new AABB(plot.landing()).inflate(60),
                e -> e.isAlive() && TrialMinion.of(e)!=null);
    }
    static void approach(ServerPlayer p,int wave) {
        var d=Progress.of(p);
        d.restTicks=TrialWaves.period(d.phase())*(6-wave)+4;
        WorkshopNet.sync(p,false);
    }
    static void verify(ServerPlayer p,int wave) {
        var d=Progress.of(p);
        var pack=echoes(p);
        int rank=(d.phase()-1)*5+wave;
        require(pack.size()==TrialWaves.size(wave) && d.echoes()==pack.size(),"phase "+d.phase()+" wave "+wave+" count "+pack.size());
        var first=pack.getFirst();
        float hit=(float)first.getAttributeValue(Attributes.ATTACK_DAMAGE);
        require(TrialMinion.of(first).rank()==rank && first.getMaxHealth()>hp && hit>damage && pack.stream().allMatch(e->
                TrialMinion.of(e).wave()==wave && TrialMinion.fighting(e,p) && !TrialMinion.fighting(e,visitor) && plot.contains(e.blockPosition())
                && !e.hurt(visitor.damageSources().playerAttack(visitor),5000F)), "stronger and owner-only rank "+rank);
        require(pack.stream().filter(e->e instanceof TrialHunter).count()==(wave==2?0:1)
                        && pack.stream().filter(e->e instanceof ClockEcho c && c.ranged()).count()==(wave>=2?1:0),
                "mixed roles for wave "+wave);
        hp=first.getMaxHealth();
        damage=hit;
        if (wave==1) {
            require(!visitor.hurt(p.damageSources().mobAttack(first),10F) && visitor.getHealth()==20,"echo cannot harm guest");
            require(!boss.hurt(p.damageSources().playerAttack(p),5000F),"resting clock remains invulnerable");
        }
    }
    static void kill(ServerPlayer p,Monster e) {
        require(e.hurt(p.damageSources().playerAttack(p),5000F) && !e.isAlive(),"owner defeated "+e.getType()+" "+TrialMinion.of(e).wave());
    }
    static void clear(ServerPlayer p,int wave) {
        var d=Progress.of(p);
        int before=d.restTicks();
        var pack=echoes(p);
        for (int i=0;i<pack.size();i++) {
            require(d.restTicks()==before,"no bonus for a partial clear");
            kill(p,pack.get(i));
        }
        int saved=before-d.restTicks();
        require(saved==(d.phase()==1?360:40) && d.echoes()==0 && TrialWaves.current(d.phase(),d.restTicks())==wave,
                "exact quick clear bonus "+saved+" ticks, no skipped wave");
    }
    static void tick() {
        if(state!=2)return;
        switch(ticks) {
            case 1->server(TrialCheck::enter);
            case 31->server(p->{arrive(p);summon(p);});
            case 62->{
                mc.getToasts().clear();
                mc.gui.getChat().clearMessages(true);
                server(p->{checkStart(p,true);p.getFoodData().setFoodLevel(14);approach(p,1);});
            }
            case 70->{
                require(mc.screen instanceof dev.ender3721.mcmod.client.WorkshopScreen,"upgrades available with wave clock running");
                capture("v10-panel");
                mc.screen.onClose();
                mc.player.setXRot(5);
            }
            case 72->server(p->verify(p,1));
            case 83->capture("v10-echoes");
            case 115->server(p->{
                log("owner health "+p.getHealth()+" echo distance/age "+echoes(p).stream().map(e->e.distanceTo(p)+"/"+e.tickCount).toList());
                require(p.getHealth()<20 && p.isAlive(),"echo closes gap and lands normal damage");
                clear(p,1);
                require(p.getInventory().countItem(Relics.I.get())==6 && p.getInventory().countItem(Items.STICK)==4,"starter kit from two echo kills");
            });
            case 131->{
                capture("v10-fast");
                server(p->approach(p,2));
            }
            case 139,152,165,178->server(p->{
                int wave=2+(ticks-139)/13;
                verify(p,wave);
                if(wave<5) {
                    clear(p,wave);
                    approach(p,wave+1);
                }
            });
            case 190->{
                mc.getToasts().clear();
                mc.gui.getChat().clearMessages(true);
                capture("v101-last");
                server(p->{
                    var d=Progress.of(p);
                    var group=echoes(p);
                    for (int i=0;i<group.size()-1;i++) kill(p,group.get(i));
                    require(boss.resting() && d.echoes()==1 && d.restTicks()>1000,"one survivor keeps phase I asleep");
                    d.restTicks=300; // past the old 27-second quick-clear limit
                    WorkshopNet.sync(p,false);
                });
            }
            case 202->server(p->{
                var d=Progress.of(p);
                int before=d.restTicks();
                var last=echoes(p).getFirst();
                kill(p,last);
                require(before>250 && before<=300 && !boss.resting() && d.restTicks()==0 && d.echoes()==0,
                        "slow final clear wakes phase I immediately with "+before+" ticks left");
                require(boss.hurt(p.damageSources().playerAttack(p),20F) && boss.getHealth()<boss.getMaxHealth(),
                        "clock takes damage in the exact tick of the last kill");
            });
            case 212->{
                var d=Progress.of(mc.player);
                require(d.restTicks()==0 && d.echoes()==0 && mc.level.getEntity(d.bossId()) instanceof FinalBoss b
                        && !b.resting(),"client sees awake phase I with no remaining countdown");
                capture("v101-awake");
            }
            case 230->server(p->{
                require(p.getInventory().countItem(Relics.I.get())==12 && p.getInventory().countItem(Relics.II.get())==18
                        && p.getInventory().countItem(Relics.III.get())==12,"all first-phase materials");
                boss.setHealth(500);
                FinalTrial.round(p,boss,2);
                require(Progress.of(p).restTicks()==1200 && Progress.of(p).echoes()==0 && echoes(p).isEmpty()
                        && p.getInventory().countItem(Relics.II.get())==18,"phase transition preserves ingots but resets the swarm");
            });
            case 253->{
                if(mc.screen!=null)mc.screen.onClose();
                mc.player.setXRot(4);
                mc.getToasts().clear();mc.gui.getChat().clearMessages(true);
                server(p->{require(echoes(p).isEmpty(),"phase two grace");approach(p,1);});
            }
            case 264,277,290,303->server(p->{
                int wave=1+(ticks-264)/13;
                verify(p,wave);
                clear(p,wave);
                approach(p,wave+1);
            });
            case 316->server(p->verify(p,5));
            case 321->capture("v10-last-wave");
            case 326->server(p->{
                var d=Progress.of(p);
                var list=echoes(p);
                kill(p,list.getFirst());
                d.restTicks=59;
                for (int i=1;i<list.size()-1;i++)kill(p,list.get(i));
                require(d.restTicks==59,"slow or partial clear does not shorten the clock");
                list.getLast().discard();
                require(d.restTicks==59,"removal is not a kill");
                d.restTicks=1;
            });
            case 334->server(p->{
                require(!boss.resting() && echoes(p).isEmpty() && Progress.of(p).echoes()==0,"awake clock has no old minions");
                FinalTrial.round(p,boss,1);
                approach(p,4);
            });
            case 345->server(p->{
                require(echoes(p).size()==3,"phase I overlap fixture");
                approach(p,5);
            });
            case 356->server(p->{
                var d=Progress.of(p);
                var list=echoes(p);
                require(list.size()==7,"wave four stragglers and last wave coexist");
                int before=d.restTicks();
                for(var e:list) if(TrialMinion.of(e).wave()==4) kill(p,e);
                require(boss.resting() && d.restTicks()==before,"older wave clear cannot wake the clock");
                for(var e:list) if(TrialMinion.of(e).wave()==5) kill(p,e);
                require(!boss.resting() && d.restTicks()==0,"only wave five clears phase I rest");
                FinalTrial.round(p,boss,1);
                approach(p,5);
            });
            case 367->server(p->{
                var list=echoes(p);
                require(list.size()==4,"final wave timeout fixture");
                for(int i=0;i<3;i++) kill(p,list.get(i));
                list.getLast().discard();
                require(boss.resting() && Progress.of(p).restTicks()>0,"discard cannot trigger an early wake");
                Progress.of(p).restTicks=1;
            });
            case 378->server(p->{
                require(!boss.resting() && Progress.of(p).echoes()==0,"phase I wakes naturally if wave five is incomplete");
                aimTest(p);
            });
            case 388,444,500->{
                if(mc.screen!=null)mc.screen.onClose();
                mc.player.setXRot(7);
                mc.getToasts().clear();mc.gui.getChat().clearMessages(true);
                server(WavesCheck::isolateShooter);
            }
            case 404->{
                capture("shard-aim");
                server(p->require(shard.shot()<0 && p.getHealth()==20,"shard telegraphs before hitting"));
            }
            case 434->server(p->{
                require(p.getHealth()<20 && p.isAlive(),"uncovered stationary target takes ranged damage");
                aimTest(p);
            });
            case 460->server(p->{
                require(shard.shot()<0,"shot has locked on");
                var side=shard.position().subtract(p.position()).cross(new net.minecraft.world.phys.Vec3(0,1,0)).normalize().scale(3);
                p.teleportTo(p.getX()+side.x,p.getY(),p.getZ()+side.z);
            });
            case 490->server(p->{
                require(p.getHealth()==20,"sidestepping dodges the locked bolt");
                aimTest(p);
            });
            case 516->server(p->{
                require(shard.shot()<0,"shot locked before cover");
                var mid=net.minecraft.core.BlockPos.containing(shard.position().lerp(p.position(),.5));
                for(var at:net.minecraft.core.BlockPos.betweenClosed(mid.offset(-1,0,-1),mid.offset(1,2,1)))
                    p.serverLevel().setBlockAndUpdate(at,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            });
            case 546->server(p->{
                require(p.getHealth()==20,"solid cover stops a locked shot");
                require(!echoes(p).isEmpty(),"active enemies at abandon");
                require(FinalTrial.abort(p) && echoes(p).isEmpty(),"abort clears all remaining echoes");
                restored(p,false,false);
                require(p.getInventory().countItem(Relics.I.get())==0 && p.getInventory().countItem(Relics.II.get())==0
                        && p.getInventory().countItem(Relics.III.get())==0,"temporary ingots cleared");
            });
            case 553->finish();
        }
    }
}
