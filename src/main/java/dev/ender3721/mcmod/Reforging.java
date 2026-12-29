package dev.ender3721.mcmod;

import com.mojang.serialization.Codec;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Tool;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Permanent, per-stack work. Changing the stack in place would also change the
 * menu's comparison baseline, so all transactions produce a copy before charging. */
public final class Reforging {
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, McMod.ID);
    static final Supplier<DataComponentType<String>> LEVEL = COMPONENTS.register("refinement",
            () -> DataComponentType.<String>builder().persistent(Codec.STRING).build());
    static void register(IEventBus bus) { COMPONENTS.register(bus); }
    public static BigInteger level(ItemStack stack) {
        return Tempering.parse(stack.getOrDefault(LEVEL.get(),""));
    }
    public static long repairCost(ItemStack stack) {
        var piece=Gear.piece(stack);
        return piece==null || !stack.isDamaged() ? 0 : 1_000L*piece.rank()*stack.getDamageValue();
    }
    public static BigInteger cost(BigInteger level,int count) {
        if (level.signum()<0 || (count!=1 && count!=10 && count!=100)) return BigInteger.ZERO;
        return level.multiply(BigInteger.valueOf(count)).add(BigInteger.valueOf((long)count*(count+1)/2))
                .multiply(BigInteger.valueOf(4_000_000));
    }
    /** Only active equipment counts. No double credit from the offhand or bags. */
    static BigInteger equipped(Player p) {
        var hand=p.getMainHandItem();
        var gear=Gear.piece(hand);
        var result=gear!=null && !gear.kind().armor()?level(hand):BigInteger.ZERO;
        for (ItemStack stack:p.getArmorSlots()) {
            var piece=Gear.piece(stack);
            if (piece!=null && piece.kind().armor()) result=result.add(level(stack));
        }
        return result;
    }
    public static int attack(Gear.Kind kind) { return kind.armor()?0:kind==Gear.Kind.SWORD?2:1; }
    public static int durabilityStep(ItemStack stack) {
        return Math.max(1,stack.getItem().getDefaultInstance().getMaxDamage()/10);
    }
    public static boolean digger(Gear.Kind kind) { return !kind.armor() && kind!=Gear.Kind.SWORD; }

    // Keep the original attribute IDs, equipment slots, custom names, trims,
    // enchantments, third-party components and repair penalty.
    static ItemStack improve(ItemStack input,int steps) {
        var piece=Gear.piece(input);
        if (piece==null || input.getCount()!=1 || steps<1 || steps>100) return ItemStack.EMPTY;
        var kind=piece.kind();
        var out=input.copy();
        var level=level(input);
        var target=level.add(BigInteger.valueOf(steps));
        out.set(LEVEL.get(),target.toString());
        long durability=input.getMaxDamage()+(long)steps*durabilityStep(input);
        out.set(DataComponents.MAX_DAMAGE,(int)Math.min(Integer.MAX_VALUE,durability));
        var current=input.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS,ItemAttributeModifiers.EMPTY);
        if (current.modifiers().isEmpty()) current=input.getItem().getDefaultAttributeModifiers(input);
        var entries=new ArrayList<ItemAttributeModifiers.Entry>();
        for (var e:current.modifiers()) {
            var m=e.modifier();
            double delta=0;
            if (m.operation()==AttributeModifier.Operation.ADD_VALUE) {
                if (e.attribute().equals(Attributes.ATTACK_DAMAGE)) delta=attack(kind)*steps;
                if (kind.armor() && e.attribute().equals(Attributes.ARMOR)) delta=steps;
                if (kind.armor() && e.attribute().equals(Attributes.ARMOR_TOUGHNESS)) delta=steps*.5;
            }
            entries.add(delta==0 ? e : new ItemAttributeModifiers.Entry(e.attribute(),
                    new AttributeModifier(m.id(),m.amount()+delta,m.operation()),e.slot()));
        }
        out.set(DataComponents.ATTRIBUTE_MODIFIERS,new ItemAttributeModifiers(entries,current.showInTooltip()));
        var tool=input.get(DataComponents.TOOL);
        if (tool!=null && digger(kind)) {
            var rules=tool.rules().stream().map(r->new Tool.Rule(r.blocks(),
                    r.speed().map(v->v+2F*steps),r.correctForDrops())).toList();
            out.set(DataComponents.TOOL,new Tool(rules,tool.defaultMiningSpeed(),tool.damagePerBlock()));
        }
        return out;
    }
    public static Component summary(Gear.Kind kind,int count) {
        if (kind.armor()) return Component.translatable("mcmod.anvil.armor",count,
                count%2==0 ? Integer.toString(count/2) : (count/2)+".5");
        return Component.translatable(digger(kind)?"mcmod.anvil.tool":"mcmod.anvil.sword",count*attack(kind),count*2);
    }
    // Vanilla limits actual armor and attack attributes. Keep every further
    // investment effective in PvE without increasing player-on-player damage.
    static double defense(Player player) {
        double levels=0;
        for (ItemStack stack:player.getArmorSlots()) {
            var gear=Gear.piece(stack);
            if (gear!=null && gear.kind().armor()) levels+=Tempering.magnitude(level(stack));
        }
        return 1+levels*.02;
    }
    static double overflow(Player player) {
        var held=player.getMainHandItem();
        var gear=Gear.piece(held);
        if (gear==null || gear.kind().armor()) return 1;
        var attack=player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack==null || !(Attributes.ATTACK_DAMAGE.value() instanceof net.minecraft.world.entity.ai.attributes.RangedAttribute ranged)
                || attack.getValue()<ranged.getMaxValue()) return 1;
        double raw=attack.getBaseValue();
        for (var m:attack.getModifiers()) if (m.operation()==AttributeModifier.Operation.ADD_VALUE) raw+=m.amount();
        return Math.max(1,raw/ranged.getMaxValue());
    }
    private Reforging() {}
}
