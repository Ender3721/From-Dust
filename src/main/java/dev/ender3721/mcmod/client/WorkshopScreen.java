package dev.ender3721.mcmod.client;

import static dev.ender3721.mcmod.Economy.*;
import static dev.ender3721.mcmod.client.Ui.*;

import dev.ender3721.mcmod.*;
import java.math.BigInteger;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

public final class WorkshopScreen extends Screen {
    private static final int HEIGHT = 222;
    private static final Item[] SKILL_ICONS = { Items.STONE_PICKAXE, Items.GLOWSTONE_DUST, Items.COMPARATOR, Items.NETHER_STAR };
    private static final Item[] GUIDE_ICONS = { Items.GRASS_BLOCK, Items.CHEST, Items.BLAZE_POWDER, Items.WRITABLE_BOOK,
            Items.DIAMOND_PICKAXE, Gear.item(Gear.Kind.CHESTPLATE,2), Backpacks.ADVANCED.get(), Relics.DOMAIN.get(), Relics.SEAL.get(), SummoningCore.CORE.get().asItem() };
    private static final Item[] HEADS = { Items.FLINT, Items.WOODEN_AXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE,
            Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE, Items.END_CRYSTAL, Items.NETHER_STAR };
    private static final Line[] LINES = Line.values();
    private static final Skill[] SKILLS = Skill.values();
    private static final Forge[] FORGE = Forge.values();
    private static final Item[] BATTLE = { Items.IRON_SWORD, Items.SHIELD, Items.FEATHER, Items.ENDER_PEARL, Items.OMINOUS_BOTTLE };
    private static final Item[] STORY = { Items.FLINT_AND_STEEL, Items.BLAZE_ROD, Items.ENDER_EYE, Items.DRAGON_EGG, Items.KNOWLEDGE_BOOK };
    private static final Deed[] MILESTONES = { Deed.COMPASS, Deed.FORTRESS, Deed.STRONGHOLD, Deed.DRAGON };
    private static final Deed[] DEEDS = Deed.values();
    private static final int GROW = 0, FACTORY = 1, FORGE_TAB = 2, COMBAT = 3, STORY_TAB = 4, GUIDE = 5, TALENTS = 6;

    private int x, y, w, left, body, rx, rw;
    private int tab;
    private final int[] selection = new int[7];
    private final TalentPanel talents = new TalentPanel(this);
    private Button action;
    private int entryPhase;
    private boolean beganResting;
    String tooltip;
    private ItemStack gearTip;
    private String notice;
    private int noticeTicks;
    void clearNotice() { noticeTicks=0; }
    private int lastReceipt;

    public WorkshopScreen() { this(false); }

    static WorkshopScreen ability(int id) {
        var screen = new WorkshopScreen(true);
        screen.selection[TALENTS] = id;
        return screen;
    }

    WorkshopScreen(boolean abilities) {
        super(Component.translatable("mcmod.title"));
        tab = abilities ? TALENTS : GROW;
    }

    Progress data() { return Progress.of(minecraft.player); }
    int selected() { return selection[tab]; }
    private Line line() { return LINES[selection[1]]; }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        w = Math.min(382, width - 12);
        x = (width - w) / 2;
        y = (height - HEIGHT) / 2;
        left = Math.clamp(w * 35 / 100, 112, 135);
        body = y + 54;
        rx = x + left + 14;
        rw = w - left - 22;
        entryPhase=data().phase();
        beganResting=data().restTicks()>0;
        lastReceipt = data().receipt();
        button(x + w - 24, y + 6, 17, 17, tr("close"), this::onClose, (g, b, hover) -> {
            if (hover) rect(g, b.getX(), b.getY(), 17, 17, 0xFF793E37);
            center(g, "×", b.getX() + 8, b.getY() + 4, hover ? PAPER : MUTED, 15);
        });
        int tabWidth = (w - 14) / selection.length;
        for (int i = 0; i < selection.length; i++) {
            int t = i;
            button(x + 7 + i * tabWidth, y + 29, tabWidth, 20, tr("tab." + i), () -> chooseTab(t), (g, b, hover) -> {
                boolean active = tab == t;
                if (active || hover) rect(g, b.getX(), b.getY(), b.getWidth(), 20, active ? TEAL : PANEL);
                center(g, tr("tab." + t), b.getX() + b.getWidth() / 2, b.getY() + 5,
                        active ? GREEN : hover ? PAPER : MUTED, b.getWidth() - 4);
                if (active) rect(g, b.getX(), b.getY() + 18, b.getWidth(), 2, GREEN);
                if (t == COMBAT && data().pursuing() > 0) rect(g, b.getX() + 3, b.getY() + 4, 4, 4, RED);
            });
        }
        if (tab == 1) createGrid();
        else createRows();
        action = null;
        if (tab == TALENTS) talents.init(rx, body, rw);
        else if (tab != GUIDE && tab != STORY_TAB) {
            action = button(rx + 7, body + 114, rw - 14, 23, actionText(), this::submit, (g, b, hover) -> {
                int color = !b.active ? EDGE : hover ? 0xFF97FADD : GREEN;
                rect(g, b.getX(), b.getY(), b.getWidth(), b.getHeight(), color);
                rect(g, b.getX(), b.getY() + 21, b.getWidth(), 2, b.active ? 0xFF369780 : 0xFF2A414B);
                center(g, actionText(), b.getX() + b.getWidth()/2, b.getY() + 6,
                        b.active ? INK : MUTED, b.getWidth() - 8);
            });
        }
    }

    private int rows() {
        return switch (tab) {
            case FACTORY -> LINES.length;
            case FORGE_TAB -> FORGE.length;
            case COMBAT, STORY_TAB -> 5;
            case GUIDE -> GUIDE_ICONS.length;
            case TALENTS -> TalentPanel.ICONS.length;
            default -> 4;
        };
    }

    private ItemLike rowIcon(int i) {
        return switch (tab) {
            case COMBAT -> BATTLE[i];
            case FORGE_TAB -> Relics.product(FORGE[i]);
            case STORY_TAB -> i == 0 ? Relics.COMPASS.get() : STORY[i];
            case GUIDE -> GUIDE_ICONS[i];
            case TALENTS -> TalentPanel.ICONS[i];
            default -> SKILL_ICONS[i];
        };
    }

    private String rowTitle(int i) {
        return switch (tab) {
            case COMBAT -> tr("battle." + i);
            case FORGE_TAB -> Relics.product(FORGE[i]).getDescription().getString();
            case STORY_TAB -> tr("story." + i);
            case GUIDE -> tr("guide." + i);
            case TALENTS -> tr("talent." + i);
            default -> tr("skill." + i);
        };
    }

    private Skill skill(int i) { return SKILLS[(tab == COMBAT ? 3 : 0) + i]; }
    private String rowInfo(int i) {
        var p = data();
        if (tab == FORGE_TAB) return tr("forge.qty", FORGE[i].amount, number(FORGE[i].price.dust()));
        if (tab == STORY_TAB) return i == 4 ? tr("deeds", deedCount(), DEEDS.length)
                : p.has(MILESTONES[i]) ? tr("done") : tr("story.sub." + i);
        if (tab == GUIDE) return tr("guide.sub." + i);
        if (tab == COMBAT) {
            if (i == 3) return blinkLabel(p);
            if (i == 4) return p.pursuing() > 0 ? tr("hunt.now") : tr("threat", p.threat());
            var skill = skill(i);
            return tr("stat.level", p.level(skill), skill.max());
        }
        return switch (i) {
            case 0 -> stage(p.stage()) + "   " + p.stage() + "/" + MAX_STAGE;
            case 1 -> tr("per.hand", p.handYield());
            case 2 -> tr("per.line", p.machineYield());
            default -> boostLabel(p);
        };
    }

    private int deedCount() {
        int count = 0;
        for (var deed : DEEDS) if (data().has(deed)) count++;
        return count;
    }

    private boolean ready(int i) {
        if (tab == GROW && i == 3) return canBoost();
        if (tab == COMBAT && i >= 3) return i == 4 && data().pursuing() > 0;
        if (tab == FORGE_TAB) return Workshop.affordable(minecraft.player, FORGE[i].price);
        if (tab == COMBAT || tab == GROW) {
            var skill = skill(i);
            return Workshop.affordable(minecraft.player, data().price(skill));
        }
        return false;
    }

    private void createRows() {
        int count = rows();
        for (int i = 0; i < count; ++i) {
            int k = i;
            int top = 144 * i / count;
            int height = (144 * (i + 1) / count) - top - 2;
            String title = rowTitle(k);
            button(x + 7, body + top, left, height, title, () -> select(k), (g, b, hover) -> {
                boolean active = k == selected();
                int bx = b.getX(), by = b.getY();
                rect(g, bx, by, left, height, active ? TEAL : hover ? 0xFF273C43 : PANEL);
                if (active) rect(g, bx, by, 2, height, GREEN);
                if (tab != TALENTS && tab != GUIDE) icon(g, rowIcon(k), bx + 6, by + height / 2 - 8);
                if (tab == TALENTS || tab == GUIDE) {
                    g.pose().pushPose();
                    g.pose().translate(bx+6,by+1,0);
                    g.pose().scale(.75F,.75F,1);
                    icon(g,rowIcon(k),0,0);
                    g.pose().popPose();
                    if (tab == GUIDE) {
                        label(g,title,bx+22,by+height/2-5,active?GREEN:PAPER,left-29);
                        return;
                    }
                    int color = active ? GREEN : data().eligible(k) ? PAPER : MUTED;
                    label(g, title, bx+22, by+height/2-5, color, left-64);
                    right(g, talents.status(k), bx+left-5, by+height/2-5, talents.tint(k), 36);
                } else {
                    label(g, title, bx + 27, by + height / 2 - 11, active ? GREEN : PAPER, left - 35);
                    label(g, rowInfo(k), bx + 27, by + height / 2 + 1, MUTED, left - 33);
                }
                if (ready(k)) rect(g, bx + left - 8, by + 5, 4, 4, GOLD);
            });
        }
    }

    private void createGrid() {
        int cw = (left - 4) / 3;
        for (int i = 0; i < LINES.length; i++) {
            int k = i;
            Line l = LINES[k];
            button(x + 7 + i % 3 * (cw + 2), body + i / 3 * 36, cw, 34,
                    Machines.block(l).getName().getString(), () -> select(k), (g, b, hover) -> {
                int bx = b.getX(), by = b.getY();
                boolean active = k == selected(), locked = data().stage() < l.price.stage();
                int accent = 0xFF000000 | l.color;
                rect(g, bx, by, cw, 34, active ? TEAL : hover ? 0xFF2A4046 : PANEL);
                if (active) g.renderOutline(bx, by, cw, 34, GREEN);
                icon(g, Workshop.product(l), bx + (cw - 16)/2, by + 3);
                String label = locked ? "Lv." + l.price.stage() : tr("short." + l.id);
                center(g, label, bx + cw / 2, by + 21, locked ? FAINT : accent, cw - 6);
                if (Workshop.affordable(minecraft.player, l.price)) rect(g, bx + cw - 7, by + 4, 3, 3, GOLD);
                if (b.isHovered()) tooltip = Machines.block(l).getName().getString() + "  ·  " + tr("requires", stage(l.price.stage()));
            });
        }
        int bx = x + 7 + 2 * (cw + 2);
        button(bx, body + 108, cw, 34, tr("guide.1"), () -> {
            selection[GUIDE] = 1;
            chooseTab(GUIDE);
        }, (g, b, hover) -> {
            rect(g, b.getX(), b.getY(), cw, 34, hover ? TEAL : DEEP);
            center(g, "?", b.getX() + cw / 2, b.getY() + 12, GREEN, cw - 6);
        });
    }

    void refreshPage() {
        noticeTicks=0;
        rebuildWidgets();
    }

    private void select(int index) {
        if (index == selected()) return;
        selection[tab] = index;
        noticeTicks = 0;
        if (tab == TALENTS) rebuildWidgets();
    }

    private void chooseTab(int target) {
        if (tab != target) {
            talents.closeTiming();
            tab = target;
            if (tab == COMBAT && data().pursuing() > 0) selection[COMBAT] = 4;
            if (tab == STORY_TAB) {
                selection[STORY_TAB] = 4;
                for (int i = 0; i < MILESTONES.length; i++) {
                    if (!data().has(MILESTONES[i])) { selection[STORY_TAB] = i; break; }
                }
            }
            noticeTicks = 0;
            rebuildWidgets();
        }
    }

    private int batches() {
        if (tab != FORGE_TAB || !hasShiftDown()) return 1;
        Forge recipe = FORGE[selected()];
        for (int n = recipe.maxBatches(); n > 1; n--) {
            if (Workshop.affordable(minecraft.player, recipe.cost(n))
                    && Workshop.fits(minecraft.player, new ItemStack(Relics.product(recipe), n * recipe.amount), recipe.cost(n))) return n;
        }
        return 1;
    }

    private Price price() {
        if (tab == FACTORY) return line().price;
        if (tab == FORGE_TAB) return FORGE[selected()].cost(batches());
        if ((tab != GROW && tab != COMBAT) || selected() >= 3) return null;
        Skill skill = skill(selected());
        return data().price(skill);
    }

    private boolean canBoost() {
        return data().ready(Talents.BURST);
    }

    private boolean hasRoom() {
        if (tab == FACTORY) return Workshop.fits(minecraft.player, new ItemStack(Machines.block(line())), line().price);
        if (tab == FORGE_TAB) {
            var bp = FORGE[selected()];
            int count = batches();
            return Workshop.fits(minecraft.player, new ItemStack(Relics.product(bp), bp.amount * count), bp.cost(count));
        }
        return true;
    }

    private boolean available() {
        if (tab == GROW && selected() == 3) return !data().learned(Talents.BURST) || canBoost();
        if (tab == COMBAT && selected() == 3) return data().level(Skill.STRIDE) > 0;
        if (tab == COMBAT && selected() == 4) return false;
        return hasRoom() && Workshop.affordable(minecraft.player, price());
    }

    private String actionText() {
        if (tab == GROW && selected() == 3) {
            if (!data().learned(Talents.BURST)) return tr("talent.preview");
            if (data().running(Talents.BURST)) return tr("talent.disable",tr("talent.8"));
            if (data().cooldown(Talents.BURST)==0 && !canBoost())
                return tr("talent.short",data().useCost(Talents.BURST)-data().dust());
            return boostLabel(data());
        }
        if (tab == COMBAT && selected() == 3) return tr(data().walking() ? "walk.off" : "walk.on");
        if (tab == COMBAT && selected() == 4) return tr("hunt.auto");
        Price cost = price();
        if (cost == null) return tr("maxed");
        if (data().stage() < cost.stage()) return tr("requires", stage(cost.stage()));
        if (tab == GROW && selected() == 0 && Deed.gate(data()) != null) return gateText(data());
        if (!hasRoom()) return tr("full");
        if (!Workshop.affordable(minecraft.player, cost)) return tr("missing");
        if (tab == FORGE_TAB && batches() > 1) return tr("forge.many", batches());
        return tr(tab == FACTORY ? "build" : tab == FORGE_TAB ? "forge" : "upgrade");
    }

    void send(int type, int index, int level) {
        PacketDistributor.sendToServer(new WorkshopNet.Order(type, index, level));
    }
    private void submit() {
        if (!available()) return;
        if (tab == FACTORY) send(WorkshopNet.BUILD, selected(), 0);
        else if (tab == FORGE_TAB) send(WorkshopNet.FORGE, selected(), batches());
        else if (tab == COMBAT && selected() == 4) return;
        else if (tab == COMBAT && selected() == 3) send(WorkshopNet.WALK, 0, 0);
        else if (selected() == 3) {
            if (data().learned(Talents.BURST)) FromDustClient.use(data(), Talents.BURST);
            else {
                selection[TALENTS] = Talents.BURST;
                chooseTab(TALENTS);
            }
        }
        else {
            Skill skill = skill(selected());
            send(data().inTrial() && hasShiftDown() ? WorkshopNet.TRIAL_QUICK : WorkshopNet.UPGRADE, skill.ordinal(), data().level(skill));
        }
    }

    @Override public void tick() {
        if (minecraft.player == null || !minecraft.player.isAlive()) { onClose(); return; }
        if (noticeTicks > 0) noticeTicks--;
        var p = data();
        if (p.phase()!=entryPhase || (beganResting && p.restTicks()==0)) { onClose(); return; }
        if (lastReceipt == p.receipt()) return;
        lastReceipt = p.receipt();
        int i = p.resultIndex();
        if (tab == TALENTS && p.resultCode() == WorkshopNet.UNLOCK && i == selected()) {
            talents.purchased();
            rebuildWidgets();
        }
        notice = switch (p.resultCode()) {
            case WorkshopNet.EXTEND, WorkshopNet.RECOVER -> tr("time.done",tr("talent."+i),
                    tr(p.resultCode()==WorkshopNet.EXTEND?"time.flight":"time.recover"),
                    p.tuning.level(i,p.resultCode()==WorkshopNet.EXTEND));
            case WorkshopNet.ZERO -> tr("time.used",tr("talent."+i));
            case WorkshopNet.UNLOCK -> i==Talents.TEMPER ? tr("talent.success",1,p.tempered())
                    : tr("talent.bought", tr("talent." + i));
            case WorkshopNet.BUILD -> tr("built", Machines.block(LINES[i]).getName().getString());
            case WorkshopNet.FORGE -> {
                Forge recipe = FORGE[i];
                String result = tr("forged", Relics.product(recipe).getDescription().getString(), p.resultQuantity());
                int xp = recipe.experience(p.resultQuantity() / recipe.amount);
                yield xp == 0 ? result : result + "   " + tr("forge.experience", xp);
            }
            case WorkshopNet.UPGRADE, WorkshopNet.TRIAL_QUICK -> i >= 3 ? tr("battle.up", tr("battle." + (i - 3)), p.level(SKILLS[i]))
                    : tr("upgraded", stage(p.stage()), p.handYield(), p.machineYield());
            case WorkshopNet.TEMPER -> tr("talent.success", p.resultQuantity(), p.tempered());
            case WorkshopNet.TALENT_FAILED -> p.dust() < p.useCost(i) ? tr("talent.short",p.useCost(i)-p.dust())
                    : tr("talent.failed." + i);
            case WorkshopNet.COOK -> tr("talent.cooked", FoodCraft.output(i).output().getDescription().getString(), p.resultQuantity());
            case WorkshopNet.WALK -> tr(p.walking() ? "walk.slow" : "walk.fast");
            default -> null;
        };
        noticeTicks = notice == null ? 0 : 60;
        if (p.resultCode() == WorkshopNet.TALENT
                && (i == Talents.FLIGHT || i == Talents.SURFACE || i == Talents.HOME || i == Talents.BLINK)) onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (minecraft.player == null) return;
        tooltip = null;
        gearTip = null;
        if (tab == TALENTS) talents.update();
        if (action != null) {
            action.visible = tab != COMBAT || selected() != 4;
            action.active = available();
            action.setMessage(Component.literal(actionText()));
        }
        super.render(g, mouseX, mouseY, partialTick);
        if (gearTip != null) g.renderTooltip(font,gearTip,mouseX,mouseY);
        else if (tooltip != null) g.renderTooltip(font, Component.literal(tooltip), mouseX, mouseY);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fillGradient(0, 0, width, height, 0x99050D13, 0xB5091012);
        rect(g, x + 3, y + 4, w, HEIGHT, 0x78000000);
        rect(g, x, y, w, HEIGHT, INK);
        g.renderOutline(x, y, w, HEIGHT, EDGE);
        rect(g, x + 1, y, w - 2, 2, COPPER);
        rect(g, x + 1, y + 2, w - 2, 25, PANEL);
        spark(g, x + 9, y + 9);
        String name = data().inTrial()?trialTime(data()):title.getString();
        label(g, name, x + 25, y + 10, data().inTrial()?0xFFDBA7FF:PAPER, 68);
        int sub = x + 32 + Math.min(68, font.width(name));
        boolean waiting=data().inTrial() && data().restTicks()>0;
        String caption=waiting?tr("trial.caption",data().stage(),nextWave(data())):tr("level",data().stage(),stage(data().stage()));
        label(g,caption,sub,y+10,waiting && nextSeconds(data())<=3?RED:GREEN,w-(sub-x)-126);
        String dust = number(data().balance()) + " " + tr("dust");
        int bankX = x + w - 32;
        spark(g, bankX - font.width(dust) - 15, y + 9);
        right(g, dust, bankX, y + 10, GOLD, 91);
        if (mouseY >= y + 4 && mouseY < y + 26 && mouseX >= bankX - 100 && mouseX < bankX) {
            tooltip = (data().balance().bitLength()>63?"+∞":data().balance().toString()) + " " + tr("dust") + "   +" + rate(data()) + "/s  " + tr("anvil.passive",magnitude(data().dustBonus()));
        }
        rect(g, rx, body, rw, 142, PANEL);
        if (tab == TALENTS) talents.draw(g);
        else if (tab == GUIDE && selected()==7) drawDomain(g,mouseX,mouseY);
        else if (tab == GUIDE && selected()==6) drawBags(g,mouseX,mouseY);
        else if (tab == GUIDE && selected()==5) drawEquipment(g, mouseX, mouseY);
        else if (tab == GUIDE) drawGuide(g,mouseX,mouseY);
        else if (tab == STORY_TAB) drawStory(g, mouseX, mouseY);
        else if (tab == COMBAT && selected() == 3) drawBlink(g);
        else if (tab == COMBAT && selected() == 4) drawHunt(g);
        else if (tab == 0 && selected() == 3) drawBoost(g);
        else drawPurchase(g, mouseX, mouseY);
        rect(g, x + 7, y + 200, w - 14, 1, EDGE);
        String foot = noticeTicks > 0 ? notice : tr("footer." + tab, panelKey(),
                FromDustClient.HUD.getTranslatedKeyMessage().getString(),
                FromDustClient.MILL.getTranslatedKeyMessage().getString());
        if (noticeTicks==0 && tab==GUIDE && selected()==5) foot=tr("gear.workbench",FromDustClient.ATTUNE.getTranslatedKeyMessage().getString());
        if (noticeTicks==0 && tab==GUIDE && selected()==8) foot=tr("seal.footer");
        if (noticeTicks==0 && tab==GUIDE && selected()==7) foot=tr("domain.guide.footer");
        if (noticeTicks==0 && tab==TALENTS) foot = talents.footer();
        if (noticeTicks==0 && tab==GUIDE && selected()==9) foot=tr("trial.footer");
        if (data().inTrial() && noticeTicks==0) {
            foot=waiting && data().echoes()>0?tr("trial.fight",data().echoes(),rate(data().forecastExact()),panelKey())
                    :tr("trial.panel",number(data().frozen()),rate(data().forecastExact()));
        }
        int tint = noticeTicks==0 ? data().inTrial()?GOLD:MUTED : data().resultCode()==WorkshopNet.TALENT_FAILED ? RED : GREEN;
        label(g, foot, x + 9, y + 207, tint, w - 18);
    }

    void heading(GuiGraphics g, ItemLike item, String name, String sub, int color) {
        rect(g, rx + 7, body + 6, 27, 26, DEEP);
        g.pose().pushPose();
        g.pose().translate(rx + 9, body + 8, 0);
        g.pose().scale(1.4F, 1.4F, 1);
        icon(g, item, 0, 0);
        g.pose().popPose();
        label(g, name, rx + 40, body + 8, color, rw - 46);
        label(g, sub, rx + 40, body + 21, MUTED, rw - 46);
    }

    private void drawPurchase(GuiGraphics g, int mx, int my) {
        Price price = price();
        if (tab == 1) {
            Line l = line();
            int m = data().machineYield();
            heading(g, Machines.block(l), Machines.block(l).getName().getString(),
                    tr("per.batch", l.seconds, Workshop.product(l).getDescription().getString(), m), 0xFF000000 | l.color);
            label(g, tr("income", magnitude(data().afterBonus((long) l.dust*m)), rate(data())), rx + 8, body + 39, GOLD, rw - 16);
        } else if (tab == FORGE_TAB) {
            var recipe = FORGE[selected()];
            int count = batches();
            int xp = recipe.experience(count);
            String output = tr("forge.batch", recipe.amount * count);
            if (xp > 0) output += "   §a" + tr("forge.experience", xp);
            heading(g, Relics.product(recipe), rowTitle(selected()), output, GOLD);
            label(g, tr("forge.tip." + selected()), rx + 8, body + 39, PAPER, rw - 16);
        } else {
            Skill skill = skill(selected());
            int level = data().level(skill);
            int next = price == null ? level : level + 1;
            String title = skill == Skill.ARM ? stage(next) : rowTitle(selected());
            String sub = price == null ? tr("maxed") : tr("step", level, next);
            ItemLike picture = skill == Skill.ARM ? HEADS[next - 1] : rowIcon(selected());
            heading(g, picture, title, sub, GREEN);
            String desc = switch (skill) {
                case ARM -> tr("effect." + next);
                case FOCUS -> tr("focus.effect", 1 + next);
                case DRIVE -> tr("drive.effect", 1 << next);
                case STRIKE -> tr("battle.attack", attack(next), attack(next) / 2F);
                case GUARD -> tr("battle.defense", armor(next), health(next));
                case STRIDE -> tr("battle.speed", speed(next), blinkRange(next));
            };
            label(g, desc, rx + 8, body + 39, PAPER, rw - 16);
        }
        rect(g, rx + 7, body + 52, rw - 14, 1, EDGE);
        if (price == null) {
            center(g, tr("max.info"), rx + rw/2, body + 77, GOLD, rw - 14);
            return;
        }
        int top = body + 58;
        cost(g, top, null, tr("dust"), data().balance(), BigInteger.ZERO, price.dust(), mx, my);
        for (var part : price.parts()) {
            top += 18;
            var stock = Workshop.stock(minecraft.player, part.material());
            cost(g, top, Workshop.sample(part.material()), material(part.material()),
                    stock.total(), stock.packed(), part.count(), mx, my);
        }
    }

    private void cost(GuiGraphics g, int top, ItemLike item, String name, BigInteger have, BigInteger packed,
                      long need, int mx, int my) {
        if (item == null) spark(g, rx + 10, top + 2);
        else icon(g, item, rx + 7, top - 1);
        int half = (rw - 34) / 2;
        label(g, name, rx + 28, top + 2, MUTED, half);
        boolean enough = have.compareTo(BigInteger.valueOf(need)) >= 0;
        int color = enough ? GREEN : GOLD;
        String total = number(have) + " / " + number(need);
        right(g, total, rx + rw - 8, top + 2, color, half);
        if (packed.signum() > 0) {
            int start = rx + 35 + Math.min(half, font.width(name));
            int room = rx + rw - 16 - Math.min(half, font.width(total)) - start;
            String note = tr("pack.short", number(packed));
            if (room >= font.width(note)*.78)
                right(g, note, start + room, top + 2, 0xFF91BCEE, room);
        }
        progress(g, rx + 27, top + 13, rw - 35, 2, enough ? 1.0 : have.doubleValue() / need, color);
        if (mx >= rx && mx < rx + rw && my >= top && my < top + 17) {
            tooltip = name + "  " + (have.bitLength() > 90 ? number(have) : have) + " / " + need;
            if (packed.signum() > 0) tooltip += "   " + tr("pack.included", packed.bitLength()>55 ? number(packed) : packed);
            if (!enough) tooltip += "   " + tr("shortfall", need - have.longValue());
        }
    }

    private void drawBoost(GuiGraphics g) {
        heading(g, Items.NETHER_STAR, tr("skill.3"), boostLabel(data()), GOLD);
        lines(g, tr(data().stage()==MAX_STAGE?"boost.star":"boost.info", boostKey(),fee(Talents.BURST),
                TimingPanel.seconds(data().tuning.duration(Talents.BURST)),TimingPanel.seconds(data().recovery(Talents.BURST))),body+42,4);
        double fill = data().boost() == 4 ? 1.0 : 1 - (double) data().timer() / RECHARGE_TICKS;
        progress(g, rx + 9, body + 100, rw - 18, 5, fill, GOLD);
    }

    private void drawDomain(GuiGraphics g, int mx, int my) {
        heading(g, Relics.DOMAIN.get(), tr("guide.7"), tr("domain.size"), GREEN);
        Item[] cells = { Relics.III.get(), Items.ENDER_EYE, Relics.III.get(),
                Items.DIAMOND, Items.ENDER_CHEST, Items.DIAMOND,
                Relics.III.get(), Items.ENDER_EYE, Relics.III.get() };
        for (int i = 0; i < cells.length; i++) {
            int left = rx + 8 + 19 * (i % 3), top = body + 39 + 19 * (i / 3);
            boolean hover = mx >= left && mx < left+18 && my >= top && my < top+18;
            rect(g, left, top, 18, 18, hover ? TEAL : INK);
            icon(g, cells[i], left + 1, top + 1);
            if (hover) gearTip = new ItemStack(cells[i]);
        }
        for (int i = 0; i < 4; i++) {
            label(g, tr("domain.guide."+i), rx+73, body+42+14*i, i==0 ? GOLD : PAPER, rw-80);
        }
        rect(g, rx+8, body+101, rw-16, 1, EDGE);
        label(g, tr("domain.visit"), rx+8, body+109, GREEN, rw-16);
        label(g, tr("domain.back"), rx+8, body+124, MUTED, rw-16);
    }

    private void drawBags(GuiGraphics g,int mx,int my) {
        var packs=List.of(Backpacks.NORMAL.get(),Backpacks.INFINITE.get(),Backpacks.ADVANCED.get(),Backpacks.FINAL.get());
        for (int i=0; i<packs.size(); ++i) {
            var item=packs.get(i);
            int top=body+4+28*i;
            int color=0xFF000000|Gear.color(i+1);
            rect(g,rx+7,top,rw-14,26,INK);
            rect(g,rx+7,top,2,26,color);
            icon(g,item,rx+13,top+5);
            label(g,item.getDescription().getString(),rx+35,top+3,color,rw-90);
            right(g,tr("pack.slots",item.size),rx+rw-12,top+3,color,48);
            label(g,tr("pack.recipe."+i),rx+35,top+15,MUTED,rw-46);
            if (mx>=rx+7 && mx<rx+rw-7 && my>=top && my<top+26) gearTip=new ItemStack(item);
        }
        label(g,tr("pack.instructions"),rx+8,body+117,PAPER,rw-16);
        label(g,tr("pack.pages"),rx+8,body+130,GREEN,rw-16);
    }

    private void drawEquipment(GuiGraphics g, int mx, int my) {
        var set = Gear.worn(minecraft.player);
        label(g,tr("gear.tools"),rx+8,body+6,PAPER,rw-16);
        label(g,tr("gear.next"),rx+8,body+19,MUTED,rw-16);
        int step = (rw-36)/9;
        for(int rank=1;rank<=4;rank++) {
            int top = body+30+(rank-1)*21;
            int color = 0xFF000000 | Gear.color(rank);
            rect(g,rx+7,top,rw-14,20,rank==set.set()?TEAL:INK);
            rect(g,rx+7,top,2,20,color);
            center(g,Gear.numeral(rank),rx+19,top+6,color,17);
            for(var kind : Gear.Kind.values()){
                int ix = rx+28+kind.ordinal()*step+(step-16)/2;
                var item = Gear.item(kind,rank);
                if (mx>=ix && mx<ix+16 && my>=top+2 && my<top+18) {
                    rect(g,ix-1,top+1,18,18,EDGE);
                    gearTip = new ItemStack(item);
                }
                icon(g,item,ix,top+2);
            }
        }
        label(g,tr("gear.outputs",set.mining(),set.production(),set.combat()),rx+8,body+116,GREEN,rw-16);
        String info = set.set()==0 ? tr("gear.inactive") : tr("gear.active",Gear.numeral(set.set()),set.set()*20);
        label(g,info,rx+8,body+129,GOLD,rw-16);
    }

    private void drawGuide(GuiGraphics g,int mx,int my) {
        int i = selected();
        heading(g, GUIDE_ICONS[i], tr("guide." + i), tr("guide.sub." + i), GREEN);
        if (i==9) {
            for(int n=0;n<9;n++) {
                int left=rx+8+19*(n%3),top=body+38+19*(n/3);
                Item item=n==4 ? Relics.DOMAIN.get() : SummoningCore.METAL.get().asItem();
                boolean hover=mx>=left && mx<left+18 && my>=top && my<top+18;
                rect(g,left,top,18,18,hover?TEAL:n==4?0xFF473462:INK);
                icon(g,item,left+1,top+1);
                if(hover) gearTip=new ItemStack(item);
            }
            for(int n=0;n<4;n++)
                label(g,tr("trial.guide."+n),rx+71,body+40+14*n,n==0?GOLD:n==2?GREEN:PAPER,rw-78);
            rect(g,rx+8,body+99,rw-16,1,EDGE);
            label(g,tr("trial.guide.4"),rx+8,body+107,GREEN,rw-16);
            label(g,tr("trial.guide.5"),rx+8,body+123,GOLD,rw-16);
        } else if (i != 3) {
            lines(g, tr("help." + i, panelKey(), boostKey(), FromDustClient.MILL.getTranslatedKeyMessage().getString(),
                    FromDustClient.AREA.getTranslatedKeyMessage().getString()), body + 42, 7);
        } else {
            List<String> stats = List.of(tr("stats.dust", number(data().lifetimeExact())), tr("stats.built", data().built()),
                    tr("stats.items", number(data().output())), tr("stats.rate", rate(data())));
            for (int n = 0; n < stats.size(); n++) {
                rect(g, rx + 7, body + 40 + 24*n, rw - 14, 21, INK);
                label(g, stats.get(n), rx + 13, body + 46 + 24*n, n == 3 ? GREEN : PAPER, rw - 26);
            }
        }
    }

    private void drawHunt(GuiGraphics g) {
        var p = data();
        int rank = p.threat();
        heading(g, BATTLE[4], tr("threat", rank), tr("hunter.kills", p.hunted()), RED);
        label(g, tr("danger.stats", enemyHealth(rank), enemyDamage(rank), enemySpeed(rank)),
                rx + 8, body + 41, GOLD, rw - 16);
        String info = minecraft.level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL ? tr("hunt.peace")
                : rank == 0 ? tr("hunt.lock") : p.pursuing()>0 ? tr("hunt.live",p.pursuing())
                : tr("hunt.countdown", (p.nextHunt()+19)/20);
        lines(g, info, body + 57, 4);
        rect(g,rx+8,body+113,rw-16,19,DEEP);
        center(g,tr("hunt.auto"),rx+rw/2,body+118,MUTED,rw-22);
    }

    private void drawBlink(GuiGraphics g) {
        int rank = data().level(Skill.STRIDE);
        heading(g, BATTLE[3], tr("battle.3"), blinkLabel(data()), GREEN);
        String stats = rank < 2 ? tr("blink.lock") : tr("blink.power", blinkRange(rank), TimingPanel.seconds(data().recovery(Talents.BLINK)), blinkKey());
        label(g, stats, rx + 8, body + 40, GOLD, rw - 16);
        lines(g, tr("blink.guide",fee(Talents.BLINK),abilityKey()), body + 54, 4);
    }

    private void drawStory(GuiGraphics g, int mx, int my) {
        int index = selected();
        heading(g, rowIcon(index), rowTitle(index), rowInfo(index), GREEN);
        if (index != 4) {
            lines(g, tr("story.help." + index, blinkKey()), body + 41, 6);
            if (data().inTrial()) {
                label(g,tr("trial.locked"),rx+8,body+124,GOLD,rw-16);
            } else if (data().sandbox()) {
                label(g, tr("story.flat"), rx + 8, body + 124, GOLD, rw - 16);
            } else if (data().destination() != null) {
                var at = data().destination();
                label(g, tr("compass.found", Compass.label(data().route()).getString(), at.getX(), at.getZ()),
                        rx + 8, body + 124, GOLD, rw - 16);
            }
            return;
        }
        int columns = (DEEDS.length + 3) / 4;
        int cw = (rw - 14) / columns;
        for (int i = 0; i < DEEDS.length; i++) {
            var deed = DEEDS[i];
            boolean earned = data().has(deed);
            int left = rx + 7 + i % columns * cw;
            int top = body + 37 + i / columns * 25;
            boolean hover = mx >= left && mx < left + cw - 2 && my >= top && my < top + 23;
            rect(g, left, top, cw - 2, 23, earned ? TEAL : DEEP);
            icon(g, deedIcon(deed), left + (cw-18)/2, top + 3);
            if (!earned) rect(g, left, top, cw - 2, 23, 0x940B171B);
            else rect(g, left + 3, top + 20, cw - 8, 2, GREEN);
            if (hover) {
                g.renderOutline(left, top, cw - 2, 23, GOLD);
                tooltip = tr("deed." + deed.id()) + " · " + tr("desc." + deed.id());
            }
        }
    }

    private static ItemLike deedIcon(Deed deed) {
        return switch (deed) {
            case FIRST -> Items.FLINT;
            case BLOCK -> Items.GRASS_BLOCK;
            case WOOD -> Items.WOODEN_AXE;
            case MILL -> Machines.block(Line.SOIL);
            case I -> Relics.I.get();
            case II -> Relics.II.get();
            case III -> Relics.III.get();
            case COMPASS -> Relics.COMPASS.get();
            case ARMED -> Items.IRON_SWORD;
            case BLINK -> Items.ENDER_PEARL;
            case ELITE -> Items.SKELETON_SKULL;
            case HUNTER -> Items.OMINOUS_BOTTLE;
            case NETHER -> Items.OBSIDIAN;
            case FORTRESS -> Items.BLAZE_ROD;
            case EYES -> Items.ENDER_EYE;
            case STRONGHOLD -> Items.END_PORTAL_FRAME;
            case END -> Items.END_STONE;
            case DRAGON -> Items.DRAGON_EGG;
            case STAR -> Items.NETHER_STAR;
            case DRIVE -> Items.COMPARATOR;
            case ONE_STRIKE -> Relics.CORE.get();
            case FINALE -> dev.ender3721.mcmod.IncrementForge.BLOCK.get();
        };
    }

    private void lines(GuiGraphics g, String message, int top, int max) {
        var list = font.split(Component.literal(message), rw - 20);
        for (int i = 0; i < Math.min(max, list.size()); i++) {
            g.drawString(font, list.get(i), rx + 10, top + 13*i, PAPER, false);
        }
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (FromDustClient.PANEL.matches(key, scanCode) || minecraft.options.keyInventory.matches(key, scanCode)) {
            onClose();
            return true;
        }
        if (FromDustClient.TALENT.matches(key, scanCode)) {
            if (tab == TALENTS) onClose();
            else chooseTab(TALENTS);
            return true;
        }
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_7) {
            chooseTab(key - GLFW.GLFW_KEY_1);
            return true;
        }
        if (FromDustClient.BURST.matches(key, scanCode)) {
            if (!hasControlDown()) FromDustClient.use(data(), Talents.BURST);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    private void buttonSound() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1F));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (vertical == 0 || mouseX < x || mouseX > x + w || mouseY < body || mouseY > body + 143) return false;
        int next = Math.clamp(selected() + (vertical > 0 ? -1 : 1), 0, rows() - 1);
        if (next != selected()) {
            select(next);
            buttonSound();
        }
        return true;
    }

    Button button(int x, int y, int width, int height, String name, Runnable click, Painter paint) {
        return addRenderableWidget(new Button(x, y, width, height, name, click, paint));
    }

    interface Painter { void paint(GuiGraphics gui, Button button, boolean hover); }

    static class Button extends AbstractButton {
        private final Runnable click;
        private final Painter painter;

        private Button(int x, int y, int width, int height, String name, Runnable click, Painter painter) {
            super(x, y, width, height, Component.literal(name));
            this.click = click;
            this.painter = painter;
        }

        @Override public void onPress() { click.run(); }
        @Override protected void renderWidget(GuiGraphics g, int x, int y, float partial) {
            painter.paint(g, this, isHoveredOrFocused());
            if (isFocused() && !isHovered()) g.renderOutline(getX(), getY(), getWidth(), getHeight(), GOLD);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
    }
}
