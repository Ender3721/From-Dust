package dev.ender3721.mcmod.client;

import static dev.ender3721.mcmod.client.Ui.*;
import dev.ender3721.mcmod.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/** Aim with the mouse while the key is held. The dead zone always cancels. */
public final class AbilityWheel extends Screen {
    private static final int[] ACTIONS = {Talents.FLIGHT, Talents.BLINK, Talents.SURFACE, Talents.HOME,
            Talents.FOOD, Talents.FIRE, Talents.NIGHT, Talents.BURST};
    private static final Item[] ICONS = {Items.ELYTRA, Items.ENDER_PEARL, Items.GRASS_BLOCK, Items.RED_BED,
            Items.GOLDEN_APPLE, Items.MAGMA_CREAM, Items.SPIDER_EYE, Items.BLAZE_POWDER};
    private static final double STEP = Math.PI/4;
    private int selected = -1;
    private int cx, cy, radius;
    private boolean done;

    AbilityWheel() { super(Component.translatable("mcmod.wheel.title")); }

    @Override protected void init() {
        cx=width/2;
        cy=height/2-4;
        radius=Math.min(112,Math.min(width/2-12,height/2-27));
        selected=-1;
    }

    @Override public boolean isPauseScreen() { return false; }
    private Progress data() { return Progress.of(minecraft.player); }
    private boolean nativeFlight(int i) { return ACTIONS[i]==Talents.FLIGHT && minecraft.player.isCreative(); }
    private int remaining(int i) { return nativeFlight(i) ? 0 : data().cooldown(ACTIONS[i]); }
    private boolean active(int i) { return data().running(ACTIONS[i]); }
    private boolean locked(int i) { return !nativeFlight(i) && !data().learned(ACTIONS[i]); }
    private boolean available(int i) { return nativeFlight(i) || data().ready(ACTIONS[i]); }

    private String sub(int index) {
        int id=ACTIONS[index];
        if (nativeFlight(index)) return tr("hud.creative");
        if (locked(index)) return tr("wheel.view");
        if (remaining(index)>0) return ((remaining(index)+19)/20)+"s";
        if (active(index)) return tr(id==Talents.FLIGHT?"wheel.land":"talent.off");
        if (id==Talents.FOOD) return tr("wheel.menu");
        if (!available(index)) return tr("wheel.short");
        var cost=AbilityCost.of(id);
        return tr(cost.perSecond()>0?"wheel.sec":"wheel.use",cost.start());
    }

    private void aim(double x,double y) {
        double dx=x-cx,dy=y-cy;
        selected=dx*dx+dy*dy<radius*radius*.116 ? -1 :
                Math.floorMod((int)Math.floor(Math.atan2(dx,-dy)/STEP+.5),8);
    }
    @Override public void mouseMoved(double x,double y) { aim(x,y); }

    private void commit() {
        if (done) return;
        done=true;
        if (selected >= 0) {
            int id=ACTIONS[selected];
            if (locked(selected) || id==Talents.FOOD) {
                // Locked slots are shortcuts to a quote. Releasing Alt cannot buy anything.
                minecraft.setScreen(WorkshopScreen.ability(id));
                return;
            }
            FromDustClient.use(data(),id);
        }
        onClose();
    }
    @Override public boolean keyReleased(int key,int scan,int mods) {
        if (FromDustClient.WHEEL.matches(key,scan)) { commit(); return true; }
        return super.keyReleased(key,scan,mods);
    }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        if (key>=GLFW.GLFW_KEY_1 && key<=GLFW.GLFW_KEY_8) {
            selected=key-GLFW.GLFW_KEY_1;
            return true;
        }
        if (key==GLFW.GLFW_KEY_ENTER) { commit(); return true; }
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean mouseReleased(double x,double y,int button) {
        if (FromDustClient.WHEEL.matchesMouse(button)) { aim(x,y); commit(); return true; }
        return super.mouseReleased(x,y,button);
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if(button==0) { aim(x,y); commit(); return true; }
        if(button==1) { onClose(); return true; }
        return super.mouseClicked(x,y,button);
    }
    @Override public void tick() {
        if (minecraft.player==null || !Gathering.benefits(minecraft.player)) onClose();
    }

    private void arc(GuiGraphics g, double lo, double hi, double start, double end, int color) {
        var out=g.bufferSource().getBuffer(RenderType.gui());
        var pose=g.pose().last().pose();
        int steps=(int)Math.ceil((end-start)*16);
        for(int j=0;j<steps;j++) {
            double a=start+(end-start)*j/steps, b=start+(end-start)*(j+1)/steps;
            double ax=Math.sin(a), ay=-Math.cos(a), bx=Math.sin(b), by=-Math.cos(b);
            out.addVertex(pose,(float)(cx+hi*ax),(float)(cy+hi*ay),0).setColor(color);
            out.addVertex(pose,(float)(cx+lo*ax),(float)(cy+lo*ay),0).setColor(color);
            out.addVertex(pose,(float)(cx+lo*bx),(float)(cy+lo*by),0).setColor(color);
            out.addVertex(pose,(float)(cx+hi*bx),(float)(cy+hi*by),0).setColor(color);
        }
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        if(minecraft.player==null) return;
        g.fillGradient(0,0,width,height,0x67060E14,0x9910191E);
        arc(g,0,radius+3,0,2*Math.PI,0xDA081015);
        arc(g,0,radius*.36,0,2*Math.PI,0xFB0E1A21);
        arc(g,radius*.36,radius*.36+1,0,2*Math.PI,selected>=0?GREEN:EDGE);
        for(int i=0;i<8;i++) {
            double a=(i-.5)*STEP+.013, b=(i+.5)*STEP-.013;
            boolean focus=selected==i;
            int fill=focus?(locked(i)?0xFF443629:available(i)?0xFF23534E:0xFF493437):locked(i)?0xEF141D23:0xFA1B2D35;
            arc(g,radius*.36+3,radius-2,a,b,fill);
            arc(g,radius-2,radius,a,b,focus?(locked(i)?GOLD:available(i)?GREEN:RED):active(i)?GOLD:EDGE);
        }
        g.flush();
        for(int i=0;i<8;i++){
            int ix=cx+(int)Math.round(Math.sin(STEP*i)*radius*.7);
            int iy=cy-(int)Math.round(Math.cos(STEP*i)*radius*.7);
            if (locked(i)) {
                int tint = selected==i ? GOLD : FAINT;
                rect(g,ix-4,iy-10,8,6,tint);
                rect(g,ix-2,iy-8,4,4,DEEP);
                rect(g,ix-6,iy-5,12,8,tint);
                rect(g,ix-1,iy-3,2,4,DEEP);
                center(g,tr("wheel."+i),ix,iy+6,tint,44);
                continue;
            }
            icon(g,ICONS[i],ix-8,iy-15);
            String text=remaining(i)>0 && !active(i) ? sub(i) : tr("wheel."+i);
            center(g,text,ix,iy+4,selected==i?GREEN:active(i)?GOLD:!available(i)?MUTED:PAPER,44);
        }
        if(selected<0) {
            spark(g,cx-5,cy-14);
            center(g,tr("wheel.cancel"),cx,cy+4,MUTED,58);
        } else {
            center(g,tr("wheel."+selected),cx,cy-11,PAPER,58);
            center(g,sub(selected),cx,cy+3,locked(selected)?GOLD:available(selected)?GREEN:RED,58);
        }
        String tip=tr("wheel.help",FromDustClient.WHEEL.getTranslatedKeyMessage().getString());
        int color=PAPER;
        if (selected>=0) {
            int id=ACTIONS[selected];
            if (nativeFlight(selected)) {
                tip=tr("talent.creative_flight");
                color=GREEN;
            } else if (locked(selected)) {
                tip=tr("wheel.locked",AbilityCost.of(id).unlock(),fee(id));
                color=GOLD;
            } else if (active(selected)) {
                tip=tr("wheel.stop",fee(id));
                color=GREEN;
            } else if (id==Talents.FOOD) tip=tr("talent.per_recipe");
            else if (remaining(selected)==0 && !available(selected)) {
                tip=tr("talent.short",data().useCost(id)-data().dust());
                color=RED;
            } else tip=fee(id);
        }
        var net=data().netExact();
        String wallet=tr("wheel.wallet",number(data().balance()),data().upkeep(),signedRate(net));
        int bar=Math.min(width-6,font().width(wallet)+12);
        rect(g,cx-bar/2,3,bar,15,0xDA081015);
        center(g,wallet,cx,6,net.signum()<0?GOLD:PAPER,width-18);
        bar=Math.min(width-6,font().width(tip)+12);
        rect(g,cx-bar/2,height-21,bar,15,0xDA081015);
        center(g,tip,cx,height-18,color,width-24);
    }
}
