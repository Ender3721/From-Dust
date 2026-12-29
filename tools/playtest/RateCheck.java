package dev.ender3721.mcmod.client;

import dev.ender3721.mcmod.Progress;
import java.math.BigInteger;

/** Client-only formatter tests. Ledger values are in dust, rates are in tenths. */
public final class RateCheck {
    public static boolean boundaries() {
        var max=BigInteger.valueOf(Long.MAX_VALUE);
        var limit=max.multiply(BigInteger.TEN);
        var above=limit.add(BigInteger.ONE);
        return !Ui.number(max).contains("∞") && Ui.number(max.add(BigInteger.ONE)).equals("+∞")
                && !Ui.rate(max.add(BigInteger.ONE)).contains("∞")
                && !Ui.grossRate(limit).contains("∞") && Ui.grossRate(above).equals("+∞")
                && Ui.signedRate(above).equals("+∞") && Ui.rate(above).equals("∞")
                && !Ui.signedRate(Progress.netOf(above,1)).contains("∞")
                && Ui.signedRate(Progress.netOf(above.shiftLeft(1),2400)).equals("+∞")
                && Ui.signedRate(Progress.netOf(BigInteger.valueOf(239),24)).equals("−0.1")
                && Ui.signedRate(BigInteger.ZERO).equals("0")
                && Ui.signedRate(BigInteger.ONE).equals("+0.1");
    }
    private RateCheck() {}
}
