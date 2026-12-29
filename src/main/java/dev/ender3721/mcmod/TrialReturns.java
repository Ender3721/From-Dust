package dev.ender3721.mcmod;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The sealed player has no inventory slots during the fight. Record only
 * standard machine and product counts on the permanent, server-side player
 * attachment. No loot entity can be stolen, despawn or fall through the void. */
final class TrialReturns {
    private static String key(ItemLike item) {
        return BuiltInRegistries.ITEM.getKey(item.asItem()).toString();
    }
    private static void add(Progress root,ItemLike item,int n) {
        if(n<=0) return;
        String key=key(item);
        root.unclaimed.putLong(key,root.unclaimed.getLong(key)+n);
        root.changed();
    }

    static void contact(FinalBoss boss,ServerPlayer player,Vec3 from) {
        var world=player.serverLevel();
        var root=Progress.root(player);
        if(world.dimension()!=Domain.KEY || world!=boss.level() || !boss.ownedBy(player)
                || !boss.isAlive() || boss.resting() || boss.phase()!=2 || root.vault==null
                || root.live==null || root.live.bossId!=boss.getId() || root.live.phase()!=2 || root.live.restTicks()>0) return;
        var plot=DomainPlots.get(world).plot(player.getUUID());
        if(plot==null || !plot.contains(player.blockPosition())) return;
        var body=boss.getBoundingBox().deflate(.0001);
        Vec3 step=from.subtract(boss.position()),end=body.getCenter(),start=end.add(step);
        int count=0,stock=0;
        // Test a swept box. A diagonal dash must neither tunnel through mills
        // nor break machines in the empty corners of the broad phase bounds.
        var bounds=body.expandTowards(step);
        for(var at:BlockPos.betweenClosed(BlockPos.containing(bounds.minX,bounds.minY,bounds.minZ),
                                          BlockPos.containing(bounds.maxX,bounds.maxY,bounds.maxZ))) {
            if(!plot.contains(at) || at.getY()<=DomainPlots.FLOOR || !world.hasChunkAt(at)
                    || !(world.getBlockEntity(at) instanceof MillEntity mill) || !mill.ownedBy(player)) continue;
            var target=new AABB(at).inflate(body.getXsize()/2,body.getYsize()/2,body.getZsize()/2);
            if(!target.contains(start) && !target.contains(end) && target.clip(start,end).isEmpty()) continue;
            int stored=mill.stored();
            if(!mill.takeForMove()) continue;
            add(root,Machines.block(mill.line),1);
            add(root,Workshop.product(mill.line),stored);
            count++;
            stock+=stored;
            world.sendParticles(ParticleTypes.ELECTRIC_SPARK,at.getX()+.5,at.getY()+.5,at.getZ()+.5,9,.35,.35,.35,.14);
        }
        if(count>0) {
            var save=root.vault;
            int broken=save.getInt("broken")+count;
            save.putInt("broken",broken);
            save.putLong("stock",save.getLong("stock")+stock);
            player.displayClientMessage(FinalTrial.message("impact",broken).withStyle(ChatFormatting.GOLD),true);
            player.playNotifySound(SoundEvents.ANVIL_LAND,SoundSource.HOSTILE,.32F,1.6F);
        }
    }
    // Raw factory items that weren't used during the trial join the same
    // return queue as displaced machines. Do not turn custom stacks into plain items.
    static void unused(ServerPlayer p) {
        var root=Progress.root(p);
        var inv=p.getInventory();
        for (int i=0;i<inv.getContainerSize();i++) {
            var stack=inv.getItem(i);
            if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) continue;
            for (var line:Economy.Line.values()) {
                if (stack.is(Workshop.product(line)) || stack.is(Machines.block(line).asItem())) {
                    add(root,stack.getItem(),stack.getCount());
                    break;
                }
            }
        }
    }

    static void reward(Progress root) {
        add(root,IncrementForge.BLOCK.get(),1);
        add(root,Relics.FINAL.get(),12);
    }

    static void finish(ServerPlayer p,CompoundTag saved) {
        if(saved.getInt("broken")>0) p.sendSystemMessage(FinalTrial.message("salvaged",
                saved.getInt("broken"),saved.getLong("stock")).withStyle(ChatFormatting.AQUA));
        if (Progress.root(p).unclaimed.isEmpty()) return;
        // Give the player a choice before bulk stacks occupy every free inventory slot.
        if (hasPack(p)) remind(p);
        else claim(p);
    }

    private static boolean hasPack(ServerPlayer p) {
        return p.getInventory().items.stream().anyMatch(s -> s.is(Backpacks.FINAL.get()))
                || p.getOffhandItem().is(Backpacks.FINAL.get());
    }

    private static Component button(String key, String command, ChatFormatting color) {
        return FinalTrial.message(key).withStyle(style -> style.withColor(color).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,command)));
    }

    static void remind(ServerPlayer p) {
        var pending=Progress.root(p).unclaimed;
        if (pending.isEmpty()) return;
        long count=0;
        for (String item:pending.getAllKeys()) count+=pending.getLong(item);
        p.sendSystemMessage(FinalTrial.message("overflow",count).withStyle(ChatFormatting.GOLD)
                .append(button("pack","/mcmod reclaim pack",ChatFormatting.AQUA)).append("  ")
                .append(button("claim_inventory","/mcmod reclaim",ChatFormatting.YELLOW)));
    }

    private static long give(ServerPlayer p,Progress root,ItemLike item,boolean pack) {
        var inv=p.getInventory();
        String key=key(item);
        long left=root.unclaimed.getLong(key);
        if (left<=0) return 0;
        if (pack) {
            if (!Backpacks.deposit(p,item,left,false)) return 0;
            root.unclaimed.remove(key);
            return left;
        }
        int delivered=0;
        while(left>0) {
            var stack=new ItemStack(item);
            int count=(int)Math.min(left,stack.getMaxStackSize());
            if (inv.getFreeSlot()<0) {
                // In creative, Inventory.add silently discards the part that
                // does not fit. Offer at most the space in one matching slot.
                int slot=inv.getSlotWithRemainingSpace(stack);
                if (slot<0) break;
                count=Math.min(count,inv.getMaxStackSize(stack)-inv.getItem(slot).getCount());
                if (count<=0) break;
            }
            stack.setCount(count);
            inv.add(stack);
            int taken=count-stack.getCount();
            if(taken<=0) break;
            left-=taken;
            delivered+=taken;
            if(left>0) root.unclaimed.putLong(key,left);
            else root.unclaimed.remove(key);
        }
        return delivered;
    }

    static int claim(ServerPlayer p) {
        return claim(p,false);
    }

    static int claim(ServerPlayer p,boolean pack) {
        var root=Progress.root(p);
        if(root.live!=null || root.vault!=null || !p.isAlive() || p.isSpectator()) {
            p.displayClientMessage(FinalTrial.message("locked"),true);
            return 0;
        }
        if(root.unclaimed.isEmpty()) {
            p.displayClientMessage(FinalTrial.message("no_items"),true);
            return 0;
        }
        if (pack && !hasPack(p)) {
            p.displayClientMessage(FinalTrial.message("no_pack"),true);
            return 0;
        }
        // Pay the unique rewards and the machines before bulk resources.
        long delivered=give(p,root,IncrementForge.BLOCK.get(),pack)+give(p,root,Relics.FINAL.get(),pack);
        for(var line:Economy.Line.values()) delivered+=give(p,root,Machines.block(line),pack);
        for(var line:Economy.Line.values()) delivered+=give(p,root,Workshop.product(line),pack);
        if(delivered>0) {
            root.changed();
            p.getInventory().setChanged();
            p.containerMenu.broadcastChanges();
            p.displayClientMessage(FinalTrial.message(pack?"packed":"received",delivered).withStyle(ChatFormatting.GREEN),true);
        }
        if (pack && !root.unclaimed.isEmpty()) p.sendSystemMessage(FinalTrial.message("pack_full").withStyle(ChatFormatting.YELLOW));
        remind(p);
        return (int)Math.min(Integer.MAX_VALUE,delivered);
    }

    private TrialReturns() {}
}
