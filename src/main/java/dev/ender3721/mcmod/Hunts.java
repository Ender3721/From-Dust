package dev.ender3721.mcmod;

import java.math.BigInteger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

final class Hunts {
    static final String POWER = "mcmod.power";
    static final String OWNER = "mcmod.owner";
    private static final String EXACT = "mcmod.exact_power";
    private static final String EXTRA_HP = "mcmod.excess_hp";
    private static final String EXTRA_ATK = "mcmod.excess_atk";
    static final String ELITE = "mcmod.elite";

    static void register(IEventBus bus) {
        bus.addListener(Hunts::onSpawn);
        bus.addListener(EventPriority.LOW, Hunts::target);
        bus.addListener(Hunts::onDamage);
        bus.addListener(EventPriority.LOWEST,DragonStrike::before);
        bus.addListener(DragonStrike::after);
        bus.addListener(Hunts::contact);
        bus.addListener(EventPriority.LOWEST, Hunts::protect);
        bus.addListener(EventPriority.LOWEST, Hunts::blast);
        bus.addListener(EventPriority.LOWEST, Hunts::onDeath);
        bus.addListener(EventPriority.LOWEST, Hunts::drops);
    }

    // Vanilla can spawn a natural mob up to 128 blocks from a player. Pick one local
    // player at birth. When ranges overlap, protect the least advanced in the inner ring.
    static ServerPlayer localPlayer(Iterable<ServerPlayer> players, BlockPos pos) {
        ServerPlayer selected = null;
        double best = 128 * 128;
        var center = pos.getCenter();
        for (var p : players) {
            double distance = p.distanceToSqr(center);
            if (distance > 128 * 128 || !Gathering.active(p)) continue;
            if (selected != null && best <= 48 * 48) {
                if (distance > 48 * 48) continue;
                int cmp = Progress.of(p).threatRating().compareTo(Progress.of(selected).threatRating());
                if (cmp > 0 || cmp == 0 && distance >= best) continue;
            } else if (distance > best) continue;
            selected = p;
            best = distance;
        }
        return selected;
    }

    static int nearbyPower(ServerLevel world, BlockPos pos) {
        var player = localPlayer(world.players(), pos);
        return player == null ? 0 : Progress.of(player).threat();
    }

    private static void onSpawn(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof Mob mob) || !(mob instanceof Enemy)
                || mob instanceof FinalBoss || TrialMinion.of(mob)!=null || mob instanceof Warden || mob instanceof WitherBoss || mob instanceof EnderDragon
                || mob.getSpawnType() != MobSpawnType.NATURAL || mob.getPersistentData().contains(POWER)) return;
        var player = localPlayer(level.players(), mob.blockPosition());
        if (player == null) return;
        int rank = Progress.of(player).threat();
        if (rank == 0) return;
        enhance(mob, player, mob instanceof Hunter || mob.getRandom().nextInt(100) < 5 + Math.min(10, rank) * 2);
    }

    static void enhance(Mob mob, ServerPlayer owner, boolean elite) {
        if (mob.getPersistentData().contains(POWER)) return;
        var progress = Progress.of(owner);
        if (progress.threat() < 1) return;
        mob.getPersistentData().putUUID(OWNER, owner.getUUID());
        enhance(mob, progress.threat(), progress.threatRating(), elite);
    }

    static void enhance(Mob mob, int rank, boolean elite) {
        enhance(mob, rank, BigInteger.valueOf(rank), elite);
    }

    private static void enhance(Mob mob, int rank, BigInteger rating, boolean elite) {
        var tag = mob.getPersistentData();
        if (rank < 1 || tag.contains(POWER)) return;
        tag.putInt(POWER, rank);
        if (rating.bitLength() > 31) tag.putString(EXACT, rating.toString());
        tag.putBoolean(ELITE, elite);
        double healthBonus = 18 * Tempering.magnitude(rating) + (elite ? 45 : 0);
        double attackBonus = 9 * Tempering.magnitude(rating) + (elite ? 15 : 0);
        var max = mob.getAttribute(Attributes.MAX_HEALTH);
        var attack = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        var speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        float fraction = mob.getHealth() / mob.getMaxHealth();
        // Store only the excess when a vanilla attribute clamps. Save/load and
        // movement around other players must never re-roll or compound a modifier.
        if (max != null) {
            double intended = max.getValue() + max.getBaseValue() * healthBonus / 100;
            max.addOrReplacePermanentModifier(modifier("enemy_health", healthBonus));
            if (intended > max.getValue() + .001) tag.putDouble(EXTRA_HP, intended / max.getValue());
        }
        if (attack != null) {
            double intended = attack.getValue() + attack.getBaseValue() * attackBonus / 100;
            attack.addOrReplacePermanentModifier(modifier("enemy_power", attackBonus));
            if (intended > attack.getValue() + .001 && attack.getValue() > 0)
                tag.putDouble(EXTRA_ATK, intended / attack.getValue());
        }
        if (speed != null) speed.addOrReplacePermanentModifier(modifier("enemy_speed", Economy.enemySpeed(rank) + (elite ? 4 : 0)));
        mob.setHealth(mob.getMaxHealth() * fraction);
        if (mob instanceof Hunter h) h.rank(rank);
        if (elite && !mob.hasCustomName()) {
            var faction = Component.translatable("mcmod.faction." + (rank >= 7 ? 3 : rank >= 3 ? 2 : 1));
            mob.setCustomName(Component.translatable("mcmod.elite", faction, mob.getType().getDescription(), rating.toString())
                    .withStyle(rank >= 7 ? ChatFormatting.LIGHT_PURPLE : rank >= 3 ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            mob.setCustomNameVisible(true);
        }
    }

    private static AttributeModifier modifier(String key, double percent) {
        return new AttributeModifier(McMod.id(key), percent / 100d, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
    }

    private static int rank(Entity entity) {
        return entity instanceof Mob mob ? mob.getPersistentData().getInt(POWER) : 0;
    }

    private static BigInteger rating(Mob mob) {
        var data = mob.getPersistentData();
        return data.contains(EXACT) ? Tempering.parse(data.getString(EXACT)) : BigInteger.valueOf(rank(mob));
    }

    // Target selection and last-mile damage both need checks. Splash, stray arrows,
    // retargeting and a player arriving after spawn can bypass a target selector.
    private static boolean protectedFrom(Mob mob, ServerPlayer player) {
        if (mob instanceof Hunter h && h.reservedForAnother(player)) return true;
        var tag = mob.getPersistentData();
        if (rank(mob) <= 0 || !tag.hasUUID(OWNER) || player.getUUID().equals(tag.getUUID(OWNER))) return false;
        return Progress.of(player).threatRating().compareTo(rating(mob)) < 0;
    }

    private static void target(LivingChangeTargetEvent event) {
        if (event.getEntity() instanceof Mob mob && event.getNewAboutToBeSetTarget() instanceof ServerPlayer player
                && protectedFrom(mob, player)) event.setCanceled(true);
    }

    private static void onDamage(LivingIncomingDamageEvent event) {
        var victim = event.getEntity();
        if (victim.level().isClientSide || event.getAmount() <= 0) return;
        Entity source = event.getSource().getEntity();
        var direct = event.getSource().getDirectEntity();
        if ((victim instanceof ServerPlayer defender && Progress.of(defender).inTrial() && source!=null
                && !(source instanceof FinalBoss core && core.ownedBy(defender))
                && !TrialMinion.fighting(source,defender))
                || (source instanceof ServerPlayer attacker && Progress.of(attacker).inTrial()
                && !(victim instanceof FinalBoss) && !TrialMinion.fighting(victim,attacker))
                || (TrialMinion.of(source)!=null && !(victim instanceof ServerPlayer owner && TrialMinion.fighting(source,owner)))) {
            event.setCanceled(true);
            return;
        }
        if (event.getSource().is(FinalBoss.STRIKE)) {
            // True damage goes straight to red hearts. Gold hearts remain for normal hits.
            event.addReductionModifier(net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction.ABSORPTION,
                    (container, reduction) -> 0);
            return;
        }
        double amount = event.getAmount();
        // The final set mitigates environmental damage as well as attacks.
        // Keep forced removal (/kill) and the out-of-world failsafe intact.
        if (victim instanceof ServerPlayer wearer && !event.getSource().is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL)
                && !event.getSource().is(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD))
            amount *= (100-Gear.worn(wearer).protection())/100.0;
        if (source instanceof Mob mob && victim instanceof ServerPlayer player) {
            if (protectedFrom(mob, player)) {
                event.setCanceled(true);
                return;
            }
            if (rank(mob) > 0) {
                if (direct instanceof Projectile || mob.getAttribute(Attributes.ATTACK_DAMAGE) == null) {
                    amount *= 1 + .09 * Tempering.magnitude(rating(mob)) + (mob.getPersistentData().getBoolean(ELITE) ? .15 : 0);
                } else amount *= Math.max(1, mob.getPersistentData().getDouble(EXTRA_ATK));
            }
            if (Gathering.benefits(player)) amount /= Tempering.resilience(Progress.of(player).tempered()) * Reforging.defense(player);
        }
        if (source instanceof ServerPlayer player && Gathering.benefits(player) && !(victim instanceof Player)) {
            var data = Progress.of(player);
            if (direct instanceof AbstractArrow) amount += Economy.attack(data.level(Economy.Skill.STRIKE)) * .5;
            if (victim instanceof Enemy) {
                amount *= Tempering.attack(data.tempered());
                if (direct==player) amount *= Reforging.overflow(player);
            }
        }
        if (rank(victim) > 0) amount /= Math.max(1, victim.getPersistentData().getDouble(EXTRA_HP));
        if (amount != event.getAmount()) event.setAmount((float)Math.min(Float.MAX_VALUE / 16d, amount));
    }

    private static void protect(EntityMobGriefingEvent event) {
        if (event.getEntity() instanceof Hunter || event.getEntity() instanceof DomainLord || event.getEntity() instanceof FinalBoss
                || event.getEntity() instanceof ClockEcho || rank(event.getEntity()) > 0
                || event.getEntity() instanceof Projectile projectile && rank(projectile.getOwner()) > 0) {
            event.setCanGrief(false);
        }
    }
    private static void blast(ExplosionEvent.Detonate event) {
        var source = event.getExplosion().getIndirectSourceEntity();
        if (source instanceof Hunter || rank(source) > 0) event.getAffectedBlocks().clear();
    }

    private static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        if (event.getEntity() instanceof Hunter h && h.quarry()!=null) {
            var owner=level.getServer().getPlayerList().getPlayer(h.quarry());
            if (owner!=null) {
                var progress=Progress.of(owner);
                progress.pursuits.died(h.getUUID());
                progress.changed();
            }
        }
        if (event.getEntity() instanceof EnderDragon dragon && level.dimension() == Level.END) {
            if (dragon.getPersistentData().getBoolean("mcmod.dragon_paid")) return;
            dragon.getPersistentData().putBoolean("mcmod.dragon_paid",true);
            for (ServerPlayer player : level.players()) {
                if (Gathering.active(player) && (player.distanceToSqr(dragon) < 192 * 192
                        || player == event.getSource().getEntity())) {
                    var p=Progress.of(player);
                    if (p.has(Deed.DRAGON) && p.coreGift && p.dragonRewardTick!=level.getGameTime()
                            && player==event.getSource().getEntity()) {
                        p.dragonRewardTick=level.getGameTime();
                        Relics.giveCore(player);
                    }
                    Deed.DRAGON.award(player);
                }
            }
            DragonStrike.finish(dragon,event.getSource());
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || !Gathering.active(p)) return;
        int rank = rank(event.getEntity());
        if (rank == 0) return;
        var data = Progress.of(p);
        boolean elite = event.getEntity().getPersistentData().getBoolean(ELITE);
        long reward = (rank <= 10 ? 64L * rank * rank : 640L * rank) * (elite ? 6 : 1);
        data.earn(Gear.killDust(p, reward, event.getSource().getDirectEntity()==p));
        if (elite) {
            Deed.ELITE.award(p);
            data.hunt();
        }
        if (event.getEntity() instanceof Hunter) Deed.HUNTER.award(p);
    }

    private static void drops(LivingDropsEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || !Gathering.active(player)) return;
        var mob = event.getEntity();
        if (mob instanceof WitherBoss || mob instanceof DomainLord) {
            if (!Progress.of(player).has(Deed.DRAGON)
                    || mob instanceof DomainLord lord && !lord.ownedBy(player)) return;
            // Loot appears at the summoner's feet, out of machine bays and void gaps.
            var core=new ItemEntity(mob.level(),player.getX(),player.getY()+.25,player.getZ(),
                    new ItemStack(Relics.CORE.get()),0,.1,0);
            core.setTarget(player.getUUID());
            core.setExtendedLifetime();
            core.setNoPickUpDelay();
            event.getDrops().add(core);
            player.sendSystemMessage(Component.translatable("mcmod.core.drop")
                    .withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
            return;
        }
        if (!mob.getPersistentData().getBoolean(ELITE)) return;
        int rank = rank(mob);
        var ingot = rank >= 7 ? Relics.III : rank >= 4 ? Relics.II : Relics.I;
        var drop = new ItemEntity(mob.level(), mob.getX(), mob.getY() + .4, mob.getZ(),
                new ItemStack(ingot.get(), mob instanceof Hunter ? 2 : 1));
        drop.setDefaultPickUpDelay();
        event.getDrops().add(drop);
    }

    private static void contact(LivingDamageEvent.Post event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        if (event.getEntity() instanceof ServerPlayer target && event.getNewDamage() > 0
                && event.getSource().getEntity() instanceof Hunter hunter && hunter.pursuing(target)) {
            Progress.of(target).pursuits.hit(hunter.getUUID());
        }
        if (event.getEntity() instanceof Hunter hunter && hunter.quarry() != null && hunter.isAlive()) {
            var owner = level.getServer().getPlayerList().getPlayer(hunter.quarry());
            if (owner != null) Progress.of(owner).pursuits.remember(hunter);
        }
    }

    static void tick(ServerPlayer player, Progress data) {
        if (player.tickCount % 60 == 0) Combat.apply(player);
        if (!Gathering.active(player) || data.threat() < 1) return;
        var world = player.serverLevel();
        if (world.getDifficulty() == Difficulty.PEACEFUL) {
            if (data.pursuing() > 0) { data.pursuits.clear(); data.changed(); }
            return;
        }
        if (!world.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;
        if (data.nextHunt > 0) {
            data.nextHunt = Math.max(0, data.nextHunt-20);
            if (data.nextHunt % 100 == 0 || data.nextHunt <= 200) data.changed();
        }
        if (data.pursuing() > 0) {
            data.pursuits.maintain(player);
            return;
        }
        if (data.nextHunt > 0 || player.isSleeping()) return;
        int rank = data.threat();
        int size = rank >= 7 ? 3 : rank >= 3 ? 2 : 1;
        for (int slot=0; slot<size; slot++) {
            var hunter = createRival(player,slot,false,data.threatRating(),1F);
            if (hunter == null) break;
            data.pursuits.add(hunter,data.threatRating());
            hunter.signal(world);
        }
        int count = data.pursuing();
        data.nextHunt = count == 0 ? Pursuits.RETRY : Economy.HUNT_INTERVAL;
        data.changed();
        if (count > 0) {
            player.sendSystemMessage(Component.translatable("mcmod.hunt.begin",count,data.threatRating().toString())
                    .withStyle(ChatFormatting.RED));
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE,SoundSource.PLAYERS,.8F,.7F);
        }
    }

    static Hunter createRival(ServerPlayer player, int slot, boolean relocate, BigInteger rating, float hp) {
        var world = player.serverLevel();
        var hunter = Hunter.TYPE.get().create(world);
        if (hunter == null) return null;
        hunter.getPersistentData().putUUID(OWNER, player.getUUID());
        enhance(hunter, rating.min(BigInteger.valueOf(Integer.MAX_VALUE)).intValue(), rating, true);
        if (!placeAttacker(player, hunter, slot, relocate)) return null;
        hunter.finalizeSpawn(world,world.getCurrentDifficultyAt(hunter.blockPosition()),MobSpawnType.EVENT,null);
        hunter.pursue(player);
        hunter.setHealth(hunter.getMaxHealth()*hp);
        return world.addFreshEntity(hunter) ? hunter : null;
    }

    static final double MIN_DISTANCE = 6.0;
    private static final int[] HEIGHTS = {0,1,-1,2,-2,3,-3};

    // The heightmap alone would put cave encounters on the roof. Search at the
    // player's feet, trying visible candidates first and then paths around corners.
    static boolean placeAttacker(ServerPlayer p, Hunter hunter, int slot, boolean relocate) {
        ServerLevel world = p.serverLevel();
        if (!Gathering.active(p) || p.isSleeping() || p.isChangingDimension()) return false;
        var center = p.blockPosition();
        double heading = relocate ? world.random.nextDouble()*360 : p.getYRot() + (slot == 1 ? -42 : slot == 2 ? 42 : 0);
        Vec3 before = hunter.position();
        float oldYaw = hunter.getYRot();
        boolean grounded = hunter.onGround();
        int pathChecks = 0;
        for (int i=0; i<64 && pathChecks<10; ++i) {
            double offset = i<24 ? ((i+1)/2)*15*(i%2==0?-1:1) : (i-24)*137.508;
            double a = Math.toRadians(heading + offset);
            int radius = i<24 ? (relocate ? 8 + world.random.nextInt(5) : 9+i%4) : 8+i%5;
            var column = center.offset((int)Math.round(-Math.sin(a)*radius),0,(int)Math.round(Math.cos(a)*radius));
            if (!world.hasChunkAt(column)) continue;
            for (int dy:HEIGHTS) {
                var at = column.above(dy);
                if (!Combat.safe(world, at)) continue;
                var goal = Vec3.atBottomCenterOf(at);
                if (!allowedSpot(p, goal) || relocate && hunter.isAddedToLevel() && before.distanceToSqr(goal) < 16
                        || !world.getEntitiesOfClass(Hunter.class,new AABB(at).inflate(1.5),h->h!=hunter).isEmpty()) continue;
                if (i<24 && world.clip(new ClipContext(p.getEyePosition(),goal.add(0,1.5,0),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,p)).getType()!=HitResult.Type.MISS) continue;
                // Probe with a fresh untracked mob when moving an existing one so
                // a rejected candidate never moves a live entity into another chunk.
                Hunter probe = hunter.isAddedToLevel() ? Hunter.TYPE.get().create(world) : hunter;
                if (probe == null) return false;
                float yaw=(float)Math.toDegrees(a)+180;
                probe.moveTo(goal.x,goal.y,goal.z,yaw,0);
                if (!world.noCollision(probe)) continue;
                probe.setOnGround(true);
                probe.getNavigation().stop();
                ++pathChecks;
                var path=probe.getNavigation().createPath(p,0);
                if (path==null || !path.canReach() || path.getNodeCount()>radius*2+6) break;
                if (probe!=hunter) {
                    hunter.teleportTo(goal.x,goal.y,goal.z);
                    hunter.setYRot(yaw);
                    hunter.setOnGround(true);
                    hunter.getNavigation().stop();
                }
                hunter.getNavigation().moveTo(path,1.22);
                return true;
            }
        }
        if (!hunter.isAddedToLevel()) {
            hunter.moveTo(before.x,before.y,before.z,oldYaw,0);
            hunter.setOnGround(grounded);
        }
        return false;
    }

    private static boolean allowedSpot(ServerPlayer quarry, Vec3 goal) {
        for (ServerPlayer player : quarry.serverLevel().players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            double dx=player.getX()-goal.x, dz=player.getZ()-goal.z;
            if (dx*dx+dz*dz <= MIN_DISTANCE*MIN_DISTANCE) return false;
        }
        return true;
    }

    private Hunts() {}
}
