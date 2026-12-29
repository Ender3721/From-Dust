package dev.ender3721.mcmod.client;

import dev.ender3721.mcmod.Gear;
import dev.ender3721.mcmod.IncrementForge;
import dev.ender3721.mcmod.Progress;
import dev.ender3721.mcmod.Reforging;
import java.math.BigInteger;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import static dev.ender3721.mcmod.client.Ui.*;

public final class ForgeScreen extends AbstractContainerScreen<IncrementForge.Menu> {
    private static final int VIOLET=0xFFCF9AFF;
    private final Action[] buttons=new Action[4];

    public ForgeScreen(IncrementForge.Menu menu,Inventory inv,Component title) {
        super(menu,inv,title);
        imageWidth=248;
        imageHeight=220;
    }
    @Override protected void init() {
        super.init();
        for (int i=0;i<4;i++) buttons[i]=addRenderableWidget(new Action(i));
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        var input=menu.input();
        var purse=Progress.of(minecraft.player).balance();
        for (Action a:buttons) {
            a.price=input.isEmpty()?BigInteger.ZERO:a.n==0?BigInteger.valueOf(Reforging.repairCost(input)):Reforging.cost(Reforging.level(input),a.n);
            a.active=a.price.signum()>0 && a.price.compareTo(purse)<=0 && menu.getCarried().isEmpty();
        }
        super.render(g,mx,my,partial);
        for (Action a:buttons) if (a.isMouseOver(mx,my) && !input.isEmpty()) {
            var piece=Gear.piece(input);
            if (piece==null) break;
            Component line=a.n==0 ? Component.translatable("mcmod.anvil.restore",input.getDamageValue())
                    : Reforging.summary(piece.kind(),a.n);
            Component tail=a.n==0 ? Component.translatable("mcmod.anvil.keep")
                    : Component.translatable("mcmod.anvil.plus",Reforging.durabilityStep(input)*a.n);
            g.renderComponentTooltip(font,List.of(line,tail,Component.translatable("mcmod.anvil.price",a.price.bitLength()>63?"+∞":a.price.toString())
                    .withStyle(a.active?net.minecraft.ChatFormatting.GOLD:net.minecraft.ChatFormatting.GRAY)),mx,my);
            return;
        }
        renderTooltip(g,mx,my);
    }
    @Override protected void renderLabels(GuiGraphics g,int mx,int my) {}
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my) {
        int x=leftPos,y=topPos;
        rect(g,x+3,y+3,imageWidth,imageHeight,0x55000000);
        rect(g,x,y,imageWidth,imageHeight,INK);
        rect(g,x,y,imageWidth,2,VIOLET);
        rect(g,x+8,y+24,232,58,PANEL);
        icon(g,IncrementForge.BLOCK.get(),x+8,y+5);
        label(g,title.getString(),x+29,y+9,PAPER,126);
        right(g,tr("anvil.wallet",number(Progress.of(minecraft.player).balance())),x+239,y+9,GOLD,86);
        rect(g,x+15,y+34,26,26,VIOLET);
        rect(g,x+16,y+35,24,24,DEEP);
        ItemStack input=menu.input();
        var piece=Gear.piece(input);
        if (piece==null) {
            center(g,"+",x+28,y+43,VIOLET,18);
            label(g,tr("anvil.insert"),x+50,y+34,PAPER,186);
            label(g,tr("anvil.shift"),x+50,y+49,MUTED,186);
            label(g,tr("anvil.keep"),x+50,y+65,GREEN,186);
        } else {
            label(g,input.getHoverName().getString(),x+49,y+31,PAPER,113);
            right(g,tr("anvil.rank",magnitude(Reforging.level(input))),x+234,y+31,VIOLET,68);
            int max=input.getMaxDamage(),left=max-input.getDamageValue();
            label(g,tr("anvil.wear",left,max),x+49,y+45,GREEN,183);
            progress(g,x+49,y+57,184,2,left/(double)max,GREEN);
            int n=1;
            for (var a:buttons) if(a.n>0 && a.isHoveredOrFocused()) n=a.n;
            label(g,Reforging.summary(piece.kind(),n).getString(),x+15,y+67,VIOLET,145);
            right(g,tr("anvil.plus",n*Reforging.durabilityStep(input)),x+234,y+67,MUTED,74);
        }
        var rank=piece==null?Progress.of(minecraft.player).dustBonus():Reforging.level(input);
        center(g,tr(piece==null?"anvil.yield":"anvil.piece",magnitude(rank)),x+124,y+122,
                piece==null?MUTED:GREEN,228);
        for(int i=1;i<menu.slots.size();i++) {
            var s=menu.slots.get(i);
            rect(g,x+s.x-1,y+s.y-1,18,18,i<28?EDGE:0xFF705799);
            rect(g,x+s.x,y+s.y,17,17,DEEP);
        }
        for (int dx:new int[]{22,225}) {
            rect(g,x+dx,y+140,1,69,EDGE);
            for (int dy:new int[]{145,174,203}) {
                rect(g,x+dx-2,y+dy-2,5,5,INK);
                rect(g,x+dx-1,y+dy-1,3,3,dy==174?VIOLET:COPPER);
            }
        }
    }
    private final class Action extends AbstractButton {
        final int id,n;
        BigInteger price=BigInteger.ZERO;
        Action(int index) {
            super(leftPos+8+index*59,topPos+87,55,30,Component.literal(index==0?tr("anvil.repair"):
                    tr("anvil.forge",index==1?1:index==2?10:100)));
            id=index;
            n=switch(index){case 0->0;case 1->1;case 2->10;default->100;};
        }
        @Override public void onPress() {
            if (active) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id);
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial) {
            int color=id==0?GREEN:VIOLET;
            boolean hover=active && isHoveredOrFocused();
            rect(g,getX(),getY(),55,30,hover?color:active?(id==0?TEAL:0xFF41335A):PANEL);
            rect(g,getX(),getY()+28,55,2,active?color:EDGE);
            center(g,getMessage().getString(),getX()+27,getY()+4,hover?INK:active?PAPER:MUTED,51);
            center(g,price.signum()==0?"—":number(price),getX()+27,getY()+16,hover?INK:active?GOLD:FAINT,51);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }
}
