package dev.ender3721.mcmod;

import java.util.Arrays;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import static dev.ender3721.mcmod.Talents.*;
import static dev.ender3721.mcmod.TimingRules.*;

/** Buy duration and recovery independently. All time values in this class are server ticks. */
public final class Tuning {
    private final int[] recovery=new int[COUNT], duration=new int[COUNT];
    private int permanent;

    public boolean zero(int id) { return supported(id) && (permanent & (1<<id))!=0; }
    public int level(int id,boolean extend) { return (extend?duration:recovery)[id]; }
    public int duration(int id) { return durationTicks(id,duration[id]); }
    public int cooldown(int id,int stride) { return zero(id)?0:cooldownTicks(id,recovery[id],stride); }

    public static boolean available(Progress d,int id) {
        return supported(id) && d.learned(id) && d.eligible(id)
                && !(id==BURST && d.stage()==Economy.MAX_STAGE);
    }

    boolean improve(Progress d,int id,boolean extend,int receipt) {
        if (receipt!=d.receipt() || !available(d,id) || !extend && zero(id)) return false;
        int[] track=extend?duration:recovery;
        long cost=quote(id,extend,track[id]);
        if (d.dust()<cost) return false;
        int old=duration(id);
        d.spend(cost);
        ++track[id];
        d.applyTiming(id,duration(id)-old);
        return true;
    }

    private static boolean core(ItemStack stack) {
        return stack.is(Relics.CORE.get()) && stack.getComponentsPatch().isEmpty();
    }

    public static int cores(Player p) {
        return Supplies.stock(p,Relics.CORE.get(),Tuning::core).count();
    }

    boolean bind(ServerPlayer p, int id, int receipt) {
        var d=Progress.of(p);
        if (this!=d.tuning || !Gathering.benefits(p) || receipt!=d.receipt()
                || !d.has(Deed.DRAGON) || !available(d,id) || zero(id)) return false;
        var plan=new Supplies(p);
        if (!plan.take(Tuning::core,1)) return false;
        plan.commit(0);
        permanent|=1<<id;
        d.applyTiming(id,0);
        return true;
    }

    void write(CompoundTag tag) {
        tag.putIntArray("time_recovery",recovery.clone());
        tag.putIntArray("time_duration",duration.clone());
        tag.putInt("time_zero",permanent);
    }

    void read(CompoundTag tag) {
        int[] a=tag.getIntArray("time_recovery"), b=tag.getIntArray("time_duration");
        Arrays.fill(recovery,0);
        Arrays.fill(duration,0);
        permanent=0;
        for(int i=0;i<COUNT;i++) {
            if(!supported(i)) continue;
            if(i<a.length) recovery[i]=Math.clamp(a[i],0,MAX);
            if(i<b.length && timed(i)) duration[i]=Math.clamp(b[i],0,MAX);
            permanent|=(tag.getInt("time_zero") & (1<<i));
        }
    }
}
