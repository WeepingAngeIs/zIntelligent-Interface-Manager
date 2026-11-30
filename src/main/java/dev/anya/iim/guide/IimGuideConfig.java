package dev.anya.iim.guide;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Server-owned disclosure policy. The client cannot expand these permissions. */
public final class IimGuideConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.IntValue MINIMUM_PERMISSION_LEVEL;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> PUBLIC_NAMESPACES;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> DENIED_SOURCE_IDS;
    public static final ModConfigSpec.IntValue MAX_TABLES;
    public static final ModConfigSpec.IntValue MAX_SOURCES;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("itemGuide");
        ENABLED = builder.comment("Allow the IIM How to get view. It never changes recipes or loot.")
            .define("enabled", true);
        MINIMUM_PERMISSION_LEVEL = builder.comment("Minimum vanilla permission level needed for each guide request, from 0 to 4.")
            .defineInRange("minimumPermissionLevel", 0, 0, 4);
        PUBLIC_NAMESPACES = builder.comment("Only chest/entity loot tables and optional source providers in these namespaces may be disclosed.",
                "This is an allow list, not an assertion that every table is public. Deny sensitive IDs below.",
                "Active recipe outputs already synchronized to players are also listed, subject to deniedSourceIds and visibility extensions.")
            .defineListAllowEmpty("publicNamespaces", List.of("minecraft", "cobblemon"),
                value -> value instanceof String text && ResourceLocation.tryParse(text + ":test") != null);
        DENIED_SOURCE_IDS = builder.comment("Never disclose these recipe or loot-table IDs, including nested table references.")
            .defineListAllowEmpty("deniedSourceIds", List.of(),
                value -> value instanceof String text && ResourceLocation.tryParse(text) != null);
        MAX_TABLES = builder.comment("Maximum loaded loot tables inspected per reload. Reaching a limit is reported as incomplete coverage.")
            .defineInRange("maximumTables", 16384, 64, 65536);
        MAX_SOURCES = builder.comment("Maximum item/source associations retained per server reload.")
            .defineInRange("maximumSources", 100000, 256, 500000);
        builder.pop();
        SPEC = builder.build();
    }

    private IimGuideConfig() {}

    static boolean denied(ResourceLocation id) { return DENIED_SOURCE_IDS.get().contains(id.toString()); }
    static boolean allowedNamespace(ResourceLocation id) { return PUBLIC_NAMESPACES.get().contains(id.getNamespace()); }
    static int fingerprint() {
        return java.util.Objects.hash(ENABLED.get(), MINIMUM_PERMISSION_LEVEL.get(), PUBLIC_NAMESPACES.get(),
            DENIED_SOURCE_IDS.get(), MAX_TABLES.get(), MAX_SOURCES.get());
    }
}
