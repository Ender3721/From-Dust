package dev.ender3721.mcmod.client;

import dev.ender3721.mcmod.AbilityCost;
import dev.ender3721.mcmod.Talents;
import dev.ender3721.mcmod.Economy;
import dev.ender3721.mcmod.Gear;
import net.minecraft.network.chat.Component;
import dev.ender3721.mcmod.Progress;
import dev.ender3721.mcmod.TrialWaves;
import dev.ender3721.mcmod.Workshop;
import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

final class Ui {
    static final int INK = 0xFF10191E, PANEL = 0xFF18272D, DEEP = 0xFF0C151A, EDGE = 0xFF395058;
    static final int PAPER = 0xFFF7F1DF, MUTED = 0xFFB0C4C5, GREEN = 0xFF65E2BF, GOLD = 0xFFFFC361;
    static final int COPPER = 0xFFB17B45, RED = 0xFFFF9886, FAINT = 0xFF7D989F, TEAL = 0xFF244B47;
    private static final Map<ItemLike, ItemStack> ICONS = new HashMap<>();
    private static final String[] SUFFIX = {"", "k", "M", "B", "T", "Q"};

    static Font font() { return Minecraft.getInstance().font; }
    static String tr(String key, Object... args) { return I18n.get("mcmod." + key, args); }
    static String stage(int n) { return tr("stage." + n); }
    static String trialTime(Progress data) {
        int t=(data.restTicks()+19)/20;
        return (data.phase()==1?"I":"II")+"  "+(t>0?(t/60)+":"+(t%60<10?"0":"")+(t%60):tr("trial.awake"));
    }
    static int nextSeconds(Progress p) {
        return (TrialWaves.untilNext(p.phase(),p.restTicks())+19)/20;
    }
    static String nextWave(Progress p) {
        int wave=TrialWaves.current(p.phase(),p.restTicks());
        if (TrialWaves.wakeOnClear(p.phase(),wave)) return tr("trial.wave.final");
        return wave==TrialWaves.COUNT ? tr("trial.waking",nextSeconds(p))
                : tr("trial.next",wave+1,nextSeconds(p));
    }
    static String panelKey() { return FromDustClient.PANEL.getTranslatedKeyMessage().getString(); }
    static String blinkKey() { return FromDustClient.BLINK.getTranslatedKeyMessage().getString(); }
    static String gateText(Progress data) { return tr("gate." + dev.ender3721.mcmod.Deed.gate(data).id()); }
    static String blinkLabel(Progress data) {
        if (data.level(Economy.Skill.STRIDE) < 2) return tr("blink.lock");
        if (!data.learned(Talents.BLINK)) return tr("talent.visit", abilityKey());
        if (data.blink() > 0) return tr("blink.wait", TimingPanel.seconds(data.blink()));
        return tr("blink.ready", blinkKey(), Economy.blinkRange(data.level(Economy.Skill.STRIDE)));
    }
    static String boostKey() { return FromDustClient.BURST.getTranslatedKeyMessage().getString(); }
    static String material(Economy.Material material) {
        return switch (material) {
            case LOG -> tr("logs");
            case STONE -> tr("stone");
            case COAL -> tr("coal");
            default -> Workshop.sample(material).getDescription().getString();
        };
    }

    static String number(BigInteger amount) {
        return amount.bitLength()>63 ? "+∞" : magnitude(amount);
    }

    // The caller supplies the sign (for example a translated "+%s" label).
    static String magnitude(BigInteger amount) {
        if (amount.bitLength()>63) return "∞";
        return amount.bitLength() < 60 ? number(amount.longValue()) : PackScreen.abbreviate(amount);
    }

    static String number(long x) {
        if (x < 10_000) return Long.toString(x);
        long factor = 1;
        int index = 0;
        while (x / factor >= 1000 && index < SUFFIX.length - 1) {
            factor *= 1000;
            index++;
        }
        long whole = x / factor;
        long decimal = x % factor / (factor / 10);
        return whole + (decimal > 0 && whole < 100 ? "." + decimal : "") + SUFFIX[index];
    }

    static String abilityKey() { return FromDustClient.TALENT.getTranslatedKeyMessage().getString(); }

    // The production counter is a rolling ten-second sum. Do the subtraction
    // before rounding so small losses cannot show up as a positive income.
    private static final BigInteger MAX_TENTHS=BigInteger.valueOf(Long.MAX_VALUE).multiply(BigInteger.TEN);
    static String rate(BigInteger total) {
        if (total.signum()<0) return "−" + rate(total.negate());
        if (total.compareTo(MAX_TENTHS)>0) return "∞";
        if (total.bitLength()>63) return magnitude(total.divide(BigInteger.TEN));
        long small=total.longValue();
        return small%10==0 || small>99_999 ? number(small/10) : (small/10)+"."+small%10;
    }
    static String grossRate(BigInteger total) { return total.compareTo(MAX_TENTHS)>0 ? "+∞" : rate(total); }
    static String rate(Progress p) { return rate(p.recentExact()); }
    static String signedRate(BigInteger total) { return (total.signum()>0?"+":"") + rate(total); }

    static String fee(int id) {
        if (id == Talents.TEMPER) return tr("talent.permanent");
        if (id == Talents.FOOD) return tr("talent.per_recipe");
        var quote = AbilityCost.of(id);
        return tr(quote.perSecond() > 0 ? "talent.per_sec" : "talent.per_use", quote.start());
    }

    static String boostLabel(Progress p) {
        if (!p.learned(Talents.BURST)) return tr("talent.visit", abilityKey());
        if (p.stage() == Economy.MAX_STAGE && p.boost() > 1) return tr("boost.permanent");
        if (p.stage() < Economy.BOOST_STAGE) return tr("requires", stage(Economy.BOOST_STAGE));
        if (p.timer() == 0) return tr("boost.ready", boostKey());
        if (p.boost() == 4) return tr("boost.on", (p.timer() - Economy.RECHARGE_TICKS + Economy.BOOST_TICKS + 19) / 20);
        return tr("boost.wait", (p.timer() + 19) / 20);
    }

    static void rect(GuiGraphics gui, int x, int y, int w, int h, int color) {
        if (w > 0 && h > 0) gui.fill(x, y, x + w, y + h, color);
    }

    static void label(GuiGraphics gui, String text, int x, int y, int color, int room) {
        if (room <= 0 || text.isEmpty()) return;
        int length = font().width(text);
        if (length <= room) {
            drawLabel(gui, text, x, y, color);
        } else {
            float scale = Math.max(.72F, room / (float) length);
            gui.pose().pushPose();
            gui.pose().translate(x, y + (1 - scale) * 4F, 0);
            gui.pose().scale(scale, scale, 1);
            drawLabel(gui, font().plainSubstrByWidth(text, (int) Math.ceil(room / scale)), 0, 0, color);
            gui.pose().popPose();
        }
    }

    private static void drawLabel(GuiGraphics gui, String text, int x, int y, int color) {
        // Apply the same RGB tier colors as the item names, after truncating the unstyled label.
        if (text.contains(" I")) {
            String prefix = tr("gear.name.ingot") + " ";
            int at = text.indexOf(prefix + "I");
            if (at >= 0) {
                int start = at + prefix.length();
                int end = start + 1;
                while (end < text.length() && end - start < 3 && text.charAt(end) == 'I') ++end;
                int tint = Gear.color(end - start);
                var label = Component.literal(text.substring(0, start))
                        .append(Component.literal(text.substring(start, end)).withStyle(s -> s.withColor(tint)))
                        .append(text.substring(end));
                gui.drawString(font(), label, x, y, color, false);
                return;
            }
        }
        gui.drawString(font(), text, x, y, color, false);
    }

    static void right(GuiGraphics gui, String text, int x, int y, int color, int room) {
        label(gui, text, x - Math.min(font().width(text), room), y, color, room);
    }

    static void center(GuiGraphics gui, String text, int x, int y, int color, int room) {
        label(gui, text, x - Math.min(font().width(text), room) / 2, y, color, room);
    }

    static void icon(GuiGraphics gui, ItemLike item, int x, int y) {
        gui.renderItem(ICONS.computeIfAbsent(item, key -> new ItemStack(key)), x, y);
    }

    static void spark(GuiGraphics gui, int x, int y) {
        rect(gui, x + 4, y, 2, 11, COPPER);
        rect(gui, x, y + 4, 10, 3, COPPER);
        rect(gui, x + 2, y + 2, 6, 6, GOLD);
        rect(gui, x + 4, y, 2, 9, GOLD);
        rect(gui, x, y + 4, 10, 2, GOLD);
        rect(gui, x + 3, y + 3, 3, 3, 0xFFFFF1B8);
        rect(gui, x + 9, y, 2, 2, 0xFFFFF1B8);
    }

    static void progress(GuiGraphics gui, int x, int y, int w, int h, double amount, int color) {
        rect(gui, x, y, w, h, DEEP);
        int used = (int) Math.round(w * Math.clamp(amount, 0.0, 1.0));
        rect(gui, x, y, used, h, color);
        if (used > 0 && used < w) rect(gui, x + used - 1, y, 1, h, PAPER);
    }

    private Ui() {}
}
