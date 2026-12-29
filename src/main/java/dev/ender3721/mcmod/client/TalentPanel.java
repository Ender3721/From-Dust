package dev.ender3721.mcmod.client;

import static dev.ender3721.mcmod.client.Ui.*;

import dev.ender3721.mcmod.*;
import java.math.BigInteger;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

final class TalentPanel {
    static final Item[] ICONS = {Items.NETHER_STAR, Items.SPIDER_EYE, Items.MAGMA_CREAM,
            Items.ELYTRA, Items.GRASS_BLOCK, Items.GOLDEN_APPLE, Items.RED_BED,
            Items.ENDER_PEARL, Items.BLAZE_POWDER};
    private final WorkshopScreen panel;
    private int x, y, w;
    private int ingredient = -1, dish;
    private final WorkshopScreen.Button[] amounts = new WorkshopScreen.Button[3];
    private WorkshopScreen.Button use;
    private int max = 0;
    private boolean offer;
    private int tuningRow = -1;
    private TimingPanel tuning;
    void closeTiming() { tuningRow=-1; tuning=null; }
    private int guardUntil;

    TalentPanel(WorkshopScreen parent) { panel = parent; }
    private Progress data() { return panel.data(); }
    private Player player() { return Minecraft.getInstance().player; }
    private int row() { return panel.selected(); }
    private boolean unlocked(int row) { return data().learned(row); }
    private boolean nativeFlight(int id) { return id==Talents.FLIGHT && player().isCreative(); }
    private String key() { return FromDustClient.FLIGHT.getTranslatedKeyMessage().getString(); }
    private int seconds(int ticks) { return (ticks + 19) / 20; }
    private int cooldown(int row) { return data().cooldown(row); }
    private boolean on(int row) { return data().running(row); }
    private long price() { return AbilityCost.of(row()).unlock(); }
    private boolean canBuy() {
        return !unlocked(row()) && data().eligible(row()) && data().dust() >= price();
    }
    void purchased() { guardUntil = player().tickCount + 7; }
    private static String compact(BigInteger n) {
        return n.bitLength() < 63 ? number(n.longValue()) : n.toString();
    }
    String status(int row) {
        if (!unlocked(row)) {
            if (data().stage() < Talents.stage(row)) return tr("talent.tier", Talents.stage(row));
            if (!data().eligible(row)) return tr("wheel.speed");
            return number(AbilityCost.of(row).unlock());
        }
        if (row == Talents.TEMPER) return "Lv." + compact(data().tempered());
        if (nativeFlight(row)) return tr("hud.creative");
        if (cooldown(row) > 0) return seconds(cooldown(row)) + "s";
        if (row == Talents.FLIGHT && on(row)) return seconds(data().flightTicks()) + "s";
        if (row == Talents.NIGHT || row == Talents.FIRE || row == Talents.BURST) return tr(on(row) ? "talent.on" : "talent.off");
        return row == Talents.FOOD ? "›" : tr("talent.ready");
    }
    int tint(int row) {
        if (!unlocked(row)) return !data().eligible(row) ? FAINT :
                data().dust() >= AbilityCost.of(row).unlock() ? GOLD : MUTED;
        if (row == Talents.TEMPER) return GOLD;
        if (on(row)) return GREEN;
        return row >= Talents.FLIGHT && row != Talents.BURST && data().ready(row) ? GREEN : MUTED;
    }

    void init(int x, int y, int w) {
        this.x=x; this.y=y; this.w=w;
        offer = !unlocked(row());
        if (tuningRow==row() && Tuning.available(data(),row())) {
            tuning=new TimingPanel(panel,x,y,w,()->{closeTiming();panel.refreshPage();});
            return;
        }
        closeTiming();
        if (!offer && row()==Talents.TEMPER) {
            for (int i=0; i<3; ++i) {
                int slot=i;
                int x0=x+7+(w-12)*i/3, x1=x+7+(w-12)*(i+1)/3;
                amounts[i]=panel.button(x0,y+102,x1-x0-2,34,amountLabel(slot), () -> buy(slot),
                        (g,b,hover) -> amountButton(g,b,slot,hover));
            }
            return;
        }
        if (!offer && row()==Talents.FOOD) {
            if (ingredient < 0) {
                ingredient=FoodCraft.initial(player());
                if (FoodCraft.input(ingredient)==Items.COOKED_BEEF && data().stage()>=4) dish=1;
            }
            for (int direction : new int[]{-1,1}) {
                String name=direction<0?"<":">";
                panel.button(direction<0?x+7:x+w-27,y+7,20,23,name,()->{
                    ingredient=FoodCraft.cycle(player(),ingredient,direction);
                    update();
                },(g,b,hover)->{
                    rect(g,b.getX(),b.getY(),20,23,hover?TEAL:EDGE);
                    center(g,name,b.getX()+10,b.getY()+7,PAPER,18);
                });
            }
            for (int i=0;i<FoodCraft.DISHES.size();++i) {
                int choice=i;
                int x0=x+7+(w-12)*i/3, x1=x+7+(w-12)*(i+1)/3;
                var item=FoodCraft.DISHES.get(i).output();
                panel.button(x0,y+36,x1-x0-2,38,item.getDescription().getString(),()->{dish=choice;update();},(g,b,hover)->{
                    boolean picked=choice==dish;
                    int cx=b.getX()+b.getWidth()/2;
                    rect(g,b.getX(),b.getY(),b.getWidth(),38,picked?TEAL:hover?EDGE:DEEP);
                    if(picked) rect(g,b.getX(),b.getY()+36,b.getWidth(),2,GREEN);
                    icon(g,item,cx-8,y+39);
                    center(g,item.getDescription().getString(),cx,y+58,picked?GREEN:PAPER,b.getWidth()-4);
                    if (hover) {
                        var recipe=FoodCraft.DISHES.get(choice);
                        panel.tooltip=tr("talent.dish",stage(recipe.stage()),recipe.amount(),recipe.dust());
                    }
                });
            }
        }
        int track=Tuning.available(data(),row())?Math.min(84,(w-17)*2/5):0;
        if (track>0) panel.button(x+w-7-track,y+112,track,24,tr("time.open"),()->{
            tuningRow=row();
            panel.refreshPage();
        },(g,b,h)->{
            rect(g,b.getX(),b.getY(),b.getWidth(),24,h?0xFFFFDEA0:GOLD);
            center(g,tr("time.open"),b.getX()+b.getWidth()/2,b.getY()+7,INK,b.getWidth()-5);
        });
        use=panel.button(x+7,y+112,w-14-(track==0?0:track+3),24,action(),this::activate,(g,b,hover)->{
            int color=!b.active ? EDGE : offer ? (hover ? 0xFFFFE6A6 : GOLD) : hover?0xFF97FADD:GREEN;
            rect(g,b.getX(),b.getY(),b.getWidth(),24,color);
            rect(g,b.getX(),b.getY()+22,b.getWidth(),2,b.active?(offer?0xFFBC823E:0xFF369780):DEEP);
            center(g,action(),b.getX()+b.getWidth()/2,y+119,b.active?INK:MUTED,b.getWidth()-6);
        });
        update();
    }

    private int levels(int slot) { return slot == 0 ? 1 : slot == 1 ? 10 : max; }
    private String amountLabel(int slot) { return slot == 2 ? tr("talent.max",max) : "+" + levels(slot); }
    private void amountButton(GuiGraphics g, WorkshopScreen.Button b, int slot, boolean hover) {
        int cx=b.getX()+b.getWidth()/2, top=b.getY(), width=b.getWidth();
        long price=Tempering.quote(data().tempered(),levels(slot));
        rect(g,b.getX(),top,width,34, !b.active ? DEEP : hover?0xFF97FADD:GREEN);
        rect(g,b.getX(),top+32,width,2,b.active?0xFF369780:EDGE);
        center(g,amountLabel(slot),cx,top+5, b.active ? INK:MUTED,width-3);
        center(g,price>Economy.MAX_DUST ? "—" : number(price),cx,top+18,b.active?TEAL:FAINT,width-3);
        if (hover && price<=Economy.MAX_DUST) panel.tooltip=tr("talent.quote",price,data().tempered().add(BigInteger.valueOf(levels(slot))));
    }
    private void buy(int slot) {
        int count=levels(slot);
        if (unlocked(row()) && count>0 && Tempering.quote(data().tempered(),count)<=data().dust())
            panel.send(WorkshopNet.TEMPER,count,data().receipt());
    }
    private int code() { return FoodCraft.code(ingredient,dish); }
    private int quantity() { return Screen.hasShiftDown() ? 8 : 1; }
    private FoodCraft.Status preview() { return FoodCraft.preview(player(),code(),quantity()); }
    private void activate() {
        if (offer) {
            if (canBuy()) panel.send(WorkshopNet.UNLOCK,row(),data().receipt());
            return;
        }
        if (!unlocked(row()) || player().tickCount < guardUntil) return;
        if (row()==Talents.FOOD) {
            if (preview()==FoodCraft.Status.READY) panel.send(WorkshopNet.COOK,code(),quantity());
        } else FromDustClient.use(data(), row());
    }
    private String action() {
        if (offer) {
            if (data().stage() < Talents.stage(row())) return tr("talent.requires", stage(Talents.stage(row())));
            if (!data().eligible(row())) return tr("blink.lock");
            if (data().dust() < price()) return tr("talent.short", price() - data().dust());
            return tr(row()==Talents.TEMPER ? "talent.first" : "talent.buy", price());
        }
        if (row()==Talents.FOOD) {
            var result=preview();
            if (result==FoodCraft.Status.READY) return tr("talent.convert",FoodCraft.output(code()).output().getDescription().getString(),quantity());
            if (result==FoodCraft.Status.LOCKED) return tr("talent.lock",stage(FoodCraft.output(code()).stage()));
            return tr("talent.food."+result.name().toLowerCase(Locale.ROOT));
        }
        if (nativeFlight(row())) return tr("talent.native");
        if (cooldown(row())>0) return tr("talent.cool",seconds(cooldown(row())));
        if (data().dust() < data().useCost(row())) return tr("talent.short",data().useCost(row())-data().dust());
        if (row()==Talents.BLINK) return tr("talent.blink",blinkKey());
        if (row()==Talents.SURFACE) return tr("talent.ascend");
        if (row()==Talents.HOME) return tr("talent.recall");
        if (row()==Talents.FLIGHT) return tr(on(row())?"talent.land":"talent.takeoff",key());
        return tr(on(row())?"talent.disable":"talent.enable", tr("talent."+row()));
    }

    void update() {
        if (tuning!=null) { tuning.update();return; }
        if (offer) {
            use.active = canBuy();
            use.setMessage(Component.literal(action()));
        } else if (row()==Talents.TEMPER) {
            max=unlocked(row()) ? Tempering.affordable(data().tempered(),data().dust()) : 0;
            for(int i=0;i<3;i++) {
                amounts[i].active=player().tickCount >= guardUntil && levels(i)>0 && levels(i)<=max;
                amounts[i].setMessage(Component.literal(amountLabel(i)));
            }
        } else {
            use.active=!nativeFlight(row()) && player().tickCount >= guardUntil && data().ready(row()) && (row()!=Talents.FOOD || preview()==FoodCraft.Status.READY);
            use.setMessage(Component.literal(action()));
        }
    }

    void draw(GuiGraphics g) {
        if (tuning!=null) { tuning.draw(g);return; }
        int k=row();
        if (offer) {
            ability(g,k);
        } else if (k==Talents.TEMPER) {
            BigInteger level=data().tempered();
            panel.heading(g,ICONS[k],tr("talent.tempered",compact(level)),tr("talent.gain"),GOLD);
            int half=(w-16)/2;
            for(int i=0;i<2;++i) {
                int bx=x+7+i*(half+2);
                rect(g,bx,y+38,half,32,DEEP);
                label(g,tr(i==0?"talent.attack":"talent.defend"),bx+5,y+43,MUTED,half-10);
                label(g,"+"+compact(level.multiply(BigInteger.valueOf(i==0?8:5)))+"%",bx+5,y+56,i==0?GOLD:GREEN,half-10);
            }
            String next=tr("talent.next",data().threatRating(),Tempering.nextThreatAt(level));
            label(g,next,x+8,y+76,MUTED,w-16);
            label(g,tr("talent.price",number(Tempering.quote(level,1))),x+8,y+89,max>0?GOLD:RED,w-16);
        } else if(k==Talents.FOOD) {
            var choice=FoodCraft.output(code());
            var input=FoodCraft.input(ingredient);
            var stock=FoodCraft.stock(player(),ingredient);
            String have=number(stock.total());
            int need=choice.amount()*quantity();
            long dust=choice.dust()*quantity();
            rect(g,x+29,y+7,w-58,23,DEEP);
            icon(g,input,x+32,y+10);
            label(g,tr("talent.input",input.getDescription().getString(),have),x+51,y+13,PAPER,w-83);
            String detail=tr("talent.usage",input.getDescription().getString(),need,have);
            if(stock.packed().signum()>0) detail+="   "+tr("pack.short",number(stock.packed()));
            label(g,detail,x+8,y+80,stock.count()>=need?PAPER:RED,w-16);
            spark(g,x+8,y+94);
            label(g,tr("talent.fee",dust),x+24,y+95,data().dust()>=dust?GOLD:RED,w-32);
        } else {
            ability(g,k);
        }
    }

    private void ability(GuiGraphics g, int id) {
        var data = data();
        var cost = AbilityCost.of(id);
        String name = tr("talent."+id);
        String title = offer ? tr("talent.offer", name, price()) : name + "  ·  " + status(id);
        panel.heading(g, ICONS[id], title, nativeFlight(id) ? tr("talent.survival_fee",cost.perSecond()) : fee(id), offer ? GOLD : on(id) ? GREEN : PAPER);
        int stride=Math.max(2,data.level(Economy.Skill.STRIDE));
        String cd=TimingPanel.seconds(data.recovery(id));
        String duration=TimingPanel.seconds(data.tuning.duration(id));
        String description = switch (id) {
            case Talents.BLINK -> tr("talent.desc.7",blinkKey(),
                    Economy.blinkRange(stride),offer ? Economy.blinkTicks(stride)/20:cd);
            case Talents.FLIGHT -> tr("talent.desc.3",key(),duration,cd);
            case Talents.HOME, Talents.SURFACE -> tr("talent.desc."+id,cd);
            case Talents.BURST -> tr(data.stage()==Economy.MAX_STAGE?"talent.star":"talent.desc.8",boostKey(),duration,cd);
            default -> tr("talent.desc."+id,key());
        };
        var lines=font().split(Component.literal(description),w-18);
        for (int i=0;i<Math.min(3,lines.size());++i)
            g.drawString(font(),lines.get(i),x+9,y+37+i*11,PAPER,false);

        boolean preview = cost.perSecond() > 0 && !on(id) && !nativeFlight(id);
        var income = preview && id==Talents.BURST ? data.forecastExact(true) : data.forecastExact();
        int expense = data.upkeep() + (preview ? cost.perSecond() : 0);
        var net = Progress.netOf(income,expense);
        meter(g,0, tr(preview && id==Talents.BURST ? "talent.gross4" : "talent.gross"),grossRate(income),PAPER);
        meter(g,1, tr(preview ? "talent.projected" : "talent.spending"),Integer.toString(expense),expense>0?GOLD:MUTED);
        meter(g,2, tr(preview ? "talent.after" : "talent.net"),signedRate(net),net.signum()<0?RED:GREEN);
    }

    private void meter(GuiGraphics g,int column,String name,String value,int color) {
        int bx=x+7+(w-12)*column/3;
        int width=x+7+(w-12)*(column+1)/3-bx-2;
        rect(g,bx,y+74,width,32,DEEP);
        center(g,name,bx+width/2,y+79,MUTED,width-4);
        center(g,value,bx+width/2,y+92,color,width-4);
    }

    String footer() {
        if (tuning!=null) return tuning.footer();
        if (offer) return tr(row()==Talents.TEMPER?"talent.first_note":"talent.buy_note");
        if(row()==Talents.FOOD) return tr("talent.food.footer");
        if(row()==Talents.TEMPER) return tr("talent.temper.footer");
        return tr(AbilityCost.of(row()).perSecond()>0?"talent.running_note":"talent.cast_note",
                FromDustClient.WHEEL.getTranslatedKeyMessage().getString());
    }
}
