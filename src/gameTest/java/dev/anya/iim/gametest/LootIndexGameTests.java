package dev.anya.iim.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.anya.iim.guide.RuntimeLootIndex;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Pure parser invariants exercised only inside the hosted Minecraft test source set. */
@GameTestHolder("iim_test")
@PrefixGameTestTemplate(false)
public final class LootIndexGameTests {
    private static final ResourceLocation ROOT = ResourceLocation.parse("minecraft:chests/parser_fixture");
    private LootIndexGameTests() {}

    private static RuntimeLootIndex.Result inspect(String json) {
        JsonObject table = JsonParser.parseString(json).getAsJsonObject();
        return RuntimeLootIndex.inspect(ROOT, Map.of(ROOT, table), id -> List.of(), id -> true);
    }

    @GameTest(template = "empty", templateNamespace = "iim_test", timeoutTicks = 30)
    public static void alternativesAndSequencesDoNotInventReachableEntries(GameTestHelper helper) {
        RuntimeLootIndex.Result alternatives = inspect("""
            {"type":"minecraft:chest","pools":[{"rolls":1,"entries":[
              {"type":"minecraft:alternatives","children":[
                {"type":"minecraft:item","name":"minecraft:dirt"},
                {"type":"minecraft:item","name":"minecraft:diamond"}
              ]}]}]}
            """);
        helper.assertTrue(alternatives.entries().stream().anyMatch(row -> row.item().toString().equals("minecraft:dirt")),
            "The first unconditional alternative remains visible");
        helper.assertTrue(alternatives.entries().stream().noneMatch(row -> row.item().toString().equals("minecraft:diamond")),
            "The unreachable fallback is not advertised");
        RuntimeLootIndex.Result sequence = inspect("""
            {"type":"minecraft:chest","pools":[{"rolls":1,"entries":[
              {"type":"minecraft:sequence","children":[
                {"type":"minecraft:item","name":"minecraft:dirt","conditions":[{"condition":"minecraft:random_chance","chance":0}]},
                {"type":"minecraft:item","name":"minecraft:diamond"}
              ]}]}]}
            """);
        helper.assertTrue(sequence.entries().isEmpty(), "A certainly failed sequence stops before later children");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "iim_test", timeoutTicks = 30)
    public static void uncertainFunctionCompositionDoesNotGuessIdentity(GameTestHelper helper) {
        RuntimeLootIndex.Result identity = inspect("""
            {"type":"minecraft:chest","functions":[{"function":"minecraft:set_item","item":"minecraft:book"}],
             "pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:book",
               "functions":[{"function":"minecraft:enchant_randomly"}]}]}]}
            """);
        helper.assertTrue(identity.incomplete() && identity.entries().isEmpty(),
            "Mixed replacement/enchantment order is explicitly unsupported, never a guessed enchanted book");
        RuntimeLootIndex.Result count = inspect("""
            {"type":"minecraft:chest","pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:diamond",
              "functions":[{"function":"minecraft:set_count","count":0},{"function":"minecraft:set_count","count":5}]}]}]}
            """);
        helper.assertTrue(count.incomplete(), "A zero count later overwritten is not misclassified as a certainly disabled rule");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "iim_test", timeoutTicks = 30)
    public static void sharedBudgetStopsLargeConditionsAndTags(GameTestHelper helper) {
        JsonObject table = JsonParser.parseString("""
            {"type":"minecraft:chest","pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:diamond"}]}]}
            """).getAsJsonObject();
        JsonObject entry = table.getAsJsonArray("pools").get(0).getAsJsonObject().getAsJsonArray("entries").get(0).getAsJsonObject();
        JsonArray conditions = new JsonArray();
        for (int i = 0; i < 5000; i++) conditions.add(JsonParser.parseString("{\"condition\":\"minecraft:random_chance\",\"chance\":1}"));
        entry.add("conditions", conditions);
        RuntimeLootIndex.Result conditionResult = RuntimeLootIndex.inspect(ROOT, Map.of(ROOT, table), id -> List.of(), id -> true);
        helper.assertTrue(conditionResult.incomplete() && conditionResult.entries().isEmpty(),
            "Large condition arrays exhaust the shared budget before a misleading entry is emitted");

        JsonArray entries = new JsonArray();
        for (int i = 0; i < 5000; i++) entries.add(JsonParser.parseString("{\"type\":\"minecraft:tag\",\"name\":\"minecraft:logs\"}"));
        table.getAsJsonArray("pools").get(0).getAsJsonObject().add("entries", entries);
        List<ResourceLocation> tagItems = new ArrayList<>();
        for (int i = 0; i < 256; i++) tagItems.add(ResourceLocation.fromNamespaceAndPath("iim_test", "item_" + i));
        AtomicInteger resolved = new AtomicInteger();
        RuntimeLootIndex.Result tagResult = RuntimeLootIndex.inspect(ROOT, Map.of(ROOT, table), id -> {
            resolved.incrementAndGet(); return tagItems;
        }, id -> true);
        helper.assertTrue(tagResult.incomplete() && tagResult.entries().size() <= 1024,
            "Tag expansion cannot emit unbounded result lists");
        helper.assertTrue(resolved.get() <= 16, "The traversal stops; it does not keep resolving every later tag after exhaustion");
        helper.succeed();
    }
}
