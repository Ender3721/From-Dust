package dev.ender3721.mcmod;

import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class TrialWavesTest {
    @Test void mixedWavesRetainFourteenKillsAndIntroduceRangedAfterTheFirst() {
        var roles=new ArrayList<TrialWaves.Role>();
        for(int wave=1;wave<=TrialWaves.COUNT;wave++) {
            for(int slot=0;slot<TrialWaves.size(wave);slot++) roles.add(TrialWaves.role(wave,slot));
        }
        assertEquals(14,roles.size());
        assertEquals(TrialWaves.Role.ECHO,roles.get(0));
        assertEquals(TrialWaves.Role.HUNTER,roles.get(1));
        assertEquals(4,roles.stream().filter(r->r==TrialWaves.Role.SHARD).count());
        assertEquals(4,roles.stream().filter(r->r==TrialWaves.Role.HUNTER).count());
    }

    @Test void everyClearPatternPreservesAllFiveSpawnsAndGrace() {
        for (int phase : new int[]{1,2}) for (int mask=0;mask<32;mask++) {
            int rest=TrialWaves.duration(phase);
            int interval=phase==1?1080:120, bonus=phase==1?360:40;
            int real=0, saved=0;
            var times=new ArrayList<Integer>();
            while(rest>0) {
                rest--;
                real++;
                int due=TrialWaves.spawnAt(phase,rest);
                if(due>0) {
                    assertEquals(times.size()+1,due);
                    assertEquals(600+(due-1)*interval-saved,real);
                    times.add(real);
                    if((mask&(1<<(due-1)))!=0) {
                        int cut=TrialWaves.saved(phase,rest,due);
                        int expected=phase==1 && due==5 ? interval : bonus;
                        assertEquals(expected,cut);
                        saved+=cut;
                        rest-=cut;
                        assertEquals(interval-expected,TrialWaves.untilNext(phase,rest));
                    }
                }
                assertEquals(real<600 || rest==0?0:times.size(),TrialWaves.current(phase,rest));
            }
            assertEquals(5,times.size());
            int extra=phase==1 && (mask&16)!=0 ? interval-bonus : 0;
            assertEquals((phase==1?6000:1200)-Integer.bitCount(mask)*bonus-extra,real);
        }
    }

    @Test void firstPhaseLastKillAlwaysEndsRest() {
        for (int left=1080;left>0;--left) {
            assertEquals(left,TrialWaves.saved(1,left,5));
            assertEquals(0,TrialWaves.saved(1,left,4));
        }
        assertEquals(0,TrialWaves.saved(1,1081,5));
        assertEquals(0,TrialWaves.saved(1,0,5));
    }

    @Test void clearThresholdIsInclusiveWithoutAdvancingAnotherWave() {
        for (int phase:new int[]{1,2}) for (int w=1;w<=5;w++) {
            if (phase==1 && w==5) continue;
            int start=(6-w)*TrialWaves.period(phase);
            int last=start-TrialWaves.fastWindow(phase);
            int saved=TrialWaves.saved(phase,last,w);
            assertEquals(phase==1?360:40,saved);
            assertEquals(w,TrialWaves.current(phase,last-saved));
            assertEquals(phase==1?180:20,TrialWaves.untilNext(phase,last-saved));
            assertEquals(0,TrialWaves.saved(phase,last-1,w));
            assertEquals(0,TrialWaves.saved(phase,start,w-1));
            assertEquals(0,TrialWaves.saved(phase,start+1,w));
            assertEquals(0,TrialWaves.saved(phase,0,w));
        }
    }

    @Test void eachLaterWaveIsStronger() {
        int last=0;
        for (int phase:new int[]{1,2}) for(int wave=1;wave<=5;wave++) {
            int rank=TrialWaves.rank(phase,wave);
            assertTrue(TrialWaves.health(rank)>TrialWaves.health(last));
            assertTrue(TrialWaves.damage(rank)>TrialWaves.damage(last));
            assertTrue(TrialWaves.speed(rank)>TrialWaves.speed(last));
            assertTrue(TrialWaves.size(wave)>=2 && TrialWaves.size(wave)<=4);
            last=rank;
        }
    }
}
