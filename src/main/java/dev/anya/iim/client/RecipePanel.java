package dev.anya.iim.client;

import dev.anya.iim.core.LayoutPlanner.Rect;
import dev.anya.iim.recipe.DisplayIngredient;
import dev.anya.iim.recipe.DisplayRecipe;
import dev.anya.iim.guide.GuideSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/** Original compact UI. Only visible item icons are rendered, with a hard cap. */
final class RecipePanel {
    private static final int INK = 0xFFF1EDF8, MUTED = 0xFFADA8BC, BACK = 0xFF171827, CARD = 0xFF232538;
    private static final String[] CATEGORIES = {"All", "Favorites", "Blocks", "Food", "Equipment", "Other"};
    private final Minecraft mc = Minecraft.getInstance();
    private final Font font = mc.font;
    private final Runnable collapse, swapSide, separateView;
    private Rect bounds = new Rect(0, 0, 0, 0);
    private EditBox search;
    private final EditBox guideSearch;
    private int category, page, focusIndex, recipePage;
    private long itemRevision = -1, catalogRevision = -1;
    private List<ItemIndex.Entry> matches = List.of();
    private List<DisplayRecipe> recipes = List.of();
    private ItemStack selected = ItemStack.EMPTY;
    private ItemStack hovered = ItemStack.EMPTY;
    private boolean uses;
    private boolean guide;
    private int guidePage;
    private long guideRevision = -1;
    private List<GuideSource> sources = List.of();
    private String tip = "", modeNote = "";
    private final List<Hit> hits = new ArrayList<>();
    private double searchMs;
    private long queryStarted;
    private double displayedLatencyMs;
    private boolean awaitingPaint;
    private boolean details, restoreEditorFocus;
    private Rect statusTextBounds = new Rect(0, 0, 0, 0), statusDetailsBounds = new Rect(0, 0, 0, 0);
    private List<FormattedCharSequence> statusVisible = List.of();
    private String cachedStatus = "", detailsFullText = "";
    private int cachedStatusWidth = -1, cachedDetailsWidth = -1, detailsScroll, detailVisibleRows;
    private Rect detailArea = new Rect(0, 0, 0, 0);
    private List<FormattedCharSequence> detailLines = List.of();
    private record Hit(Rect box, Runnable left, Runnable right, String tooltip) {}

    RecipePanel(Runnable collapse, Runnable swapSide, Runnable separateView) {
        this.collapse = collapse; this.swapSide = swapSide; this.separateView = separateView;
        search = new EditBox(font, 0, 0, 50, 18, Component.translatable("iim.search"));
        search.setMaxLength(128);
        search.setHint(Component.literal("Search items or @mod"));
        search.setResponder(value -> { selected = ItemStack.EMPTY; page = 0; query(); });
        guideSearch = new EditBox(font, 0, 0, 50, 18, Component.literal("Search item sources"));
        guideSearch.setMaxLength(128);
        guideSearch.setHint(Component.literal("Search sources, @mod, chest, mob..."));
        guideSearch.setResponder(value -> { guidePage = 0; filterGuide(); });
    }

    void bounds(Rect value, String note) {
        bounds = value; modeNote = note;
        search.setX(value.x() + 7); search.setY(value.y() + 27);
        search.setWidth(Math.max(20, value.width() - 14));
        guideSearch.setX(search.getX()); guideSearch.setY(search.getY()); guideSearch.setWidth(search.getWidth());
    }
    void opened() { editor().setFocused(true); query(); }
    void closed() { details = false; search.setFocused(false); guideSearch.setFocused(false); }
    boolean focused() { return editor().isFocused(); }
    boolean showingGuide() { return guide; }
    private EditBox editor() { return guide ? guideSearch : search; }
    void invalidateTextLayout() { cachedStatusWidth = -1; cachedDetailsWidth = -1; }

    void tick() {
        if (guide && !selected.isEmpty() && ClientGuide.INSTANCE.item() == null && mc.level != null)
            ClientGuide.INSTANCE.request(ResourceLocation.parse(ClientCatalog.id(selected)));
        if (itemRevision != ItemIndex.INSTANCE.revision()) { itemRevision = ItemIndex.INSTANCE.revision(); query(); }
        if (catalogRevision != ClientCatalog.INSTANCE.revision()) {
            catalogRevision = ClientCatalog.INSTANCE.revision(); refreshRecipes();
        }
        if (guideRevision != ClientGuide.INSTANCE.revision()) { guideRevision = ClientGuide.INSTANCE.revision(); filterGuide(); }
    }
    private void query() {
        queryStarted = System.nanoTime();
        ItemIndex.INSTANCE.search(search.getValue(), CATEGORIES[category], ClientPreferences.INSTANCE.favorites(), result -> {
            matches = result.entries(); itemRevision = result.revision(); searchMs = result.elapsedNanos() / 1_000_000.0;
            awaitingPaint = true;
            page = Math.min(page, Math.max(0, (matches.size() - 1) / capacity()));
            focusIndex = Math.min(focusIndex, Math.max(0, matches.size() - 1));
        });
    }
    private int columns() { return Math.min(10, Math.max(1, (bounds.width() - 14) / 20)); }
    private int rows() { return Math.min(8, Math.max(1, (bounds.height() - 113) / 20)); }
    private int capacity() { return Math.min(80, columns() * rows()); }
    private int accent() { return ClientPreferences.INSTANCE.accent(); }

    void render(GuiGraphics g, int mx, int my, float partial, int containerId) {
        if (awaitingPaint) { displayedLatencyMs = (System.nanoTime() - queryStarted) / 1_000_000.0; awaitingPaint = false; }
        hits.clear(); hovered = ItemStack.EMPTY; tip = "";
        frame(g, bounds, BACK, accent());
        if (bounds.width() < 130 || bounds.height() < 140) {
            button(g, new Rect(bounds.x() + 3, bounds.y() + 3, Math.max(1, bounds.width() - 6), 18), "Back", collapse, null, "Return to the same menu", mx, my);
            if (bounds.width() > 70 && bounds.height() > 55) text(g, "Enlarge window", bounds.x() + 4, bounds.y() + 28, MUTED, bounds.width() - 8);
            return;
        }
        icon(g, bounds.x() + 8, bounds.y() + 8, accent());
        g.drawString(font, "IIM", bounds.x() + 25, bounds.y() + 8, INK, false);
        button(g, new Rect(bounds.right() - 79, bounds.y() + 5, 16, 16), "[]", separateView, null,
                "Toggle a larger separate recipe view / safe docking", mx, my);
        button(g, new Rect(bounds.right() - 60, bounds.y() + 5, 16, 16), "<>", swapSide, null,
                "Prefer the other side when safe", mx, my);
        button(g, new Rect(bounds.right() - 41, bounds.y() + 5, 16, 16), "*", () -> ClientPreferences.INSTANCE.nextColor(), null,
                "Change button color; custom hex in iim-client.json", mx, my);
        button(g, new Rect(bounds.right() - 22, bounds.y() + 5, 16, 16), "x", collapse, null,
                "Collapse / return to your menu (Esc)", mx, my);
        if (details) drawDetails(g, mx, my);
        else {
            editor().render(g, mx, my, partial);
            if (guide) drawGuide(g, mx, my);
            else if (selected.isEmpty()) drawItems(g, mx, my);
            else drawRecipe(g, mx, my, containerId);
            drawStatus(g, mx, my);
        }
        if (!hovered.isEmpty()) {
            try { g.renderTooltip(font, hovered, mx, my); } catch (RuntimeException ignored) { }
        } else if (!tip.isBlank()) {
            var lines = font.split(Component.literal(tip), Math.min(300, Math.max(100, mc.getWindow().getGuiScaledWidth() - 20)));
            g.renderTooltip(font, lines, mx, my);
        }
    }

    private String statusText() {
        return guide ? ClientGuide.INSTANCE.notice() : !ClientCatalog.INSTANCE.feedback().isEmpty() ? ClientCatalog.INSTANCE.feedback()
                : !ItemIndex.INSTANCE.complete() ? "Indexing items: " + ItemIndex.INSTANCE.size() : ClientCatalog.INSTANCE.status();
    }

    private void drawStatus(GuiGraphics g, int mx, int my) {
        // Keep the established recipe-fill and pagination hitboxes unchanged.
        statusDetailsBounds = new Rect(bounds.right() - 55, bounds.bottom() - 22, 48, 20);
        statusTextBounds = new Rect(bounds.x() + 7, bounds.bottom() - 22, Math.max(1, bounds.width() - 68), 20);
        String status = statusText();
        if (!status.equals(cachedStatus) || cachedStatusWidth != statusTextBounds.width()) {
            cachedStatus = status; cachedStatusWidth = statusTextBounds.width();
            List<FormattedCharSequence> wrapped = font.split(Component.literal(status), cachedStatusWidth);
            List<FormattedCharSequence> visible = new ArrayList<>(wrapped.subList(0, Math.min(2, wrapped.size())));
            if (wrapped.size() > 2) {
                String line = plain(visible.get(1));
                visible.set(1, Component.literal(font.plainSubstrByWidth(line,
                        Math.max(0, cachedStatusWidth - font.width("..."))) + "...").getVisualOrderText());
            }
            statusVisible = List.copyOf(visible);
        }
        for (int i = 0; i < statusVisible.size(); i++)
            g.drawString(font, statusVisible.get(i), statusTextBounds.x(), statusTextBounds.y() + i * (font.lineHeight + 1), MUTED, false);
        button(g, statusDetailsBounds, "Details", this::openDetails, null,
                "Read full status and controls (F1). Long text is available here in full.", mx, my);
        if (statusTextBounds.contains(mx, my)) tip = "Read full status with Details or F1.";
    }

    private void openDetails() {
        restoreEditorFocus = editor().isFocused();
        editor().setFocused(false); details = true; detailsScroll = 0;
        // Keep a reader's page stable while the underlying guide refreshes.
        // Only text already visible to this player is copied, never hidden sources.
        detailsFullText = "Status when opened\n" + statusText() + (selected.isEmpty() ? "" : "\n\nItem: " + selected.getHoverName().getString())
                + "\n\nLayout\n" + modeNote
                + "\n\nControls\nType in the search field to filter items or sources. Enter leaves the field; Tab returns focus."
                + "\nOutside the field: R opens recipes, U shows uses, G opens How to get, and F toggles a favorite."
                + "\nAlt+R collapses or opens IIM. Your native menu and its search remain available when you return."
                + "\nIn full details: scroll or use Page Up/Down, Up/Down, Home and End. Escape or F1 returns to the previous IIM view."
                + "\nClose and reopen Details to read an updated status.";
        cachedDetailsWidth = -1;
    }

    private void closeDetails() { details = false; editor().setFocused(restoreEditorFocus); }

    private void drawDetails(GuiGraphics g, int mx, int my) {
        int x = bounds.x() + 7, top = bounds.y() + 27;
        button(g, new Rect(x, top, 34, 18), "Back", this::closeDetails, null, "Return to the same view (Esc or F1)", mx, my);
        text(g, "Full details", x + 40, top + 5, accent(), bounds.width() - 54);
        detailArea = new Rect(x, top + 24, bounds.width() - 14, Math.max(1, bounds.bottom() - 29 - (top + 24)));
        if (cachedDetailsWidth != detailArea.width()) {
            cachedDetailsWidth = detailArea.width();
            detailLines = List.copyOf(font.split(Component.literal(detailsFullText), cachedDetailsWidth));
        }
        detailVisibleRows = Math.max(1, detailArea.height() / (font.lineHeight + 1));
        detailsScroll = Math.clamp(detailsScroll, 0, detailsMaxScroll());
        for (int i = 0; i < detailVisibleRows && detailsScroll + i < detailLines.size(); i++)
            g.drawString(font, detailLines.get(detailsScroll + i), x, detailArea.y() + i * (font.lineHeight + 1), INK, false);
        int bottom = bounds.bottom() - 23;
        button(g, new Rect(x, bottom, 24, 18), "^", () -> detailsScroll = Math.max(0, detailsScroll - detailVisibleRows),
                null, "Previous text page (Page Up)", mx, my);
        button(g, new Rect(bounds.right() - 31, bottom, 24, 18), "v",
                () -> detailsScroll = Math.min(detailsMaxScroll(), detailsScroll + detailVisibleRows), null, "Next text page (Page Down)", mx, my);
        text(g, (detailsScroll + 1) + "-" + Math.min(detailLines.size(), detailsScroll + detailVisibleRows) + "/" + detailLines.size(),
                x + 29, bottom + 5, MUTED, bounds.width() - 72);
    }

    private int detailsMaxScroll() { return Math.max(0, detailLines.size() - detailVisibleRows); }

    private static String plain(FormattedCharSequence sequence) {
        StringBuilder text = new StringBuilder();
        sequence.accept((index, style, codePoint) -> { text.appendCodePoint(codePoint); return true; });
        return text.toString();
    }

    private void drawItems(GuiGraphics g, int mx, int my) {
        button(g, new Rect(bounds.x() + 7, bounds.y() + 49, bounds.width() - 14, 17),
                CATEGORIES[category] + "  v", () -> { category = (category + 1) % CATEGORIES.length; page = 0; query(); },
                () -> { category = Math.floorMod(category - 1, CATEGORIES.length); page = 0; query(); },
                "Category filter. Left/right click to cycle. @mod searches a namespace.", mx, my);
        int start = page * capacity();
        int cols = columns();
        int gridWidth = cols * 20;
        int x0 = bounds.x() + (bounds.width() - gridWidth) / 2;
        for (int i = 0; i < capacity() && start + i < matches.size(); i++) {
            ItemIndex.Entry entry = matches.get(start + i);
            int index = start + i;
            Rect box = new Rect(x0 + (i % cols) * 20, bounds.y() + 71 + (i / cols) * 20, 18, 18);
            int edge = ClientPreferences.INSTANCE.favorite(entry.id()) ? 0xFFE8C98A
                    : (!search.isFocused() && index == focusIndex) || box.contains(mx, my) ? accent() : 0xFF424258;
            frame(g, box, CARD, edge); item(g, entry.stack(), box.x() + 1, box.y() + 1);
            hits.add(new Hit(box, () -> select(entry.stack(), false), () -> select(entry.stack(), true), ""));
            if (box.contains(mx, my)) hovered = entry.stack();
        }
        if (matches.isEmpty()) {
            text(g, ItemIndex.INSTANCE.complete() ? "No matching items" : "Preparing item names...", bounds.x() + 9, bounds.y() + 79, MUTED, bounds.width() - 18);
        }
        int footerY = bounds.bottom() - 40;
        button(g, new Rect(bounds.x() + 7, footerY, 22, 17), "<", () -> page = Math.max(0, page - 1), null, "Previous item page", mx, my);
        button(g, new Rect(bounds.right() - 29, footerY, 22, 17), ">", () -> page = Math.min(Math.max(0, (matches.size() - 1) / capacity()), page + 1), null, "Next item page", mx, my);
        String count = (page + 1) + "/" + Math.max(1, (matches.size() + capacity() - 1) / capacity()) + "  " + matches.size();
        text(g, count, bounds.x() + 34, footerY + 4, MUTED, bounds.width() - 68);
        if (new Rect(bounds.x() + 34, footerY, bounds.width() - 68, 18).contains(mx, my))
            tip = String.format(Locale.ROOT, "%d matching items. Search compute %.2f ms; request-to-display %.2f ms.\nLeft: recipes. Right: uses. G: How to get. Middle/F: favorite. Tab: grid. Arrows/Enter: navigate.", matches.size(), searchMs, displayedLatencyMs);
    }

    private void select(ItemStack stack, boolean asUses) {
        selected = stack.copy(); uses = asUses; recipePage = 0; guide = false;
        search.setFocused(false); ClientCatalog.INSTANCE.feedback(""); refreshRecipes();
    }
    private void refreshRecipes() {
        recipes = selected.isEmpty() ? List.of() : ClientCatalog.INSTANCE.recipes(selected, uses);
        recipePage = Math.min(recipePage, Math.max(0, recipes.size() - 1));
    }
    private void drawRecipe(GuiGraphics g, int mx, int my, int containerId) {
        int bx = bounds.x() + 7, by = bounds.y() + 49;
        button(g, new Rect(bx, by, 20, 17), "<", () -> selected = ItemStack.EMPTY, null, "Back to items", mx, my);
        button(g, new Rect(bx + 23, by, Math.max(34, bounds.width() - 113), 17), uses ? "Uses" : "Recipes", () -> { uses = !uses; recipePage = 0; refreshRecipes(); }, null, "Switch recipes and uses (R/U)", mx, my);
        button(g, new Rect(bounds.right() - 72, by, 39, 17), "Get", this::openGuide, null, "How to get this item (G): active recipes, chest and mob sources", mx, my);
        button(g, new Rect(bounds.right() - 29, by, 22, 17), ClientPreferences.INSTANCE.favorite(ClientCatalog.id(selected)) ? "+" : "*",
                () -> { ClientPreferences.INSTANCE.toggle(ClientCatalog.id(selected)); query(); }, null, "Toggle favorite (F)", mx, my);
        text(g, selected.getHoverName().getString(), bx, by + 23, INK, bounds.width() - 14);
        if (bounds.height() < 222) {
            wrap(g, "Recipe details need more vertical space. Enlarge the window or lower GUI Scale. Your menu stays open; Get still opens the searchable Item Guide.",
                    bx, by + 40, bounds.width() - 14, bounds.bottom() - 24, MUTED);
            return;
        }
        if (recipes.isEmpty()) {
            wrap(g, "No supported " + (uses ? "uses" : "recipes") + " in the current server data. Special or scripted mechanics may need an integration.", bx, by + 42, bounds.width() - 14, bounds.bottom() - 44, MUTED);
            return;
        }
        DisplayRecipe recipe = recipes.get(recipePage);
        text(g, recipe.category(), bx, by + 38, accent(), bounds.width() - 14);
        int top = by + 54;
        int availableRows = Math.max(1, Math.min(8, (bounds.bottom() - top - 67) / 20));
        int cols = recipe.width() > 0 ? Math.min(8, recipe.width()) : Math.min(3, Math.max(1, recipe.inputs().size()));
        if (recipe.width() > 0 && cols > Math.max(1, (bounds.width() - 74) / 20)) {
            wrap(g, "This recipe has a " + recipe.width() + "-column layout. Open the larger view to keep ingredient positions accurate.",
                    bx, top, bounds.width() - 14, bounds.bottom() - 67, MUTED);
            button(g, new Rect(bx, bounds.bottom() - 62, bounds.width() - 14, 18), "Open larger view", separateView, null,
                    "Show the original recipe grid without rearranging it", mx, my);
            return;
        }
        cols = Math.min(cols, Math.max(1, (bounds.width() - 74) / 20));
        int shown = Math.min(recipe.inputs().size(), cols * availableRows);
        long cycle = System.currentTimeMillis() / 1000;
        for (int i = 0; i < shown; i++) {
            DisplayIngredient ingredient = recipe.inputs().get(i);
            Rect slot = new Rect(bx + (i % cols) * 20, top + (i / cols) * 20, 18, 18);
            frame(g, slot, CARD, 0xFF55516B);
            ItemStack stack = ingredient.alternatives().isEmpty() ? ItemStack.EMPTY
                    : ingredient.alternatives().get((int) (cycle % ingredient.alternatives().size()));
            item(g, stack, slot.x() + 1, slot.y() + 1);
            if (!stack.isEmpty()) hits.add(new Hit(slot, () -> select(stack, false), () -> select(stack, true), ingredient.note()));
            if (slot.contains(mx, my)) {
                hovered = ItemStack.EMPTY;
                tip = "Ingredient " + (i + 1) + ": " + (stack.isEmpty() ? "empty" : stack.getHoverName().getString())
                        + "\n" + ingredient.alternatives().size() + " alternatives" + (ingredient.note().isBlank() ? "" : "\n" + ingredient.note());
            }
        }
        int outX = bounds.right() - 28;
        g.drawString(font, ">", outX - 14, top + 5, accent(), false);
        Rect output = new Rect(outX, top, 20, 20); frame(g, output, CARD, accent());
        item(g, recipe.output(), output.x() + 2, output.y() + 2);
        if (!recipe.output().isEmpty()) hits.add(new Hit(output, () -> select(recipe.output(), false), () -> select(recipe.output(), true), ""));
        if (output.contains(mx, my)) hovered = recipe.output();
        int afterGrid = top + Math.max(20, ((shown + cols - 1) / cols) * 20) + 5;
        String note = (shown < recipe.inputs().size() ? "More ingredients: open a larger view. " : "") + recipe.note();
        wrap(g, note, bx, afterGrid, bounds.width() - 14, bounds.bottom() - 66, MUTED);
        Rect noteArea = new Rect(bx, afterGrid, bounds.width() - 14, Math.max(0, bounds.bottom() - 66 - afterGrid));
        if (noteArea.contains(mx, my) && !note.isBlank()) tip = recipe.id() + "\n" + note;
        boolean supportedMenu = mc.player != null && (mc.player.containerMenu.getClass() == CraftingMenu.class || mc.player.containerMenu.getClass() == InventoryMenu.class);
        boolean canFill = recipe.transferable() && ClientCatalog.INSTANCE.authoritative() && supportedMenu;
        int fillY = bounds.bottom() - 63;
        button(g, new Rect(bx, fillY, bounds.width() - 14, 18), canFill ? "Fill recipe" : "Manual transfer",
                () -> {
                    if (canFill) ClientCatalog.INSTANCE.fill(containerId, recipe);
                    else ClientCatalog.INSTANCE.feedback("Automatic filling supports vanilla player/table crafting on an IIM server. Use this recipe's workstation manually.");
                }, null,
                canFill ? "Server-validated fill. Empty crafting grid, result and cursor required; recipe must be unlocked. No items are created."
                        : "This workstation or recipe has no safe fill adapter.", mx, my);
        int footerY = bounds.bottom() - 40;
        button(g, new Rect(bx, footerY, 22, 17), "<", () -> recipePage = Math.floorMod(recipePage - 1, recipes.size()), null, "Previous recipe", mx, my);
        button(g, new Rect(bounds.right() - 29, footerY, 22, 17), ">", () -> recipePage = (recipePage + 1) % recipes.size(), null, "Next recipe", mx, my);
        text(g, (recipePage + 1) + " / " + recipes.size(), bx + 28, footerY + 4, MUTED, bounds.width() - 76);
    }

    boolean click(double x, double y, int button) {
        if (!bounds.contains(x, y)) { editor().setFocused(false); return false; }
        if (!details) {
            if (editor().mouseClicked(x, y, button)) { editor().setFocused(true); return true; }
            editor().setFocused(false);
            if (button == 2 && !hovered.isEmpty()) { ClientPreferences.INSTANCE.toggle(ClientCatalog.id(hovered)); query(); return true; }
        }
        for (Hit hit : hits) if (hit.box().contains(x, y)) {
            if (button == 1 && hit.right() != null) hit.right().run();
            else if (button == 0 && hit.left() != null) hit.left().run();
            return true;
        }
        return true;
    }
    boolean scroll(double x, double y, double amount) {
        if (!bounds.contains(x, y)) return false;
        int direction = amount > 0 ? -1 : amount < 0 ? 1 : 0;
        if (details) detailsScroll = Math.clamp(detailsScroll + direction * 3, 0, detailsMaxScroll());
        else if (guide) guidePage = Math.clamp(guidePage + direction, 0, Math.max(0, (sources.size() - 1) / guideCapacity()));
        else if (selected.isEmpty()) page = Math.clamp(page + direction, 0, Math.max(0, (matches.size() - 1) / capacity()));
        else if (!recipes.isEmpty()) recipePage = Math.floorMod(recipePage + direction, recipes.size());
        return true;
    }
    boolean key(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) { if (details) closeDetails(); else collapse.run(); return true; }
        if (key == GLFW.GLFW_KEY_F1) { if (details) closeDetails(); else openDetails(); return true; }
        if (details) {
            detailsScroll = Math.clamp(switch (key) {
                case GLFW.GLFW_KEY_HOME -> 0;
                case GLFW.GLFW_KEY_END -> detailsMaxScroll();
                case GLFW.GLFW_KEY_UP -> detailsScroll - 1;
                case GLFW.GLFW_KEY_DOWN -> detailsScroll + 1;
                case GLFW.GLFW_KEY_PAGE_UP -> detailsScroll - detailVisibleRows;
                case GLFW.GLFW_KEY_PAGE_DOWN, GLFW.GLFW_KEY_SPACE -> detailsScroll + detailVisibleRows;
                default -> detailsScroll;
            }, 0, detailsMaxScroll());
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB) { editor().setFocused(!editor().isFocused()); return true; }
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && key == GLFW.GLFW_KEY_F) { editor().setFocused(true); return true; }
        if (editor().isFocused()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { editor().setFocused(false); return true; }
            editor().keyPressed(key, scan, modifiers); return true;
        }
        ItemStack target = !hovered.isEmpty() ? hovered : !selected.isEmpty() ? selected
                : matches.isEmpty() ? ItemStack.EMPTY : matches.get(Math.min(focusIndex, matches.size() - 1)).stack();
        if (key == GLFW.GLFW_KEY_F && !target.isEmpty()) { ClientPreferences.INSTANCE.toggle(ClientCatalog.id(target)); query(); return true; }
        if (key == GLFW.GLFW_KEY_G && !target.isEmpty()) { selected = target.copy(); openGuide(); return true; }
        if (guide && key == GLFW.GLFW_KEY_BACKSPACE) { guide = false; return true; }
        if (guide && (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_PAGE_DOWN)) {
            int step = key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1;
            guidePage = Math.clamp(guidePage + step, 0, Math.max(0, (sources.size() - 1) / guideCapacity())); return true;
        }
        if ((key == GLFW.GLFW_KEY_R || key == GLFW.GLFW_KEY_U || key == GLFW.GLFW_KEY_ENTER) && !target.isEmpty()) {
            select(target, key == GLFW.GLFW_KEY_U); return true;
        }
        if (key == GLFW.GLFW_KEY_BACKSPACE && !selected.isEmpty()) { selected = ItemStack.EMPTY; return true; }
        if (selected.isEmpty() && !matches.isEmpty()) {
            int step = switch (key) { case GLFW.GLFW_KEY_LEFT -> -1; case GLFW.GLFW_KEY_RIGHT -> 1;
                case GLFW.GLFW_KEY_UP -> -columns(); case GLFW.GLFW_KEY_DOWN -> columns();
                case GLFW.GLFW_KEY_PAGE_UP -> -capacity(); case GLFW.GLFW_KEY_PAGE_DOWN -> capacity(); default -> 0; };
            if (step != 0) { focusIndex = Math.clamp(focusIndex + step, 0, matches.size() - 1); page = focusIndex / capacity(); return true; }
        } else if (!recipes.isEmpty() && (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT)) {
            recipePage = Math.floorMod(recipePage + (key == GLFW.GLFW_KEY_LEFT ? -1 : 1), recipes.size()); return true;
        }
        return false;
    }
    boolean character(char character, int modifiers) { return !details && editor().isFocused() && editor().charTyped(character, modifiers); }

    private void openGuide() {
        if (selected.isEmpty()) return;
        guide = true; guidePage = 0; guideSearch.setValue(""); guideSearch.setFocused(false); search.setFocused(false);
        ClientGuide.INSTANCE.request(ResourceLocation.parse(ClientCatalog.id(selected)));
        filterGuide();
    }
    private void filterGuide() {
        sources = ClientGuide.INSTANCE.sources(guideSearch.getValue());
        guidePage = Math.min(guidePage, Math.max(0, (sources.size() - 1) / guideCapacity()));
    }
    private int guideCardHeight() { return Math.min(35, Math.max(12, bounds.height() - 130)); }
    private int guideCapacity() { return Math.max(1, Math.min(10, (bounds.height() - 130) / (guideCardHeight() + 3))); }
    private record GuidePresentation(String title, String qualification, String provenance, String tooltip) {}
    // Source strings are protocol-bounded. Convert each visible source once, and retain only a small recent set.
    private final LinkedHashMap<GuideSource, GuidePresentation> guidePresentations = new LinkedHashMap<>(32, 0.75f, true);

    private GuidePresentation guidePresentation(GuideSource source) {
        GuidePresentation cached = guidePresentations.get(source);
        if (cached != null) return cached;
        ResourceLocation id = ResourceLocation.tryParse(source.sourceId());
        String title = source.title(), qualification = source.certainty(), explanation = "";
        boolean chestTable = id != null && source.kind().equals("chest")
                && id.getPath().startsWith("chests/") && title.equals("Chest loot table · " + source.sourceId());
        boolean mobTable = id != null && source.kind().equals("mob")
                && id.getPath().startsWith("entities/") && title.equals("Entity loot table · " + source.sourceId());
        if (chestTable || mobTable) {
            title = (chestTable ? "Chest · " : "Mob · ") + guidePathLabel(id, chestTable ? "chests/" : "entities/");
            qualification = source.certainty().equals("Conditional table entry") ? "Loot table · Conditional"
                    : source.certainty().equals("Final availability unknown") ? "Loot availability unknown" : source.certainty();
            explanation = "\nDisplay name derived from the loot table ID; conditions and random selection still apply.";
        } else if (id != null && source.kind().equals("recipe") && source.certainty().equals("Loaded recipe")
                && title.startsWith("Recipe · ") && title.substring("Recipe · ".length()).contains(":")) {
            ResourceLocation type = ResourceLocation.tryParse(title.substring("Recipe · ".length()));
            if (type != null) {
                String recipeName = guidePathLabel(id, "");
                if (id.getNamespace().equals("iim") && id.getPath().startsWith("brewing/")) {
                    recipeName = id.getPath().startsWith("brewing/potion/") ? "Potion mix"
                            : id.getPath().startsWith("brewing/container/") ? "Container conversion" : "Registered mix";
                }
                String typeName = type.getPath().equals("brewing_stand") ? "Brewing" : guideWords(type.getPath());
                title = typeName + " · " + recipeName;
                qualification = "Loaded server recipe";
            }
        }
        // Custom providers keep their chosen title and certainty. Full original data also remains searchable.
        String provenance = (id == null ? "" : id.getNamespace() + " · ") + "Hover for details";
        String tooltip = source.title() + "\n" + source.sourceId() + "\n" + source.certainty() + "\n" + source.detail() + explanation;
        GuidePresentation result = new GuidePresentation(title, qualification, provenance, tooltip);
        if (guidePresentations.size() >= 128) guidePresentations.remove(guidePresentations.keySet().iterator().next());
        guidePresentations.put(source, result);
        return result;
    }

    private static String guidePathLabel(ResourceLocation id, String prefix) {
        String path = id.getPath().substring(prefix.length());
        int slash = path.lastIndexOf('/');
        if (slash < 0) return guideWords(path);
        String leaf = path.substring(slash + 1), parents = path.substring(0, slash);
        String parent = parents.substring(parents.lastIndexOf('/') + 1);
        String label = guideWords(leaf);
        if (!parent.isEmpty() && !leaf.equals(parent) && !leaf.startsWith(parent + "_") && !leaf.endsWith("_" + parent))
            label += " · " + guideWords(parent);
        return label;
    }

    private static String guideWords(String path) {
        StringBuilder label = new StringBuilder(path.length());
        boolean wordStart = true;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '_' || c == '-' || c == '/' || c == '.') {
                if (!label.isEmpty() && label.charAt(label.length() - 1) != ' ') label.append(' ');
                wordStart = true;
            } else {
                label.append(wordStart ? Character.toUpperCase(c) : c);
                wordStart = false;
            }
        }
        return label.toString().strip();
    }

    private void drawGuide(GuiGraphics g, int mx, int my) {
        int bx = bounds.x() + 7, by = bounds.y() + 49;
        button(g, new Rect(bx, by, 20, 17), "<", () -> guide = false, null, "Return to recipes and uses", mx, my);
        text(g, "How to get", bx + 25, by + 4, accent(), bounds.width() - 62);
        button(g, new Rect(bounds.right() - 29, by, 22, 17), "R", this::openGuide, null, "Refresh current server sources", mx, my);
        text(g, selected.getHoverName().getString(), bx, by + 23, INK, bounds.width() - 14);
        int start = guidePage * guideCapacity();
        for (int i = 0; i < guideCapacity() && start + i < sources.size(); i++) {
            GuideSource source = sources.get(start + i);
            GuidePresentation presentation = guidePresentation(source);
            Rect card = new Rect(bx, by + 38 + i * (guideCardHeight() + 3), bounds.width() - 14, guideCardHeight());
            frame(g, card, CARD, card.contains(mx, my) ? accent() : 0xFF45425B);
            text(g, presentation.title(), card.x() + 4, card.y() + 2, accent(), card.width() - 8);
            if (card.height() >= 24) text(g, presentation.qualification(), card.x() + 4, card.y() + 13, INK, card.width() - 8);
            if (card.height() >= 34) text(g, presentation.provenance(), card.x() + 4, card.y() + 24, MUTED, card.width() - 8);
            if (card.contains(mx, my)) tip = presentation.tooltip();
        }
        if (sources.isEmpty()) {
            String message = switch (ClientGuide.INSTANCE.status()) {
                case "loading" -> "Checking current server sources...";
                case "denied" -> "The server has disabled or restricted this guide.";
                case "unavailable" -> "Item Guide is unavailable on this server.";
                default -> ClientGuide.INSTANCE.size() > 0 ? "No sources match this filter."
                        : "No known visible sources. Hidden, scripted or unsupported mechanics may still provide this item.";
            };
            wrap(g, message, bx, by + 40, bounds.width() - 14, bounds.bottom() - 43, MUTED);
        }
        int footer = bounds.bottom() - 40;
        button(g, new Rect(bx, footer, 22, 17), "<", () -> guidePage = Math.max(0, guidePage - 1), null, "Previous sources", mx, my);
        button(g, new Rect(bounds.right() - 29, footer, 22, 17), ">", () -> guidePage = Math.min(Math.max(0, (sources.size() - 1) / guideCapacity()), guidePage + 1), null, "Next sources", mx, my);
        text(g, (guidePage + 1) + "/" + Math.max(1, (sources.size() + guideCapacity() - 1) / guideCapacity()) + "  " + sources.size()
                + (ClientGuide.INSTANCE.collecting() ? "+" : ""), bx + 28, footer + 4, MUTED, bounds.width() - 76);
    }

    private void button(GuiGraphics g, Rect box, String label, Runnable action, Runnable right, String tooltip, int mx, int my) {
        frame(g, box, box.contains(mx, my) ? 0xFF413752 : CARD, box.contains(mx, my) ? accent() : 0xFF4B435D);
        String shortened = shorten(label, box.width() - 4);
        g.drawString(font, shortened, box.x() + Math.max(2, (box.width() - font.width(shortened)) / 2), box.y() + (box.height() - 8) / 2, INK, false);
        hits.add(new Hit(box, action, right, tooltip));
        if (box.contains(mx, my)) tip = tooltip;
    }
    private void text(GuiGraphics g, String text, int x, int y, int color, int width) {
        g.drawString(font, shorten(text, width), x, y, color, false);
    }
    private String shorten(String text, int width) {
        width = Math.max(0, width);
        if (font.width(text) <= width) return text;
        String suffix = font.plainSubstrByWidth("...", width);
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width(suffix))) + suffix;
    }
    private void wrap(GuiGraphics g, String text, int x, int y, int width, int bottom, int color) {
        if (text.isBlank()) return;
        for (var line : font.split(Component.literal(text), Math.max(20, width))) {
            if (y + font.lineHeight > bottom) break;
            g.drawString(font, line, x, y, color, false); y += font.lineHeight + 1;
        }
    }
    private void item(GuiGraphics g, ItemStack stack, int x, int y) {
        if (stack.isEmpty()) return;
        try { g.renderItem(stack, x, y); g.renderItemDecorations(font, stack, x, y); }
        catch (RuntimeException failure) { g.drawString(font, "?", x + 5, y + 4, 0xFFFFC5CF, false); }
    }
    static void frame(GuiGraphics g, Rect box, int fill, int edge) {
        g.fill(box.x(), box.y(), box.right(), box.bottom(), edge);
        if (box.width() > 2 && box.height() > 2) g.fill(box.x() + 1, box.y() + 1, box.right() - 1, box.bottom() - 1, fill);
    }
    /** Original branching card glyph: three recipe cells joining an output. */
    static void icon(GuiGraphics g, int x, int y, int color) {
        g.fill(x, y, x + 3, y + 3, color); g.fill(x, y + 5, x + 3, y + 8, color);
        g.fill(x + 5, y, x + 8, y + 3, color);
        g.fill(x + 4, y + 5, x + 10, y + 6, color); g.fill(x + 9, y + 3, x + 10, y + 6, color);
        g.fill(x + 10, y + 6, x + 13, y + 9, color);
    }
}
