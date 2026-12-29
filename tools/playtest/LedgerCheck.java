package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import java.math.BigInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

final class LedgerCheck {
    static final BigInteger huge=BigInteger.TEN.pow(80);
    static BigInteger wealth;
    static ItemStack blade;
    static MillEntity mill;
    private static void cycles() {
        var wallet=new DustLedger();
        var legacy=new net.minecraft.nbt.CompoundTag();
        legacy.putLong("dust",Economy.MAX_DUST);
        legacy.putLong("lifetime",Economy.MAX_DUST);
        wallet.load(legacy);
        var cents=BigInteger.valueOf(Economy.MAX_DUST).multiply(BigInteger.valueOf(100));
        var spent=BigInteger.ZERO;
        var random=new java.util.Random(1492);
        for(int i=1; i<=10_000; ++i) {
            wallet.bonus=i%7==0 ? new BigInteger(400,random) : BigInteger.valueOf(i%43);
            long amt=i%31==0 ? Long.MAX_VALUE : 1+random.nextInt(100);
            cents=cents.add(BigInteger.valueOf(amt).multiply(BigInteger.valueOf(100).add(wallet.bonus)));
            wallet.earn(amt);
            if(i%5==0) {
                var cost=wallet.balance.divide(BigInteger.valueOf(3));
                spent=spent.add(cost);
                wallet.spend(cost);
            }
            if(i%25==0) {
                var save=new net.minecraft.nbt.CompoundTag();
                wallet.save(save);
                wallet=new DustLedger();
                wallet.load(save);
                if(wallet.bonus.signum()!=0) throw new AssertionError("equipment bonus persisted at "+i);
            }
            var total=cents.divide(BigInteger.valueOf(100));
            if (!wallet.lifetime.equals(total) || !wallet.balance.equals(total.subtract(spent)))
                throw new AssertionError("inexact payout after "+i+" equipment changes");
        }
        require(wallet.balance.bitLength()>63,"10,000 changing yields and 400 NBT reloads match exact reference");
        wallet.spend(wallet.balance.subtract(BigInteger.ONE));
        var save=new net.minecraft.nbt.CompoundTag();
        wallet.save(save);
        var read=new DustLedger();
        read.load(save);
        require(save.contains("dust",net.minecraft.nbt.Tag.TAG_LONG) && read.balance.equals(BigInteger.ONE)
                && save.contains("lifetime",net.minecraft.nbt.Tag.TAG_BYTE_ARRAY) && read.lifetime.equals(wallet.lifetime),
                "spending down to 1 restores small display without truncating lifetime");
    }
    static void setup(ServerPlayer p) {
        cycles();
        var d=Progress.of(p);
        blade=Reforging.improve(new ItemStack(Gear.item(Gear.Kind.SWORD,3)),10);
        var armor=Reforging.improve(new ItemStack(Gear.item(Gear.Kind.CHESTPLATE,3)),5);
        p.setItemSlot(EquipmentSlot.MAINHAND,blade.copy());
        p.setItemSlot(EquipmentSlot.CHEST,armor);
        p.setItemSlot(EquipmentSlot.OFFHAND,blade.copy());
        p.getInventory().setItem(6,armor.copy());
        d.refreshEquipment(p);
        require(d.dustBonus().intValueExact()==15,"only worn armor and the active weapon count");
        for(int i=0;i<19;i++)d.earn(1);
        var other=new Progress();
        other.deserializeNBT(p.registryAccess(),d.serializeNBT(p.registryAccess()));
        other.refreshEquipment(p);
        other.earn(1);
        require(d.dust()==21 && other.dust()==23,"fractional credits retained across saves");
        d.earn(81);
        require(d.dust()==115,"one hundred base dust earns 115");
        var pos=p.blockPosition().east(4);
        mill=DomainCheck.place(p,p.serverLevel(),pos,Economy.Line.IRON,0,"produce");
        var n=mill.saveWithoutMetadata(p.registryAccess());
        n.putInt("work",8*20-1);
        mill.restoreAfterMove(n);
        mill.tick();
        require(d.dust()==115+956 && d.output()==1,"actual iron mill credits 640 × 1.30 × 1.15 plus fractional carry "+d.dust()+" output "+d.output());
        WorkshopNet.sync(p,false);
    }
    static void overflow(ServerPlayer p) {
        var d=Progress.of(p);
        require(d.forecast()==1196 && d.recentProduction()==956,"10s history and forecast include the equipped rate bonus");
        d.earn(Economy.MAX_DUST);
        require(d.dust()>Economy.MAX_DUST,"no 9Q wallet limit");
        var astronomical=blade.copy();
        astronomical.set(Reforging.LEVEL.get(),huge.toString());
        p.setItemSlot(EquipmentSlot.MAINHAND,astronomical);
        d.refreshEquipment(p);
        var old=d.balance();
        d.produce(1,100);
        require(d.balance().equals(old.add(huge).add(BigInteger.valueOf(105))) && d.lifetimeExact().equals(d.balance()),
                "arbitrary-precision payout at 10^80+5 percent");
        var quote=Reforging.cost(huge,100);
        d.earn(100_000_000_000L);
        var before=d.balance();
        d.spend(quote);
        require(d.balance().equals(before.subtract(quote)) && quote.equals(huge.multiply(BigInteger.valueOf(100))
                .add(BigInteger.valueOf(5050)).multiply(BigInteger.valueOf(4000000))),"uncapped high-rank 100-level price and exact spending");
        d.spend(1);
        wealth=d.balance();
        require(d.dust()==Long.MAX_VALUE && d.forecast()==Long.MAX_VALUE && d.netRate()==Long.MAX_VALUE,"large values never wrap");
        require(!d.temper(Integer.MAX_VALUE,d.receipt()),"oversized order rejected");
        WorkshopNet.sync(p,false);
    }
    static void tick() {
        if (state==10 && ticks>30) {
            require(Progress.of(mc.player).balance().equals(wealth),"exact 80+ digit dust balance after game restart");
            finish(); return;
        }
        if (state!=2) return;
        switch(ticks) {
            case 1 -> server(LedgerCheck::setup);
            case 36 -> server(LedgerCheck::overflow);
            case 48 -> {
                require(Progress.of(mc.player).balance().equals(wealth),"exact large wallet synced to client");
                require(dev.ender3721.mcmod.client.RateCheck.boundaries(),
                        "only display +infinity beyond the per-second limit, deduct expenses first");
                capture("v7-limit");
                key(org.lwjgl.glfw.GLFW.GLFW_KEY_G);
            }
            case 57 -> capture("v7-ledger");
            case 64 -> { if(mc.screen!=null) mc.screen.onClose(); PowerCheck.reload(); }
        }
    }
}
