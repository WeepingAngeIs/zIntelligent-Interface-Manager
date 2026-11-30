package dev.anya.iim.gametest;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.AddPackFindersEvent;

/** Hosted integration-test fixture only; never packaged in the distributable IIM jar. */
@Mod(IimTestMod.ID)
public final class IimTestMod {
    public static final String ID = "iim_test";
    public static final ResourceLocation REFERENCE_PACK = ResourceLocation.fromNamespaceAndPath(ID, "pack_reference");
    public static final String REFERENCE_PACK_ID = "mod/" + REFERENCE_PACK;

    public IimTestMod(IEventBus modBus) {
        modBus.addListener(IimTestMod::addReferencePack);
    }

    private static void addReferencePack(AddPackFindersEvent event) {
        // A supplied override is a separate, higher-priority data pack. Putting it in ordinary
        // mod data makes the outcome depend on the relative ordering of iim_test and Cobblemon.
        event.addPackFinders(REFERENCE_PACK, PackType.SERVER_DATA,
            Component.literal("IIM original Pasture restriction test reference"),
            PackSource.BUILT_IN, true, Pack.Position.TOP);
    }
}
