package dev.ender3721.mcmod.client;

import static dev.ender3721.mcmod.client.Ui.*;

import dev.ender3721.mcmod.*;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Only expose destinations in this dimension that the player has actually unlocked. */
public final class CompassScreen extends Screen {
    private int[] routes;
    private int x,y,w,h,step;

    public CompassScreen() { super(Component.translatable("mcmod.nav.title")); }

    static void registerNeedle() {
        ItemProperties.register(Relics.COMPASS.get(), McMod.id("bearing"), (stack,world,entity,seed) -> {
            var player = Minecraft.getInstance().player;
            if (player == null || (entity != null && entity != player)) return 0;
            var p = Progress.of(player);
            if (!tracking(player,p)) return 0;
            int frame = Math.floorMod(Math.round(bearing(player,p) * (32F/360F)),32);
            return (frame + 1) / 32F;
        });
    }

    public static boolean tracking(Player player, Progress p) {
        return p.destination() != null && player.level().dimension().location().toString().equals(p.dimension())
                && Compass.available(player.level(), p, p.route()==Compass.ROOM ? Compass.STRONGHOLD : p.route());
    }

    public static double horizontal(Player player, Progress data) {
        var pos = data.destination();
        return Math.hypot(pos.getX()+.5-player.getX(), pos.getZ()+.5-player.getZ());
    }

    public static int distance(Player player, Progress data) {
        double horizontal = horizontal(player, data);
        return (int)Math.round(Compass.knowsHeight(data)
                ? Math.hypot(horizontal, data.destination().getY()-player.getY()) : horizontal);
    }

    private Component labelFor(int route) {
        return minecraft.level.dimension()==Domain.KEY && route==Compass.HOME
                ? Component.translatable("mcmod.nav.landing") : Compass.label(route);
    }

    public static float bearing(Player player, Progress p) {
        var dest = p.destination();
        double dx = dest.getX()+.5-player.getX(), dz = dest.getZ()+.5-player.getZ();
        return Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-dx,dz)) - player.getYRot());
    }

    private Progress data() { return Progress.of(minecraft.player); }
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        routes = Compass.options(minecraft.level,data());
        w = Math.min(292,width-12);
        step = Math.clamp((height-102)/routes.length,17,26);
        h = 94 + routes.length*step;
        x = (width-w)/2;
        y = (height-h)/2;
        for (int i=0; i<routes.length; ++i) {
            int route = routes[i];
            addRenderableWidget(new Option(x+8,y+49+i*step,w-16,step-1,route,i+1,labelFor(route)));
        }
        addRenderableWidget(new Option(x+w-24,y+5,17,17,-2,0,Component.translatable("mcmod.close")));
        addRenderableWidget(new Option(x+w-75,y+h-25,67,18,Compass.CLEAR,0,Component.translatable("mcmod.nav.clear")));
    }

    @Override public void tick() {
        if (minecraft.player == null || !minecraft.player.isAlive() || !minecraft.player.isHolding(Relics.COMPASS.get())) {
            onClose();
            return;
        }
        if (!Arrays.equals(routes, Compass.options(minecraft.level,data()))) rebuildWidgets();
    }

    private void select(int route) {
        if (route != -2)
            PacketDistributor.sendToServer(new WorkshopNet.Order(WorkshopNet.NAVIGATE,route,0));
        onClose();
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (FromDustClient.NAV.matches(key,scan) || minecraft.options.keyInventory.matches(key,scan)) {
            onClose();
            return true;
        }
        int row = key-GLFW.GLFW_KEY_1;
        if (row >= 0 && row < routes.length) {
            select(routes[row]);
            return true;
        }
        return super.keyPressed(key,scan,modifiers);
    }

    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial) {
        g.fillGradient(0,0,width,height,0x90050D14,0xB5071215);
        rect(g,x+2,y+3,w,h,0x7F000000);
        rect(g,x,y,w,h,INK);
        rect(g,x,y,w,2,GREEN);
        icon(g,Relics.COMPASS.get(),x+9,y+7);
        label(g,title.getString(),x+31,y+10,PAPER,100);
        int score = data().exploration.score();
        String dimension = minecraft.level.dimension()==Domain.KEY ? "domain" : minecraft.level.dimension()==Level.NETHER ? "nether" :
                minecraft.level.dimension()==Level.END ? "end":"world";
        right(g,tr("nav."+dimension)+"   "+tr("explore.score",score,Exploration.FINISH),
                x+w-30,y+10,GOLD,w-128);
        int bar = (w-12)/Exploration.FINISH;
        for(int i=0;i<Exploration.FINISH;i++)
            rect(g,x+8+i*bar,y+27,bar-4,3,i<score ? GREEN:i==score ? GOLD:EDGE);
        boolean domain = minecraft.level.dimension()==Domain.KEY;
        String next = domain ? tr("nav.domain.exit") : tr("explore.step."+score);
        label(g,next,x+10,y+35,score==Exploration.FINISH ? GREEN:GOLD,w-20);
        int bottom = y+h-41;
        rect(g,x+8,bottom,w-16,1,EDGE);
        String subtitle = domain ? tr("nav.domain.hint") : score==0 ? tr("explore.first") :
                score < Exploration.FINISH ? tr("explore.rule") : tr("explore.all");
        label(g,subtitle,x+10,bottom+7,GREEN,w-90);
        int seconds = (data().searchCooldown()+19)/20;
        label(g,seconds>0 ? tr("compass.cooldown",seconds) : tr("nav.keys"),x+10,bottom+20,MUTED,w-90);
    }

    private static Item symbol(int route) {
        return switch(route) {
            case Compass.MINE -> Items.RAIL;
            case Compass.MANSION -> Items.TOTEM_OF_UNDYING;
            case Compass.TEMPLE -> Items.CHISELED_SANDSTONE;
            case Compass.VILLAGE -> Items.BELL;
            case Compass.RUIN -> Items.CRYING_OBSIDIAN;
            case Compass.HOME -> Items.RED_BED;
            case Compass.FORTRESS -> Items.BLAZE_ROD;
            case Compass.STRONGHOLD -> Items.ENDER_EYE;
            case Compass.CRYSTAL -> Items.END_CRYSTAL;
            case Compass.DRAGON -> Items.DRAGON_EGG;
            default -> Relics.COMPASS.get();
        };
    }

    private final class Option extends AbstractButton {
        private final int route,number;
        Option(int x,int y,int w,int h,int route,int number,Component title) {
            super(x,y,w,h,title);
            this.route=route;
            this.number=number;
        }
        @Override public void onPress() { select(route); }
        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial) {
            int x=getX(),y=getY(),w=getWidth();
            boolean hover=isHoveredOrFocused();
            if (route<0) {
                if (hover || route==Compass.CLEAR) rect(g,x,y,w,getHeight(),hover ? EDGE:PANEL);
                center(g,route==-2 ? "×" : getMessage().getString(),x+w/2,y+4,hover ? PAPER:MUTED,w-3);
                return;
            }
            boolean active = tracking(minecraft.player,data()) && data().selectedRoute()==route;
            var journal = data().exploration;
            boolean stepNow = journal.inRightWorld(minecraft.level) && journal.current(route);
            boolean done = journal.completed(route) && !(route==Compass.RUIN && minecraft.level.dimension()==Level.NETHER);
            int h=getHeight(), baseline=y+(h-9)/2;
            rect(g,x,y,w,h,hover ? EDGE:active ? TEAL:PANEL);
            if (active || hover || stepNow) rect(g,x,y,2,h,active ? GREEN:GOLD);
            label(g,Integer.toString(number),x+7,baseline,FAINT,8);
            icon(g,symbol(route),x+20,y+(h-16)/2);
            label(g,getMessage().getString(),x+42,baseline,active ? GREEN:stepNow ? GOLD:PAPER,w/2-33);
            String hint = minecraft.level.dimension()==Domain.KEY ? tr("nav.domain.hint") : tr("nav.hint."+route);
            if (route==Compass.AUTO) {
                int next = Compass.automatic(minecraft.level,data());
                hint = next==Compass.AUTO ? tr("explore.locked") : tr("explore.auto", labelFor(next).getString());
            } else if (done) hint = tr("explore.done");
            if (active) {
                int meters = distance(minecraft.player, data());
                hint = Compass.knowsHeight(data()) ? tr("nav.current3d",meters,data().destination().getY())
                        : tr("nav.horizontal",meters);
            }
            right(g,hint,x+w-9,baseline,active || done ? GREEN:hover ? PAPER:MUTED,w/2-18);
        }
    }
}
