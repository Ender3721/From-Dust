package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Playtest.*;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;

final class LordCheck {
    static BlockPos chest,base;
    static DomainLord boss;
    static ServerPlayer visitor;
    static float hp;
    static boolean red,blue,resolved;
    static int before;
    static void use(ServerPlayer p) {
        p.setShiftKeyDown(true);
        p.getMainHandItem().use(p.serverLevel(),p,InteractionHand.MAIN_HAND);
        p.setShiftKeyDown(false);
    }
    private static void setup(ServerPlayer p) {
        var world=p.serverLevel();
        var d=Progress.of(p);
        while(d.stage()<7)d.advance(Economy.Skill.ARM);
        for(int i=0;i<6;i++)d.advance(Economy.Skill.GUARD);
        d.earn(1_000_000_000);
        require(d.temper(120,d.receipt()),"personal fight scaling");
        Combat.apply(p);p.setHealth(p.getMaxHealth());
        var a=Relics.III.get();
        var b=Items.OBSIDIAN;
        var input=CraftingInput.of(3,3,List.of(a,b,a,b,Items.ENDER_EYE,b,a,b,a).stream().map(ItemStack::new).toList());
        var recipe=world.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,input,world).orElseThrow();
        var seal=recipe.value().assemble(input,p.registryAccess());
        require(seal.is(Relics.SEAL.get()) && seal.getCount()==1,"real seal recipe");
        seal.setCount(3);p.setItemInHand(InteractionHand.MAIN_HAND,seal);
        use(p);
        require(seal.getCount()==3 && DomainLord.summon(p).equals("dragon"),"no summon before dragon");
        Deed.DRAGON.award(p);
        require(Tuning.cores(p)==1,"first core");
        use(p);
        require(seal.getCount()==3 && DomainLord.summon(p).equals("plot"),"not consumed outside plot");
        var wither=EntityType.WITHER.create(world);
        wither.setNoAi(true);
        wither.setPos(p.getX()+8,p.getY()+2,p.getZ());
        world.addFreshEntity(wither);
        require(wither.hurt(p.damageSources().playerAttack(p),20000) && wither.isDeadOrDying(),"actual wither kill");
        require(world.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(2),
                i->i.getItem().is(Relics.CORE.get())).size()==1,"one core from wither at killer");
        WorkshopNet.sync(p,false);
    }
    private static void begin(ServerPlayer p) {
        var world=p.serverLevel();
        require(world.dimension()==Domain.KEY,"in domain");
        var plot=DomainPlots.get(world).plot(p.getUUID());
        base=plot.landing();
        chest=base.offset(2,0,2);
        world.setBlockAndUpdate(chest,Blocks.CHEST.defaultBlockState());
        ((ChestBlockEntity)world.getBlockEntity(chest)).setItem(0,new ItemStack(Items.DIAMOND,4));
        DomainCheck.place(p,world,chest.above(),Economy.Line.SOIL,0,"produce");
        DomainCheck.guest=UUID.randomUUID();
        visitor=DomainCheck.guest(p,world);
        visitor.setPos(base.getCenter());
        Progress.of(visitor).mark(Deed.DRAGON);
        require("plot".equals(DomainLord.summon(visitor)),"cannot summon on another player's land");
        require(Tuning.cores(p)==2,"wither drop collected");
        p.setYRot(0);p.setXRot(0);
        use(p);
        require(p.getMainHandItem().getCount()==2,"one seal spent");
        use(p);
        var bosses=world.getEntitiesOfClass(DomainLord.class,new AABB(base).inflate(50));
        require(bosses.size()==1 && p.getMainHandItem().getCount()==2,"cannot double summon");
        boss=bosses.getFirst();
        require(boss.ownedBy(p) && boss.distanceTo(p)>7,"boss bound at a distance");
        require(!boss.hurt(visitor.damageSources().playerAttack(visitor),5000),"other player cannot steal kill");
        hp=p.getHealth();
    }
    private static void fight(ServerPlayer p) {
        require(boss.isAlive() && p.isAlive(),"fight underway "+boss.cast());
        if(boss.cast()==1 && !red)red=true;
        if(red && boss.cast()==0 && !resolved) {
            resolved=true;
            require(p.getHealth()<hp && visitor.getHealth()==visitor.getMaxHealth(),"only owner hurt in red circle");
            boss.setHealth(boss.getMaxHealth()*.50F);
            require(boss.phase()==2,"phase two");
        }
        if(boss.cast()==2 && !blue)blue=true;
    }
    private static void kill(ServerPlayer p) {
        var w=p.serverLevel();
        require(red && resolved && blue && boss.cast()==0,"red and cyan attacks resolved");
        var box=(ChestBlockEntity)w.getBlockEntity(chest);
        require(box.getItem(0).getCount()==4 && box.getItem(0).is(Items.DIAMOND)
                && w.getBlockEntity(chest.above()) instanceof MillEntity,"machine and stock intact");
        boss.setHealth(boss.getMaxHealth()*.18F);
        require(boss.phase()==3,"phase three");
        before=Tuning.cores(p);
        require(boss.hurt(p.damageSources().playerAttack(p),1_000_000) && boss.isDeadOrDying(),"defeated domain lord");
        require(w.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(2),
                i->i.getItem().is(Relics.CORE.get())).size()==1,"one core at summoner's feet");
    }
    static void tick() {
        switch(ticks) {
            case 1 -> server(LordCheck::setup);
            case 14 -> server(p->{require(Tuning.cores(p)==2,"wither loot");Domain.enter(p,false);});
            case 33 -> {mc.player.setYRot(0);mc.player.setXRot(2);}
            case 39 -> server(LordCheck::begin);
            case 45 -> {mc.getToasts().clear();mc.gui.getChat().clearMessages(true);}
            case 58 -> capture("v6-lord");
            case 108 -> {mc.player.setXRot(13);mc.player.setYRot(0);}
            case 132 -> capture("v6-lord-red");
            case 159,177,200,225,251 -> server(LordCheck::fight);
            case 228 -> capture("v6-lord-blue");
            case 271 -> server(LordCheck::kill);
            case 290 -> server(p->{
                require(Tuning.cores(p)==before+1,"exactly one personal boss reward");
                use(p);
                require(p.getMainHandItem().getCount()==1,"second challenge allowed after defeat");
                boss=p.serverLevel().getEntitiesOfClass(DomainLord.class,new AABB(base).inflate(50),
                        DomainLord::isAlive).getFirst();
                require(Domain.leave(p),"owner left plot");
            });
            case 315 -> {
                require(boss.isRemoved() && Tuning.cores(mc.player)==before+1,"abandoned fight cleaned without extra drop");
                key(GLFW.GLFW_KEY_G);
            }
            case 322 -> mc.screen.keyPressed(GLFW.GLFW_KEY_6,0,0);
            case 327 -> click(43,189);
            case 333 -> {capture("v6-lord-guide");mc.screen.onClose();}
            case 340 -> finish();
        }
        if(ticks>55 && ticks<158 && ticks%8==0)server(LordCheck::fight);
    }
}
