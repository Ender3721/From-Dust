package dev.ender3721.mcmod.client;

import static dev.ender3721.mcmod.client.Ui.*;

import dev.ender3721.mcmod.*;
import com.mojang.math.Axis;
import net.minecraft.client.DeltaTracker;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;

final class WorkshopHud {
    private static int lastPlayerId = Integer.MIN_VALUE;
    private static java.math.BigInteger previous=java.math.BigInteger.ZERO, gain=previous;
    private static int gainTick, resultUntil;
    private static boolean trial;
    private static int scanTick = -1;
    private static java.util.List<Hunter> pursuers = java.util.List.of();

    static void render(GuiGraphics gui, DeltaTracker time) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (FromDustClient.hidden || mc.options.hideGui || mc.screen != null || player == null
                || mc.level == null || !Gathering.benefits(player) || mc.getDebugOverlay().showDebugScreen()) return;
        Progress data = Progress.of(player);
        if (data.showingStrike() && mc.level.dimension()==Level.END) return;
        if (player.getId() != lastPlayerId) {
            lastPlayerId = player.getId();
            previous = data.balance();
            gain = java.math.BigInteger.ZERO;
            gainTick = -100;
            resultUntil = 0;
            trial = false;
            scanTick = -1;
            pursuers = java.util.List.of();
        }
        // Keep the result title readable and avoid showing the restored
        // permanent wallet as a giant one-off production bonus.
        if (trial && !data.inTrial()) {
            resultUntil=player.tickCount+84;
            gainTick=-100;
            previous=data.balance();
        }
        trial=data.inTrial();
        if (!trial && player.tickCount<resultUntil) {
            previous=data.balance();
            return;
        }
        if (data.balance().compareTo(previous)>0) {
            gain = data.balance().subtract(previous);
            gainTick = player.tickCount;
        }
        previous = data.balance();
        boolean boss = mc.level.dimension() == Level.END || mc.level.dimension()==Domain.KEY || mc.gui.getBossOverlay().shouldDarkenScreen();
        int x = 7, y = boss && gui.guiWidth() < 532 ? 25 : 7;
        int w = Math.min(151, gui.guiWidth() / 2 - 12);
        if (data.inTrial()) {
            int tint=data.restTicks()>0?0xFFD9A6FF:RED;
            boolean asleep=data.restTicks()>0;
            int trialHeight=asleep?78:65;
            rect(gui,x,y,w,trialHeight,0xDA0D1924);
            rect(gui,x,y,2,trialHeight,tint);
            label(gui,trialTime(data),x+7,y+6,tint,67);
            right(gui,tr("trial.tier",data.stage()),x+w-6,y+6,PAPER,w-77);
            progress(gui,x+7,y+20,w-14,2,data.restTicks()/(double)TrialWaves.duration(data.phase()),tint);
            spark(gui,x+7,y+26);
            label(gui,number(data.balance()),x+22,y+27,GOLD,54);
            right(gui,"+"+rate(data.forecastExact())+"/s",x+w-6,y+27,GREEN,w-84);
            if (asleep) {
                int wave=TrialWaves.current(data.phase(),data.restTicks());
                label(gui,nextWave(data),x+7,y+40,nextSeconds(data)<=3?RED:GOLD,w-14);
                String state=wave==0?tr("trial.safe"):tr("trial.progress",wave,data.echoes());
                label(gui,state,x+7,y+53,data.echoes()>0?RED:GREEN,w-14);
                label(gui,tr("trial.path",panelKey()),x+7,y+66,PAPER,w-14);
            } else {
                label(gui,tr("trial.spell_warning"),x+7,y+40,GOLD,w-14);
                label(gui,tr("trial.attack",panelKey()),x+7,y+53,PAPER,w-14);
            }
            if (player.level().getEntity(data.bossId()) instanceof FinalBoss core && core.isAlive() && core.spell()!=0) {
                int cx=gui.guiWidth()/2, cy=gui.guiHeight()/2+18;
                boolean danger=core.threatened(player);
                int tintCast=danger?(core.spell()==FinalBoss.PULSE?GOLD:RED):GREEN;
                int tenth=(core.count()+1)/2;
                String text=tr(danger?"trial.evade."+core.spell():"trial.clear")+"  "+tenth/10+"."+tenth%10+"s";
                int cw=Math.min(gui.guiWidth()-16,Math.max(116,font().width(text)+14));
                rect(gui,cx-cw/2,cy,cw,19,danger?0xDF390E25:0xDB0B211D);
                center(gui,text,cx,cy+3,tintCast,cw-6);
                progress(gui,cx-cw/2+4,cy+15,cw-8,2,core.count()/(double)core.windup(),tintCast);
            }
            return;
        }
        boolean boostBar = data.stage() >= Tempering.UNLOCK;
        int upkeep = data.upkeep();
        boolean creative = player.isCreative();
        boolean incoming = !creative && data.threat()>0 && data.pursuing()==0 && data.nextHunt()<=200
                && mc.level.getDifficulty()!=net.minecraft.world.Difficulty.PEACEFUL;
        boolean mobility = data.learned(Talents.BLINK) || !creative && data.threat() > 0;
        boolean area = !creative && data.stage() >= Economy.AREA_STAGE;
        boolean abilities = data.stage() >= Tempering.UNLOCK;
        boolean plot = data.domainSlot() >= 0 && player.level().dimension() == Domain.KEY;
        int height = 38 + (upkeep>0 ? 13 : 0) + (plot ? 13 : 0) + (abilities ? 13 : 0) + (area ? 13 : 0) + (boostBar ? 13 : 0) + (mobility ? 13 : 0);
        rect(gui, x + 1, y + 2, w, height, 0x50000000);
        rect(gui, x, y, w, height, 0xDB0D1A20);
        rect(gui, x, y, 2, height, data.boost() == 4 ? GREEN : GOLD);
        spark(gui, x + 7, y + 5);
        label(gui, number(data.balance()), x + 22, y + 6, GOLD, 36);
        int age = player.tickCount - gainTick;
        if (gain.signum()>0 && age >= 0 && age < 18) {
            label(gui, (gain.bitLength()>63?"":"+") + number(gain), x + 58, y + 6 - age / 5, GREEN, 34);
        }
        String key = panelKey();
        String info = stage(data.stage()) + "  [" + key + "]";
        right(gui, info, x + w - 6, y + 6, PAPER, w - 98);

        var price = data.price(Economy.Skill.ARM);
        boolean ready = Workshop.affordable(player, price);
        double ratio = price == null ? 1 : (double) data.dust() / price.dust();
        if (price != null) for (var part : price.parts()) {
            ratio = Math.min(ratio, Workshop.count(player, part.material()) / (double) part.count());
        }
        progress(gui, x + 7, y + 19, w - 14, 3, ratio, ready ? GREEN : GOLD);
        label(gui, hint(player, data, price, ready), x + 7, y + 25, ready ? GREEN : PAPER, w - 14);
        if (boostBar) {
            String rate = "+" + Ui.rate(data.forecastExact()) + "/s";
            right(gui, rate, x + w - 6, y + 38, MUTED, 43);
            String infoLine=data.learned(Talents.BURST) ? boostLabel(data) : tr("talent.hud_buy",abilityKey());
            label(gui, infoLine, x + 7, y + 38, data.boost() == 4 ? GREEN : MUTED, w - 57);
        }

        if (abilities) {
            int rowY = y + 38 + (boostBar ? 13 : 0);
            String shortcut = FromDustClient.WHEEL.getTranslatedKeyMessage().getString();
            if (upkeep > 0) {
                var net=data.netExact();
                label(gui,tr("talent.hud_cost",upkeep),x+7,rowY,data.dust()<upkeep?RED:GOLD,w-79);
                right(gui,tr("talent.hud_net",signedRate(net)),x+w-6,rowY,net.signum()<0?RED:GREEN,67);
                rowY+=13;
            }
            boolean wings = !creative && data.learned(Talents.FLIGHT);
            label(gui, data.learned(Talents.TEMPER) ? tr("talent.hud", shortcut, number(data.tempered()))
                            : tr("talent.hud_wheel",shortcut),
                    x + 7, rowY, data.tempered().signum() > 0 ? GOLD : MUTED, wings ? w-72 : w-14);
            if (wings) {
                boolean air = data.flightTicks() > 0;
                int ticks = air ? data.flightTicks() : data.flightCooldown();
                String flightKey = FromDustClient.FLIGHT.getTranslatedKeyMessage().getString();
                String note = ticks == 0 ? tr("talent.flykey", flightKey) :
                        tr(air ? "talent.air" : "talent.wait", (ticks+19)/20);
                right(gui, note, x+w-6, rowY, air && ticks <= 60 ? RED : air || ticks==0 ? GREEN : MUTED, 56);
            }
        }
        int bottom = y + height - (plot ? 13 : 0);
        if (plot && player.isHolding(SummoningCore.CORE.get().asItem())) {
            label(gui,tr("trial.coords",data.domainSlot()+1),x+7,bottom,GOLD,w-14);
        } else if (plot && mc.hitResult instanceof BlockHitResult hit
                && player.level().getBlockState(hit.getBlockPos()).is(SummoningCore.CORE.get())) {
            label(gui,tr("trial.prompt"),x+7,bottom,0xFFECCAFF,w-14);
        } else if (plot) {
            label(gui,tr("domain.hud",data.domainSlot()+1),x+7,bottom,GREEN,w-78);
            right(gui,tr(player.isHolding(Relics.DOMAIN.get()) ? "domain.exit" : "domain.exit.text"),x+w-6,bottom,MUTED,67);
        }
        if (area) {
            int shape=player.isShiftKeyDown()?0:data.miningMode(player);
            String areaKey = FromDustClient.AREA.getTranslatedKeyMessage().getString();
            label(gui,tr(switch (shape) {
                case 1 -> "hud.wide";
                case 2 -> "hud.large";
                case 3 -> "hud.vein";
                default -> "hud.single";
            },areaKey),x+7,bottom-13,shape>0?GOLD:MUTED,w-14);
        }
        if (mobility) {
            int lineY = bottom - 13 - (area ? 13 : 0);
            if (incoming) label(gui, tr("hud.call", (data.nextHunt()+19)/20), x+7, lineY, RED, w-14);
            else {
                if (data.learned(Talents.BLINK))
                    label(gui, blinkLabel(data), x+7, lineY, data.ready(Talents.BLINK)?GREEN:MUTED, w-55);
                else {
                    String detail = data.night() && data.fireproof() ? tr("talent.1")+" · "+tr("talent.2") :
                        data.night() ? tr("talent.1") : data.fireproof() ? tr("talent.2") :
                        data.pursuing()>0 ? tr("hud.pursuers",data.pursuing()) :
                        mc.level.getDifficulty()==net.minecraft.world.Difficulty.PEACEFUL ? tr("hud.peace") :
                        tr("hud.next_hunt", (data.nextHunt()+19)/20);
                    label(gui,detail,x+7,lineY,data.night() || data.fireproof() ? GREEN:MUTED,w-55);
                }
                right(gui, creative ? tr("hud.creative") : tr("threat", data.threat()), x+w-6, lineY, creative ? GREEN : RED, 49);
            }
        }
        if (player.isHolding(Relics.COMPASS.get())) navigation(gui, player, data, y);
        if (!creative) trackHunters(gui,player,y);
        if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity enemy
                && enemy instanceof net.minecraft.world.entity.monster.Enemy) {
            int top = y + height + 3;
            rect(gui, x, top, w, 28, 0xE310191E);
            label(gui, enemy.getDisplayName().getString(), x+7, top+6, RED, w-60);
            right(gui, (int)Math.ceil(enemy.getHealth()) + "/" + (int)enemy.getMaxHealth(), x+w-6, top+6, PAPER, 48);
            progress(gui, x+7, top+19, w-14, 3, enemy.getHealth()/enemy.getMaxHealth(), RED);
        } else if (mc.hitResult instanceof BlockHitResult target && mc.level.getBlockEntity(target.getBlockPos()) instanceof MillEntity mill) {
            machine(gui, mill, x, y + height + 3, w);
        } else if (!creative) {
            int cut = data.scraped();
            int step = Economy.scrapeSize(data.stage());
            if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                var pos = hit.getBlockPos();
                var block = mc.level.getBlockState(pos);
                int actual = Cuts.depth(mc.level,pos,block);
                if (block.is(net.minecraft.world.level.block.Blocks.SNOW)) cut = 0;
                else if (actual > 0 || !data.digging(pos)) cut = actual;
                if (cut > 0 && Mining.gate(block) <= data.stage()) step = Mining.step(player,pos,block);
            }
            if (cut > 0) {
                int v = y + height + 3;
                rect(gui, x, v, w, 26, 0xE310191E);
                int wide = (w - 62) / 16;
                for (int i = 0; i < Economy.FRAGMENTS; i++) {
                    int row = i / 16, col = i % 16;
                    rect(gui, x + 7 + col * wide, v + 4 + row * 5, wide - 1, 4,
                            i < cut ? (row % 2 == 0 ? GOLD : 0xFFE69850) : EDGE);
                }
                right(gui, cut + " / 64", x + w - 7, v + 4, PAPER, 48);
                right(gui, step >= 64 ? tr("hud.whole") : tr("hud.size", Economy.FRAGMENTS / step), x + w - 7, v + 15, GREEN, 49);
            }
        }
    }

    private static void trackHunters(GuiGraphics g, Player player, int y) {
        if (scanTick < 0 || player.tickCount - scanTick >= 5 || player.tickCount < scanTick) {
            pursuers = player.level().getEntitiesOfClass(Hunter.class,player.getBoundingBox().inflate(80),
                    h -> h.isAlive() && h.pursuing(player));
            scanTick = player.tickCount;
        }
        Hunter nearest = null;
        float distance = Float.MAX_VALUE;
        int count = 0;
        boolean danger = false;
        for (var h : pursuers) {
            if (!h.isAlive() || h.level() != player.level()) continue;
            ++count;
            danger |= h.charging();
            if (h.distanceTo(player) < distance) {
                distance = h.distanceTo(player);
                nearest = h;
            }
        }
        if (nearest == null) return;
        int w = Math.min(158, g.guiWidth() / 2 - 12);
        int x = g.guiWidth()-w-7;
        y = navigationTop(player,y) + (player.isHolding(Relics.COMPASS.get()) ? navigationHeight(player,Progress.of(player))+3 : 0);
        int color = danger ? 0xFFFF97FF : RED;
        rect(g,x,y,w,31,0xED251820);
        rect(g,x+w-2,y,2,31,color);
        double dx=nearest.getX()-player.getX(),dz=nearest.getZ()-player.getZ();
        float angle=Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-dx,dz))-player.getYRot());
        arrow(g,x+16,y+16,angle,color);
        label(g,tr("pursuit.track",count,(int)Math.ceil(distance)),x+30,y+4,color,w-34);
        int direction = Math.floorMod((int)Math.floor((angle+22.5F)/45),8);
        label(g,tr(danger ? "pursuit.evade" : "pursuit.dir."+direction),x+30,y+17,PAPER,w-34);
    }

    private static int navigationTop(Player player,int y) {
        var toasts=Minecraft.getInstance().getToasts();
        if (toasts.getToast(AdvancementToast.class,Toast.NO_TOKEN)!=null
                || toasts.getToast(RecipeToast.class,Toast.NO_TOKEN)!=null) return 70;
        return player.getActiveEffects().isEmpty() ? y : 58;
    }

    private static void arrow(GuiGraphics g,int x,int y,float yaw,int color) {
        g.pose().pushPose();
        g.pose().translate(x,y,0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(yaw));
        for(int i=0;i<9;i++){
            int span=(i*2+1)/3;
            rect(g,-span,-10+i,span*2+1,1,color);
        }
        rect(g,-1,-1,3,9,color);
        g.pose().popPose();
    }

    private static int navigationHeight(Player player, Progress p) {
        if (!CompassScreen.tracking(player,p) || !Compass.knowsHeight(p)) return 35;
        return p.portal()!=null && p.portal().kind()==PortalSite.Kind.FRAME && p.portal().chest()!=null ? 62 : 49;
    }

    private static String coordinates(net.minecraft.core.BlockPos pos) {
        return "X " + pos.getX() + "  Y " + pos.getY() + "  Z " + pos.getZ();
    }

    private static void navigation(GuiGraphics g, Player player, Progress p, int y) {
        int width = Math.min(162, g.guiWidth() / 2 - 12);
        int x = g.guiWidth() - width - 7;
        y=navigationTop(player,y);
        var goal = p.destination();
        boolean active = CompassScreen.tracking(player,p);
        int height = navigationHeight(player,p);
        rect(g, x, y, width, height, 0xE710191E);
        rect(g, x+width-2, y, 2, height, GREEN);
        if (!active) {
            icon(g, Relics.COMPASS.get(), x+6, y+9);
            label(g, tr("compass.tip"), x+28, y+7, GREEN, width-35);
            label(g, tr("compass.tip2"), x+28, y+20, PAPER, width-35);
            return;
        }
        boolean precise = Compass.knowsHeight(p);
        int meters = CompassScreen.distance(player,p);
        int horizontal = (int)Math.round(CompassScreen.horizontal(player,p));
        int dy = goal.getY() - player.getBlockY();
        boolean vertical = precise && horizontal <= 1 && Math.abs(dy) > 1;
        int color = meters < 12 && precise ? GOLD : GREEN;
        if (precise && horizontal <= 1 && !vertical) {
            rect(g,x+12,y+11,12,12,color);
            rect(g,x+14,y+13,8,8,INK);
            rect(g,x+17,y+16,2,2,color);
        } else {
            arrow(g, x+18, y+17, vertical ? dy < 0 ? 180 : 0 : CompassScreen.bearing(player,p), color);
        }
        String distance = precise ? meters+" m" : tr("nav.horizontal",meters);
        String target = Compass.targetLabel(p).getString();
        label(g, target+"  "+distance, x+34, y+7, color, width-40);
        String coord = precise ? coordinates(goal) : "X " + goal.getX() + "   Z " + goal.getZ();
        label(g, coord, x+34, y+20, PAPER, width-40);
        if (!precise) return;
        rect(g, x+7, y+32, width-15, 1, EDGE);
        String elevation = Math.abs(dy) <= 1 ? tr("nav.level")
                : tr(dy>0 ? "nav.up" : "nav.down", Math.abs(dy));
        label(g, elevation, x+7, y+36, Math.abs(dy)>1 ? GOLD : GREEN, width/2-10);
        right(g, tr("nav.horizontal",horizontal), x+width-7, y+36, MUTED, width/2-10);
        if (height==62) {
            label(g, tr("nav.chest")+"   "+coordinates(p.portal().chest()), x+7, y+49, PAPER, width-15);
        }
    }

    private static String hint(Player player, Progress p, Economy.Price price, boolean ready) {
        if (price == null) return tr("hud.complete", number(p.output()));
        if (ready) return tr("hud.ready", panelKey(), stage(p.stage() + 1));
        if (Deed.gate(p) != null) return gateText(p);
        for (var part : price.parts()) {
            int owned = Workshop.count(player, part.material());
            if (owned < part.count()) return tr("hud.need", material(part.material()), owned, part.count());
        }
        if (player.isCreative() && p.stage()<2) return tr("hud.bottles");
        return tr(p.stage() < 2 ? "hud.scrape" : "hud.next", number(price.dust() - p.dust()));
    }

    private static void machine(GuiGraphics gui, MillEntity mill, int x, int y, int w) {
        rect(gui, x, y, w, 42, 0xED0D1A20);
        rect(gui, x, y, 2, 42, 0xFF000000 | mill.line.color);
        icon(gui, Workshop.product(mill.line), x + 5, y + 3);
        String status = mill.paused() ? "paused" : mill.full() ? "grinding" : mill.mode().key;
        label(gui, tr("short." + mill.line.id) + " · " + tr("status." + status), x + 25, y + 6, mill.running() ? GREEN : RED, w - 77);
        right(gui, mill.stored() + "/" + Economy.STORAGE, x + w - 5, y + 6, PAPER, 53);
        var batch = mill.nextBatch();
        String rate = tr("hud.batch", mill.line.seconds, batch.items(), magnitude(Progress.of(Minecraft.getInstance().player).afterBonus(batch.dust())));
        if (mill.productionBonus()>0) rate += "  (+" + mill.productionBonus() + "%)";
        label(gui, rate, x + 7, y + 19, GOLD, w - 13);
        label(gui, tr("hud.collect", FromDustClient.MILL.getTranslatedKeyMessage().getString()), x + 7, y + 31, MUTED, w - 13);
    }

    private WorkshopHud() {}
}
