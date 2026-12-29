package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.TrialCheck.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Compare taking and dodging the first star, then collect another factory and
 * the victory rewards into the same bag. Shorten the rest, retain the attack loop. */
final class OutcomeCheck {
    static int startedAt;
    static boolean hitMill,locked,escaped;
    static long pending,previousPending;
    static void clickPack() {
        require(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen,"claim action is in chat");
        for(int y=mc.screen.height-41;y>0;y-=4) for(int x=4;x<mc.screen.width;x+=4) {
            var style=mc.gui.getChat().getClickedComponentStyleAt(x,y);
            if(style==null || style.getClickEvent()==null || !"/mcmod reclaim pack".equals(style.getClickEvent().getValue()))continue;
            require(mc.screen.mouseClicked(x,y,0),"single click sent reclaim to final pack");
            return;
        }
        throw new AssertionError("missing claim button");
    }
    static void opening(ServerPlayer p) {
        summon(p);
        boss=(FinalBoss)p.serverLevel().getEntity(Progress.of(p).bossId);
        boss.setHealth(500);
        FinalTrial.round(p,boss,2);
        Progress.of(p).restTicks=1;
        var pos=plot.landing();
        boss.setPos(pos.getX()+.5,pos.getY()+.03,pos.getZ()+8.5);
        for(int x=-1;x<=1;x++) for(int z=2;z<=9;z++)
            DomainCheck.place(p,p.serverLevel(),pos.offset(x,0,z),Economy.Line.IRON,512,"refine");
        locked=hitMill=escaped=false;
        startedAt=boss.tickCount;
        p.invulnerableTime=0;
    }
    static void observe(ServerPlayer p,boolean dodge) {
        var d=Progress.of(p);
        if(!d.inTrial()) throw new AssertionError("silent exit on collision or first spell");
        if (!dodge && locked && boss.tickCount-startedAt>=60) {
            require(hitMill && p.getHealth()==15 && boss.isAlive(),"full health unarmored player survives the actual first star at 15/20");
            var type=p.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getHolderOrThrow(FinalBoss.STRIKE);
            var source=new net.minecraft.world.damagesource.DamageSource(type,boss);
            for(int i=0;i<6;i++){d.advance(Economy.Skill.ARM);d.advance(Economy.Skill.GUARD);}
            Combat.apply(p);
            d.earn(1_500_000_000L);
            require(d.temper(96,d.receipt()),"temporary defensive temper");
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,new net.minecraft.world.item.ItemStack(Gear.item(Gear.Kind.CHESTPLATE,3)));
            p.setHealth(40);
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.ABSORPTION,600,1));
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE,600,3));
            p.setAbsorptionAmount(8);
            for(int i=1;i<=3;i++) {
                p.hurt(source,10);
                require(p.getHealth()==40-10*i && p.getAbsorptionAmount()==8 && Progress.of(p).inTrial(),
                        "real damage ignores defense, tempering, resistance and gold hearts hit "+i);
            }
            p.hurt(source,10);
            require(Progress.of(p)==permanent && boss.isRemoved() && p.isAlive(),"fourth strike triggers explicit defeat");
            require(p.getInventory().countItem(Relics.FINAL.get())==0 && !permanent.has(Deed.FINALE),"defeat cannot mint victory rewards");
            require(p.getInventory().countItem(Machines.block(Economy.Line.IRON).asItem())==24,"all 24 mills returned");
            require(!permanent.unclaimed.isEmpty(),"bulk items escrowed");
            log("undodged star left 15/20 HP, four controlled hits at 40 HP caused defeat; 24 mills returned");
            next();
            return;
        }
        if(!hitMill && permanent.vault.getInt("broken")==24) {
            hitMill=true;
            require(!boss.resting() && boss.isAlive() && p.getHealth()==20,"collision is not a kill or exit");
            log("all 24 mills displaced while fight continues, tick "+(boss.tickCount-startedAt));
        }
        if(boss.spell()==FinalBoss.STAR && !locked) {
            locked=true;
            require(hitMill && boss.threatened(p),"first star targets the stationary owner");
            if(dodge) {
                var safe=Vec3.atBottomCenterOf(plot.landing().offset(3,0,6));
                p.teleportTo(safe.x,safe.y,safe.z);
                require(!boss.threatened(p),"dodge between spokes");
                escaped=true;
            }
        }
        if(dodge && escaped && boss.tickCount-startedAt>=66) {
            require(d.inTrial() && p.isAlive() && boss.isAlive() && boss.spell()==0,"dodged star leaves fight active");
            log("dodged star: still in phase II after losing 24 mills, HP "+p.getHealth());
            FinalTrial.abort(p);
            var queue=Progress.root(p).unclaimed;
            pending=queue.getAllKeys().stream().mapToLong(queue::getLong).sum();
            require(pending==previousPending+24*512+24 && p.getInventory().countItem(Machines.block(Economy.Line.IRON).asItem())==0,
                    "a carried final pack holds the second return for one click without filling inventory");
            next();
        }
        if(boss.tickCount-startedAt>=100)throw new AssertionError("first cast timeout");
    }
    static void tick() {
        if(state==2) {
            if(ticks==1)server(TrialCheck::enter);
            if(ticks==32) {
                server(p->{arrive(p);opening(p);});
                next();
            }
        } else if(state==3 || state==5) {
            if(mc.screen!=null)mc.screen.onClose();
            if(ticks==23 && state==3){mc.getToasts().clear();mc.gui.getChat().clearMessages(true);mc.player.setXRot(20);}
            if(ticks==35 && state==3)capture("v10-star-warning");
            server(p->observe(p,state==5));
        } else if(state==4) {
            if(ticks==16)mc.getToasts().clear();
            if(ticks==21)capture("v10-defeat");
            if(ticks==48) {
                server(p->{
                    var queue=Progress.root(p).unclaimed;
                    previousPending=queue.getAllKeys().stream().mapToLong(queue::getLong).sum();
                    // Clear the loose salvage before equipping the new core and pack.
                    p.getInventory().clearOrCountMatchingItems(stack->stack.is(Machines.block(Economy.Line.IRON).asItem())
                            || stack.is(net.minecraft.world.item.Items.IRON_INGOT),-1,p.inventoryMenu.getCraftSlots());
                    p.getInventory().setItem(17,new net.minecraft.world.item.ItemStack(Backpacks.FINAL.get()));
                    opening(p);
                });
                next();
            }
        } else if(state==6) {
            if(ticks==89)mc.setScreen(new net.minecraft.client.gui.screens.ChatScreen(""));
            if(ticks==94)capture("bulk-claim");
            if(ticks==96)clickPack();
            if(ticks==106) {
                require(Backpacks.read(mc.player.getInventory().getItem(17)).total().longValueExact()==pending,
                        "all "+pending+" items are synced to the real client bag");
                server(p->require(TrialReturns.claim(p,true)==0 && Progress.root(p).unclaimed.isEmpty(),
                        "repeat click cannot double pay"));
                if(mc.screen!=null)mc.screen.onClose();
                mc.gui.getChat().clearMessages(true);
                server(OutcomeCheck::opening);
                next();
            }
        } else if(state==7) {
            if(ticks<21 && mc.screen!=null)mc.screen.onClose();
            if(ticks==21)server(p->{
                require(Progress.root(p).vault.getInt("broken")==24 && !boss.resting(),
                        "second factory hit with the previously filled pack sealed");
                // The full ten-wave fight is covered by FinaleCheck. Exercise just the last hit here.
                boss.setHealth(.1F);
                p.attack(boss);
                var queue=Progress.root(p).unclaimed;
                require(!boss.isAlive() && !Progress.of(p).inTrial() && permanent.has(Deed.FINALE)
                                && queue.getAllKeys().stream().mapToLong(queue::getLong).sum()==24*513+13
                                && p.getInventory().countItem(Relics.FINAL.get())==0,
                        "victory queues 24 mills, 12288 iron, one forge and 12 ingots together");
            });
            if(ticks==36)mc.getToasts().clear();
            if(ticks==110)mc.setScreen(new net.minecraft.client.gui.screens.ChatScreen(""));
            if(ticks==115)capture("victory-claim");
            if(ticks==117)clickPack();
            if(ticks==127) {
                var bag=Backpacks.read(mc.player.getInventory().getItem(17));
                require(bag.total().longValueExact()==pending+24*513+13 && bag.used()==4
                                && bag.matching(PackData.CAPACITY,s->s.is(IncrementForge.BLOCK.get().asItem())).longValueExact()==1
                                && bag.matching(PackData.CAPACITY,s->s.is(Relics.FINAL.get())).longValueExact()==12
                                && bag.matching(PackData.CAPACITY,s->s.is(Machines.block(Economy.Line.IRON).asItem())).longValueExact()==48
                                && bag.matching(PackData.CAPACITY,s->s.is(net.minecraft.world.item.Items.IRON_INGOT)).longValueExact()==pending-24+24*512,
                        "one click merges the new returns and both prizes into the same client pack");
                server(p->require(TrialReturns.claim(p,true)==0 && Progress.root(p).unclaimed.isEmpty(),
                        "victory click only pays once"));
                finish();
            }
        }
    }
}
