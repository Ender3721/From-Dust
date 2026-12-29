package dev.ender3721.mcmod;

import com.mojang.serialization.MapCodec;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Each player has one private input slot. There is no inventory in the block
 * itself to be lost on break, or drained by a hopper or another visitor. */
public final class IncrementForge extends Block {
    private static final DeferredRegister.Blocks BLOCKS=DeferredRegister.createBlocks(McMod.ID);
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(McMod.ID);
    private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,McMod.ID);
    public static final DeferredBlock<IncrementForge> BLOCK=BLOCKS.registerBlock("increment_forge",
            IncrementForge::new,Properties.of().strength(3,1200).lightLevel(state->11)
                    .sound(SoundType.NETHERITE_BLOCK).pushReaction(PushReaction.BLOCK));
    public static final Supplier<MenuType<Menu>> MENU=MENUS.register("increment_forge",()->
            IMenuTypeExtension.create((id,inv,buf)->new Menu(id,inv,ContainerLevelAccess.NULL)));
    private static final MapCodec<IncrementForge> CODEC=simpleCodec(IncrementForge::new);
    @Override public MapCodec<IncrementForge> codec() {return CODEC;}
    private IncrementForge(Properties properties) {super(properties);}
    static void register(IEventBus bus) {
        ITEMS.registerSimpleBlockItem(BLOCK,new net.minecraft.world.item.Item.Properties()
                .fireResistant().rarity(net.minecraft.world.item.Rarity.EPIC));
        BLOCKS.register(bus);
        ITEMS.register(bus);
        MENUS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e)-> {
            if (e.getTabKey()==CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(BLOCK.get());
        });
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level world,BlockPos pos,Player p,BlockHitResult hit) {
        if (p instanceof ServerPlayer player && allowed(player,pos)) {
            player.openMenu(new SimpleMenuProvider((id,inv,owner)->new Menu(id,inv,ContainerLevelAccess.create(world,pos)),
                    Component.translatable("block.mcmod.increment_forge")));
        }
        return InteractionResult.sidedSuccess(world.isClientSide);
    }
    private static boolean allowed(ServerPlayer p,BlockPos pos) {
        return p.isAlive() && !p.isSpectator() && Domain.canEdit(p.serverLevel(),pos,p);
    }

    public static final class Menu extends AbstractContainerMenu {
        private final SimpleContainer input=new SimpleContainer(1);
        private final ContainerLevelAccess access;
        private long usedAt=Long.MIN_VALUE;

        Menu(int id,Inventory player,ContainerLevelAccess access) {
            super(MENU.get(),id);
            this.access=access;
            addSlot(new Slot(input,0,20,39) {
                @Override public boolean mayPlace(ItemStack stack) {return Gear.piece(stack)!=null;}
                @Override public int getMaxStackSize() {return 1;}
            });
            for(int row=0;row<3;row++) for(int col=0;col<9;col++)
                addSlot(new Slot(player,col+row*9+9,43+col*18,137+row*18));
            for(int col=0;col<9;col++) addSlot(new Slot(player,col,43+col*18,195));
        }
        public ItemStack input() { return input.getItem(0); }
        @Override public boolean stillValid(Player p) {
            return stillValid(access,p,BLOCK.get()) && access.evaluate((world,pos)->
                    p instanceof ServerPlayer sp && world==sp.level() && allowed(sp,pos),true);
        }
        @Override public void removed(Player p) {
            super.removed(p);
            if (!p.level().isClientSide) clearContainer(p,input);
        }
        @Override public ItemStack quickMoveStack(Player p,int index) {
            if (index<0 || index>=slots.size()) return ItemStack.EMPTY;
            Slot from=slots.get(index);
            if (!from.hasItem()) return ItemStack.EMPTY;
            var original=from.getItem();
            var result=original.copy();
            if (index==0) {
                if (!moveItemStackTo(original,1,37,true)) return ItemStack.EMPTY;
            } else if (Gear.piece(original)!=null && !getSlot(0).hasItem()) {
                if (!moveItemStackTo(original,0,1,false)) return ItemStack.EMPTY;
            } else if (!(index<28 ? moveItemStackTo(original,28,37,false) : moveItemStackTo(original,1,28,false)))
                return ItemStack.EMPTY;
            if (original.isEmpty()) from.setByPlayer(ItemStack.EMPTY); else from.setChanged();
            from.onTake(p,original);
            return result;
        }
        @Override public boolean clickMenuButton(Player player,int button) {
            if (!(player instanceof ServerPlayer p) || p.containerMenu!=this || !stillValid(p)
                    || !getCarried().isEmpty() || usedAt==p.level().getGameTime()) return false;
            var stack=input();
            if (Gear.piece(stack)==null || stack.getCount()!=1) return false;
            int count=switch(button){case 0->0; case 1->1; case 2->10; case 3->100; default->-1;};
            if (count<0) return false;
            var price=count==0 ? java.math.BigInteger.valueOf(Reforging.repairCost(stack)) : Reforging.cost(Reforging.level(stack),count);
            var data=Progress.of(p);
            if (price.signum()<=0 || price.compareTo(data.balance())>0) return false;
            var result=count==0 ? stack.copy() : Reforging.improve(stack,count);
            if (result.isEmpty()) return false;
            if (count==0) result.setDamageValue(0);
            usedAt=p.level().getGameTime();
            data.spend(price);
            input.setItem(0,result);
            broadcastChanges();
            WorkshopNet.sync(p,false);
            p.playNotifySound(count==0?SoundEvents.ANVIL_USE:SoundEvents.SMITHING_TABLE_USE,SoundSource.BLOCKS,.6F,1.35F);
            return true;
        }
    }
}
