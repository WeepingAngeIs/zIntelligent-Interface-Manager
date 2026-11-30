package dev.anya.iim.guide;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;

/**
 * Conservative inspection of CODEC-encoded, already loaded tables. This never evaluates random
 * loot or creates a made-up LootContext. Unknown item-changing functions are deliberately omitted.
 * Public for isolated test-module access; this internal parser is not a stable integration API.
 */
public final class RuntimeLootIndex {
    private static final int MAX_NODES = 2048, MAX_DEPTH = 12, MAX_TAG_ITEMS = 256, MAX_RESULTS = 1024;
    private static final Set<String> IDENTITY_PRESERVING_FUNCTIONS = Set.of(
        "minecraft:set_count", "minecraft:limit_count", "minecraft:apply_bonus", "minecraft:explosion_decay",
        "minecraft:looting_enchant", "minecraft:enchanted_count_increase", "minecraft:set_damage",
        "minecraft:set_name", "minecraft:set_lore", "minecraft:set_components", "minecraft:copy_components",
        "minecraft:copy_name", "minecraft:copy_custom_data", "minecraft:set_custom_data", "minecraft:set_attributes",
        "minecraft:set_enchantments", "minecraft:enchant_randomly", "minecraft:enchant_with_levels",
        "minecraft:set_potion", "minecraft:set_stew_effect", "minecraft:set_instrument", "minecraft:set_banner_pattern",
        "minecraft:set_fireworks", "minecraft:set_firework_explosion", "minecraft:set_ominous_bottle_amplifier",
        "minecraft:set_loot_table", "minecraft:set_contents", "minecraft:copy_state", "minecraft:fill_player_head",
        "minecraft:set_book_cover", "minecraft:set_writable_book_pages", "minecraft:set_written_book_pages",
        "minecraft:filtered", "minecraft:reference", "minecraft:sequence"
    );

    public record Found(ResourceLocation item, String detail, Set<ResourceLocation> dependencies) {}
    public record Result(List<Found> entries, boolean incomplete) {}
    private record Context(List<String> notes, Set<ResourceLocation> dependencies,
                           ResourceLocation forcedItem, boolean enchanted, boolean blocked) {
        static Context empty() { return new Context(List.of(), Set.of(), null, false, false); }
    }

    private final Map<ResourceLocation, JsonObject> tables;
    private final Function<ResourceLocation, List<ResourceLocation>> tags;
    private final Predicate<ResourceLocation> disclosed;
    private final List<Found> found = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
    private int nodes;
    private boolean incomplete, exhausted;

    private RuntimeLootIndex(Map<ResourceLocation, JsonObject> tables,
                             Function<ResourceLocation, List<ResourceLocation>> tags,
                             Predicate<ResourceLocation> disclosed) {
        this.tables = tables; this.tags = tags; this.disclosed = disclosed;
    }

    public static Result inspect(ResourceLocation root, Map<ResourceLocation, JsonObject> tables,
                          Function<ResourceLocation, List<ResourceLocation>> tags,
                          Predicate<ResourceLocation> disclosed) {
        RuntimeLootIndex parser = new RuntimeLootIndex(tables, tags, disclosed);
        parser.table(root, Context.empty(), new HashSet<>(), 0);
        return new Result(List.copyOf(parser.found), parser.incomplete);
    }

    private boolean budget(int depth) {
        if (exhausted) return false;
        if (++nodes > MAX_NODES || depth > MAX_DEPTH) { incomplete = true; exhausted = true; return false; }
        return true;
    }

    private void table(ResourceLocation id, Context inherited, Set<ResourceLocation> visiting, int depth) {
        if (!budget(depth)) return;
        if (!disclosed.test(id)) { incomplete = true; return; }
        JsonObject table = tables.get(id);
        if (table == null || !visiting.add(id)) { incomplete = true; return; }
        Set<ResourceLocation> dependencies = new LinkedHashSet<>(inherited.dependencies);
        dependencies.add(id);
        Context context = decorate(table, new Context(inherited.notes, Set.copyOf(dependencies),
            inherited.forcedItem, inherited.enchanted, inherited.blocked));
        if (!context.blocked) {
            for (JsonElement element : array(table, "pools")) {
                if (!budget(depth + 1)) break;
                if (!element.isJsonObject()) { incomplete = true; continue; }
                JsonObject pool = element.getAsJsonObject();
                if (certainZero(pool.get("rolls")) && certainZeroOrAbsent(pool.get("bonus_rolls"))) continue;
                Context poolContext = decorate(pool, context);
                if (poolContext.blocked) continue;
                poolContext = note(poolContext, "Pool rolls: " + numberDescription(pool.get("rolls")));
                for (JsonElement entry : array(pool, "entries")) {
                    if (exhausted) break;
                    if (entry.isJsonObject()) entry(entry.getAsJsonObject(), poolContext, visiting, depth + 2);
                    else if (!budget(depth + 2)) break;
                }
            }
        }
        visiting.remove(id);
    }

    private void inlineTable(JsonObject table, Context inherited, Set<ResourceLocation> visiting, int depth) {
        if (!budget(depth)) return;
        Context context = decorate(table, inherited);
        if (context.blocked) return;
        for (JsonElement poolElement : array(table, "pools")) {
            if (!budget(depth + 1)) break;
            if (!poolElement.isJsonObject()) { incomplete = true; continue; }
            JsonObject pool = poolElement.getAsJsonObject();
            if (certainZero(pool.get("rolls")) && certainZeroOrAbsent(pool.get("bonus_rolls"))) continue;
            Context poolContext = decorate(pool, context);
            for (JsonElement value : array(pool, "entries")) {
                if (exhausted) break;
                if (value.isJsonObject()) entry(value.getAsJsonObject(), poolContext, visiting, depth + 1);
                else if (!budget(depth + 1)) break;
            }
        }
    }

    private void entry(JsonObject object, Context inherited, Set<ResourceLocation> visiting, int depth) {
        if (!budget(depth)) return;
        Context context = decorate(object, inherited);
        if (context.blocked) return;
        int weight = integer(object.get("weight"), 1), quality = integer(object.get("quality"), 0);
        if (weight <= 0 && quality == 0) return;
        context = note(context, "Relative entry weight " + weight + (quality == 0 ? "" : "; luck quality " + quality));
        String type = string(object, "type");
        switch (type) {
            case "minecraft:item" -> emit(resource(object.get("name")), context);
            case "minecraft:tag" -> {
                ResourceLocation tag = resource(object.get("name"));
                if (tag == null) { incomplete = true; break; }
                List<ResourceLocation> items = tags.apply(tag);
                if (items.size() > MAX_TAG_ITEMS) incomplete = true;
                Context tagContext = note(context, "Current item tag membership");
                for (int i = 0; i < Math.min(items.size(), MAX_TAG_ITEMS) && !exhausted; i++) emit(items.get(i), tagContext);
            }
            case "minecraft:loot_table" -> {
                JsonElement value = object.has("value") ? object.get("value") : object.get("name");
                ResourceLocation reference = resource(value);
                if (reference != null) table(reference, note(context, "Nested loaded table"), visiting, depth + 1);
                else if (value != null && value.isJsonObject()) inlineTable(value.getAsJsonObject(), context, visiting, depth + 1);
                else incomplete = true;
            }
            case "minecraft:alternatives", "minecraft:group", "minecraft:sequence" -> {
                Context composite = note(context, "Entry selection rules apply");
                for (JsonElement child : array(object, "children")) {
                    if (exhausted) break;
                    if (!child.isJsonObject()) { if (!budget(depth + 1)) break; incomplete = true; continue; }
                    JsonObject branch = child.getAsJsonObject();
                    int success = expansionTruth(branch, depth + 1);
                    if (type.equals("minecraft:sequence") && success == -1) break;
                    entry(branch, composite, visiting, depth + 1);
                    if (type.equals("minecraft:alternatives") && success == 1) break;
                    if (type.equals("minecraft:alternatives") && success == 0 && array(branch, "conditions").isEmpty()) {
                        // A nested/custom expansion can consume the alternative even without producing an item.
                        // Do not advertise a possibly unreachable fallback when its success contract is unknown.
                        incomplete = true; break;
                    }
                }
            }
            case "minecraft:empty" -> { }
            default -> incomplete = true;
        }
    }

    private Context decorate(JsonObject object, Context inherited) {
        if (inherited.blocked) return inherited;
        Context context = inherited;
        for (JsonElement condition : array(object, "conditions")) {
            if (!budget(0)) return blocked(context);
            if (truth(condition) == -1) return blocked(context);
            if (condition.isJsonObject()) {
                String type = string(condition.getAsJsonObject(), "condition");
                context = note(context, "Condition: " + shortName(type));
                if (!type.startsWith("minecraft:")) incomplete = true;
            } else incomplete = true;
        }
        ResourceLocation forced = context.forcedItem;
        boolean enchanted = context.enchanted;
        for (JsonElement functionElement : array(object, "functions")) {
            if (!budget(0)) return blocked(context);
            if (!functionElement.isJsonObject()) { incomplete = true; return blocked(context); }
            JsonObject function = functionElement.getAsJsonObject();
            String type = string(function, "function");
            boolean unconditional = array(function, "conditions").isEmpty();
            if (type.equals("minecraft:set_item")) {
                ResourceLocation replacement = resource(function.get("item"));
                if (replacement == null || !unconditional) { incomplete = true; return blocked(context); }
                if (enchanted) { incomplete = true; return blocked(context); }
                // Outer pool/table functions run after entry functions, so their replacement wins.
                if (inherited.forcedItem == null) forced = replacement;
            } else if (!IDENTITY_PRESERVING_FUNCTIONS.contains(type)) {
                incomplete = true; return blocked(context);
            } else if (type.equals("minecraft:reference") || type.equals("minecraft:sequence")
                    || type.equals("minecraft:filtered")) {
                // These can contain arbitrary item-changing functions. A provider can describe them.
                incomplete = true; return blocked(context);
            } else {
                if (type.equals("minecraft:set_count") && unconditional && certainZero(function.get("count"))
                        && !booleanValue(function.get("add"))) {
                    // A later/outer function may restore the count. Omit this unsupported chain,
                    // not a purported certainly-disabled source, until count-function composition exists.
                    incomplete = true; return blocked(context);
                }
                if (type.equals("minecraft:enchant_randomly") || type.equals("minecraft:enchant_with_levels")) {
                    // A conditional enchantment could leave a book unchanged. Do not pick one identity.
                    if (!unconditional || forced != null) { incomplete = true; return blocked(context); }
                    enchanted = true;
                }
                context = note(context, "Function: " + shortName(type));
            }
        }
        return new Context(context.notes, context.dependencies, forced, enchanted, false);
    }

    private void emit(ResourceLocation original, Context context) {
        if (!budget(0)) return;
        if (found.size() >= MAX_RESULTS) { incomplete = true; exhausted = true; return; }
        if (original == null || context.blocked) return;
        ResourceLocation item = context.forcedItem == null ? original : context.forcedItem;
        // Empty/inapplicable enchantment sets and function order can preserve or change a book.
        // This adapter does not guess one identity; a dedicated function provider can handle it.
        if (context.enchanted && item.equals(ResourceLocation.parse("minecraft:book"))) {
            incomplete = true; return;
        }
        String detail = String.join("; ", context.notes);
        String key = item + "|" + detail;
        if (seen.add(key)) found.add(new Found(item, detail, context.dependencies));
    }

    private static Context note(Context context, String note) {
        if (context.notes.contains(note) || context.notes.size() >= 7) return context;
        List<String> notes = new ArrayList<>(context.notes); notes.add(note);
        return new Context(List.copyOf(notes), context.dependencies, context.forcedItem, context.enchanted, context.blocked);
    }
    private static Context blocked(Context c) { return new Context(c.notes, c.dependencies, c.forcedItem, c.enchanted, true); }

    /** -1: certainly false; 1: certainly true; 0: contextual/unknown. */
    private int truth(JsonElement value) { return truth(value, 0); }
    private int truth(JsonElement value, int depth) {
        if (!budget(depth)) return 0;
        if (value == null || !value.isJsonObject()) return 0;
        JsonObject condition = value.getAsJsonObject();
        String type = string(condition, "condition");
        if (type.equals("minecraft:random_chance") && condition.has("chance") && condition.get("chance").isJsonPrimitive()) {
            try { double chance = condition.get("chance").getAsDouble(); return chance <= 0 ? -1 : chance >= 1 ? 1 : 0; }
            catch (RuntimeException ignored) { return 0; }
        }
        if (type.equals("minecraft:inverted")) return -truth(condition.get("term"), depth + 1);
        if (type.equals("minecraft:all_of") || type.equals("minecraft:any_of")) {
            boolean all = type.equals("minecraft:all_of"), unknown = false;
            for (JsonElement term : array(condition, "terms")) {
                if (exhausted) return 0;
                int result = truth(term, depth + 1);
                if (all && result == -1) return -1;
                if (!all && result == 1) return 1;
                if (result == 0) unknown = true;
            }
            return unknown ? 0 : all ? 1 : -1;
        }
        return 0;
    }

    /** Expansion is separate from item generation: an unconditional empty entry can stop alternatives. */
    private int expansionTruth(JsonObject entry, int depth) {
        if (!budget(depth)) return 0;
        boolean contextual = false;
        for (JsonElement condition : array(entry, "conditions")) {
            if (exhausted) return 0;
            int value = truth(condition, depth + 1);
            if (value == -1) return -1;
            contextual |= value == 0;
        }
        if (contextual) return 0;
        return switch (string(entry, "type")) {
            case "minecraft:item", "minecraft:empty", "minecraft:loot_table", "minecraft:dynamic" -> 1;
            default -> 0;
        };
    }

    private static JsonArray array(JsonObject object, String field) {
        JsonElement element = object.get(field);
        return element != null && element.isJsonArray() ? element.getAsJsonArray() : new JsonArray();
    }
    private static String string(JsonObject object, String field) {
        JsonElement value = object.get(field);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }
    private static ResourceLocation resource(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
            ? ResourceLocation.tryParse(value.getAsString()) : null;
    }
    private static String shortName(String value) { return value.replace("minecraft:", "").replace('_', ' '); }
    private static int integer(JsonElement value, int fallback) {
        try { return value == null ? fallback : value.getAsInt(); } catch (RuntimeException ignored) { return fallback; }
    }
    private static boolean booleanValue(JsonElement value) {
        try { return value != null && value.getAsBoolean(); } catch (RuntimeException ignored) { return false; }
    }
    private boolean certainZeroOrAbsent(JsonElement value) { return value == null || certainZero(value); }
    private boolean certainZero(JsonElement value) { return certainZero(value, 0); }
    private boolean certainZero(JsonElement value, int depth) {
        if (!budget(depth)) return false;
        if (value == null) return false;
        try {
            if (value.isJsonPrimitive()) return value.getAsDouble() <= 0;
            if (value.isJsonObject()) {
                JsonObject number = value.getAsJsonObject();
                String type = string(number, "type");
                if (type.equals("minecraft:constant")) return certainZero(number.get("value"), depth + 1);
                if (type.equals("minecraft:uniform")) return certainZero(number.get("max"), depth + 1);
            }
        } catch (RuntimeException ignored) { }
        return false;
    }
    private String numberDescription(JsonElement value) { return numberDescription(value, 0); }
    private String numberDescription(JsonElement value, int depth) {
        if (!budget(depth)) return "context dependent";
        if (value == null) return "context dependent";
        if (value.isJsonPrimitive()) return value.getAsString();
        if (value.isJsonObject()) {
            JsonObject number = value.getAsJsonObject();
            if (string(number, "type").equals("minecraft:uniform"))
                return numberDescription(number.get("min"), depth + 1) + " to " + numberDescription(number.get("max"), depth + 1);
            if (string(number, "type").equals("minecraft:constant")) return numberDescription(number.get("value"), depth + 1);
        }
        return "context dependent";
    }
}
