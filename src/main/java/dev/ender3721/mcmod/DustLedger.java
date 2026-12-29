package dev.ender3721.mcmod;

import java.math.BigInteger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Exact arithmetic on the server. One hundred one-dust credits have the same
 * result as one credit of 100, even across saves and equipment changes. */
final class DustLedger {
    private static final BigInteger HUNDRED=BigInteger.valueOf(100);
    BigInteger balance=BigInteger.ZERO, lifetime=BigInteger.ZERO;
    BigInteger bonus=BigInteger.ZERO;
    private int remainder;

    static long view(BigInteger n) { return n.bitLength()>63?Long.MAX_VALUE:n.longValue(); }

    BigInteger preview(long amount) {
        var base=BigInteger.valueOf(Math.max(0,amount));
        return bonus.signum()==0 ? base : base.multiply(HUNDRED.add(bonus)).divide(HUNDRED);
    }
    BigInteger earn(long amount) {
        if (amount<=0) return BigInteger.ZERO;
        var credit=BigInteger.valueOf(amount);
        if (bonus.signum()>0) {
            var parts=credit.multiply(bonus).add(BigInteger.valueOf(remainder)).divideAndRemainder(HUNDRED);
            remainder=parts[1].intValue();
            credit=credit.add(parts[0]);
        }
        deposit(credit);
        return credit;
    }

    void deposit(BigInteger credit) {
        if (credit.signum() < 0) throw new IllegalArgumentException("Negative dust deposit");
        balance=balance.add(credit);
        lifetime=lifetime.add(credit);
    }
    void spend(BigInteger price) {
        if (price.signum()<0 || price.compareTo(balance)>0) throw new IllegalArgumentException("Invalid dust cost");
        balance=balance.subtract(price);
    }

    // Keep the original NBT type for ordinary saves. Very large integers use
    // bytes, so a value cannot hit a decimal string's UTF size limit.
    static void put(CompoundTag tag,String key,BigInteger amount) {
        if (amount.bitLength()<=63) tag.putLong(key,amount.longValue());
        else tag.putByteArray(key,amount.toByteArray());
    }
    static BigInteger read(CompoundTag tag,String key) {
        if (tag.contains(key,Tag.TAG_BYTE_ARRAY)) {
            byte[] raw=tag.getByteArray(key);
            return raw.length==0 ? BigInteger.ZERO : new BigInteger(raw).max(BigInteger.ZERO);
        }
        return BigInteger.valueOf(Math.max(0,tag.getLong(key)));
    }
    void save(CompoundTag tag) {
        put(tag,"dust",balance);
        put(tag,"lifetime",lifetime);
        if (remainder>0) tag.putInt("dust_remainder",remainder);
    }
    void load(CompoundTag tag) {
        balance=read(tag,"dust");
        lifetime=read(tag,"lifetime").max(balance);
        remainder=Math.clamp(tag.getInt("dust_remainder"),0,99);
    }
}
