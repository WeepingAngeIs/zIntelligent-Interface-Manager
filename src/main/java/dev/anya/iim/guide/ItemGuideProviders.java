package dev.anya.iim.guide;

import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Integrations may register in their common setup. Sources must describe effective runtime rules,
 * not raw disabled resources or a random sample. No viewer addon is required to use this API.
 */
public final class ItemGuideProviders {
    private static final List<Provider> PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<Visibility> VISIBILITY = new CopyOnWriteArrayList<>();

    private ItemGuideProviders() {}

    @FunctionalInterface
    public interface Provider {
        /** Open a lazy iterator once per recipe/resource reload. Keep each next() operation bounded. */
        Iterator<Contribution> open(MinecraftServer server);
    }

    @FunctionalInterface
    public interface Visibility {
        /** Called for every response, including later pages. All registered rules must allow it. */
        boolean mayView(ServerPlayer player, ResourceLocation item, GuideSource source);
    }

    public record Contribution(ResourceLocation item, GuideSource source, Set<ResourceLocation> dependencies) {
        public Contribution { dependencies = Set.copyOf(dependencies); }
    }

    public static void register(Provider provider) { PROVIDERS.add(java.util.Objects.requireNonNull(provider)); }
    public static void registerVisibility(Visibility rule) { VISIBILITY.add(java.util.Objects.requireNonNull(rule)); }
    static List<Provider> providers() { return List.copyOf(PROVIDERS); }

    static boolean visible(ServerPlayer player, ResourceLocation item, GuideSource source) {
        try {
            for (Visibility rule : VISIBILITY) if (!rule.mayView(player, item, source)) return false;
            return true;
        } catch (RuntimeException failure) {
            return false; // A failed disclosure rule must not expose private server information.
        }
    }
}
