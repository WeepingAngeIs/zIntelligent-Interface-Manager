package dev.anya.iim.client.api;

import dev.anya.iim.core.LayoutPlanner.Rect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.DispenserScreen;
import net.minecraft.client.gui.screens.inventory.HopperScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;

/**
 * Client extension point. An integration can reserve space or register its own
 * exact screen class without requiring a separate IIM addon. Unknown classes
 * receive the dedicated view and are never moved by a guessed reflection hook.
 */
public final class ScreenSpaces {
    public record Space(Rect host, List<Rect> reserved, boolean trusted, String explanation) {
        public Space { reserved = List.copyOf(reserved); }
    }
    public interface Adapter<S extends Screen> {
        /** Natural, unshifted bounds containing every slot, widget and custom control. */
        Space measure(S screen);
        default boolean supportsRepositioning() { return false; }
        /**
         * Apply the complete placement transaction, including render, slots, widgets,
         * tooltip coordinates and all input hit testing. Return true only after it
         * is valid. Must be idempotent and must not replace/close the screen or menu.
         */
        default boolean place(S screen, Rect target) { return false; }
        /** Restore the natural layout without resetting focus, search or scroll state. */
        default void restore(S screen) {}
    }

    private static final Map<Class<?>, Adapter<?>> ADAPTERS = new LinkedHashMap<>();
    private static final List<Function<Screen, List<Rect>>> RESERVATIONS = new ArrayList<>();
    private static final Set<String> VANILLA = Set.of(
        "ContainerScreen", "HopperScreen", "ShulkerBoxScreen", "DispenserScreen",
        "BrewingStandScreen", "AnvilScreen", "EnchantmentScreen", "GrindstoneScreen",
        "StonecutterScreen", "SmithingScreen", "CartographyTableScreen", "LoomScreen",
        "BeaconScreen", "MerchantScreen", "CraftingScreen", "InventoryScreen",
        "FurnaceScreen", "BlastFurnaceScreen", "SmokerScreen"
    );
    private static final Set<String> RECIPE_BOOK = Set.of("CraftingScreen", "InventoryScreen", "FurnaceScreen", "BlastFurnaceScreen", "SmokerScreen");

    static {
        register(ContainerScreen.class, new NativeContainerAdapter<>());
        register(HopperScreen.class, new NativeContainerAdapter<>());
        register(ShulkerBoxScreen.class, new NativeContainerAdapter<>());
        register(DispenserScreen.class, new NativeContainerAdapter<>());
    }

    private ScreenSpaces() {}
    public static <S extends Screen> void register(Class<S> exactScreenClass, Adapter<S> adapter) {
        ADAPTERS.put(exactScreenClass, adapter);
    }
    public static void reserve(Function<Screen, List<Rect>> provider) { RESERVATIONS.add(provider); }

    @SuppressWarnings("unchecked")
    public static Adapter<Screen> adapter(Screen screen) { return (Adapter<Screen>) ADAPTERS.get(screen.getClass()); }

    /**
     * Bridge for the scoped vanilla-background mixin. Those renderers calculate
     * their own centered X instead of reading leftPos. Only the exact registered
     * native adapter can translate that background into its placement transaction.
     * Unknown subclasses and user-supplied adapters never inherit this behavior.
     */
    public static int nativeBackgroundX(Screen screen, int renderedX) {
        Adapter<?> adapter = ADAPTERS.get(screen.getClass());
        return adapter instanceof NativeContainerAdapter<?> nativeAdapter
                ? nativeAdapter.backgroundX(screen, renderedX) : renderedX;
    }

    public static Space measure(Screen screen) {
        Adapter<Screen> adapter = adapter(screen);
        Space space;
        if (adapter != null) {
            try { space = adapter.measure(screen); }
            catch (RuntimeException failure) { return unknown(screen, "Screen integration could not establish a safe layout."); }
        } else if (screen instanceof AbstractContainerScreen<?> container
                && screen.getClass().getPackageName().equals("net.minecraft.client.gui.screens.inventory")
                && VANILLA.contains(screen.getClass().getSimpleName())) {
            space = vanillaSpace(container, new Rect(container.getGuiLeft(), container.getGuiTop(), container.getXSize(), container.getYSize()));
        } else if (screen.getClass().getName().equals("dev.anya.storage.Client$Screen")) {
            // Audited StoragePlus uses a private scaled StorageGrid for ALL rendering
            // and hit testing; removed() retires its session. Do not move native fields.
            space = unknown(screen, "Storage Plus keeps its exact screen and session while this separate recipe view is open.");
        } else {
            space = unknown(screen, "This custom screen has no certified safe-area adapter; its original layout stays intact.");
        }
        List<Rect> all = new ArrayList<>(space.reserved());
        for (Function<Screen, List<Rect>> provider : RESERVATIONS) {
            try { all.addAll(provider.apply(screen)); }
            catch (RuntimeException failure) { return unknown(screen, "An integration could not confirm its occupied screen area."); }
        }
        return new Space(space.host(), all, space.trusted(), space.explanation());
    }

    private static Space unknown(Screen screen, String note) {
        return new Space(new Rect(0, 0, screen.width, screen.height), List.of(), false, note);
    }
    private static Space vanillaSpace(AbstractContainerScreen<?> screen, Rect host) {
        for (var slot : screen.getMenu().slots) {
            if (slot.isActive() && (slot.x - 1 < 0 || slot.y - 1 < 0 || slot.x + 17 > host.width() || slot.y + 17 > host.height()))
                return new Space(host, List.of(), false, "This menu has slots outside its certified background; use the separate recipe view.");
        }
        List<Rect> occupied = new ArrayList<>();
        for (var child : screen.children()) {
            if (child instanceof AbstractWidget widget && widget.visible) {
                Rect bounds = new Rect(widget.getX(), widget.getY(), Math.max(0, widget.getWidth()), Math.max(0, widget.getHeight()));
                if (!inside(host, bounds)) occupied.add(bounds);
            }
        }
        // Reserve the full potential recipe-book footprint without private-state guesses.
        if (RECIPE_BOOK.contains(screen.getClass().getSimpleName()))
            occupied.add(new Rect(Math.max(0, host.x() - 154), 0, Math.max(0, Math.min(154, host.x())), screen.height));
        if (screen.getClass().getSimpleName().equals("InventoryScreen")
                && Minecraft.getInstance().player != null && !Minecraft.getInstance().player.getActiveEffects().isEmpty())
            occupied.add(new Rect(host.right() + 2, 0, 124, screen.height));
        boolean anotherViewer = ModList.get().isLoaded("emi") || ModList.get().isLoaded("jei") || ModList.get().isLoaded("roughlyenoughitems");
        return new Space(host, occupied, !anotherViewer,
                anotherViewer ? "Another viewer is installed; use the separate IIM view to avoid overlay collisions." : "Known vanilla menu bounds.");
    }

    /** These four vanilla screens have no native out-of-panel widgets. */
    private static final class NativeContainerAdapter<S extends AbstractContainerScreen<?>> implements Adapter<S> {
        private record Position(int natural, int placed, int width, int height) {}
        private final Map<S, Position> positions = new WeakHashMap<>();
        private final Set<Screen> rejectedBackgrounds = Collections.newSetFromMap(new WeakHashMap<>());
        @Override public Space measure(S screen) {
            Position position = positions.get(screen);
            if (rejectedBackgrounds.contains(screen)) {
                restore(screen);
                return new Space(new Rect(screen.getGuiLeft(), screen.getGuiTop(), screen.getXSize(), screen.getYSize()), List.of(), false,
                        "This background no longer uses its certified native origin; use the separate recipe view.");
            }
            if (!screen.children().isEmpty()) {
                restore(screen);
                return new Space(new Rect(screen.getGuiLeft(), screen.getGuiTop(), screen.getXSize(), screen.getYSize()), List.of(), false,
                        "Another integration attached controls to this menu; a certified safe-area adapter is needed for docking.");
            }
            if (position != null && (position.width() != screen.width || position.height() != screen.height
                    || position.placed() != screen.getGuiLeft())) {
                // Native init/resize already established a fresh natural layout.
                positions.remove(screen); position = null;
            }
            int x = position == null ? screen.getGuiLeft() : position.natural();
            return vanillaSpace(screen, new Rect(x, screen.getGuiTop(), screen.getXSize(), screen.getYSize()));
        }
        @Override public boolean supportsRepositioning() { return true; }
        @Override public boolean place(S screen, Rect target) {
            // Foreign buttons/listeners may store their own absolute coordinates.
            // Do not move a host to which any such controller has been attached.
            if (rejectedBackgrounds.contains(screen) || !screen.children().isEmpty() || target.y() != screen.getGuiTop()
                    || target.width() != screen.getXSize() || target.height() != screen.getYSize()) return false;
            Position old = positions.get(screen);
            int natural = old == null ? screen.getGuiLeft() : old.natural();
            screen.leftPos = target.x();
            positions.put(screen, new Position(natural, target.x(), screen.width, screen.height));
            return screen.getGuiLeft() == target.x();
        }
        @SuppressWarnings("unchecked")
        private int backgroundX(Screen rawScreen, int renderedX) {
            Position position = positions.get(rawScreen);
            if (position == null || !(rawScreen instanceof AbstractContainerScreen<?> container)) return renderedX;
            if (position.width() != rawScreen.width || position.height() != rawScreen.height
                    || container.getGuiLeft() != position.placed()) return renderedX;
            if (renderedX == position.natural()) return position.placed();
            // A cooperating hook may already have used the moved origin.
            if (renderedX == position.placed()) return renderedX;
            // Another transform invalidated the certified origin. Restore all
            // native coordinates and let Render.Post switch to the safe modal.
            restore((S) rawScreen);
            rejectedBackgrounds.add(rawScreen);
            return renderedX;
        }
        @Override public void restore(S screen) {
            Position position = positions.remove(screen);
            if (position != null && position.width() == screen.width && position.height() == screen.height
                    && position.placed() == screen.getGuiLeft()) screen.leftPos = position.natural();
        }
    }
    private static boolean inside(Rect outer, Rect inner) {
        return inner.x() >= outer.x() && inner.y() >= outer.y() && inner.right() <= outer.right() && inner.bottom() <= outer.bottom();
    }
}
