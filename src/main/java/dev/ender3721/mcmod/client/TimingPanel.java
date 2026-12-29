package dev.ender3721.mcmod.client;

import static dev.ender3721.mcmod.client.Ui.*;
import dev.ender3721.mcmod.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Two independent six-step tracks, plus a deliberate, named, two-click core binding. */
final class TimingPanel {
    private final WorkshopScreen panel;
    private final int id,x,y,w;
    private final WorkshopScreen.Button recover,extend,core;
    private int confirmUntil,confirmAfter,confirmReceipt;
    private int held;

    TimingPanel(WorkshopScreen panel,int x,int y,int w,Runnable close) {
        this.panel=panel;
        this.id=panel.selected();
        this.x=x;this.y=y;this.w=w;
        extend=TimingRules.timed(id)?track(true,y+36):null;
        recover=track(false,extend==null?y+48:y+72);
        panel.button(x+7,y+112,40,24,tr("time.back"),close,(g,b,h)->{
            rect(g,b.getX(),b.getY(),b.getWidth(),24,h?TEAL:EDGE);
            center(g,tr("time.back"),b.getX()+20,b.getY()+7,PAPER,36);
        });
        core=panel.button(x+50,y+112,w-57,24,tr("time.core"),this::bind,(g,b,h)->{
            int tint=confirmed()?0xFFFEA872:b.active?h?0xFFF1CAFF:0xFFD9ADFF:EDGE;
            rect(g,b.getX(),b.getY(),b.getWidth(),24,tint);
            icon(g,Relics.CORE.get(),b.getX()+3,b.getY()+4);
            center(g,coreLabel(),b.getX()+10+b.getWidth()/2,b.getY()+7,b.active?INK:MUTED,b.getWidth()-24);
            if(h)panel.tooltip=tr("time.tip",held);
        });
        update();
    }

    private int now(){return Minecraft.getInstance().player.tickCount;}
    private Progress data(){return panel.data();}
    private int level(boolean longer){return data().tuning.level(id,longer);}
    private long price(boolean longer){return TimingRules.quote(id,longer,level(longer));}
    private boolean canBuy(boolean longer) {
        return Tuning.available(data(),id) && (longer || !data().tuning.zero(id)) && data().dust()>=price(longer);
    }

    private WorkshopScreen.Button track(boolean longer,int by) {
        return panel.button(x+7,by,w-14,32,tr(longer?"time.flight":"time.recover"),()->{
            confirmUntil=0;
            if (canBuy(longer)) panel.send(longer?WorkshopNet.EXTEND:WorkshopNet.RECOVER,id,data().receipt());
        },(g,b,h)->{
            int n=level(longer),bx=b.getX(),width=b.getWidth();
            boolean zero=!longer && data().tuning.zero(id);
            boolean full=n==TimingRules.MAX || zero;
            rect(g,bx,by,width,32,h&&b.active?TEAL:DEEP);
            String title=tr(longer?"time.flight":"time.recover");
            String detail=zero?tr("time.zero"):seconds(value(longer,n))+"s"
                    +(full?"":"  →  "+seconds(value(longer,n+1))+"s");
            label(g,title+"  "+detail,bx+6,by+5,b.active||full?PAPER:MUTED,width-74);
            for(int j=0;j<TimingRules.MAX;j++) {
                int pad=(width-84)/TimingRules.MAX;
                rect(g,bx+6+pad*j,by+21,pad-2,4,zero?0xFFDAADFF:j<n?GREEN:j==n&&b.active?GOLD:EDGE);
            }
            rect(g,bx+width-64,by+3,61,26,full?TEAL:b.active?h?0xFFFFDC9B:GOLD:EDGE);
            center(g,full?tr("time.max"):number(price(longer)),bx+width-34,by+6,full?GREEN:b.active?INK:MUTED,55);
            center(g,zero?"0s":n+" / "+TimingRules.MAX,bx+width-34,by+17,b.active?INK:PAPER,55);
            if (h && !full) panel.tooltip=data().dust()<price(longer)
                    ?tr("talent.short",price(longer)-data().dust()):tr("time.price",price(longer));
        });
    }

    static String seconds(int ticks) {
        if(ticks%20==0)return Integer.toString(ticks/20);
        return java.math.BigDecimal.valueOf(ticks*5L,2).stripTrailingZeros().toPlainString();
    }
    private int value(boolean longer,int level) {
        return longer?TimingRules.durationTicks(id,level):TimingRules.cooldownTicks(id,level,data().level(Economy.Skill.STRIDE));
    }
    private boolean confirmed() {return confirmUntil>now() && confirmReceipt==data().receipt();}
    private boolean mayBind() {
        return Tuning.available(data(),id) && data().has(Deed.DRAGON) && !data().tuning.zero(id) && held>0;
    }
    private String coreLabel() {
        if(data().tuning.zero(id))return tr("time.zero");
        if(!data().has(Deed.DRAGON))return tr("time.dragon");
        if(held==0)return tr("time.need");
        return confirmed()?tr("time.confirm",tr("talent."+id)):tr("time.core");
    }
    private void bind() {
        if(!mayBind()) return;
        if(!confirmed()) {
            panel.clearNotice();
            confirmReceipt=data().receipt();
            confirmAfter=now()+7;
            confirmUntil=now()+100;
        } else if(now()>=confirmAfter) {
            confirmUntil=0;
            panel.send(WorkshopNet.ZERO,id,confirmReceipt);
        }
    }

    void update() {
        held=Tuning.cores(Minecraft.getInstance().player);
        if(!mayBind()) confirmUntil=0;
        if(extend!=null)extend.active=canBuy(true);
        recover.active=canBuy(false);
        core.active=mayBind();
        core.setMessage(Component.literal(coreLabel()));
    }
    void draw(GuiGraphics g) {
        panel.heading(g,TalentPanel.ICONS[id],tr("time.title",tr("talent."+id)),tr("time.stock",held),GOLD);
        if(extend==null)label(g,tr("time.single"),x+8,y+91,MUTED,w-16);
    }
    String footer() {
        if (confirmed()) return id==Talents.BURST ? tr("time.burst_warning") : tr("time.warning",tr("talent."+id));
        if (id==Talents.BURST) return tr("time.star");
        if (data().tuning.zero(id))return tr("time.bound");
        if (held==0)return tr("time.sources");
        return tr("time.footer");
    }
}
