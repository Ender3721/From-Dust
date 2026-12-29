package dev.ender3721.mcmod.client;

import static dev.ender3721.mcmod.client.Ui.*;

import dev.ender3721.mcmod.Gear;
import dev.ender3721.mcmod.PackData;
import dev.ender3721.mcmod.PackMenu;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public final class PackScreen extends AbstractContainerScreen<PackMenu> {
    private final int accent;
    private Action store;
    public PackScreen(PackMenu menu, Inventory inventory, Component title) {
        super(menu,inventory,title);
        imageWidth=176;
        imageHeight=232;
        accent=0xFF000000|Gear.color(menu.kind.rank);
    }

    @Override protected void init() {
        super.init();
        if (menu.pages()>1) {
            for(int i=0;i<menu.pages();i++) addRenderableWidget(new Action(7+i*14,13,i,Integer.toString(i+1)));
        }
        store=addRenderableWidget(new Action(121,48,PackMenu.DEPOSIT,tr("pack.deposit")));
    }

    private void choose(int n) {
        if (n<0 || n>=menu.pages() && n!=PackMenu.DEPOSIT || n==menu.page()) return;
        if (n!=PackMenu.DEPOSIT) menu.clickMenuButton(minecraft.player,n);
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId,n);
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if (menu.pages()>1 && vertical!=0) {
            choose(Math.floorMod(menu.page()+(vertical>0?-1:1),menu.pages()));
            return true;
        }
        return super.mouseScrolled(x,y,horizontal,vertical);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if (menu.pages()>1 && (key==GLFW.GLFW_KEY_PAGE_UP || key==GLFW.GLFW_KEY_PAGE_DOWN)) {
            choose(Math.floorMod(menu.page()+(key==GLFW.GLFW_KEY_PAGE_UP?-1:1),menu.pages()));
            return true;
        }
        return super.keyPressed(key,scan,modifiers);
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        super.render(g,mx,my,partial);
        if (store.isHovered()) g.renderTooltip(font,Component.translatable("mcmod.pack.deposit_tip"),mx,my);
        else renderTooltip(g,mx,my);
    }

    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my) {
        int x=leftPos,y=topPos;
        rect(g,x+2,y+2,imageWidth,imageHeight,0x77000000);
        rect(g,x,y,imageWidth,imageHeight,INK);
        rect(g,x,y,imageWidth,2,accent);
        label(g,title.getString(),x+7,y+7,PAPER,102);
        right(g,menu.data().used()+" / "+menu.kind.size,x+169,y+7,accent,58);
        progress(g,x+7,y+18,162,1,menu.data().used()/(double)menu.kind.size,accent);
        for(var slot:menu.slots) {
            if (!slot.isActive()) continue;
            int sx=x+slot.x,sy=y+slot.y;
            int border=menu.locked(slot)?accent:slot.index<PackData.PAGE?EDGE:0xFF304149;
            rect(g,sx-1,sy-1,18,18,border);
            rect(g,sx,sy,17,17,slot.index<PackData.PAGE?0xFF15242C:DEEP);
        }
        if (menu.pages()==1) {
            label(g,tr(menu.kind.unlimited?"pack.unlimited":"pack.normal"),x+8,y+135,accent,110);
        }
    }

    @Override protected void renderLabels(GuiGraphics g,int mx,int my) {}

    @Override protected void renderSlot(GuiGraphics g,Slot slot) {
        if (slot.index>=PackData.PAGE || !menu.kind.unlimited || !slot.hasItem()) {
            super.renderSlot(g,slot);
            return;
        }
        BigInteger count=menu.count(slot.index);
        if (count.compareTo(BigInteger.valueOf(slot.getItem().getCount()))<=0) {
            super.renderSlot(g,slot);
            return;
        }
        var sample=slot.getItem().copyWithCount(1);
        g.renderItem(sample,slot.x,slot.y);
        g.renderItemDecorations(font,sample,slot.x,slot.y);
        String label=abbreviate(count);
        float scale=Math.min(.88F,17F/font.width(label));
        g.pose().pushPose();
        g.pose().translate(slot.x+17,slot.y+17,210);
        g.pose().scale(scale,scale,1);
        g.drawString(font,label,-font.width(label),-9,GREEN,true);
        g.pose().popPose();
    }

    static String abbreviate(BigInteger count) {
        String digits=count.toString();
        if (digits.length()<=3) return digits;
        int n=(digits.length()-1)/3;
        if (n>=6) return digits.charAt(0)+"e"+(digits.length()-1);
        String main=digits.substring(0,digits.length()-3*n);
        if (main.length()==1 && digits.charAt(1)!='0') main += "."+digits.charAt(1);
        return main+"kMBTQ".charAt(n-1);
    }

    @Override protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var lines=new ArrayList<>(super.getTooltipFromContainerItem(stack));
        if (hoveredSlot!=null && hoveredSlot.index<PackData.PAGE && menu.kind.unlimited)
            lines.add(Math.min(lines.size(),1),Component.translatable("mcmod.pack.count",menu.count(hoveredSlot.index).toString())
                    .withStyle(s -> s.withColor(GREEN & 0xFFFFFF)));
        return lines;
    }

    private final class Action extends AbstractButton {
        private final int action;
        Action(int x,int w,int action,String text) {
            super(leftPos+x,topPos+131,w,16,Component.literal(text));
            this.action=action;
        }
        @Override public void onPress() { choose(action); }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial) {
            boolean on=action==menu.page();
            int tint=on ? accent : isHoveredOrFocused() ? EDGE : action==PackMenu.DEPOSIT?TEAL:PANEL;
            rect(g,getX(),getY(),getWidth(),16,tint);
            center(g,getMessage().getString(),getX()+getWidth()/2,getY()+3,on?INK:action==PackMenu.DEPOSIT?GREEN:PAPER,getWidth()-2);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }
}
