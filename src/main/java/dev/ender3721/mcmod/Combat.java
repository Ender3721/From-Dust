package dev.ender3721.mcmod;

import static dev.ender3721.mcmod.Economy.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class Combat {
    /** Stable modifier IDs prevent duplicate buffs on reconnect, respawn and dimension transfer. */
    static void apply(ServerPlayer player) {
        var progress = Progress.of(player);
        int strike = progress.level(Skill.STRIKE);
        int guard = progress.level(Skill.GUARD);
        int stride = progress.walking() ? 0 : progress.level(Skill.STRIDE);
        int boots = progress.walking() ? 0 : Gear.worn(player).speed();
        boolean active = Gathering.benefits(player);
        float before = player.getMaxHealth();
        update(player, Attributes.ATTACK_DAMAGE, "strike", active ? attack(strike) : 0, false);
        update(player, Attributes.ARMOR, "guard", active ? armor(guard) : 0, false);
        update(player, Attributes.MAX_HEALTH, "vitality", active ? health(guard) : 0, false);
        update(player, Attributes.MOVEMENT_SPEED, "stride", active ? (speed(stride)+boots) / 100.0 : 0, true);
        update(player, Attributes.STEP_HEIGHT, "step", active && stride >= 3 ? .5 : 0, false);
        if (player.isAlive() && player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
        if (player.isAlive() && before < player.getMaxHealth() && player.getHealth() >= before) player.setHealth(player.getMaxHealth());
    }

    private static void update(ServerPlayer p, Holder<Attribute> attr, String key, double value, boolean multiply) {
        var instance = p.getAttribute(attr);
        if (instance == null) return;
        var id = McMod.id(key);
        var old = instance.getModifier(id);
        if (old != null && old.amount() == value) return;
        if (old != null) instance.removeModifier(id);
        if (value == 0) return;
        var modifier = new AttributeModifier(id, value, multiply
                ? AttributeModifier.Operation.ADD_MULTIPLIED_BASE : AttributeModifier.Operation.ADD_VALUE);
        // Vanilla loads saved max-health modifiers before clamping the saved health.
        // Reapplying this bonus only at login would turn a wounded 25/40 into 40/40.
        if (attr.equals(Attributes.MAX_HEALTH)) instance.addPermanentModifier(modifier);
        else instance.addTransientModifier(modifier);
    }

    static boolean blink(ServerPlayer player, Progress p) {
        int range = blinkRange(p.level(Skill.STRIDE));
        if (!Gathering.benefits(player) || player.isSleeping() || player.isPassenger()
                || player.isFallFlying() || player.isChangingDimension()) return false;
        if (range == 0 || p.blink() > 0) {
            player.displayClientMessage(range == 0 ? Component.translatable("mcmod.blink.lock")
                    : Component.translatable("mcmod.blink.wait", (p.blink() + 19) / 20), true);
            return false;
        }
        Vec3 to = landing(player, range);
        if (to == null) return false;
        ServerLevel level = player.serverLevel();
        trail(level, player.position());
        player.teleportTo(to.x, to.y, to.z);
        player.setDeltaMovement(Vec3.ZERO);
        player.setOnGround(false);
        player.hurtMarked = true;
        player.resetFallDistance();
        trail(level, to);
        p.stopDigging();
        p.blinkUsed();
        Deed.BLINK.award(player);
        return true;
    }

    /** Aim at the first physical face. A floating destination is valid and gravity takes over. */
    static Vec3 landing(ServerPlayer player, int range) {
        ServerLevel level = player.serverLevel();
        var eye = player.getEyePosition();
        var look = player.getLookAngle().normalize();
        for (int d = 1; d <= range; d++) {
            if (!level.hasChunkAt(BlockPos.containing(eye.add(look.scale(d))))) {
                range = d - 1;
                break;
            }
        }
        if (range <= 0) return null;
        var hit = level.clip(new ClipContext(eye, eye.add(look.scale(range)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double far = hit.getLocation().distanceTo(eye);
        if (hit.getType() == HitResult.Type.BLOCK) {
            Direction face = hit.getDirection();
            Vec3 target = hit.getLocation();
            double margin = player.getBbWidth() * .5 + .015;
            Vec3 feet = switch (face) {
                case UP -> target.add(0, .002, 0);
                case DOWN -> target.add(0, -player.getBbHeight() - .015, 0);
                default -> target.add(face.getStepX() * margin, -player.getEyeHeight(), face.getStepZ() * margin);
            };
            if (fits(player, feet, range)) return feet;
            // A ledge or low beam may occupy just the feet or forehead at the hit point.
            if (face.getAxis().isHorizontal() && far > 1) {
                for (double dy = .25; dy <= 1.5; dy += .25) {
                    var up = feet.add(0, dy, 0);
                    if (fits(player, up, range)) return up;
                    var down = feet.add(0, -dy, 0);
                    if (fits(player, down, range)) return down;
                }
            }
        }
        // Back off along the original sight line at corners. Never search down for ground.
        for (double distance = far; distance >= .25; distance -= .125) {
            Vec3 feet = player.position().add(look.scale(distance));
            if (fits(player, feet, range)) return feet;
        }
        return null;
    }

    private static boolean fits(ServerPlayer player, Vec3 feet, int range) {
        var level = player.serverLevel();
        double moved = feet.distanceToSqr(player.position());
        if (moved < .0625 || moved > range * range + .001) return false;
        var box = player.getBoundingBox().move(feet.subtract(player.position()));
        var min = BlockPos.containing(box.minX, box.minY, box.minZ);
        var max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        if (level.isOutsideBuildHeight(min) || level.isOutsideBuildHeight(max)
                || !level.getWorldBorder().isWithinBounds(min) || !level.getWorldBorder().isWithinBounds(max)
                || !level.hasChunksAt(min, max) || !level.noCollision(player, box)) return false;
        return level.clip(new ClipContext(player.getEyePosition(), feet.add(0, player.getEyeHeight(), 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    // Summoned enemies still require ordinary, nonhazardous ground.
    static boolean safe(ServerLevel level, BlockPos at) {
        if (level.isOutsideBuildHeight(at.below()) || level.isOutsideBuildHeight(at.above())
                || !level.hasChunkAt(at) || !level.getWorldBorder().isWithinBounds(at)) return false;
        BlockState below = level.getBlockState(at.below());
        if (!below.isFaceSturdy(level, at.below(), Direction.UP) || dangerous(below)) return false;
        return !dangerous(level.getBlockState(at)) && !dangerous(level.getBlockState(at.above()))
                && level.noCollision(new AABB(at).expandTowards(0, 1, 0).deflate(.01));
    }

    private static boolean dangerous(BlockState state) {
        return !state.getFluidState().isEmpty() || state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.CACTUS) || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE) || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL);
    }
    private static void trail(ServerLevel level, Vec3 at) {
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y + .9, at.z, 32, .28, .52, .28, .06);
        level.playSound(null, BlockPos.containing(at), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, .5F, 1.35F);
    }
    private Combat() {}
}
