package dev.ender3721.mcmod;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class DomainEntryTest {
    @Test void radiusExpandsForTwoSecondsAndClosesQuickly() {
        var sweep = new DomainEntry(1234,true);
        assertEquals(0,sweep.radius(-1));
        for (int i=1;i<=40;i++) assertTrue(sweep.radius(i)>sweep.radius(i-1));
        assertEquals(16,sweep.radius(40));
        for (int i=41;i<=47;i++) assertTrue(sweep.radius(i)<sweep.radius(i-1));
        assertEquals(0,sweep.radius(47));
        assertEquals(0,sweep.radius(48));
    }
}
