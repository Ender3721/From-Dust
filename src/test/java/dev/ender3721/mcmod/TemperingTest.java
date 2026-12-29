package dev.ender3721.mcmod;

import static org.junit.jupiter.api.Assertions.*;
import static dev.ender3721.mcmod.Tempering.*;
import static dev.ender3721.mcmod.Economy.MAX_DUST;
import java.math.BigInteger;
import java.util.Random;
import org.junit.jupiter.api.Test;

final class TemperingTest {
    @Test void bulkIsExactlyTheSumOfSingleSteps() {
        var rng=new Random(3174);
        for(int loop=0;loop<500;loop++) {
            int n=rng.nextInt(2_000_000);
            int quantity=1+rng.nextInt(80);
            long check=0;
            for(long i=n;i<n+quantity;++i)
                check=Math.min(TOO_EXPENSIVE,check+16_000+4_000*i+400*i*i);
            assertEquals(check,quote(BigInteger.valueOf(n),quantity));
        }
        assertEquals(16_000,quote(BigInteger.ZERO,1));
        assertEquals(20_400,quote(BigInteger.ONE,1));
        assertEquals(2,affordable(BigInteger.ZERO,36_400));
        assertEquals(1,affordable(BigInteger.ZERO,36_399));
        assertEquals(0,affordable(BigInteger.ZERO,15_999));
    }
    @Test void maxButtonIsSafeEvenWithHugeSavesAndBalances() {
        var huge=BigInteger.TEN.pow(100);
        for(var n:new BigInteger[]{BigInteger.ZERO, BigInteger.valueOf(25), BigInteger.valueOf(4_743_399),huge}) {
            for(long wallet:new long[]{0,16_000,38_000,600_000,800_000_000,MAX_DUST-1,MAX_DUST}) {
                int max=affordable(n,wallet);
                assertTrue(max < BATCH_LIMIT && max>=0);
                if(max>0) assertTrue(quote(n,max)<=wallet);
                assertTrue(quote(n,max+1)>wallet);
            }
            for(int bad:new int[]{-1,0,BATCH_LIMIT+1,Integer.MIN_VALUE,Integer.MAX_VALUE})
                assertTrue(quote(n,bad)>MAX_DUST);
        }
        assertEquals(1,affordable(huge, MAX_DUST));
        assertEquals(MAX_DUST,quote(huge,1));
        assertEquals(huge,parse(huge.toString()));
        assertEquals(BigInteger.ZERO,parse("-7"));
        assertEquals(BigInteger.ZERO,parse(""));
        assertEquals(BigInteger.ZERO,parse("NaN"));
    }
    @Test void enemiesContinueGrowingMoreSlowlyThanThePlayer() {
        for(int i=0;i<1000;i++) {
            var level=BigInteger.valueOf(i);
            assertEquals((int)Math.sqrt(4+i)-2,extraThreat(level).intValueExact());
            var next=nextThreatAt(level);
            assertTrue(next.compareTo(level)>0);
            assertEquals(extraThreat(level).add(BigInteger.ONE),extraThreat(next));
            assertEquals(extraThreat(level),extraThreat(next.subtract(BigInteger.ONE)));
        }
        for(int n:new int[]{5,12,21,32,45}) {
            assertEquals(n,nextThreatAt(BigInteger.valueOf(n-1)).intValueExact());
        }
        double lastStrength=0, lastDefense=0;
        for(int n:new int[]{10,100,1_000,10_000,1_000_000,Integer.MAX_VALUE}) {
            var level=BigInteger.valueOf(n);
            int rank=10+extraThreat(level).intValueExact();
            double relative=attack(level)/(1+Economy.enemyHealth(rank)/100.);
            double defense=resilience(level)/(1+Economy.enemyDamage(rank)/100.);
            assertTrue(relative>lastStrength && defense>lastDefense);
            lastStrength=relative;lastDefense=defense;
        }
        assertTrue(Economy.enemyDamage(Integer.MAX_VALUE)>0);
        assertTrue(Economy.enemyHealth(Integer.MAX_VALUE)>0);
        assertTrue(Economy.enemySpeed(Integer.MAX_VALUE)<=36);
    }
}
