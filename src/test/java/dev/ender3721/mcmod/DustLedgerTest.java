package dev.ender3721.mcmod;

import static org.junit.jupiter.api.Assertions.*;
import java.math.BigInteger;
import java.util.Random;
import org.junit.jupiter.api.Test;

final class DustLedgerTest {
    private static final BigInteger HUNDRED = BigInteger.valueOf(100);

    @Test void fixedDepositsKeepFractionsAndBypassEvenHugeBonuses() {
        var wallet = new DustLedger();
        wallet.bonus = BigInteger.ONE;
        wallet.earn(99);
        wallet.bonus = BigInteger.TEN.pow(100);
        wallet.deposit(BigInteger.valueOf(1_000));
        wallet.deposit(BigInteger.valueOf(1_000_000));
        wallet.deposit(BigInteger.valueOf(1_000_000_000));
        assertEquals(BigInteger.valueOf(1_001_001_099L),wallet.balance);
        wallet.bonus = BigInteger.ONE;
        assertEquals(BigInteger.TWO,wallet.earn(1));
        assertEquals(BigInteger.valueOf(1_001_001_101L),wallet.lifetime);
        assertEquals(wallet.lifetime,wallet.balance);
        assertThrows(IllegalArgumentException.class,()->wallet.deposit(BigInteger.valueOf(-1)));
        assertEquals(wallet.lifetime,wallet.balance);
    }

    @Test void onePercentDoesNotVanishForTinyPayments() {
        var wallet = new DustLedger();
        wallet.bonus = BigInteger.ONE;
        for (int i=0; i<99; ++i) assertEquals(BigInteger.ONE, wallet.earn(1));
        wallet.bonus = BigInteger.ZERO;
        wallet.earn(5); // no equipment worn
        wallet.bonus = BigInteger.ONE;
        assertEquals(BigInteger.TWO, wallet.earn(1));
        assertEquals(BigInteger.valueOf(106), wallet.balance);
        wallet.bonus = BigInteger.valueOf(100);
        assertEquals(BigInteger.valueOf(2_000), wallet.earn(1_000));
        wallet.bonus = BigInteger.valueOf(250);
        assertEquals(BigInteger.valueOf(3_500), wallet.earn(1_000));
    }

    @Test void changingEquipmentKeepsEveryHundredth() {
        var rng = new Random(0x1D057);
        var wallet = new DustLedger();
        var total = BigInteger.ZERO;
        var spent = BigInteger.ZERO;
        for (int i=0; i<10_000; ++i) {
            wallet.bonus = switch (i%7) {
                case 0 -> BigInteger.ZERO;
                case 1 -> BigInteger.ONE;
                case 2 -> new BigInteger(400,rng);
                default -> BigInteger.valueOf(rng.nextInt(50_000));
            };
            long amt = i%37==0 ? Long.MAX_VALUE : 1+rng.nextInt(1200);
            var exact = BigInteger.valueOf(amt).multiply(HUNDRED.add(wallet.bonus));
            var before = wallet.balance;
            assertEquals(exact.divide(HUNDRED),wallet.preview(amt));
            assertEquals(before,wallet.balance);
            var gain = wallet.earn(amt);
            assertEquals(before.add(gain),wallet.balance);
            total = total.add(exact);
            if (i%5==0) {
                var price = wallet.balance.divide(BigInteger.valueOf(3));
                wallet.spend(price);
                spent = spent.add(price);
            }
            assertEquals(total.divide(HUNDRED),wallet.lifetime);
            assertEquals(wallet.lifetime.subtract(spent),wallet.balance);
        }
        wallet.spend(wallet.balance.subtract(BigInteger.ONE));
        assertEquals(BigInteger.ONE, wallet.balance);
        assertEquals(total.divide(HUNDRED), wallet.lifetime);
    }

    @Test void hugeBalanceStillHasExactCosts() {
        var wallet = new DustLedger();
        wallet.bonus = BigInteger.TEN.pow(150);
        var gain = wallet.earn(100);
        assertEquals(wallet.bonus.add(HUNDRED), gain);
        assertEquals(Long.MAX_VALUE,DustLedger.view(gain));
        assertThrows(IllegalArgumentException.class, ()->wallet.spend(gain.add(BigInteger.ONE)));
        assertThrows(IllegalArgumentException.class, ()->wallet.spend(BigInteger.ONE.negate()));
        assertEquals(gain,wallet.balance);
        assertEquals(BigInteger.ZERO, wallet.earn(-1));
        wallet.spend(gain);
        assertEquals(BigInteger.ZERO,wallet.balance);
        assertEquals(gain,wallet.lifetime);
    }

    @Test void ordinaryAndHugeRatesAgreeWithSingleBatch() {
        for (var bonus : new BigInteger[]{BigInteger.ZERO, BigInteger.ONE, BigInteger.valueOf(105), BigInteger.TEN.pow(85).add(BigInteger.TEN)}) {
            var all = new DustLedger();
            var parts = new DustLedger();
            all.bonus = bonus;
            parts.bonus = bonus;
            for (int i=0; i<3_211; ++i) parts.earn(17);
            assertEquals(all.earn(3_211L * 17), parts.balance);
            assertEquals(all.earn(87), parts.earn(87));
        }
    }
}
