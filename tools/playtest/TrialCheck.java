package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import java.math.BigInteger;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

final class TrialCheck {
    static DomainPlots.Plot plot;
    static ServerPlayer visitor;
    static ItemStack pack,chest,blade;
    static FinalBoss boss;
    static Progress permanent;
    static BigInteger oldBalance;
    static long started;
    static void enter(ServerPlayer p) {
        var d=Progress.of(p);
        while (d.stage()<8) d.advance(Economy.Skill.ARM);
        for(int i=0;i<6;i++) {
            d.advance(Economy.Skill.GUARD);
            d.advance(Economy.Skill.DRIVE);
            d.advance(Economy.Skill.STRIKE);
        }
        d.earn(1_670_000_000L);
        require(d.temper(96,d.receipt()) && d.learn(Talents.NIGHT,d.receipt()),"paid powers before the ritual");
        oldBalance=d.balance();
        Combat.apply(p);
        p.setHealth(29F);
        pack=new ItemStack(Backpacks.ADVANCED.get());
        pack.set(Backpacks.CONTENTS.get(),PackData.EMPTY.replace(431,new ItemStack(Items.DIAMOND),BigInteger.TEN.pow(50)));
        chest=Reforging.improve(new ItemStack(Gear.item(Gear.Kind.CHESTPLATE,3)),24);
        chest.setDamageValue(43);
        blade=Reforging.improve(new ItemStack(Gear.item(Gear.Kind.SWORD,3)),31);
        blade.set(DataComponents.CUSTOM_NAME,Component.literal("Before midnight"));
        p.setItemSlot(EquipmentSlot.CHEST,chest.copy());
        p.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));
        p.getInventory().setItem(14,pack.copy());
        p.getInventory().setItem(8,blade.copy());
        p.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING,12000,0));
        Domain.enter(p,false);
        permanent=Progress.root(p);
        WorkshopNet.sync(p,false);
    }
    static void arrive(ServerPlayer p) {
        require(p.level().dimension()==Domain.KEY,"in the shared domain");
        plot=DomainPlots.get(p.serverLevel()).plot(p.getUUID());
        DomainCheck.guest=UUID.randomUUID();
        visitor=DomainCheck.guest(p,p.serverLevel());
        visitor.setPos(plot.landing().north(3).getCenter());
    }
    static void useAt(ServerPlayer p,BlockPos pos) {
        p.gameMode.useItemOn(p,p.serverLevel(),p.getMainHandItem(),InteractionHand.MAIN_HAND,
                new BlockHitResult(pos.getCenter().add(0,.5,0),Direction.UP,pos,false));
    }
    static void ready(ServerPlayer p) {
        var at=plot.landing().south(3);
        p.teleportTo(at.getX()+.5,at.getY(),at.getZ()+.5);
        p.getInventory().selected=0;
        p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(SummoningCore.CORE.get()));
        p.inventoryMenu.sendAllDataToRemote();
    }
    static void deploy(ServerPlayer p) {
        ready(p);
        useAt(p,plot.landing().below());
        require(p.getMainHandItem().isEmpty() && p.level().getBlockState(plot.landing()).is(SummoningCore.CORE.get())
                && !Progress.of(p).inTrial(),"ordinary right click places without auto-start");
    }
    static void activate(ServerPlayer p) {
        useAt(p,plot.landing());
        require(p.level().getBlockState(plot.landing()).isAir() && Progress.of(p).inTrial(),"right-click opens trial and consumes exactly one core");
    }
    static void summon(ServerPlayer p) {
        deploy(p);
        activate(p);
    }
    static void checkStart(ServerPlayer p,boolean empty) {
        var d=Progress.of(p);
        var list=p.serverLevel().getEntitiesOfClass(FinalBoss.class,new AABB(plot.landing()).inflate(52));
        require(list.size()==1 && list.getFirst().ownedBy(p),"one personal final boss");
        boss=list.getFirst();
        require(d!=permanent && d.phase()==1 && d.restTicks()>=5880 && d.restTicks()<=6000
            && d.stage()==0 && d.tempered().signum()==0 && !d.learned(Talents.NIGHT),"five-minute reset and no carried skills "+d.restTicks());
        require((!empty || d.dust()==0) && p.getInventory().isEmpty() && d.dustBonus().signum()==0 &&
                !p.hasEffect(MobEffects.WATER_BREATHING) && p.getMaxHealth()==20,"wallet and all equipment sealed");
        require(permanent.balance().equals(oldBalance) && permanent.vault!=null
                && d.frozen().equals(oldBalance) && !d.snapshot(p.registryAccess(),false).contains("trial_vault"),"frozen balance and no inventory data leaks");
        require(!boss.hurt(p.damageSources().playerAttack(p),Float.MAX_VALUE) && !boss.hurt(visitor.damageSources().playerAttack(visitor),5000),"sleep immunity");
        require(Domain.canEdit(p.serverLevel(),plot.at(3,2,3),p) && !Domain.canEdit(p.serverLevel(),plot.at(3,2,3),visitor),
                "normal building and plot ownership in trial");
        require(d.machineYield()==1 && d.level(Economy.Skill.DRIVE)==0,"transmission reset to x1");
        require(BlockPos.findClosestMatch(plot.landing(),8,4,at->p.level().getBlockState(at).is(Blocks.CRAFTING_TABLE)).isPresent(),
                "physical crafting table by landing");
        if (empty) {
            int machines=0;
            for(int x=0;x<3;x++)for(int z=0;z<3;z++)
                for(var be:p.serverLevel().getChunk((plot.x>>4)+x,(plot.z>>4)+z).getBlockEntities().values())
                    if(be instanceof MillEntity) machines++;
            require(machines==0,"works without any factory");
        }
        var clone=new Progress();
        clone.deserializeNBT(p.registryAccess(),permanent.serializeNBT(p.registryAccess()));
        require(clone.live==null && clone.vault!=null && clone.balance().equals(oldBalance),"autosave stores original progress for crash recovery");
        var saved=new net.minecraft.world.entity.player.Inventory(p);
        saved.load(clone.vault.getList("items",10));
        require(ItemStack.matches(saved.getItem(14),pack) && ItemStack.matches(saved.getItem(8),blade),"saved bag and refined sword are lossless");
    }
    static void restored(ServerPlayer p,boolean victory,boolean production) {
        var d=Progress.of(p);
        require(!d.inTrial() && d.vault==null && d.stage()==8 && d.tempered().intValue()==96
                && d.learned(Talents.NIGHT) && d.level(Economy.Skill.DRIVE)==6 && d.level(Economy.Skill.STRIKE)==6 && p.getMaxHealth()==40,
                "permanent progression restored");
        require(production?d.balance().compareTo(oldBalance)>=0:d.balance().equals(oldBalance),"permanent balance restored");
        var inv=p.getInventory();
        require(ItemStack.matches(inv.getItem(14),pack) && inv.countItem(Backpacks.ADVANCED.get())==1
            && ItemStack.matches(inv.getItem(8),blade) && ItemStack.matches(p.getItemBySlot(EquipmentSlot.CHEST),chest)
            && p.getOffhandItem().is(Items.SHIELD) && p.hasEffect(MobEffects.WATER_BREATHING),"exact bag, armor, offhand, weapon and effects restored");
        require(inv.countItem(Relics.FINAL.get())==(victory?12:0) && inv.countItem(SummoningCore.CORE.get().asItem())==0,"exactly 12 final ingots on victory only");
        require(d.has(Deed.FINALE)==victory && inv.countItem(IncrementForge.BLOCK.get().asItem())==(victory?1:0),
                "correct reward count on "+(victory?"victory":"interruption"));
    }
    static void face() {
        mc.player.setYRot(0); mc.player.setXRot(-22);
        mc.getToasts().clear();mc.gui.getChat().clearMessages(true);
    }
    static void tick() {
        if (state==10 && ticks>28) {
            server(p->{
                restored(p,false,false);
                require(p.serverLevel().getEntitiesOfClass(FinalBoss.class,new AABB(plot.landing()).inflate(64)).isEmpty(),"disconnect leaves no live boss");
                require(p.getInventory().countItem(Relics.III.get())==0,"no ingot reimbursements after valid summon");
            });
            finish(); return;
        }
        if (state!=2) return;
        switch(ticks) {
            case 1 -> server(TrialCheck::enter);
            case 29 -> server(p->{
                arrive(p);
                var top=plot.at(0,2,11);
                p.teleportTo(top.getX()+.5,top.getY(),top.getZ()+.5);
                p.setXRot(0);p.setYRot(90);
                p.getInventory().selected=0;
                p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Relics.III.get(),64));
                require(p.drop(true),"throwing ingots is not required");
            });
            case 64 -> server(p->{
                require(!Progress.of(p).inTrial(),"old offering ritual disabled");
                ready(p);
                p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.COBBLESTONE));
                useAt(p,plot.landing().below());
                require(p.level().getBlockState(plot.landing()).is(Blocks.COBBLESTONE) && p.getMainHandItem().isEmpty(),"centre accepts ordinary block");
                require(plot.safeLanding(p.serverLevel())!=null && !plot.safeLanding(p.serverLevel()).equals(plot.landing()),"blocked centre reroutes");
                p.serverLevel().removeBlock(plot.landing(),false);
                deploy(p);
                require("personal".equals(FinalTrial.activate(visitor,plot.landing())) && !visitor.gameMode.destroyBlock(plot.landing()),"visitor cannot start or break core");
                p.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
                require(p.gameMode.destroyBlock(plot.landing()),"owner may recover unactivated token");
                var drops=p.serverLevel().getEntitiesOfClass(ItemEntity.class,new AABB(plot.landing()).inflate(2),e->e.getItem().is(SummoningCore.CORE.get().asItem()));
                require(drops.size()==1 && drops.getFirst().getItem().getCount()==1,"left click recovers one core");
                drops.getFirst().discard();
                deploy(p);
            });
            case 103->server(p->{
                p.server.setDifficulty(Difficulty.PEACEFUL,true);
                useAt(p,plot.landing());
                require(!Progress.of(p).inTrial() && p.level().getBlockState(plot.landing()).is(SummoningCore.CORE.get()),"peaceful leaves the placed core intact");
            });
            case 147->server(p->{
                p.server.setDifficulty(Difficulty.NORMAL,true);
                activate(p);
            });
            case 195->server(p->checkStart(p,true));
            case 197->{ if(mc.screen!=null)mc.screen.onClose(); face(); }
            case 214->capture("v8-first-rest");
            case 217->server(p->{
                var d=Progress.of(p);
                d.earn(5000000);
                require(d.dust()==5000000,"temporary wallet");
                var drop=new ItemEntity(p.serverLevel(),p.getX(),p.getY(),p.getZ(),new ItemStack(Items.GOLD_INGOT));
                p.serverLevel().addFreshEntity(drop);
                drop.playerTouch(p);
                require(p.getInventory().countItem(Items.GOLD_INGOT)==1,"normal item pickup during trial");
                require(FinalTrial.abort(p) && !FinalTrial.abort(p) && boss.isRemoved(),"abort is idempotent");
                restored(p,false,false);
            });
            case 232->server(TrialCheck::summon);
            case 282->server(p->{
                checkStart(p,true);
                p.invulnerableTime=0;
                p.hurt(p.damageSources().genericKill(),5000);
                require(p.isAlive() && boss.isRemoved(),"fatal attack safely exits");
                restored(p,false,false);
            });
            case 303->{ if(mc.screen!=null)mc.screen.onClose();server(TrialCheck::summon);}
            case 350->{
                server(p->checkStart(p,true));
                if(mc.screen!=null)mc.screen.onClose();
                PowerCheck.reload();
            }
        }
    }
}
