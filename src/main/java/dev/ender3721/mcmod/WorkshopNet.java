package dev.ender3721.mcmod;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class WorkshopNet {
    static final String PROTOCOL = "7";
    public static final int UPGRADE = 0, TRIAL_QUICK = 19, ATTUNE = 20;
    public static final int BUILD = 1;
    public static final int FORGE = 3;
    public static final int WALK = 7;
    public static final int AREA = 8;
    public static final int NAVIGATE = 9;

    public static final int TEMPER = 11;
    public static final int TALENT = 12;
    public static final int COOK = 13;
    public static final int TALENT_FAILED = 14; // receipt only
    public static final int UNLOCK = 15;
    public static final int EXTEND = 16, RECOVER = 17, ZERO = 18;

    public record Order(int action, int index, int expectedLevel) implements CustomPacketPayload {
        static final Type<Order> TYPE = new Type<>(McMod.id("order"));
        static final StreamCodec<ByteBuf, Order> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Order::action, ByteBufCodecs.VAR_INT, Order::index,
                ByteBufCodecs.VAR_INT, Order::expectedLevel, Order::new);
        @Override public Type<Order> type() { return TYPE; }
    }

    public record SetMill(BlockPos pos) implements CustomPacketPayload {
        static final Type<SetMill> TYPE = new Type<>(McMod.id("switch_mill"));
        static final StreamCodec<ByteBuf, SetMill> CODEC = BlockPos.STREAM_CODEC.map(SetMill::new, SetMill::pos);
        @Override public Type<SetMill> type() { return TYPE; }
    }

    static void switchMill(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        if (player.containerMenu != player.inventoryMenu || !player.canInteractWithBlock(pos, 0) || !level.isLoaded(pos)
                || !(level.getBlockEntity(pos) instanceof MillEntity mill)) return;
        var hit = level.clip(new ClipContext(player.getEyePosition(), pos.getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.BLOCK && !pos.equals(hit.getBlockPos())) return;
        mill.switchMode(player);
    }

    private record Snapshot(CompoundTag state) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE = new Type<>(McMod.id("snapshot"));
        static final StreamCodec<ByteBuf, Snapshot> CODEC =
                ByteBufCodecs.COMPOUND_TAG.map(Snapshot::new, Snapshot::state);
        @Override public Type<Snapshot> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(PROTOCOL);
        registrar.playToServer(SetMill.TYPE, SetMill.CODEC, (msg, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) switchMill(player, msg.pos());
        });
        registrar.playToClient(Snapshot.TYPE, Snapshot.CODEC, (msg, ctx) ->
                Progress.of(ctx.player()).applySnapshot(ctx.player().registryAccess(), msg.state()));
        registrar.playToServer(Order.TYPE, Order.CODEC, (msg, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) Workshop.process(player, msg);
        });
    }

    static void sync(ServerPlayer player, boolean open) {
        PacketDistributor.sendToPlayer(player, new Snapshot(Progress.of(player).snapshot(player.registryAccess(), open)));
    }

    private WorkshopNet() {}
}
