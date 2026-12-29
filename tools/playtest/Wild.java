package dev.ender3721.mcmod;
import static dev.ender3721.mcmod.Playtest.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import java.util.*;

final class Wild {
    static final Set<UUID> old = new HashSet<>();
    static int fresh=0, active=0, special=0,removed=0;
    static Map<String,Integer> bad=new TreeMap<>();
    static void inspect(ServerPlayer p, boolean discard){
        var l=p.serverLevel();
        var list=new ArrayList<Mob>();
        int existing=0;
        for(var e:l.getAllEntities())if(e instanceof Mob mob && mob instanceof Enemy && mob.getSpawnType()==MobSpawnType.NATURAL){
            list.add(mob);
            var rank=mob.getPersistentData().getInt(Hunts.POWER);
            if(old.contains(mob.getUUID())){
                if(rank!=0)throw new AssertionError("existing changed");
                existing++;continue;
            }
            if(!discard)continue;
            int potential=Hunts.nearbyPower(l,mob.blockPosition());
            if(potential==0)continue;
            fresh++;if(rank>0)active++;else bad.merge(mob.getType().toString(),1,Integer::sum);
            if(mob instanceof Hunter)special++;
        }
        if(!discard)log("pre-existing natural left "+existing);
        if(discard)for(var mob:list){mob.discard();removed++;}
    }
    static void tick(){
        if(ticks==2)server(p->{
            p.setInvulnerable(true);p.serverLevel().setDayTime(18000);
            var spawns=p.serverLevel().getBiome(p.blockPosition()).value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
            log("biome monster list "+spawns);
            require(spawns.stream().anyMatch(e->e.type==Hunter.TYPE.get()),"hunter in native monster spawn table");
        });
        if(ticks==45)server(p->{
            for(var e:p.serverLevel().getAllEntities())if(e instanceof Mob mob&&mob instanceof Enemy&&mob.getSpawnType()==MobSpawnType.NATURAL){
                old.add(mob.getUUID());if(mob.getPersistentData().getInt(Hunts.POWER)>0)throw new AssertionError("scaled while weak");
            }
            require(old.size()>0,"natural pre-upgrade mob count "+old.size());
            while(Progress.of(p).stage()<8)Progress.of(p).advance(Economy.Skill.ARM);
            for(int i=0;i<6;i++)Progress.of(p).advance(Economy.Skill.GUARD);
        });
        if(ticks==54)server(p->inspect(p,false));
        if(ticks>=60 && ticks%28==4){
            server(p->inspect(p,true));
            log("new="+fresh+" buffed="+active+" custom="+special+" skipped="+bad+" removed="+removed);
            if((fresh>=260 && special>0) || ticks>=590){
                require(fresh>=70,"sufficient natural mobs");
                require(fresh==active,"all eligible newly spawned monsters are buffed");
                require(special>0,"custom hunters spawned without a rally");
                finish();
            }
        }
    }
}
