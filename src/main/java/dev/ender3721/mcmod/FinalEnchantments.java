package dev.ender3721.mcmod;

import static net.minecraft.world.item.enchantment.Enchantments.*;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** The enchantments on the stack are the authority. A move, reforge, death
 * or relog preserves the selected mode without a second copy of the state. */
public final class FinalEnchantments {
    private static final int LEVEL=10;
    private static final EquipmentSlot[] SLOTS={EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private static final String[] LABELS={"main","off","head","chest","legs","feet"};
    private static final List<ResourceKey<Enchantment>> WEAPON=List.of(UNBREAKING,MENDING,KNOCKBACK,FIRE_ASPECT,LOOTING,SWEEPING_EDGE);
    private static final List<ResourceKey<Enchantment>> TOOL=List.of(UNBREAKING,MENDING,EFFICIENCY);
    private static final List<ResourceKey<Enchantment>> CHEST=List.of(UNBREAKING,MENDING,THORNS);
    private static final List<ResourceKey<Enchantment>> HELM=List.of(UNBREAKING,MENDING,THORNS,RESPIRATION,AQUA_AFFINITY);
    private static final List<ResourceKey<Enchantment>> LEGS=List.of(UNBREAKING,MENDING,THORNS,SWIFT_SNEAK);
    private static final List<ResourceKey<Enchantment>> BOOTS=List.of(UNBREAKING,MENDING,THORNS,FEATHER_FALLING,SOUL_SPEED);
    private static List<ResourceKey<Enchantment>> common(Gear.Kind kind) {
        return switch(kind) {
            case SWORD -> WEAPON;
            case PICKAXE, AXE, SHOVEL, HOE -> TOOL;
            case HELMET -> HELM;
            case CHESTPLATE -> CHEST;
            case LEGGINGS -> LEGS;
            case BOOTS -> BOOTS;
        };
    }

    private enum Family {
        HARVEST(List.of(FORTUNE,SILK_TOUCH)),
        DAMAGE(List.of(SHARPNESS,SMITE,BANE_OF_ARTHROPODS)),
        DEFENSE(List.of(PROTECTION,FIRE_PROTECTION,BLAST_PROTECTION,PROJECTILE_PROTECTION)),
        TRAVEL(List.of(DEPTH_STRIDER,FROST_WALKER));
        final List<ResourceKey<Enchantment>> choices;
        Family(List<ResourceKey<Enchantment>> choices) { this.choices=choices; }
        boolean applies(Gear.Kind k) {
            return switch(this) {
                case HARVEST -> !k.armor() && k!=Gear.Kind.SWORD;
                case DAMAGE -> k==Gear.Kind.SWORD || k==Gear.Kind.AXE;
                case DEFENSE -> k.armor();
                case TRAVEL -> k==Gear.Kind.BOOTS;
            };
        }
        int selected(Registry<Enchantment> registry,ItemEnchantments old) {
            for (int i=0;i<choices.size();i++) if (old.getLevel(registry.getHolderOrThrow(choices.get(i)))>0) return i;
            return 0;
        }
    }
    private static final Family[] FAMILIES=Family.values();
    private static Gear.Kind eligible(ItemStack stack) {
        if (stack.isEmpty() || !stack.isEnchanted()) return null;
        var piece=Gear.piece(stack);
        return piece!=null && piece.rank()==4 ? piece.kind() : null;
    }

    // Add the applicable positive effects only. Retain any unrelated enchantments
    // (including existing curses), the tooltip flag and the other item components.
    private static boolean fill(Registry<Enchantment> registry, ItemStack stack,Family advance) {
        Gear.Kind k=eligible(stack);
        if (k==null) return false;
        var old=stack.getEnchantments();
        ItemEnchantments.Mutable changed=null;
        for(var key:common(k)) {
            var h=registry.getHolderOrThrow(key);
            if (old.getLevel(h)==LEVEL) continue;
            if(changed==null) changed=new ItemEnchantments.Mutable(old);
            changed.set(h,LEVEL);
        }
        for(var family:FAMILIES) {
            if(!family.applies(k)) continue;
            int selected=family.selected(registry,old);
            if(family==advance) selected=(selected+1)%family.choices.size();
            for(int i=0;i<family.choices.size();i++) {
                var h=registry.getHolderOrThrow(family.choices.get(i));
                int target=i==selected ? LEVEL : 0;
                if(old.getLevel(h)==target) continue;
                if(changed==null) changed=new ItemEnchantments.Mutable(old);
                changed.set(h,target);
            }
        }
        if (changed==null) return false;
        stack.set(DataComponents.ENCHANTMENTS,changed.toImmutable());
        return true;
    }
    static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        var registry=p.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        var menu=p.containerMenu;
        boolean changed=false;
        // Check both previews and carried items, even on the frame the player
        // removes an item from the enchanting table or anvil.
        if(menu instanceof EnchantmentMenu) changed=fill(registry,menu.getSlot(0).getItem(),null);
        if(menu instanceof AnvilMenu) changed=fill(registry,menu.getSlot(2).getItem(),null);
        changed |= fill(registry,menu.getCarried(),null);
        var inv=p.getInventory();
        for(int i=0;i<inv.getContainerSize();i++) changed |= fill(registry,inv.getItem(i),null);
        if(changed) {
            inv.setChanged();
            menu.broadcastChanges();
        }
    }

    public record Mode(int id,int expected,String slot,ItemStack stack,
                       Holder<Enchantment> active,Holder<Enchantment> next) {}
    public static List<Mode> modes(Player p) {
        var registry=p.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        var rows=new ArrayList<Mode>();
        for(int i=0;i<SLOTS.length;i++) {
            var stack=p.getItemBySlot(SLOTS[i]);
            var k=eligible(stack);
            if(k==null) continue;
            for(var family:FAMILIES) {
                if(!family.applies(k)) continue;
                int n=family.selected(registry,stack.getEnchantments());
                rows.add(new Mode(i*FAMILIES.length+family.ordinal(),k.ordinal()*4+n,LABELS[i],stack,
                        registry.getHolderOrThrow(family.choices.get(n)),
                        registry.getHolderOrThrow(family.choices.get((n+1)%family.choices.size()))));
            }
        }
        return rows;
    }
    static boolean cycle(ServerPlayer p,int id,int expected) {
        if(id<0 || id>=SLOTS.length*FAMILIES.length) return false;
        var slot=SLOTS[id/FAMILIES.length];
        var family=FAMILIES[id%FAMILIES.length];
        var stack=p.getItemBySlot(slot);
        var k=eligible(stack);
        if(k==null || !family.applies(k)) return false;
        var registry=p.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        if(expected!=k.ordinal()*4+family.selected(registry,stack.getEnchantments())) return false;
        var result=stack.copy();
        if(!fill(registry,result,family)) return false;
        p.setItemSlot(slot,result);
        p.getInventory().setChanged();
        return true;
    }
    private FinalEnchantments() {}
}
