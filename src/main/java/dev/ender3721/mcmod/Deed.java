package dev.ender3721.mcmod;

import java.util.Locale;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;

/** Append new entries at the end. Bit numbers are part of the player save format. */
public enum Deed {
    FIRST, BLOCK, WOOD, MILL, I, II, III, COMPASS, ARMED, BLINK, ELITE, HUNTER,
    NETHER("story/enter_the_nether"), FORTRESS("nether/find_fortress"), EYES,
    STRONGHOLD("story/follow_ender_eye"), END("story/enter_the_end"), DRAGON("end/kill_dragon"), STAR, DRIVE, ONE_STRIKE, FINALE;

    private final ResourceLocation vanilla;
    Deed() { vanilla = null; }
    Deed(String path) { vanilla = ResourceLocation.withDefaultNamespace(path); }
    public String id() { return name().toLowerCase(Locale.ROOT); }

    public void award(ServerPlayer player) {
        Progress p = Progress.of(player);
        if (p.inTrial() || p.has(this)) return;
        p.mark(this);
        var holder = player.server.getAdvancements().get(McMod.id(id()));
        if (holder != null) player.getAdvancements().award(holder, "step");
        if (this == DRAGON) {
            firstCore(player,p);
            ItemStack gift = new ItemStack(Relics.III.get(), 8);
            if (!player.getInventory().add(gift) && !gift.isEmpty()) player.drop(gift, false);
            player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("mcmod.dragon.reward")
                    .withStyle(net.minecraft.ChatFormatting.GOLD));
        }
    }

    // Also backfill a single core for players who beat the dragon before 0.6.
    private static void firstCore(ServerPlayer player,Progress data) {
        if (data.coreGift || !data.has(DRAGON)) return;
        data.coreGift=true;
        data.dragonRewardTick=player.level().getGameTime();
        data.changed();
        Relics.giveCore(player);
    }

    public static Deed gate(Progress p) {
        if (p.sandbox()) return null;
        Deed need = switch (p.stage()) {
            case 5 -> NETHER;
            case 6 -> STRONGHOLD;
            case 7 -> DRAGON;
            default -> null;
        };
        return need != null && !p.has(need) ? need : null;
    }

    static void onVanilla(AdvancementEvent.AdvancementEarnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var id = event.getAdvancement().id();
        if (!id.getNamespace().equals("minecraft")) return;
        for (var deed : values()) if (id.equals(deed.vanilla)) deed.award(player);
    }

    static void attach(ServerPlayer player) {
        var p = Progress.of(player);
        p.sandbox = !player.server.getWorldData().worldGenOptions().generateStructures()
                || player.server.overworld().getChunkSource().getGenerator() instanceof FlatLevelSource;
        for (var deed : values()) {
            if (deed.vanilla == null || p.has(deed)) continue;
            var existing = player.server.getAdvancements().get(deed.vanilla);
            if (existing != null && player.getAdvancements().getOrStartProgress(existing).isDone()) deed.award(player);
        }
        firstCore(player,p);
        if (p.lifetime() > 0) FIRST.award(player);
        if (p.stage() >= 2) WOOD.award(player);
        if (p.built() > 0) MILL.award(player);
        if (p.stage() == Economy.MAX_STAGE) STAR.award(player);
        if (p.level(Economy.Skill.DRIVE) == Economy.MAX_DRIVE) DRIVE.award(player);
        dimension(player);
    }

    static void dimension(ServerPlayer player) {
        if (!Gathering.active(player)) return;
        var dim = player.level().dimension();
        if (dim == Level.NETHER) NETHER.award(player);
        if (dim == Level.END) {
            STRONGHOLD.award(player);
            END.award(player);
        }
    }
}
