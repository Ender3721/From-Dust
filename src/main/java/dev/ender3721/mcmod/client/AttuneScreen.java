package dev.ender3721.mcmod.client;

import static dev.ender3721.mcmod.client.Ui.*;
import dev.ender3721.mcmod.FinalEnchantments;
import dev.ender3721.mcmod.FinalEnchantments.Mode;
import dev.ender3721.mcmod.Progress;
import dev.ender3721.mcmod.Relics;
import dev.ender3721.mcmod.WorkshopNet;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.enchantment.Enchantment;
import net.neoforged.neoforge.network.PacketDistributor;

public final class AttuneScreen extends Screen {
    private List<Mode> rows=List.of();
    private int x,y,w,h;
    public AttuneScreen() { super(Component.translatable("mcmod.attune.title")); }
    @Override public boolean isPauseScreen() { return false; }
    @Override protected void init() {
        rows=FinalEnchantments.modes(minecraft.player);
        w=Math.min(320,width-12);
        int rowHeight=Math.min(25, (height-82)/Math.max(1,rows.size()));
        h=70+Math.max(52,rows.size()*rowHeight);
        x=(width-w)/2;
        y=(height-h)/2;
        for(int i=0;i<rows.size();i++) {
            addRenderableWidget(new Row(x+8,y+42+rowHeight*i,w-16,rowHeight-1,rows.get(i)));
        }
        addRenderableWidget(new Row(x+w-26,y+5,19,17,null));
    }

    @Override public void tick() {
        var p=minecraft.player;
        if(p==null || !p.isAlive() || p.isSpectator()) {
            onClose();
            return;
        }
        if(!rows.equals(FinalEnchantments.modes(p))) rebuildWidgets();
    }

    @Override public boolean keyPressed(int key,int scan,int mods) {
        if(FromDustClient.ATTUNE.matches(key,scan) || minecraft.options.keyInventory.matches(key,scan)) {
            onClose();
            return true;
        }
        int i=key-org.lwjgl.glfw.GLFW.GLFW_KEY_1;
        if(i>=0 && i<rows.size()) {
            select(rows.get(i));
            return true;
        }
        return super.keyPressed(key,scan,mods);
    }
    private void select(Mode row) {
        if(row==null) { onClose(); return; }
        PacketDistributor.sendToServer(new WorkshopNet.Order(WorkshopNet.ATTUNE,row.id(),row.expected()));
    }

    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial) {
        g.fillGradient(0,0,width,height,0x90050D14,0xB5071215);
        rect(g,x+2,y+3,w,h,0x7F000000);
        rect(g,x,y,w,h,INK);
        rect(g,x,y,w,2,GREEN);
        icon(g,Relics.FINAL.get(),x+9,y+6);
        label(g,title.getString(),x+32,y+9,PAPER,w-68);
        if(rows.isEmpty()) {
            rect(g,x+8,y+30,w-16,64,PANEL);
            center(g,tr("attune.empty"),x+w/2,y+48,GOLD,w-22);
            center(g,tr("attune.unenchanted"),x+w/2,y+65,MUTED,w-22);
        } else {
            label(g,tr("attune.active"),x+65,y+28,GREEN,w/2-65);
            label(g,tr("attune.choose"),x+8+(w-16)/2+32,y+28,GOLD,w/2-48);
        }
        rect(g,x+8,y+h-23,w-16,1,EDGE);
        label(g,tr("attune.hint"),x+10,y+h-16,MUTED,w-20);
    }

    private final class Row extends AbstractButton {
        final Mode row;
        Row(int x,int y,int width,int height,Mode row) {
            super(x,y,width,height,row==null?Component.translatable("mcmod.close"):
                    Component.literal(tr("attune."+row.slot())+" "+name(row,false)+" → "+name(row,true)));
            this.row=row;
        }
        static String name(Mode row,boolean next) {
            return Enchantment.getFullname(next ? row.next() : row.active(),10).getString();
        }
        @Override public void onPress() { select(row); }
        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial) {
            int x=getX(),y=getY(),w=getWidth(),h=getHeight(),base=y+(h-9)/2;
            boolean hover=isHoveredOrFocused();
            if(row==null) {
                if(hover) rect(g,x,y,w,h,EDGE);
                center(g,"×",x+w/2,base,hover?PAPER:MUTED,w);
                return;
            }
            rect(g,x,y,w,h,hover?TEAL:PANEL);
            rect(g,x,y,2,h,hover?GOLD:EDGE);
            g.renderItem(row.stack(),x+6,y+(h-16)/2);
            label(g,tr("attune."+row.slot()),x+26,base,MUTED,28);
            label(g,name(row,false),x+57,base,GREEN,w/2-47);
            center(g,"→",x+w/2+20,base,hover?GOLD:FAINT,16);
            label(g,name(row,true),x+w/2+32,base,hover?GOLD:PAPER,w/2-37);
        }
    }
}
