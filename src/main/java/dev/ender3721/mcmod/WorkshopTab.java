package dev.ender3721.mcmod;

import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class WorkshopTab {
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB,McMod.ID);
    public static final Supplier<CreativeModeTab> WORKSHOP = TABS.register("workshop", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.mcmod.workshop"))
            .icon(() -> new ItemStack(DustBottle.LARGE.get()))
            .withSearchBar()
            .displayItems((parameters,out) -> contents(out))
            .build());

    static void register(IEventBus bus) {
        TABS.register(bus);
        bus.addListener(WorkshopTab::vanilla);
    }

    private static void vanilla(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FOOD_AND_DRINKS) bottles(event);
    }

    private static void bottles(CreativeModeTab.Output out) {
        out.accept(DustBottle.SMALL.get());
        out.accept(DustBottle.MEDIUM.get());
        out.accept(DustBottle.LARGE.get());
    }

    private static void contents(CreativeModeTab.Output out) {
        // Two rows of nine, then one row for each equipment tier.
        bottles(out);
        for (int rank=1; rank<=4; rank++) out.accept(Gear.ingot(rank));
        out.accept(SummoningCore.METAL.get());
        out.accept(IncrementForge.BLOCK.get());

        out.accept(Backpacks.NORMAL.get());
        out.accept(Backpacks.INFINITE.get());
        out.accept(Backpacks.ADVANCED.get());
        out.accept(Backpacks.FINAL.get());
        out.accept(Relics.COMPASS.get());
        out.accept(Relics.DOMAIN.get());
        out.accept(Relics.SEAL.get());
        out.accept(Relics.CORE.get());
        out.accept(SummoningCore.CORE.get());

        for (int rank=1; rank<=4; rank++)
            for (var kind : Gear.Kind.values()) out.accept(Gear.item(kind,rank));
        for (var line : Economy.Line.values()) out.accept(Machines.block(line));
    }

    private WorkshopTab() {}
}
