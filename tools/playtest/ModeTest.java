package dev.ender3721.mcmod;
import static dev.ender3721.mcmod.Playtest.*;
import static dev.ender3721.mcmod.Economy.Mode.*;
import net.minecraft.core.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.server.level.ServerPlayer;
import org.lwjgl.glfw.GLFW;
final class ModeTest {
    static BlockPos pos;
    static MillEntity mill;
    static void use(ServerPlayer p, Item main, Item off) {
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(main));
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(off));
        p.setShiftKeyDown(true);
        var hit=new BlockHitResult(pos.getCenter().add(0,.5,0), Direction.UP,pos,false);
        p.gameMode.useItemOn(p,p.serverLevel(),p.getMainHandItem(),InteractionHand.MAIN_HAND,hit);
        p.setShiftKeyDown(false);
    }
    static void tick() {
        if(ticks>150) throw new AssertionError("timeout");
        switch(ticks) {
            case 1 -> {
                server(p-> {
                    var d=Progress.of(p);for (int i=0;i<5;i++)d.advance(Economy.Skill.ARM);
                    for(int i=0;i<4;i++)d.advance(Economy.Skill.STRIDE);
                    Combat.apply(p);
                    pos=p.blockPosition().south(2);
                    p.serverLevel().setBlockAndUpdate(pos,Machines.block(Economy.Line.SOIL).defaultBlockState());
                    mill=(MillEntity)p.level().getBlockEntity(pos);
                    mill.bind(p);
                    d.earn(100_000);
                    PowerCheck.buy(p,Talents.BURST);
                    require(Talents.use(p,d,Talents.BURST) && d.boost()==4,"overdrive active");
                    WorkshopNet.sync(p,false);
                });
                mc.player.setYRot(0);mc.player.setXRot(26);
            }
            case 7 -> server(p->{use(p,Items.DIRT,Items.AIR);
                require(mill.mode()==PRODUCE && p.level().getBlockState(pos.above()).is(Blocks.DIRT),"Shift + block places, no mode conflict");
                p.serverLevel().removeBlock(pos.above(),false);});
            case 11 -> server(p->{use(p,Items.IRON_PICKAXE,Items.SHIELD); require(mill.mode()==REFINE,"Shift + tool + shield while boosted");});
            case 16 -> server(p->{use(p,Items.AIR,Items.AIR);require(mill.mode()==PRODUCE,"Shift + empty hands while boosted");});
            case 23 -> server(p->{p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.DIRT,64));
                p.setSprinting(true);p.inventoryMenu.broadcastChanges();});
            case 29 -> {
                require(mc.hitResult instanceof BlockHitResult h && pos.equals(h.getBlockPos()),"B has target "+mc.hitResult);
                require(mc.player.getMainHandItem().is(Items.DIRT),"client holding block");
                key(GLFW.GLFW_KEY_B);
            }
            case 36 -> {
                server(p->{require(mill.mode()==REFINE && p.level().getBlockState(pos.above()).isAir() &&
                    Progress.of(p).boost()==4 && p.getMainHandItem().getCount()==64,"B switches exactly once without placement during boost");
                    p.setSprinting(true); WorkshopNet.switchMill(p,pos);
                    require(mill.mode()==PRODUCE && p.isSprinting(),"switch while sprinting");
                });
            }
            case 44 -> {
                require(((MillEntity)mc.level.getBlockEntity(pos)).mode()==PRODUCE,"client sees boosted switch");
                capture("v6-mill");
            }
            case 48 -> server(p->{
                p.serverLevel().setBlockAndUpdate(pos.north(),Blocks.GLASS.defaultBlockState());
                p.serverLevel().setBlockAndUpdate(pos.north().above(),Blocks.GLASS.defaultBlockState());
                WorkshopNet.switchMill(p,pos);require(mill.mode()==PRODUCE,"B blocked by wall");});
            case 54 -> finish();
        }
    }
}
