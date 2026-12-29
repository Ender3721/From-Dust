package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import com.mojang.authlib.GameProfile;
import java.math.BigInteger;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

final class PersonalCheck {
    static LivingIncomingDamageEvent hit(LivingEntity victim, DamageSource src, float raw) {
        return NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(victim,new DamageContainer(src,raw)));
    }
    static void test(ServerPlayer expert) {
        var w=expert.serverLevel();
        var center=expert.blockPosition();
        var high=Progress.of(expert);
        for (int i=0; i<5; ++i) high.advance(Economy.Skill.ARM);
        high.earn(Economy.MAX_DUST);
        require(high.temper(900,high.receipt()),"pre-dragon bulk tempering");
        int rank=high.threat();
        require(rank==32 && !high.has(Deed.DRAGON),"900 tempered levels give only 28 extra threat");
        var profile=new GameProfile(UUID.randomUUID(),"Newcomer");
        var novice=new ServerPlayer(expert.server,w,profile,ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(expert.server,new Connection(PacketFlow.SERVERBOUND),novice,
                CommonListenerCookie.createInitial(profile,false));
        novice.setPos(expert.position().add(90,0,0));
        var low=Progress.of(novice);
        // A second independent ServerPlayer for this tick in the disposable world.
        // No network port, no test account and no player retained by the server.
        w.players().add(novice);
        try {
            require(Gathering.active(novice) && low.dust()==0 && low.threat()==0,"fresh survival player, no shared wallet");
            require(Hunts.nearbyPower(w,center.south(28))==rank,"expert-only range");
            require(Hunts.nearbyPower(w,center.east(90))==0,"newcomer-only range");
            require(Hunts.nearbyPower(w,center.west(140))==0,"no player in range");
            require(Hunts.nearbyPower(w,center.east(43))==0,"overlap favors the lower rank");
            var old=EntityType.ZOMBIE.create(w,null,center.south(28),MobSpawnType.NATURAL,false,false);
            old.setNoAi(true);
            old.setPersistenceRequired();
            w.addFreshEntity(old);
            var tags=old.getPersistentData();
            require(tags.getInt(Hunts.POWER)==rank && tags.getUUID(Hunts.OWNER).equals(expert.getUUID()),
                    "natural enemy tagged with the specific local player");
            double hp=old.getMaxHealth();
            novice.setPos(expert.position().add(9,0,0));
            var normal=EntityType.ZOMBIE.create(w,null,center.south(29),MobSpawnType.NATURAL,false,false);
            normal.setNoAi(true);
            w.addFreshEntity(normal);
            require(!normal.getPersistentData().contains(Hunts.POWER),"overlap with rank zero creates ordinary enemies");
            old.setTarget(novice);
            require(old.getTarget()==null,"existing high-threat mob cannot target a new arrival");
            old.setTarget(expert);
            require(old.getTarget()==expert,"expert is still a valid target");
            require(hit(novice,old.damageSources().mobAttack(old),20).isCanceled(),"melee protection");
            var arrow=new Arrow(w,old,new ItemStack(Items.ARROW),null);
            require(hit(novice,old.damageSources().arrow(arrow,old),20).isCanceled(),"ranged protection");
            require(Math.abs(hit(expert,old.damageSources().mobAttack(old),46).getAmount()-1)<.01,
                    "expert resilience divides incoming mob damage by 46");
            require(Math.abs(hit(normal,expert.damageSources().playerAttack(expert),1).getAmount()-73)<.01,
                    "expert attacks deal 73x to enemies");
            require(hit(novice,expert.damageSources().playerAttack(expert),5).getAmount()==5,"no PvP amplification");
            require(hit(expert,expert.damageSources().fall(),6).getAmount()==6,"environmental damage unchanged");
            for(int i=0;i<3;i++)low.advance(Economy.Skill.ARM);
            require(Hunts.nearbyPower(w,center.south(27))==low.threat(),"lower nonzero rank wins in overlap");
            require(old.getMaxHealth()==hp && tags.getInt(Hunts.POWER)==rank,"existing mob never rerolled");
            var rival=Hunter.TYPE.get().create(w);
            Hunts.enhance(rival,expert,true);
            rival.pursue(expert);
            low.earn(Economy.MAX_DUST);
            require(low.temper(2000,low.receipt()) && low.threat()>rank,"second player has independent progression");
            rival.setTarget(novice);
            require(rival.rank()==rank && rival.getTarget()==expert &&
                    hit(novice,rival.damageSources().mobAttack(rival),10).isCanceled(),"rally never switches even to stronger non-owner");
            require(high.tempered().equals(BigInteger.valueOf(900)),"first player unchanged");
            var boss=EntityType.ENDER_DRAGON.create(w);
            require(hit(boss,expert.damageSources().playerAttack(expert),2).getAmount()==146,"pre-dragon power applies to dragon");
            var over=EntityType.ZOMBIE.create(w);
            Hunts.enhance(over,3000,false);
            double expected=20*(1+.18*3000);
            var actual=over.getMaxHealth()/hit(over,over.damageSources().generic(),1).getAmount();
            require(Math.abs(expected-actual)<.1,"effective health continues above vanilla cap");
            old.discard();normal.discard();
        } finally {
            w.players().remove(novice);
        }
    }
    static void tick() {
        if (ticks==2) server(PersonalCheck::test);
        if (ticks==8) finish();
    }
}
