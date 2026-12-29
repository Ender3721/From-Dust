package dev.ender3721.mcmod;

import java.util.Comparator;
import java.util.List;
import java.util.Arrays;
import net.minecraft.world.item.Items;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.StructureTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdStructure;
import net.minecraft.world.phys.AABB;

/** Explicit searches run server-side, on use only. Tracking never initiates an unbounded world search. */
public final class Compass extends Item {
    public static final int AUTO = 0, VILLAGE = 1, RUIN = 2, FORTRESS = 3, STRONGHOLD = 4, ROOM = 5,
            CRYSTAL = 6, DRAGON = 7, HOME = 8, MINE = 9, MANSION = 10, TEMPLE = 11, DESTINATIONS = 12;
    private static final TagKey<Structure> FORTRESSES = TagKey.create(Registries.STRUCTURE, McMod.id("fortresses"));
    private static final TagKey<Structure> TEMPLES = TagKey.create(Registries.STRUCTURE, McMod.id("desert_temples"));
    private static final int[] OVERWORLD = {AUTO, MINE, MANSION, TEMPLE, RUIN, STRONGHOLD, VILLAGE, HOME};
    private static final int[] NETHER = {AUTO, FORTRESS, RUIN};
    private static final int[] DOMAIN = {HOME};
    private static final int[] END = {AUTO, CRYSTAL, DRAGON};
    Compass(Properties properties) { super(properties); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("mcmod.compass.tip").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("mcmod.compass.tip2").withStyle(ChatFormatting.GRAY));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player user, InteractionHand hand) {
        var stack = user.getItemInHand(hand);
        if (user.isAlive() && !user.isSpectator()) {
            var data = Progress.of(user);
            if (level.isClientSide && !user.isShiftKeyDown()) data.openCompass = true;
            if (user instanceof ServerPlayer player) {
                discoverEyes(player,data);
                if (player.isShiftKeyDown()) {
                    int selected = available(level,data,data.selectedRoute) ? data.selectedRoute : AUTO;
                    select(player,data,selected);
                }
                WorkshopNet.sync(player,false);
                player.getCooldowns().addCooldown(this, 5);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    public static final int CLEAR = -1;

    private static boolean unlocked(Progress data, int route) {
        int score = data.exploration.score();
        return switch (route) {
            case AUTO, HOME, VILLAGE, MINE, MANSION, TEMPLE -> true;
            case RUIN -> score >= 1;
            case FORTRESS -> score >= 2;
            case STRONGHOLD, ROOM -> score >= 3;
            case CRYSTAL, DRAGON -> score >= 4;
            default -> false;
        };
    }

    private static int[] pool(Level level) {
        if (level.dimension() == Domain.KEY) return DOMAIN;
        return level.dimension() == Level.NETHER ? NETHER : level.dimension() == Level.END ? END : OVERWORLD;
    }

    public static int[] options(Level level, Progress data) {
        return Arrays.stream(pool(level)).filter(k -> unlocked(data,k)).toArray();
    }

    public static boolean available(Level level, Progress data, int route) {
        if (!unlocked(data,route)) return false;
        for (int option : pool(level)) if (option == route) return true;
        return false;
    }

    static void discoverEyes(ServerPlayer player, Progress data) {
        if (!data.has(Deed.EYES) && Supplies.stock(player, Items.ENDER_EYE, stack -> stack.is(Items.ENDER_EYE)).count() > 0)
            Deed.EYES.award(player);
    }

    static boolean select(ServerPlayer player, Progress data, int route) {
        if (!player.isHolding(Relics.COMPASS.get()) || !player.isAlive() || player.isSpectator()) return false;
        discoverEyes(player,data);
        if (route == CLEAR) {
            data.route = data.selectedRoute = AUTO;
            data.siteLocated = false;
            data.destination = null;
            data.portal = null;
            data.dimension = "";
            data.changed();
            return true;
        }
        if (!available(player.level(),data,route)) return false;
        int before = data.selectedRoute;
        data.selectedRoute = route;
        if (!locate(player,data)) {
            data.selectedRoute = before;
            return false;
        }
        return true;
    }

    public static Component label(int index) { return Component.translatable("mcmod.target." + index); }

    public static int target(Level level, Progress data) {
        if (data.selectedRoute != AUTO && available(level,data,data.selectedRoute)) return data.selectedRoute;
        return automatic(level,data);
    }

    public static int automatic(Level level, Progress data) {
        if (level.dimension() == Domain.KEY) return HOME;
        if (level.dimension() == Level.NETHER) return unlocked(data,FORTRESS) ? FORTRESS : AUTO;
        if (level.dimension() == Level.END) return unlocked(data,CRYSTAL) ? CRYSTAL : AUTO;
        if (unlocked(data,STRONGHOLD)) return STRONGHOLD;
        return unlocked(data,RUIN) ? RUIN : MINE;
    }

    static boolean locate(ServerPlayer player, Progress data) {
        var level = player.serverLevel();
        int kind = target(level, data);
        if (kind == AUTO) {
            player.displayClientMessage(Component.translatable("mcmod.explore.step."+data.exploration.score())
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        if (!available(level,data,kind)) return false;
        if (level.dimension() == Level.END) {
            data.route = kind;
            refreshEnd(player, data);
        } else if (level.dimension() == Domain.KEY) {
            var plot = DomainPlots.get(level).plot(player.getUUID());
            if (plot == null) return false;
            var landing=plot.safeLanding(level);
            set(data, level, HOME, landing==null?plot.landing():landing);
        } else if (kind == HOME) {
            BlockPos home = player.getRespawnDimension() == Level.OVERWORLD ? player.getRespawnPosition() : null;
            set(data, level, kind, home == null ? level.getSharedSpawnPos() : home);
        } else {
            if (data.searchCooldown > 0) {
                player.displayClientMessage(Component.translatable("mcmod.compass.cooldown", (data.searchCooldown + 19) / 20), true);
                return false;
            }
            data.searchCooldown = 80;
            TagKey<Structure> tag = switch (kind) {
                case MINE -> StructureTags.MINESHAFT;
                case MANSION -> StructureTags.ON_WOODLAND_EXPLORER_MAPS;
                case TEMPLE -> TEMPLES;
                case VILLAGE -> StructureTags.VILLAGE;
                case RUIN -> StructureTags.RUINED_PORTAL;
                case FORTRESS -> FORTRESSES;
                default -> StructureTags.EYE_OF_ENDER_LOCATED;
            };
            var at = player.server.getWorldData().worldGenOptions().generateStructures()
                    ? level.findNearestMapStructure(tag, player.blockPosition(), 32, false) : null;
            if (at == null) {
                player.displayClientMessage(Component.translatable("mcmod.compass.none", label(kind)), true);
                data.changed();
                return false;
            }
            set(data, level, kind, at);
            if (kind == STRONGHOLD) refine(player, data);
            if (kind == RUIN) refinePortal(player, data, false);
            refineSite(player,data);
        }
        if (data.destination != null) {
            Deed.COMPASS.award(player);
            var pos = data.destination;
            var title = targetLabel(data);
            var notice = knowsHeight(data)
                    ? Component.translatable("mcmod.compass.xyz", title, pos.getX(), pos.getY(), pos.getZ())
                    : Component.translatable("mcmod.compass.found", title, pos.getX(), pos.getZ());
            player.displayClientMessage(notice.withStyle(ChatFormatting.AQUA), true);
            player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, .7F, .8F);
        }
        return data.destination != null;
    }

    private static void set(Progress data, ServerLevel world, int type, BlockPos target) {
        data.dimension = world.dimension().location().toString();
        data.route = type;
        data.destination = target;
        data.siteLocated = false;
        data.portal = type == RUIN ? PortalSite.area(target) : null;
        data.changed();
    }

    static void tick(ServerPlayer player, Progress data) {
        discoverEyes(player,data);
        if (data.destination == null) return;
        if (!unlocked(data,data.route)) {
            data.route = data.selectedRoute = AUTO;
            data.destination = null;
            data.portal = null;
            data.changed();
            return;
        }
        if (!player.isHolding(Relics.COMPASS.get()) || !player.level().dimension().location().toString().equals(data.dimension)) return;
        if (data.route == STRONGHOLD) refine(player, data);
        if (data.route == RUIN) refinePortal(player, data, true);
        refineSite(player,data);
        if (player.level().dimension() == Level.END && (data.route == CRYSTAL || data.route == DRAGON)) {
            refreshEnd(player, data);
        }
    }

    public static boolean knowsHeight(Progress data) {
        return switch (data.route) {
            case RUIN -> data.portal != null && data.portal.kind() != PortalSite.Kind.AREA;
            case MINE, TEMPLE, MANSION, FORTRESS -> data.siteLocated;
            case HOME, CRYSTAL, DRAGON, ROOM -> true;
            default -> false;
        };
    }

    public static Component targetLabel(Progress data) {
        if (data.route == HOME && data.dimension.equals(Domain.KEY.location().toString()))
            return Component.translatable("mcmod.nav.landing");
        if (data.route != RUIN || data.portal == null) return label(data.route);
        return switch (data.portal.kind()) {
            case FRAME -> Component.translatable("mcmod.nav.frame");
            case CHEST -> Component.translatable("mcmod.nav.chest");
            case EMPTY -> Component.translatable("mcmod.nav.empty");
            case AREA -> Component.translatable("mcmod.nav.area");
        };
    }

    private static void refinePortal(ServerPlayer player, Progress data, boolean announce) {
        if (data.portal == null) data.portal = PortalSite.area(data.destination);
        var hit = data.portal.refine(player, data.destination);
        if (hit == null) return;
        var pos = hit.target();
        data.portal = hit.site();
        data.destination = pos;
        data.changed();
        if (announce) {
            player.displayClientMessage(Component.translatable("mcmod.compass.xyz", targetLabel(data),
                    pos.getX(), pos.getY(), pos.getZ()).withStyle(ChatFormatting.AQUA), true);
        }
    }

    // A locator's Y is often just a placeholder. Use an actual room in
    // this particular structure when its origin chunk becomes visible.
    private static void refineSite(ServerPlayer player, Progress data) {
        if (data.siteLocated || !(Exploration.initial(data.route) || data.route == FORTRESS)) return;
        var world = player.serverLevel();
        var pos = data.destination;
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4,pos.getZ() >> 4);
        if (chunk == null) return;
        var registry = world.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var start : chunk.getAllStarts().values()) {
            if (!start.isValid() || Exploration.identify(registry.wrapAsHolder(start.getStructure())) != data.route) continue;
            var pieces = start.getPieces();
            if (pieces.isEmpty()) continue;
            data.destination = pieces.getFirst().getBoundingBox().getCenter();
            data.siteLocated = true;
            data.changed();
            return;
        }
    }

    // Structure locate returns the start chunk. Only inspect pieces when that chunk is already nearby.
    private static void refine(ServerPlayer player, Progress data) {
        BlockPos start = data.destination;
        ServerLevel world = player.serverLevel();
        if (start == null || Math.abs(start.getX() - player.getX()) > 112
                || Math.abs(start.getZ() - player.getZ()) > 112 || !world.hasChunkAt(start)) return;
        var structures = world.structureManager().startsForStructure(new ChunkPos(start), s -> s instanceof StrongholdStructure);
        for (var structure : structures) for (var piece : structure.getPieces()) {
            if (piece instanceof StrongholdPieces.PortalRoom) {
                set(data, world, ROOM, piece.getBoundingBox().getCenter());
                player.sendSystemMessage(Component.translatable("mcmod.compass.room").withStyle(ChatFormatting.GREEN));
                return;
            }
        }
    }

    private static void refreshEnd(ServerPlayer player, Progress data) {
        ServerLevel world = player.serverLevel();
        if (data.route == CRYSTAL || data.selectedRoute == AUTO) {
            var nearest = world.getEntitiesOfClass(EndCrystal.class, new AABB(player.blockPosition()).inflate(160),
                            e -> e.isAlive() && e.getY() > 63)
                    .stream().min(Comparator.comparingDouble(player::distanceToSqr));
            if (nearest.isPresent()) {
                var pos = nearest.get().blockPosition();
                if (data.route != CRYSTAL || !pos.equals(data.destination)) set(data, world, CRYSTAL, pos);
                return;
            }
        }
        var dragons = world.getDragons();
        var pos = dragons.isEmpty() ? new BlockPos(0, 70, 0) : dragons.getFirst().blockPosition();
        set(data, world, DRAGON, pos);
    }
}
