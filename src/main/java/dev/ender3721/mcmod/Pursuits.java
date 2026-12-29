package dev.ender3721.mcmod;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

/** Player-owned encounter state. The timer keeps advancing when the pursuer's chunk is asleep. */
final class Pursuits {
    static final int MISS_TIME = 180 * 20;
    static final int RETRY = 5 * 20;
    static final class Rival {
        UUID id;
        final BigInteger rating;
        float health;
        int remaining;

        Rival(UUID id, BigInteger rating, float health, int remaining) {
            this.id = id;
            this.rating = rating;
            this.health = health;
            this.remaining = remaining;
        }
    }
    private final List<Rival> live = new ArrayList<>(3);

    int size() { return live.size(); }
    Rival find(UUID id) {
        for (var rival : live) if (id.equals(rival.id)) return rival;
        return null;
    }
    void clear() { live.clear(); }
    void died(UUID id) { live.removeIf(r -> r.id.equals(id)); }
    void hit(UUID id) {
        var rival = find(id);
        if (rival != null) rival.remaining = MISS_TIME;
    }
    void remember(Hunter hunter) {
        var rival = find(hunter.getUUID());
        if (rival != null) rival.health = hunter.getHealth() / hunter.getMaxHealth();
    }
    void add(Hunter hunter, BigInteger rating) {
        live.add(new Rival(hunter.getUUID(),rating,1,MISS_TIME));
    }
    void elapse() {
        for (var rival : live) if (rival.remaining > 0) rival.remaining--;
    }

    // No chunk tickets. If a rival no longer ticks near its owner, resume the same
    // encounter with its original power and remaining health at the next relocation.
    void maintain(ServerPlayer owner) {
        var world = owner.serverLevel();
        for (var rival : live) {
            var current = world.getEntity(rival.id);
            if (current instanceof Hunter h && h.isAlive()) {
                remember(h);
                if (!h.pursuing(owner)) h.pursue(owner);
            }
            if (rival.remaining > 0) continue;
            rival.remaining = RETRY;
            Hunter actor = current instanceof Hunter h && h.isAlive() ? h : null;
            if (actor != null) {
                if (!Hunts.placeAttacker(owner,actor,0,true)) continue;
                actor.resetForJump();
            } else {
                actor = Hunts.createRival(owner,0,true,rival.rating,rival.health);
                if (actor == null) continue;
                // Retire the previous identity. An old copy in an unloaded chunk
                // checks this ledger on reactivation and disappears without loot.
                rival.id = actor.getUUID();
            }
            rival.remaining = MISS_TIME;
            actor.signal(world);
            owner.displayClientMessage(net.minecraft.network.chat.Component.translatable("mcmod.hunt.shift"), true);
        }
    }

    void save(CompoundTag tag) {
        var list = new ListTag();
        for (var rival : live) {
            var item = new CompoundTag();
            item.putUUID("id",rival.id);
            item.putString("power",rival.rating.toString());
            item.putFloat("health",rival.health);
            item.putInt("until_shift",rival.remaining);
            list.add(item);
        }
        tag.put("pursuits",list);
    }
    void read(CompoundTag tag) {
        live.clear();
        var list = tag.getList("pursuits",Tag.TAG_COMPOUND);
        for (int i=0; i<list.size() && live.size()<3; ++i) {
            var item = list.getCompound(i);
            var power = Tempering.parse(item.getString("power"));
            float hp = item.getFloat("health");
            if (!item.hasUUID("id") || power.signum()==0 || !Float.isFinite(hp) || hp<=0 || find(item.getUUID("id"))!=null) continue;
            live.add(new Rival(item.getUUID("id"),power,Math.min(hp,1F),Math.clamp(item.getInt("until_shift"),0,MISS_TIME)));
        }
    }
}
