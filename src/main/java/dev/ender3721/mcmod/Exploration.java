package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Compass.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * Personal field journal. Arrival is determined by the server, independently
 * of vanilla advancements, inventory and the currently selected compass route.
 */
public final class Exploration {
    public static final int FINISH = 5;
    private int score;
    private int first;
    private BlockPos lastPosition;
    private net.minecraft.resources.ResourceKey<Level> lastLevel;
    private int lastWarning;

    public int score() { return score; }

    public static boolean initial(int route) {
        return route == MINE || route == MANSION || route == TEMPLE;
    }

    public boolean current(int route) {
        return switch (score) {
            case 0 -> initial(route);
            case 1 -> route == RUIN;
            case 2 -> route == FORTRESS;
            case 3 -> route == STRONGHOLD;
            default -> false;
        };
    }

    public boolean completed(int route) {
        return switch (route) {
            case MINE, MANSION, TEMPLE -> score > 0 && first == route;
            case RUIN -> score >= 2;
            case FORTRESS -> score >= 3;
            case STRONGHOLD -> score >= 4;
            default -> false;
        };
    }

    /** Only the dimension entered after visiting the stronghold counts as step five. */
    public boolean inRightWorld(Level level) {
        return switch (score) {
            case 0,1,3 -> level.dimension() == Level.OVERWORLD;
            case 2 -> level.dimension() == Level.NETHER;
            case 4 -> level.dimension() == Level.END;
            default -> true;
        };
    }

    static int identify(Holder<Structure> type) {
        if (type.is(StructureTags.MINESHAFT)) return MINE;
        if (type.is(BuiltinStructures.WOODLAND_MANSION)) return MANSION;
        if (type.is(BuiltinStructures.DESERT_PYRAMID)) return TEMPLE;
        if (type.is(StructureTags.RUINED_PORTAL)) return RUIN;
        if (type.is(BuiltinStructures.FORTRESS)) return FORTRESS;
        if (type.is(BuiltinStructures.STRONGHOLD)) return STRONGHOLD;
        return -1;
    }

    void visit(ServerPlayer player, Progress data) {
        if (score == FINISH || player.isSpectator() || !player.isAlive()) return;
        var level = player.serverLevel();
        if (level.dimension() == Level.END) {
            if (score == 4) credit(player,data,0);
            return;
        }
        if (score >= 4 || (level.dimension() != Level.OVERWORLD && level.dimension() != Level.NETHER)) return;
        var pos = player.blockPosition();
        if (level.dimension() == lastLevel && pos.equals(lastPosition)) return;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return;
        lastPosition = pos.immutable();
        lastLevel = level.dimension();
        // No /locate or block scan while walking. Use only
        // the structure references of the chunk that the player is standing in.
        var refs = chunk.getAllReferences();
        if (refs.isEmpty()) return;
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        int ahead = 0;
        for (var structure : refs.keySet()) {
            int route = identify(registry.wrapAsHolder(structure));
            if (route < 0 || (level.dimension() == Level.NETHER) != (route == FORTRESS)) continue;
            if ((score > 0 && initial(route)) || completed(route)) continue;
            // Resolve referenced start metadata, including large structures
            // with their origin outside view distance. Both height and X/Z count.
            if (!level.structureManager().getStructureAt(pos,structure).isValid()) continue;
            if (inRightWorld(level) && current(route)) {
                credit(player,data,route);
                return;
            }
            ahead = route;
        }
        if (ahead > 0 && lastWarning != ahead) {
            lastWarning = ahead;
            player.sendSystemMessage(Component.translatable("mcmod.explore.early",label(ahead),next())
                    .withStyle(ChatFormatting.YELLOW));
        }
    }

    private Component next() { return Component.translatable("mcmod.explore.step."+score); }

    private void credit(ServerPlayer player,Progress data,int route) {
        if (score == 0) first = route;
        score++;
        lastWarning = 0;
        data.changed();
        var site = route == 0 ? Component.translatable("mcmod.nav.end") : label(route);
        var msg = Component.translatable("mcmod.explore.found",site,score,FINISH)
                .withStyle(ChatFormatting.AQUA);
        player.displayClientMessage(msg,true);
        player.sendSystemMessage(msg.copy().append(Component.literal("  ·  ").withStyle(ChatFormatting.DARK_GRAY))
                .append(next().copy().withStyle(ChatFormatting.GOLD)));
        player.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, .5F, 1.25F);
    }

    void save(CompoundTag tag) {
        tag.putInt("exploration",score);
        tag.putInt("first_site",first);
    }

    void load(CompoundTag tag) {
        // Never infer skipped visits from an Eye, another achievement or dimension.
        first = tag.getInt("first_site");
        score = initial(first) ? Math.clamp(tag.getInt("exploration"),0,FINISH) : 0;
        lastLevel = null;
        lastPosition = null;
        lastWarning = 0;
    }
}
