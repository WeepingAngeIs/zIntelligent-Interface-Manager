package dev.anya.iim.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.anya.iim.client.api.ScreenSpaces;
import dev.anya.iim.core.LayoutPlanner;
import dev.anya.iim.core.LayoutPlanner.Plan;
import dev.anya.iim.core.LayoutPlanner.Rect;
import dev.anya.iim.network.IimNetwork;
import dev.anya.iim.guide.GuideNetwork;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

/** Physical-client entry point: dedicated servers never load Minecraft GUI classes. */
@Mod(value = "iim", dist = Dist.CLIENT)
public final class IimClient {
    private static final KeyMapping SHOW = new KeyMapping("key.iim.show_recipes", KeyConflictContext.GUI,
            KeyModifier.ALT, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.iim");
    private static Session active;
    private static String language = "";

    public IimClient(IEventBus modBus) {
        modBus.addListener(this::keys);
        modBus.addListener(this::reload);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::initScreen);
        NeoForge.EVENT_BUS.addListener(this::recipes);
        NeoForge.EVENT_BUS.addListener(this::login);
        NeoForge.EVENT_BUS.addListener(this::logout);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::renderPre);
        // Render.Post fires even when Pre is cancelled. Draw the bounded modal
        // card after overlay listeners, leaving the live world visible outside it.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::renderPost);
        // Mouse mixins can run before the ScreenEvent wrapper. Claim owned
        // presses/releases at NeoForge's earlier raw-button hook as well.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::rawMouse);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::mouse);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::release);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::drag);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::scroll);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::key);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::keyRelease);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::character);
        IimNetwork.setClientReceiver(ClientCatalog.INSTANCE::page, ClientCatalog.INSTANCE::result);
        GuideNetwork.setClientReceiver(ClientGuide.INSTANCE::page);
    }
    private void keys(RegisterKeyMappingsEvent event) { event.register(SHOW); }
    private void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources ->
                Minecraft.getInstance().execute(() -> {
                    ItemIndex.INSTANCE.invalidate(); ClientCatalog.INSTANCE.invalidateMetadataCache();
                    if (active != null) active.panel.invalidateTextLayout();
                }));
    }
    private void login(ClientPlayerNetworkEvent.LoggingIn event) { ClientCatalog.INSTANCE.connect(); ClientGuide.INSTANCE.clear(); }
    private void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (active != null) active.close(); active = null;
        ClientCatalog.INSTANCE.disconnect(); ClientGuide.INSTANCE.clear(); ClientPreferences.INSTANCE.save();
    }
    private void recipes(RecipesUpdatedEvent event) { ClientCatalog.INSTANCE.recipesUpdated(event.getRecipeManager()); ClientGuide.INSTANCE.clear(); }
    private void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.languageCode.equals(language)) {
            language = mc.options.languageCode; ItemIndex.INSTANCE.invalidate(); ClientCatalog.INSTANCE.invalidateMetadataCache();
            if (active != null) active.panel.invalidateTextLayout();
        }
        Session session = session(mc.screen);
        ClientGuide.INSTANCE.visible(session != null && session.expanded && session.panel.showingGuide());
        ItemIndex.INSTANCE.tick(); ClientCatalog.INSTANCE.tick(); ClientGuide.INSTANCE.tick(); ClientPreferences.INSTANCE.tick();
        if (session != null) { session.refresh(); if (session.expanded) session.panel.tick(); }
    }
    private void initScreen(ScreenEvent.Init.Post event) { Session s = session(event.getScreen()); if (s != null) s.reinitialized(); }
    private static Session session(Screen screen) {
        if (screen != Minecraft.getInstance().screen) return null;
        if (active != null && active.screen != screen) { active.close(); active = null; }
        if (!(screen instanceof AbstractContainerScreen<?> container)) return null;
        if (active == null) active = new Session(container);
        return active;
    }
    private void renderPre(ScreenEvent.Render.Pre event) {
        Session s = session(event.getScreen());
        if (s == null) return;
        s.refresh();
        if (s.expanded && !s.plan.docked()) event.setCanceled(true);
    }
    private void renderPost(ScreenEvent.Render.Post event) {
        Session s = session(event.getScreen());
        if (s == null) return;
        s.refresh();
        GuiGraphics g = event.getGuiGraphics();
        g.pose().pushPose();
        g.pose().translate(0, 0, 1000);
        if (s.expanded) {
            s.panel.render(g, event.getMouseX(), event.getMouseY(), event.getPartialTick(), s.screen.getMenu().containerId);
        } else s.drawOpener(g, event.getMouseX(), event.getMouseY());
        g.pose().popPose();
    }
    private void rawMouse(InputEvent.MouseButton.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getOverlay() != null) return;
        Session s = session(mc.screen); if (s == null) return;
        var window = mc.getWindow();
        double mouseX = mc.mouseHandler.xpos() * window.getGuiScaledWidth() / (double) Math.max(1, window.getScreenWidth());
        double mouseY = mc.mouseHandler.ypos() * window.getGuiScaledHeight() / (double) Math.max(1, window.getScreenHeight());
        boolean handled = event.getAction() == GLFW.GLFW_PRESS
                ? mousePressed(s, mouseX, mouseY, event.getButton())
                : event.getAction() == GLFW.GLFW_RELEASE && mouseReleased(s, mouseX, mouseY, event.getButton());
        if (handled) event.setCanceled(true);
    }
    private void mouse(ScreenEvent.MouseButtonPressed.Pre event) {
        Session s = session(event.getScreen());
        if (s != null && mousePressed(s, event.getMouseX(), event.getMouseY(), event.getButton())) event.setCanceled(true);
    }
    private static boolean mousePressed(Session s, double mouseX, double mouseY, int button) {
        s.refresh();
        if (s.expanded) {
            boolean handled = s.panel.click(mouseX, mouseY, button);
            if (handled || !s.plan.docked()) { s.blockedMouse.add(button); return true; }
        } else if (s.opener != null && s.opener.contains(mouseX, mouseY) && button == 0) {
            s.blockedMouse.add(button); s.open(); return true;
        }
        return false;
    }
    private void release(ScreenEvent.MouseButtonReleased.Pre event) {
        Session s = session(event.getScreen());
        if (s != null && mouseReleased(s, event.getMouseX(), event.getMouseY(), event.getButton())) event.setCanceled(true);
    }
    private static boolean mouseReleased(Session s, double mouseX, double mouseY, int button) {
        return s.blockedMouse.remove(button)
                || s.expanded && (!s.plan.docked() || s.plan.panel().contains(mouseX, mouseY));
    }
    private void drag(ScreenEvent.MouseDragged.Pre event) {
        Session s = session(event.getScreen());
        if (s != null && (s.blockedMouse.contains(event.getMouseButton())
                || s.expanded && (!s.plan.docked() || s.plan.panel().contains(event.getMouseX(), event.getMouseY())))) event.setCanceled(true);
    }
    private void scroll(ScreenEvent.MouseScrolled.Pre event) {
        Session s = session(event.getScreen());
        if (s != null && s.expanded && (s.panel.scroll(event.getMouseX(), event.getMouseY(), event.getScrollDeltaY()) || !s.plan.docked())) event.setCanceled(true);
    }
    private void key(ScreenEvent.KeyPressed.Pre event) {
        Session s = session(event.getScreen()); if (s == null) return;
        if (keyPressed(s, event.getKeyCode(), event.getScanCode(), event.getModifiers(), false)) event.setCanceled(true);
    }
    private static boolean keyPressed(Session s, int key, int scan, int modifiers, boolean repeat) {
        if (SHOW.isActiveAndMatches(InputConstants.getKey(key, scan))) {
            s.blockedKeys.add(key);
            s.toggleKeys.add(key);
            if (repeat) return true;
            if (!s.expanded) {
                long window = Minecraft.getInstance().getWindow().getWindow();
                for (int button = 0; button <= 2; button++) if (GLFW.glfwGetMouseButton(window, button) == GLFW.GLFW_PRESS) {
                    if (Minecraft.getInstance().player != null) Minecraft.getInstance().player.displayClientMessage(
                            Component.literal("Release the mouse before opening IIM."), true);
                    return true;
                }
            }
            if (s.expanded) s.close(); else s.open();
            return true;
        }
        if (s.expanded && (s.panel.key(key, scan, modifiers) || !s.plan.docked())) {
            s.blockedKeys.add(key); return true;
        }
        return false;
    }
    private void keyRelease(ScreenEvent.KeyReleased.Pre event) {
        Session s = session(event.getScreen());
        if (s != null && keyReleased(s, event.getKeyCode())) event.setCanceled(true);
    }
    private static boolean keyReleased(Session s, int key) {
        s.toggleKeys.remove(key);
        return s.blockedKeys.remove(key) || s.expanded && (!s.plan.docked() || s.panel.focused());
    }
    private void character(ScreenEvent.CharacterTyped.Pre event) {
        Session s = session(event.getScreen());
        if (s != null && (!s.toggleKeys.isEmpty()
                || s.expanded && (s.panel.character(event.getCodePoint(), event.getModifiers()) || !s.plan.docked()))) event.setCanceled(true);
    }

    /** Runs at native callback entry, before early overlay key mixins. */
    public static boolean routeKeyboard(long window, int key, int scan, int action, int modifiers) {
        Minecraft mc = Minecraft.getInstance();
        if (window != mc.getWindow().getWindow() || mc.getOverlay() != null) return false;
        // Keep configurable global keys and vanilla narrator/debug handling available.
        if (mc.options.keyFullscreen.matches(key, scan) || mc.options.keyScreenshot.matches(key, scan)
                || key == GLFW.GLFW_KEY_F3 || key == GLFW.GLFW_KEY_B && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) return false;
        Session s = session(mc.screen); if (s == null) return false;
        boolean handled = action == GLFW.GLFW_RELEASE ? keyReleased(s, key)
                : (action == GLFW.GLFW_PRESS || action == GLFW.GLFW_REPEAT)
                    && keyPressed(s, key, scan, modifiers, action == GLFW.GLFW_REPEAT);
        // Cancellation skips vanilla release bookkeeping: never leave a mapping held.
        if (handled && action == GLFW.GLFW_RELEASE) KeyMapping.set(InputConstants.getKey(key, scan), false);
        return handled;
    }

    /** A modal IIM view owns characters even after its own editor loses focus. */
    public static boolean routeCharacter(long window, int codePoint, int modifiers) {
        Minecraft mc = Minecraft.getInstance();
        if (window != mc.getWindow().getWindow() || mc.getOverlay() != null || !Character.isValidCodePoint(codePoint)) return false;
        Session s = session(mc.screen);
        if (s == null) return false;
        // Opening focuses the editor before the toggle's paired character arrives.
        // Keep command characters separate from normal owned text keys.
        if (!s.toggleKeys.isEmpty()) return true;
        // Closing may precede a character from another already owned key.
        if (!s.expanded) return !s.blockedKeys.isEmpty();
        if (s.plan.docked() && !s.panel.focused()) return false;
        for (char character : Character.toChars(codePoint)) s.panel.character(character, modifiers);
        return true;
    }

    /** One live session only: no map retaining old container screens or players. */
    private static final class Session {
        private final AbstractContainerScreen<?> screen;
        private final RecipePanel panel;
        private Plan plan;
        private Rect opener;
        private boolean expanded;
        private boolean forceSeparate;
        private final Set<Integer> blockedKeys = new HashSet<>();
        private final Set<Integer> toggleKeys = new HashSet<>();
        private final Set<Integer> blockedMouse = new HashSet<>();
        private boolean placed;
        private Rect target;
        private ScreenSpaces.Space lastSpace;
        private int lastWidth = -1, lastHeight = -1;
        private LayoutPlanner.Side lastSide;

        private Session(AbstractContainerScreen<?> screen) {
            this.screen = screen;
            panel = new RecipePanel(this::close, () -> { ClientPreferences.INSTANCE.swapSide(); lastSpace = null; refresh(); },
                    () -> { forceSeparate = !forceSeparate; lastSpace = null; refresh(); });
            refresh();
        }
        private void open() {
            expanded = true; lastSpace = null; refresh(); panel.opened();
        }
        private void reinitialized() { restore(); lastSpace = null; target = null; refresh(); }
        private void close() {
            expanded = false; forceSeparate = false; panel.closed();
            restore(); lastSpace = null;
        }
        private void restore() {
            if (placed) {
                var adapter = ScreenSpaces.adapter(screen);
                if (adapter != null) { try { adapter.restore(screen); } catch (RuntimeException ignored) {} }
                placed = false; target = null;
            }
        }
        private void refresh() {
            ScreenSpaces.Space space = ScreenSpaces.measure(screen);
            LayoutPlanner.Side preferred = ClientPreferences.INSTANCE.side();
            if (space.equals(lastSpace) && screen.width == lastWidth && screen.height == lastHeight && preferred == lastSide) return;
            lastSpace = space; lastWidth = screen.width; lastHeight = screen.height; lastSide = preferred;
            var adapter = ScreenSpaces.adapter(screen);
            boolean canShift = expanded && adapter != null && adapter.supportsRepositioning();
            plan = LayoutPlanner.plan(screen.width, screen.height, space.host(), space.reserved(), preferred,
                    space.trusted() && !forceSeparate, canShift && !forceSeparate, 224, 160, 170);
            if (expanded && plan.docked() && plan.shiftX(space.host()) != 0) {
                boolean accepted = false;
                try { accepted = target != null && target.equals(plan.host()) || adapter != null && adapter.place(screen, plan.host()); }
                catch (RuntimeException ignored) {}
                if (accepted) { placed = true; target = plan.host(); }
                else {
                    restore();
                    plan = LayoutPlanner.plan(screen.width, screen.height, space.host(), space.reserved(), preferred, false, false, 224, 160, 170);
                }
            } else restore();
            if (!plan.docked()) plan = new Plan(plan.mode(), plan.side(), separateBounds(screen.width, screen.height), plan.host());
            panel.bounds(plan.panel(), space.explanation());
            opener = space.trusted() ? findOpener(space) : null;
        }
        private static Rect separateBounds(int width, int height) {
            // A readable local card, never an opaque replacement for the world.
            // Retain side gutters even at compact GUI scales; tiny viewports keep
            // RecipePanel's existing Back/enlarge-window path and modal ownership.
            int gutterX = Math.min(width / 2, Math.max(12, width / 8));
            int gutterY = Math.min(height / 2, Math.max(6, height / 24));
            int cardWidth = Math.min(392, Math.max(0, width - gutterX * 2));
            int cardHeight = Math.min(360, Math.max(0, height - gutterY * 2));
            return new Rect((width - cardWidth) / 2, (height - cardHeight) / 2, cardWidth, cardHeight);
        }
        private Rect findOpener(ScreenSpaces.Space space) {
            Rect host = space.host();
            int width = Math.max(92, Minecraft.getInstance().font.width(Component.translatable("iim.show_recipes")) + 24);
            List<Rect> candidates = new ArrayList<>();
            if (ClientPreferences.INSTANCE.side() == LayoutPlanner.Side.RIGHT) {
                candidates.add(new Rect(host.right() + 6, host.y(), width, 19));
                candidates.add(new Rect(host.x() - width - 6, host.y(), width, 19));
            } else {
                candidates.add(new Rect(host.x() - width - 6, host.y(), width, 19));
                candidates.add(new Rect(host.right() + 6, host.y(), width, 19));
            }
            candidates.add(new Rect(host.x(), host.y() - 24, width, 19));
            candidates.add(new Rect(host.x(), host.bottom() + 5, width, 19));
            candidates.add(new Rect(screen.width - width - 4, 4, width, 19));
            candidates.add(new Rect(4, 4, width, 19));
            for (Rect box : candidates) {
                if (box.x() < 4 || box.y() < 4 || box.right() > screen.width - 4 || box.bottom() > screen.height - 4) continue;
                if (!box.intersects(host) && space.reserved().stream().noneMatch(box::intersects)) return box;
            }
            return null;
        }
        private void drawOpener(GuiGraphics g, int mx, int my) {
            if (opener == null) return;
            int accent = ClientPreferences.INSTANCE.accent();
            RecipePanel.frame(g, opener, opener.contains(mx, my) ? 0xFF433652 : 0xFF242137, accent);
            RecipePanel.icon(g, opener.x() + 5, opener.y() + 5, accent);
            g.drawString(Minecraft.getInstance().font, Component.translatable("iim.show_recipes"), opener.x() + 23, opener.y() + 6, 0xFFF1EDF8, false);
            if (opener.contains(mx, my)) g.renderTooltip(Minecraft.getInstance().font,
                    Component.literal("Show recipes (" + SHOW.getTranslatedKeyMessage().getString() + ")"), mx, my);
        }
    }
}

