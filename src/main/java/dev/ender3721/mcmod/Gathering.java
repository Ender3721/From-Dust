package dev.ender3721.mcmod;

import net.minecraft.world.item.ItemStack;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

public final class Gathering {
    static void register(IEventBus bus) {
        bus.addListener(Deed::onVanilla);
        bus.addListener(Gathering::onJoin);
        bus.addListener(Gathering::onLeave);
        bus.addListener(Gathering::onRespawn);
        bus.addListener(Gathering::onDimension);
        bus.addListener(Gathering::onTick);
        bus.addListener(EventPriority.LOW, Gathering::onDig);
        bus.addListener(EventPriority.LOW, Gathering::onSpeed);
        bus.addListener(Gathering::onHarvest);
        bus.addListener(Gathering::onBreak);
        bus.addListener(EventPriority.LOWEST, Gathering::onDrops);
    }

    /** Purchased abilities, gear and the workshop HUD belong to the player across game modes. */
    public static boolean benefits(Player player) {
        return player.isAlive() && !player.isSpectator() && player.getAbilities().mayBuild
                && !(player instanceof FakePlayer);
    }

    /** Survival mining, rewards, pursuit targets and boss trials exclude creative players. */
    public static boolean active(Player player) {
        return benefits(player) && !player.getAbilities().instabuild;
    }

    public static boolean soil(BlockState block) {
        return SoilBlock.canShave(block) || block.is(BlockTags.DIRT) || block.is(BlockTags.SAND) || block.is(Blocks.GRAVEL)
                || block.is(Blocks.CLAY) || block.is(Blocks.SNOW_BLOCK) || block.is(Blocks.MUD)
                || block.is(Blocks.FARMLAND) || block.is(Blocks.DIRT_PATH) || block.is(Blocks.SOUL_SOIL)
                || block.is(Blocks.SOUL_SAND);
    }

    public static boolean rock(BlockState block) {
        return block.is(BlockTags.BASE_STONE_OVERWORLD) || block.is(BlockTags.BASE_STONE_NETHER)
                || block.is(BlockTags.TERRACOTTA) || block.is(Blocks.COBBLESTONE)
                || block.is(Blocks.END_STONE) || block.is(Blocks.COBBLED_DEEPSLATE);
    }

    public static int requiredStage(BlockState block) { return Mining.gate(block); }

    private static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer))
            Talents.endFlight(player, Progress.of(player));
    }

    private static void onJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
            Progress data = Progress.of(player);
            Talents.onLogin(player, data);
            Deed.attach(player);
            Combat.apply(player);
            if (data.firstVisit()) {
                player.sendSystemMessage(Component.translatable(player.isCreative() ? "mcmod.welcome.creative" : "mcmod.welcome",
                        Component.keybind("key.mcmod.workshop"))
                        .withStyle(ChatFormatting.GOLD));
            }
            WorkshopNet.sync(player, false);
        }
    }

    private static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Progress.of(player).stopDigging();
            Talents.endFlight(player, Progress.of(player));
            Deed.attach(player);
            Combat.apply(player);
            WorkshopNet.sync(player, false);
        }
    }

    private static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Progress.of(player).stopDigging();
            Talents.endFlight(player, Progress.of(player));
            Deed.attach(player);
            Combat.apply(player);
            WorkshopNet.sync(player, false);
        }
    }

    private static void onSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        if (!active(player) || event.getNewSpeed() <= 0) return;
        BlockState state = event.getState();
        BlockPos pos = event.getPosition().orElse(player.blockPosition());
        // Snow layers should brush away in one swing, including on a fresh save.
        if (state.is(Blocks.SNOW)) {
            event.setNewSpeed(Math.max(event.getNewSpeed(), 16F));
            return;
        }
        if (Mining.bypass(player,pos,state)) return;
        int stage = Progress.of(player).stage();
        if (stage < Mining.gate(state) || Mining.step(player,pos,state) < Economy.FRAGMENTS) {
            event.setNewSpeed(0);
            return;
        }
        float multiplier = switch (stage) {
            case 0, 1 -> 1F;
            case 2 -> 1.15F;
            case 3 -> 2F;
            case 4 -> 3.5F;
            case 5 -> 9F;
            case 6 -> 16F;
            case 7 -> 32F;
            default -> 64F;
        };
        float speed = event.getNewSpeed();
        if (stage >= Economy.WHOLE_STAGE && soil(state) && player.getMainHandItem().getDestroySpeed(state) <= 1)
            speed *= 4F;
        event.setNewSpeed(speed * multiplier);
    }

    private static void onHarvest(PlayerEvent.HarvestCheck event) {
        if (event.canHarvest() || !active(event.getEntity())) return;
        int stage = Progress.of(event.getEntity()).stage();
        BlockState block = event.getTargetBlock();
        if (stage < 3 || !block.is(BlockTags.MINEABLE_WITH_PICKAXE)) return;
        // A permanent mining head also works with an empty hand.
        if (!block.is(switch (stage) {
            case 3 -> BlockTags.INCORRECT_FOR_STONE_TOOL;
            case 4 -> BlockTags.INCORRECT_FOR_IRON_TOOL;
            default -> BlockTags.INCORRECT_FOR_DIAMOND_TOOL;
        })) event.setCanHarvest(true);
    }

    private static void onBreak(BlockEvent.BreakEvent event) {
        if (event instanceof DomainMove.Transfer) return;
        Player p = event.getPlayer();
        if (!active(p)) return;
        var pos = event.getPos();
        var state = event.getState();
        var data = Progress.of(p);
        if (!Mining.bypass(p,pos,state) && (data.stage() < Mining.gate(state)
                || Mining.step(p,pos,state) < Economy.FRAGMENTS && !(data.finishing && data.digging(pos)))) {
            event.setCanceled(true);
            return;
        }
        // Keep the old depth until loot generation. Removing the block clears its chunk entry first.
        data.breaking = pos.immutable();
        data.breakTime = p.level().getGameTime();
        data.breakDepth = Cuts.depth(p.level(),pos,state);
    }

    private static void onDig(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !active(player)) return;
        Progress data = Progress.of(player);
        BlockPos pos = event.getPos();
        switch (event.getAction()) {
            case ABORT -> {
                data.stopDigging();
                data.aimed = null;
            }
            case STOP -> data.stopDigging();
            case START -> {
                data.stopDigging();
                data.aimed = null;
                var level = player.serverLevel();
                if (event.getUseBlock().isFalse() || !player.canInteractWithBlock(pos, 0) || !level.isLoaded(pos)
                        || !level.mayInteract(player, pos)) return;
                BlockState state = level.getBlockState(pos);
                if (Mining.bypass(player,pos,state)) return;
                data.aimed = pos.immutable();
                data.face = event.getFace();
                boolean locked = data.stage() < Mining.gate(state);
                if ((locked && rock(state)) || (!locked && Mining.step(player,pos,state) < Economy.FRAGMENTS)) {
                    data.digging = data.aimed;
                    data.diggingBlock = state.getBlock();
                    data.scraped = Cuts.depth(level,pos,state);
                    data.changed();
                }
                if (locked && level.getGameTime() >= data.nextHint) {
                    data.nextHint = level.getGameTime() + 35;
                    String key = Mining.wood(state) ? "mcmod.lock.wood" : rock(state) ? "mcmod.lock.rock" : "mcmod.lock.stone";
                    player.displayClientMessage(Component.translatable(key, Component.keybind("key.mcmod.workshop")), true);
                }
            }
            default -> { }
        }
    }

    private static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        Progress data = Progress.of(player);
        data.refreshEquipment(player);
        Talents.tick(player, data);
        if (!data.inTrial()) data.exploration.visit(player,data);
        if (data.pursuing() > 0 && active(player)) data.pursuits.elapse();
        if (data.digging != null) {
            if (!active(player)) data.stopDigging();
            else if (++data.diggingTicks % Economy.scrapeTicks(data.stage()) == 0) scrape(player, data);
        }
        if (!data.inTrial() && player.tickCount % 20 == 0) {
            Hunts.tick(player, data);
            Compass.tick(player, data);
        }
        if (data.tick(player.level().getGameTime())) WorkshopNet.sync(player, false);
    }

    private static void scrape(ServerPlayer player, Progress data) {
        var level = player.serverLevel();
        BlockPos pos = data.digging;
        if (!player.canInteractWithBlock(pos, 0) || !level.isLoaded(pos) || !level.mayInteract(player, pos)
                || player.blockActionRestricted(level, pos, player.gameMode.getGameModeForPlayer())
                || !(player.pick(player.blockInteractionRange(), 1, false) instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(pos)) {
            data.stopDigging();
            return;
        }
        var state = level.getBlockState(pos);
        var tool = player.getMainHandItem();
        if (!state.is(data.diggingBlock) || Mining.bypass(player,pos,state)
                || !tool.getItem().canAttackBlock(state,level,pos,player)) {
            data.stopDigging();
            return;
        }
        if (rock(state) && data.stage() < 3) {
            // A stone-only spawn can grind enough dust to start a tree farm.
            int amount = Economy.scrapeSize(data.stage());
            data.scraped = (data.scraped + amount - 1) % Economy.FRAGMENTS + 1;
            data.earn((long) amount * data.handYield());
            Deed.FIRST.award(player);
        } else {
            int step = Mining.step(player,pos,state);
            if (step >= Economy.FRAGMENTS || data.stage() < Mining.gate(state)) {
                data.stopDigging();
                return;
            }
            int cut = Cuts.depth(level,pos,state);
            int next = Math.min(Economy.FRAGMENTS, cut + step);
            if (next == Economy.FRAGMENTS) {
                // Exactly one real vanilla break, including protection, durability, enchantments, XP and drops.
                data.finishing = true;
                try {
                    boolean destroyed = player.gameMode.destroyBlock(pos);
                    // Without a shovel, snow awards no vanilla loot and therefore
                    // fires no BlockDropsEvent. Settle only the last unpaid slice.
                    if (destroyed && state.is(Blocks.SNOW_BLOCK) && pos.equals(data.breaking)
                            && !level.getBlockState(pos).is(Blocks.SNOW_BLOCK)) {
                        data.breaking = null;
                        Mining.credit(player, state, tool, cut, Economy.FRAGMENTS);
                        Deed.FIRST.award(player);
                        Deed.BLOCK.award(player);
                    }
                } finally { data.stopDigging(); }
                return;
            }
            Cuts.carve(level,pos,state,next);
            data.scraped = next;
            data.changed();
            if (state.is(Blocks.SNOW_BLOCK) || state.canHarvestBlock(level,pos,player)) {
                Mining.credit(player,state,tool,cut,next);
                if (soil(state)) Deed.FIRST.award(player);
            }
        }
        var at = hit.getLocation();
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,
                state.getBlock() instanceof SoilBlock ? Blocks.DIRT.defaultBlockState() : state),
                at.x, at.y + .04, at.z, 4, .07, .06, .07, .025);
    }

    private static void onDrops(BlockDropsEvent event) {
        if (!(event.getBreaker() instanceof ServerPlayer player) || !active(player)) return;
        Progress data = Progress.of(player);
        BlockState state = event.getState();
        var pos = event.getPos();
        if (!pos.equals(data.breaking) || data.breakTime != player.level().getGameTime()) return;
        data.breaking = null;
        Mining.credit(player,state,event.getTool(),data.breakDepth,Economy.FRAGMENTS);
        if (soil(state)) {
            Deed.FIRST.award(player);
            Deed.BLOCK.award(player);
        }
        if (data.sweeping || !pos.equals(data.aimed)) return;
        data.aimed = null;
        int shape=data.miningMode(player);
        if (shape==0 || data.face == null || player.isShiftKeyDown() || state.hasBlockEntity()
                || !state.getFluidState().isEmpty() || Mining.bypass(player,pos,state)
                || Mining.step(player,pos,state) != Economy.FRAGMENTS) return;
        var level = player.serverLevel();
        var axis = data.face.getAxis();
        data.sweeping = true;
        try {
            if (shape==3) {
                chain(player,state,pos,event.getTool(),data);
                return;
            }
            int radius=shape==2?2:1;
            for (int a=-radius; a<=radius; ++a) for (int b=-radius; b<=radius; ++b) {
                if (a==0 && b==0) continue;
                if (!event.getTool().isEmpty() && !player.getMainHandItem().is(event.getTool().getItem())) return;
                var neighbor = switch (axis) {
                    case X -> pos.offset(0,a,b);
                    case Y -> pos.offset(a,0,b);
                    case Z -> pos.offset(a,b,0);
                };
                if (!level.isLoaded(neighbor) || !level.mayInteract(player,neighbor)
                        || !player.canInteractWithBlock(neighbor,radius==2 ? 3.0 : 1.5)) continue;
                var other = level.getBlockState(neighbor);
                if (!other.is(state.getBlock()) || other.hasBlockEntity() || !other.getFluidState().isEmpty()
                        || Mining.bypass(player,neighbor,other) || Mining.gate(other) > data.stage()
                        || Mining.step(player,neighbor,other) < Economy.FRAGMENTS
                        || !other.canHarvestBlock(level,neighbor,player)) continue;
                player.gameMode.destroyBlock(neighbor);
            }
        } finally { data.sweeping = false; }
    }

    // Only expand through successfully harvested neighbors. A protected tile
    // stops the search in that direction; checking never loads a new chunk.
    private static void chain(ServerPlayer player,BlockState original,BlockPos start,ItemStack tool,Progress data) {
        if (!original.is(net.neoforged.neoforge.common.Tags.Blocks.ORES)
                && !original.is(BlockTags.LOGS) && !original.is(Blocks.ANCIENT_DEBRIS)) return;
        var pending=new java.util.ArrayDeque<BlockPos>();
        var seen=new java.util.HashSet<BlockPos>();
        var level=player.serverLevel();
        pending.add(start);
        seen.add(start);
        int mined=1;
        while(!pending.isEmpty()) {
            var from=pending.removeFirst();
            for(var direction:net.minecraft.core.Direction.values()) {
                if (mined>=64 || !player.getMainHandItem().is(tool.getItem()) || !Gear.finalTool(player.getMainHandItem())) return;
                var next=from.relative(direction);
                if (!seen.add(next) || !level.isLoaded(next) || !player.canInteractWithBlock(next,12)
                        || !level.mayInteract(player,next)) continue;
                var state=level.getBlockState(next);
                if (!state.is(original.getBlock()) || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                        || Mining.bypass(player,next,state) || Mining.gate(state)>data.stage()
                        || Mining.step(player,next,state)<Economy.FRAGMENTS || !state.canHarvestBlock(level,next,player)) continue;
                if (player.gameMode.destroyBlock(next)) {
                    ++mined;
                    pending.addLast(next);
                }
            }
        }
    }

    private Gathering() {}
}
