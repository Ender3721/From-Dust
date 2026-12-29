package dev.ender3721.mcmod;

import com.mojang.logging.LogUtils;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import java.util.function.Supplier;

@Mod(McMod.ID)
public final class McMod {
    public static final String ID = "mcmod";

    private static final DeferredRegister<AttachmentType<?>> DATA =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ID);
    public static final Supplier<AttachmentType<Progress>> PROGRESS = DATA.register("progress",
            () -> AttachmentType.serializable(Progress::new).copyOnDeath().build());

    public static final Supplier<AttachmentType<Cuts.Journal>> CUTS = DATA.register("cuts",
            () -> AttachmentType.serializable(Cuts.Journal::new).build());

    public McMod(IEventBus bus) {
        DATA.register(bus);
        MeridianMusic.SOUNDS.register(bus);
        Machines.register(bus);
        Domain.register(bus,NeoForge.EVENT_BUS);
        FinalTrial.register(NeoForge.EVENT_BUS);
        Relics.register(bus);
        Gear.register(bus);
        IncrementForge.register(bus);
        SummoningCore.register(bus);
        Backpacks.register(bus);
        DustBottle.register(bus);
        WorkshopTab.register(bus);
        Hunter.register(bus);
        Hunts.register(NeoForge.EVENT_BUS);
        bus.addListener(WorkshopNet::register);
        bus.addListener(Cuts::packets);
        Cuts.register(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(MillBlock::rightClick);
        Gathering.register(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(McMod::registerCommands);
        LogUtils.getLogger().info("McMod loaded | From Dust");
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }

    // 只向输入指令的人回显当前坐标，生存模式也能用。
    private static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ID)
                .then(Commands.literal("reclaim").executes(context ->
                    TrialReturns.claim(context.getSource().getPlayerOrException()))
                    .then(Commands.literal("pack").executes(context ->
                            TrialReturns.claim(context.getSource().getPlayerOrException(),true))))
                .then(Commands.literal("abandon").executes(context ->
                    FinalTrial.abort(context.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("return").executes(context ->
                    Domain.leave(context.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("workshop").executes(context -> {
                    WorkshopNet.sync(context.getSource().getPlayerOrException(), true);
                    return 1;
                }))
                .executes(context -> {
            var source = context.getSource();
            BlockPos pos = BlockPos.containing(source.getPosition());
            source.sendSuccess(() -> Component.translatable("commands.mcmod.ready",
                    pos.getX(), pos.getY(), pos.getZ()), false);
            return 1;
        }));
    }
}
