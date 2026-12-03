package dev.anya.iim.packagedtest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.anya.iim.Iim;
import dev.anya.iim.guide.ItemGuideService;
import dev.anya.iim.recipe.DisplayRecipe;
import dev.anya.iim.server.ServerCatalog;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Disposable hosted fixture. Production IIM is loaded only from the previously delivered JAR. */
@Mod(PackagedFixtures.ID)
public final class PackagedFixtures {
    public static final String ID = "iim_packaged_test";
    public static final String PLAYER = "IIMPackagedDemo";
    public static final ResourceLocation REFERENCE_PACK = id("pack_reference");
    public static final String REFERENCE_PACK_ID = "mod/" + REFERENCE_PACK;
    public static final ResourceLocation PROTEIN_RECIPE = ResourceLocation.parse("cobblemon:brewing_stand/protein_in_brewing_stand");
    public static final BlockPos STORAGE = new BlockPos(0, 64, 2);
    public static final BlockPos TABLE = new BlockPos(2, 64, 2);
    public static final BlockPos BREWING = new BlockPos(-2, 64, 2);
    private static final String PASTURE_SHA256 = "21b11674b18c3fb0d8292095cf7c12bca82ef4054ec3f1cd8d1e0222d1655629";
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static Consumer<Status> receiver = ignored -> {};
    private final Path output = Path.of(System.getProperty("iim.packaged.output", "build/evidence/packaged")).toAbsolutePath();
    private final String groups = System.getProperty("iim.packaged.groups", "all");
    private String verifiedIimSha256;
    private Session session;
    private GuideChestFixture guideChest;
    private PartialFillFixture partialFill;

    public PackagedFixtures(IEventBus modBus) {
        require(Boolean.getBoolean("iim.packagedTest") && "true".equals(System.getenv("GITHUB_ACTIONS")),
            "Packaged verification is restricted to the explicitly authorized hosted run");
        require(groups.equals("all") || groups.equals("guide-only") || guideChestOnly() || fillShortageOnly() || fillPartialOnly() || focusOnly() || fillRecoveryOnly(), "Unknown packaged verification scope: " + groups);
        verifyRuntimeJar();
        modBus.addListener(this::packs);
        modBus.addListener(this::network);
        NeoForge.EVENT_BUS.addListener(this::commands);
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    public static void setStatusReceiver(Consumer<Status> value) { receiver = java.util.Objects.requireNonNull(value); }

    public record Status(String stage, String detail, boolean storage, boolean fill, boolean brew,
                         boolean sources, boolean finished, boolean failed) implements CustomPacketPayload {
        public static final Type<Status> TYPE = new Type<>(id("status"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Status> STREAM_CODEC = new StreamCodec<>() {
            public Status decode(RegistryFriendlyByteBuf b) {
                return new Status(b.readUtf(64), b.readUtf(1024), b.readBoolean(), b.readBoolean(), b.readBoolean(),
                    b.readBoolean(), b.readBoolean(), b.readBoolean());
            }
            public void encode(RegistryFriendlyByteBuf b, Status s) {
                b.writeUtf(s.stage, 64); b.writeUtf(s.detail, 1024); b.writeBoolean(s.storage); b.writeBoolean(s.fill);
                b.writeBoolean(s.brew); b.writeBoolean(s.sources); b.writeBoolean(s.finished); b.writeBoolean(s.failed);
            }
        };
        public Type<Status> type() { return TYPE; }
    }

    private void network(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(Status.TYPE, Status.STREAM_CODEC, (status, context) -> receiver.accept(status));
    }
    private void packs(AddPackFindersEvent event) {
        event.addPackFinders(REFERENCE_PACK, PackType.SERVER_DATA,
            Component.literal("Original November 11 Pasture restriction — isolated packaged verification"),
            PackSource.BUILT_IN, true, Pack.Position.TOP);
    }

    private void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("iim_packaged")
            .requires(source -> Boolean.getBoolean("iim.packagedTest") && source.getEntity() instanceof ServerPlayer player
                && PLAYER.equals(player.getGameProfile().getName()))
            .then(command("prepare", this::prepare)).then(command("storage", this::storage))
            .then(command("craft", this::craft)).then(command("brewing", this::brewing))
            .then(command("verify_storage", this::verifyStorage)).then(command("verify_fill", this::verifyFill))
            .then(command("verify_cursor_refusal", this::verifyCursorRefusal))
            .then(command("verify_shortage", this::verifyShortage))
            .then(command("observe_partial", player -> { current(player); partialFill.observeBefore(player); send(player, "partial_observed", "Native clicks placed two compatible iron ingots; enough remaining iron/sticks, no output, original components conserved"); }))
            .then(command("verify_partial", player -> { current(player); partialFill.verifyAfter(player); send(player, "partial_verified", "Occupied-grid refusal preserved all 41 inventory and nine grid slots/components; automatic partial-grid completion unsupported"); }))
            .then(command("verify_guide_stone", player -> { current(player); guideChest.verifyStone(player); send(player, "guide_stone_verified", "Ordinary one-stone input shows only the legitimate stone button, never the disabled emerald block; original item/components conserved"); }))
            .then(command("guide_chest_ready", player -> { current(player); guideChest.readyChest(player); send(player, "guide_chest_ready", "Restored inventory; same player positioned in reach of the unopened chest for native right-click"); }))
            .then(command("verify_guide_chest_open", player -> { current(player); guideChest.verifyOpened(player); send(player, "guide_chest_open_verified", "Actual native chest open generated the effective table's target loot"); }))
            .then(command("verify_guide_collected", player -> { current(player); guideChest.verifyCollected(player); send(player, "guide_collected_verified", "Native target-stack collection preserves all item/component totals"); }))
            .then(command("verify_brew", this::verifyBrew)).then(command("finish", this::finish)));
    }
    private com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> command(String name, Consumer<ServerPlayer> action) {
        return Commands.literal(name).executes(context -> {
            ServerPlayer player = context.getSource().getPlayerOrException();
            try {
                require(fillPartialOnly() || !List.of("observe_partial", "verify_partial").contains(name), "Partial-grid observation requires its explicit scope");
                require(!fillPartialOnly() || List.of("prepare", "craft", "observe_partial", "verify_partial", "finish").contains(name),
                    "Partial-grid scope permits one occupied compatible-grid Fill attempt only: " + name);
                require(fillShortageOnly() || !name.equals("verify_shortage"), "Shortage observation requires its explicit fixture scope");
                require(!fillShortageOnly() || List.of("prepare", "craft", "verify_shortage", "finish").contains(name),
                    "Shortage scope permits one native insufficient-ingredient attempt only: " + name);
                require(guideChestOnly() || !List.of("verify_guide_stone", "guide_chest_ready", "verify_guide_chest_open", "verify_guide_collected").contains(name),
                    "Source-acquisition observations require the guide-chest fixture: " + name);
                require(!guideChestOnly() || List.of("prepare", "craft", "verify_guide_stone", "guide_chest_ready", "verify_guide_chest_open", "verify_guide_collected", "finish").contains(name),
                    "Guide/chest scope must not repeat Storage, fill, brewing or other gameplay checks: " + name);
                // A native crafting screen may host the guide without executing its fill scenario.
                require(!guideOnly() || name.equals("prepare") || name.equals("craft") || name.equals("finish"),
                    "Command is outside the guide-only verification scope: " + name);
                require(!focusOnly() || List.of("prepare", "storage", "verify_storage", "finish").contains(name),
                    "Focus/text scope must not repeat recipe fill or Protein checks: " + name);
                require(!fillRecoveryOnly() || List.of("prepare", "storage", "verify_storage", "craft", "verify_cursor_refusal", "verify_fill", "finish").contains(name),
                    "Cursor recovery scope permits the affected Storage reopen and native crafting rejection/retry only: " + name);
                action.accept(player); return 1;
            }
            catch (RuntimeException error) { fail(player, name, error); return 0; }
        });
    }

    private void prepare(ServerPlayer player) {
        require(session == null, "The fresh fixture may only be prepared once");
        require(ModList.get().isLoaded("anyastorage") && ModList.get().isLoaded("cobblemon"), "Actual Storage and Cobblemon must be loaded");
        session = new Session(player);
        var level = player.serverLevel();
        player.closeContainer();
        player.setGameMode(GameType.SURVIVAL);
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++)
            level.setBlock(new BlockPos(x, 63, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        Block storageBlock = requiredBlock("anyastorage:uwu_cube");
        level.setBlock(STORAGE, storageBlock.defaultBlockState(), 3);
        // Invoke the actual block's normal placement callback: beta.9 establishes ownership here.
        storageBlock.setPlacedBy(level, STORAGE, level.getBlockState(STORAGE), player, new ItemStack(storageBlock));
        level.setBlock(TABLE, Blocks.CRAFTING_TABLE.defaultBlockState(), 3);
        if (!limitedInputFixture()) level.setBlock(BREWING, Blocks.BREWING_STAND.defaultBlockState(), 3);
        Container cube = storageContainer(player);
        require(cube.getContainerSize() == 216, "Expected the actual 216-slot UwU Storage Cube");
        cube.clearContent();
        cube.setItem(0, new ItemStack(Items.DIAMOND, 24)); cube.setItem(1, new ItemStack(Items.IRON_INGOT, 16));
        cube.setItem(2, new ItemStack(Items.APPLE, 8)); cube.setItem(3, new ItemStack(Items.REDSTONE, 64));
        cube.setItem(4, new ItemStack(Items.BLAZE_POWDER, 4)); cube.setItem(170, new ItemStack(Items.GOLD_INGOT, 9));
        cube.setChanged();
        if (!limitedInputFixture()) stand(player).clearContent();
        player.teleportTo(0.5, 64, -2.5); player.setYRot(0); player.setXRot(8);
        level.setDayTime(6000); level.setWeatherParameters(0, 6000, false, false);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 16));
        player.getInventory().setItem(1, new ItemStack(Items.OAK_PLANKS, 64));
        player.getInventory().setItem(2, new ItemStack(Items.IRON_INGOT, 16));
        player.getInventory().setItem(3, new ItemStack(Items.STICK, 32));
        player.getInventory().setItem(4, new ItemStack(Items.DIAMOND, 12));
        if (!limitedInputFixture()) {
            player.getInventory().setItem(6, new ItemStack(requiredItem("cobblemon:pp_up")));
            player.getInventory().setItem(7, new ItemStack(requiredItem("cobblemon:kelpsy_berry")));
            player.getInventory().setItem(8, new ItemStack(Items.BLAZE_POWDER));
        }
        selectEmptyHand(player);
        player.awardRecipes(List.of(player.server.getRecipeManager().byKey(ResourceLocation.parse("minecraft:oak_planks")).orElseThrow()));
        if (fillShortageOnly()) {
            require(!player.hasPermissions(1), "Shortage fixture must use the ordinary non-operator identity");
            var hopper = player.server.getRecipeManager().byKey(ResourceLocation.parse("minecraft:hopper")).orElseThrow();
            var required = hopper.value().getIngredients().stream().filter(i -> !i.isEmpty()).toList();
            require(required.size() == 6 && required.stream().filter(i -> i.test(Items.IRON_INGOT.getDefaultInstance())).count() == 5
                && required.stream().filter(i -> i.test(Items.CHEST.getDefaultInstance())).count() == 1,
                "The effective supported hopper recipe must require five iron ingots and a chest");
            require(count(inventory(player), Items.IRON_INGOT) == 16 && count(inventory(player), Items.CHEST) == 0
                && count(inventory(player), Items.HOPPER) == 0, "Existing controlled inventory does not establish the one missing-chest case");
            player.awardRecipes(List.of(hopper)); // Setup only; avoid testing the separate locked-recipe guard.
        }
        if (fillPartialOnly()) { partialFill = new PartialFillFixture(output); partialFill.prepare(player); }
        player.inventoryMenu.broadcastChanges();
        if (guideChestOnly()) { guideChest = new GuideChestFixture(output); guideChest.prepare(player); }
        send(player, "prepared", limitedInputFixture()
            ? "Real owned Storage cube and native crafting table; controlled survival inventory; no brewing inputs or scenario"
            : "Real owned Storage cube, crafting table and empty brewing stand; controlled survival inventory");
    }

    private void storage(ServerPlayer player) {
        current(player); player.closeContainer();
        if (session.storageBaseline == null) session.storageBaseline = combined(player, storageContainer(player));
        openBlock(player, STORAGE);
        require(player.containerMenu.getClass().getName().equals("dev.anya.storage.StoreMenu"),
            "Normal use of the owned Storage block did not open the actual StoreMenu");
        session.storageOpened = true;
        send(player, "storage_open", "Actual dev.anya.storage.StoreMenu opened through StorageBlock.useWithoutItem");
    }
    private void craft(ServerPlayer player) {
        current(player);
        require(!fillRecoveryOnly() || session.fillBaseline == null, "Cursor recovery must keep its original native menu, not reset the fixture");
        require(!fillPartialOnly() || session.fillBaseline == null, "Partial-grid scope must retain its one original native menu");
        player.closeContainer();
        session.fillBaseline = inventory(player);
        require(count(session.fillBaseline, Items.OAK_LOG) == 16 && count(session.fillBaseline, Items.OAK_PLANKS) == 64,
            "Native fill requires the unchanged known inventory after Storage checks");
        openBlock(player, TABLE);
        require(player.containerMenu.getClass() == CraftingMenu.class, "Actual vanilla crafting block did not open CraftingMenu");
        session.fillMenuId = player.containerMenu.containerId;
        if (fillPartialOnly()) partialFill.opened(player);
        if (fillShortageOnly()) {
            session.shortageSlots = new ArrayList<>();
            for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++)
                session.shortageSlots.add(player.getInventory().getItem(slot).copy());
            writeShortage(player, false);
        }
        send(player, "craft_open", fillPartialOnly() ? "Real native menu ready; partial pickaxe ingredients must be placed through native clicks"
            : fillShortageOnly() ? "Real native crafting menu ready; hopper has available iron but lacks its chest"
            : "Real native crafting menu ready; IIM must move an existing log without taking output");
    }
    private void brewing(ServerPlayer player) {
        current(player); player.closeContainer();
        require(stand(player).isEmpty(), "Brewing stand must begin empty; inputs must come from normal client inventory clicks");
        session.brewBaseline = combined(player, stand(player));
        require(count(session.brewBaseline, requiredItem("cobblemon:pp_up")) == 1
                && count(session.brewBaseline, requiredItem("cobblemon:kelpsy_berry")) == 1
                && count(session.brewBaseline, Items.BLAZE_POWDER) == 1
                && count(session.brewBaseline, requiredItem("cobblemon:protein")) == 0,
            "Known brewing inputs must be present, with no pre-existing Protein");
        openBlock(player, BREWING);
        require(player.containerMenu.getClass() == BrewingStandMenu.class, "Actual brewing stand did not open BrewingStandMenu");
        session.brewOpened = true;
        send(player, "brewing_open", "Actual empty stand: click PP Up into slot0, Kelpsy Berry into slot3 and blaze powder into slot4");
    }
    private void openBlock(ServerPlayer player, BlockPos pos) {
        require(player.containerMenu.getCarried().isEmpty(), "Fixture interaction requires an empty cursor");
        selectEmptyHand(player);
        player.gameMode.useItemOn(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
            new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }
    private static void selectEmptyHand(ServerPlayer player) {
        require(player.getInventory().getItem(5).isEmpty(), "The controlled empty-hand hotbar slot was unexpectedly occupied");
        player.getInventory().selected = 5;
        player.connection.send(new ClientboundSetCarriedItemPacket(5));
    }

    private void verifyStorage(ServerPlayer player) {
        current(player);
        require(session.storageOpened && session.storageBaseline != null, "The actual Storage menu was not opened");
        require(player.containerMenu.getCarried().isEmpty(), "Storage scenario left an item on the cursor");
        require(sameTotals(session.storageBaseline, combined(player, storageContainer(player))),
            "Actual Storage interactions changed item/component totals across the cube and player inventory");
        session.storage = true;
        send(player, "storage_verified", "Actual Storage cube and player inventory item/component totals conserved");
        System.out.println("IIM_PACKAGED_STORAGE_SERVER_PASS: actual StoreMenu;216-slot cube; inventory/component totals conserved");
    }
    private void verifyShortage(ServerPlayer player) {
        current(player);
        require(fillShortageOnly() && session.shortageSlots != null && player.containerMenu.getClass() == CraftingMenu.class
            && player.containerMenu.containerId == session.fillMenuId && player.containerMenu.stillValid(player),
            "Shortage refusal must retain its original valid native crafting menu");
        require(player.containerMenu.getCarried().isEmpty(), "Shortage refusal changed the empty cursor");
        for (int slot = 0; slot <= 9; slot++) require(player.containerMenu.getSlot(slot).getItem().isEmpty(),
            "Shortage refusal changed native grid or output slot " + slot);
        require(player.getInventory().getContainerSize() == session.shortageSlots.size(), "Inventory slot count changed");
        for (int slot = 0; slot < session.shortageSlots.size(); slot++) {
            ItemStack before = session.shortageSlots.get(slot), after = player.getInventory().getItem(slot);
            require(before.getCount() == after.getCount() && ItemStack.isSameItemSameComponents(before, after),
                "Shortage refusal changed item, component or count in original inventory slot " + slot);
        }
        require(sameTotals(session.fillBaseline, inventory(player)) && count(inventory(player), Items.IRON_INGOT) == 16
            && count(inventory(player), Items.CHEST) == 0 && count(inventory(player), Items.HOPPER) == 0,
            "Shortage refusal consumed an available ingredient or created output");
        session.shortage = true; writeShortage(player, true);
        send(player, "shortage_verified", "Original native menu and every inventory slot/component unchanged; 16 iron remain, chest absent, grid/result/cursor empty");
        System.out.println("IIM_PACKAGED_SHORTAGE_PASS: one ordinary hopper fill lacks its chest; no partial placement, loss, component change or invalid result");
    }
    private void writeShortage(ServerPlayer player, boolean passed) {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("passed", passed); report.put("required_scope", groups);
        report.put("production_commit", System.getProperty("iim.test.productionCommit"));
        report.put("harness_commit", System.getProperty("iim.test.commit"));
        report.put("actions_run", System.getProperty("iim.test.run")); report.put("candidate_sha256", verifiedIimSha256);
        report.put("recipe", "minecraft:hopper"); report.put("required_iron_ingots", 5);
        report.put("available_iron_ingots", count(inventory(player), Items.IRON_INGOT));
        report.put("chests", count(inventory(player), Items.CHEST)); report.put("hoppers", count(inventory(player), Items.HOPPER));
        report.put("recipe_unlocked", player.getRecipeBook().contains(player.server.getRecipeManager().byKey(ResourceLocation.parse("minecraft:hopper")).orElseThrow()));
        report.put("ordinary_non_operator", !player.hasPermissions(1));
        report.put("original_menu_id", session.fillMenuId); report.put("menu_id", player.containerMenu.containerId);
        report.put("inventory_slots_checked", session.shortageSlots.size());
        report.put("baseline_slots", session.shortageSlots.stream().map(s -> Map.of("item", BuiltInRegistries.ITEM.getKey(s.getItem()).toString(),
            "count", s.getCount(), "components", s.getComponentsPatch().toString())).toList());
        report.put("all_slots_items_counts_components_unchanged", passed); report.put("grid_output_cursor_empty", passed);
        report.put("fixture_inventory_writes_after_prepare", false); report.put("production_fill_method_called_directly_by_probe", false);
        write("shortage-server.json", report);
    }
    private void verifyCursorRefusal(ServerPlayer player) {
        current(player);
        require(fillRecoveryOnly() && session.fillBaseline != null && player.containerMenu.getClass() == CraftingMenu.class
                && player.containerMenu.containerId == session.fillMenuId, "Cursor refusal requires the original native recovery menu");
        ItemStack cursor = player.containerMenu.getCarried();
        require(cursor.is(Items.OAK_LOG) && cursor.getCount() == 16
                && ItemStack.isSameItemSameComponents(cursor, Items.OAK_LOG.getDefaultInstance()),
            "The refused fill must retain all sixteen original ordinary logs on the cursor");
        for (int slot = 0; slot <= 9; slot++) require(player.containerMenu.getSlot(slot).getItem().isEmpty(),
            "Cursor refusal changed native grid or output slot " + slot);
        List<ItemStack> actual = inventory(player); actual.add(cursor.copy());
        require(sameTotals(session.fillBaseline, actual) && count(inventory(player), Items.OAK_LOG) == 0
                && count(inventory(player), Items.OAK_PLANKS) == 64,
            "Cursor refusal changed original item/component totals");
        session.cursorRefusal = true;
        send(player, "cursor_refusal_verified", "Original menu retained; 16 unchanged logs remain on cursor; grid/result empty; item/components conserved");
        System.out.println("IIM_PACKAGED_CURSOR_REFUSAL_PASS: original native CraftingMenu; cursor=16 oak logs; grid/result empty; totals conserved");
    }
    private void verifyFill(ServerPlayer player) {
        current(player);
        require(session.fillBaseline != null && player.containerMenu.getClass() == CraftingMenu.class, "Native fill was not prepared in the real table");
        require(!fillRecoveryOnly() || session.cursorRefusal && player.containerMenu.containerId == session.fillMenuId,
            "Successful recovery must follow the confirmed cursor refusal in the same native menu");
        require(player.containerMenu.getCarried().isEmpty(), "Native fill left a nonempty cursor");
        List<ItemStack> actual = inventory(player);
        int occupied = 0;
        for (int slot = 1; slot <= 9; slot++) {
            ItemStack stack = player.containerMenu.getSlot(slot).getItem();
            if (!stack.isEmpty()) { occupied++; actual.add(stack.copy()); }
        }
        ItemStack result = player.containerMenu.getSlot(0).getItem();
        require(occupied == 1 && count(actual, Items.OAK_LOG) == 16 && count(inventory(player), Items.OAK_LOG) == 15,
            "IIM must move exactly one existing oak log into the native grid");
        require(result.is(Items.OAK_PLANKS) && result.getCount() == 4 && count(inventory(player), Items.OAK_PLANKS) == 64,
            "The four-plank result must remain an untaken native preview");
        require(sameTotals(session.fillBaseline, actual), "Native fill changed conserved input inventory/component totals");
        session.fill = true;
        send(player, "fill_verified", "One existing log moved; all input totals conserved; native four-plank result remains untaken");
        System.out.println("IIM_PACKAGED_FILL_SERVER_PASS: native CraftingMenu; one existing log; output untaken; inventory conserved");
    }
    private void verifyBrew(ServerPlayer player) {
        current(player);
        require(session.brewOpened && session.brewBaseline != null, "The actual empty brewing stand was not opened");
        BrewingStandBlockEntity stand = stand(player);
        Item protein = requiredItem("cobblemon:protein");
        require(stand.getItem(0).is(protein) && stand.getItem(0).getCount() == 1, "The real stand has not produced exactly one Protein");
        require(stand.getItem(1).isEmpty() && stand.getItem(2).isEmpty() && stand.getItem(3).isEmpty()
                && stand.getItem(4).isEmpty() && player.containerMenu.getCarried().isEmpty(),
            "Unused bottle slots/cursor must remain empty; reagent and one fuel item must have been consumed");
        List<ItemStack> expected = copies(session.brewBaseline);
        consumeOne(expected, requiredItem("cobblemon:pp_up")); consumeOne(expected, requiredItem("cobblemon:kelpsy_berry"));
        consumeOne(expected, Items.BLAZE_POWDER); expected.add(new ItemStack(protein));
        require(sameTotals(expected, combined(player, stand)), "Brewing did not conserve all other player/stand item components and counts");
        validateProteinDisplay(player);
        boolean first = !session.brew;
        session.brew = true;
        send(player, "brew_verified", "Actual runtime PP Up + Kelpsy Berry produced one Protein; other inventory conserved");
        if (first) System.out.println("IIM_PACKAGED_PROTEIN_SERVER_PASS: actual BrewingStandBlockEntity; normal client slot insertion;"
            + " PP Up + Kelpsy Berry -> Protein; runtime IIM recipe agrees; elapsedTicks="
            + (session.brewStartedTick < 0 ? -1 : player.server.getTickCount() - session.brewStartedTick));
    }

    private void tick(ServerTickEvent.Post event) {
        if (session == null || session.finished || session.watchExpired || event.getServer().getTickCount() % 20 != 0) return;
        ServerPlayer player = event.getServer().getPlayerList().getPlayer(session.player);
        if (player == null) return;
        if (event.getServer().getTickCount() - session.startedTick > 20 * 480) {
            session.watchExpired = true;
            fail(player, "server_watch", new IllegalStateException("The isolated packaged fixture exceeded its eight-minute server watchdog"));
            return;
        }
        if (guideChestOnly() && !session.sourceCheckAttempted && ServerCatalog.isReady(player.server) && ItemGuideService.isReady(player.server)) {
            session.sourceCheckAttempted = true;
            try {
                guideChest.validateSourcesAndSeed(player); session.sources = true;
                send(player, "guide_sources_verified", "Unchanged synthetic fixture excludes disabled recipe/loot and private table; loaded intersection chest source supplies the same emerald-block item");
            } catch (RuntimeException error) { fail(player, "guide_chest_sources", error); }
        }
        if (!limitedInputFixture() && !session.sourceCheckAttempted && ServerCatalog.isReady(player.server) && ItemGuideService.isReady(player.server)) {
            session.sourceCheckAttempted = true;
            try { validateSources(player); }
            catch (RuntimeException error) { fail(player, "source_verification", error); }
        }
        if (session.brewOpened && !session.brew && !session.brewWatchFailed) {
            try {
                BrewingStandBlockEntity stand = stand(player);
                if (session.brewStartedTick < 0 && (!stand.getItem(0).isEmpty() || !stand.getItem(3).isEmpty()))
                    session.brewStartedTick = player.server.getTickCount();
                if (session.brewStartedTick >= 0)
                    require(player.server.getTickCount() - session.brewStartedTick <= 20 * 60, "Actual stand did not complete Protein within sixty seconds after input insertion");
                if (stand.getItem(0).is(requiredItem("cobblemon:protein"))) verifyBrew(player);
            } catch (RuntimeException error) { session.brewWatchFailed = true; fail(player, "brew_watch", error); }
        }
    }
    private void validateSources(ServerPlayer player) {
        ResourceLocation pasture = ResourceLocation.parse("cobblemon:pasture");
        require(BuiltInRegistries.ITEM.containsKey(pasture), "The actual Pasture item must remain registered");
        var rule = player.server.getResourceManager().getResource(ResourceLocation.parse("cobblemon:recipe/pasture.json")).orElseThrow();
        require(rule.sourcePackId().equals(REFERENCE_PACK_ID), "Original Pasture reference pack does not have effective priority");
        try (var stream = rule.open()) {
            require(sha256(stream.readNBytes(2048)).equals(PASTURE_SHA256), "Effective Pasture restriction bytes differ from the original reference");
        } catch (IOException error) { throw new IllegalStateException("Cannot inspect effective reference rule", error); }
        require(player.server.getRecipeManager().byKey(pasture).isEmpty(), "The original condition-disabled Pasture recipe is still active");
        require(ServerCatalog.currentRecipes(player.server).stream().noneMatch(recipe -> recipe.id().equals(pasture)), "Packaged IIM resurrected the disabled Pasture recipe");
        require(ItemGuideService.knownSources(player.server, pasture).stream().noneMatch(source -> source.kind().equals("recipe") && source.sourceId().equals(pasture.toString())),
            "Packaged guide advertises the disabled Pasture recipe");
        require(ItemGuideService.knownSources(player.server, ResourceLocation.parse("minecraft:totem_of_undying")).stream()
            .anyMatch(source -> source.kind().equals("mob") && source.sourceId().equals("minecraft:entities/evoker")),
            "The effective enabled evoker loot-table source is absent");
        validateProteinDisplay(player);
        session.sources = true;
        send(player, "sources_verified", "Actual evoker table remains visible; original reference disables only the Pasture recipe; Protein runtime display agrees");
        System.out.println("IIM_PACKAGED_SOURCES_SERVER_PASS: original Pasture rule wins; item registered, recipe absent from manager/catalog/guide; enabled evoker source present");
    }
    private static void validateProteinDisplay(ServerPlayer player) {
        require(player.server.getRecipeManager().byKey(PROTEIN_RECIPE).isPresent(), "The real Cobblemon Protein recipe is absent");
        DisplayRecipe display = ServerCatalog.currentRecipes(player.server).stream().filter(recipe -> recipe.id().equals(PROTEIN_RECIPE)).findFirst().orElseThrow();
        require(display.category().equals("cobblemon:brewing_stand") && display.inputs().size() == 2
                && display.inputs().get(0).alternatives().stream().anyMatch(stack -> stack.is(requiredItem("cobblemon:pp_up")))
                && display.inputs().get(1).alternatives().stream().anyMatch(stack -> stack.is(requiredItem("cobblemon:kelpsy_berry")))
                && display.output().is(requiredItem("cobblemon:protein")) && display.output().getCount() == 1 && !display.transferable(),
            "The packaged runtime Protein display disagrees with actual bottle/reagent/output or offers unsupported fill");
    }
    private void finish(ServerPlayer player) {
        current(player);
        boolean requiredPassed = fillPartialOnly() ? partialFill != null && partialFill.passed()
            : fillShortageOnly() ? session.shortage
            : guideChestOnly() ? session.sources && guideChest != null && guideChest.passed()
            : fillRecoveryOnly() ? session.storage && session.cursorRefusal && session.fill
            : focusOnly() ? session.storage : session.sources && (guideOnly() || session.storage && session.fill && session.brew);
        if (!requiredPassed) {
            session.failed = true;
            session.failures.add("finish: one or more required server checks did not pass for scope " + groups);
        }
        session.finished = true;
        send(player, "finished", session.failed ? "Partial verification: consult successful flags and recorded failures; this is not a pass"
            : "Required packaged server checks passed for scope " + groups + "; screenshots remain separate actual client evidence");
        if (session.failed) System.out.println("IIM_PACKAGED_SERVER_PARTIAL: scope=" + groups + " storage=" + session.storage + " fill=" + session.fill
            + " brew=" + session.brew + " sources=" + session.sources + " failures=" + session.failures);
        else if (fillPartialOnly()) System.out.println("IIM_PACKAGED_SERVER_PASS: scope=fill-partial; native occupied-grid refusal preserves compatible partial ingredients and all components; partial-grid completion unsupported; no positive fill, shortage, Protein or source checks");
        else if (fillShortageOnly()) System.out.println("IIM_PACKAGED_SERVER_PASS: scope=fill-shortage; ordinary missing-chest refusal with all slots/components unchanged and empty grid/result; no positive fill, Protein or source checks");
        else if (guideChestOnly()) System.out.println("IIM_PACKAGED_SERVER_PASS: scope=guide-chest; existing disabled stone recipe excluded; same-item alternative chest source shown; native craft offers only legitimate stone-button preview; fresh chest opened and actual loot collected with item/components conserved; no fill or Protein");
        else if (fillRecoveryOnly()) System.out.println("IIM_PACKAGED_SERVER_PASS: scope=fill-recovery; actual Storage reopen plus cursor refusal then same-menu native fill; inventory/components conserved; output untaken; no Protein or source checks");
        else if (focusOnly()) System.out.println("IIM_PACKAGED_SERVER_PASS: scope=" + groups + "; actual Storage inventory conserved; fill=false brew=false sources=false; earlier green checks reused separately");
        else if (guideOnly()) System.out.println("IIM_PACKAGED_SERVER_PASS: scope=guide-only; exact delivered JAR; actual enabled evoker source"
            + " and original disabled Pasture rule; runtime Protein description checked; storage=false fill=false brew=false sources=true");
        else System.out.println("IIM_PACKAGED_SERVER_PASS: scope=all; exact delivered JAR; actual Storage, native fill, Protein brew, enabled/disabled sources");
    }

    private boolean guideOnly() { return groups.equals("guide-only"); }
    private boolean guideChestOnly() { return groups.equals("guide-chest"); }
    private boolean fillShortageOnly() { return groups.equals("fill-shortage"); }
    private boolean fillPartialOnly() { return groups.equals("fill-partial"); }
    private boolean focusOnly() { return groups.equals("focus") || groups.equals("text-only") || groups.equals("search-input") || groups.equals("world-visible"); }
    private boolean fillRecoveryOnly() { return groups.equals("fill-recovery"); }
    private boolean limitedInputFixture() { return focusOnly() || fillRecoveryOnly() || guideChestOnly() || fillShortageOnly() || fillPartialOnly(); }
    private List<String> requiredChecks() { return fillPartialOnly() ? List.of("partial_grid_safety") : fillShortageOnly() ? List.of("fill_shortage")
        : guideChestOnly() ? List.of("sources", "disabled_native_craft", "alternate_chest_acquisition")
        : fillRecoveryOnly() ? List.of("storage", "cursor_refusal", "fill")
        : focusOnly() ? List.of("storage") : guideOnly() ? List.of("sources") : List.of("storage", "fill", "brew", "sources"); }

    private void verifyRuntimeJar() {
        String expected = System.getProperty("iim.packaged.expectedSha256");
        require(expected != null && expected.matches("[0-9a-fA-F]{64}"),
            "iim.packaged.expectedSha256 must explicitly identify the candidate with a 64-hex SHA-256 digest");
        Path jar = ModList.get().getModFileById("iim").getFile().getFilePath().toAbsolutePath().normalize();
        require(Files.isRegularFile(jar) && jar.getFileName().toString().endsWith(".jar")
                && jar.getParent().getFileName().toString().equals("mods"), "IIM must load from an actual JAR in this run's mods directory: " + jar);
        try {
            String actual = sha256(Files.readAllBytes(jar));
            require(actual.equalsIgnoreCase(expected), "Loaded IIM JAR hash differs from the explicitly pinned candidate: " + actual);
            String codeSource = Iim.class.getProtectionDomain().getCodeSource().getLocation().toString();
            require(codeSource.contains(jar.getFileName().toString()) && !codeSource.contains("/build/classes/"),
                "IIM class code source does not identify the verified packaged JAR: " + codeSource);
            verifiedIimSha256 = actual;
            String side = FMLEnvironment.dist == Dist.CLIENT ? "client" : "server";
            Map<String, Object> report = new LinkedHashMap<>();
            report.put("side", side); report.put("iim_jar", jar.toString()); report.put("sha256", actual);
            report.put("class_code_source", codeSource); report.put("iim_source_output_loaded", false);
            report.put("production_commit", System.getProperty("iim.test.productionCommit", "unspecified"));
            report.put("harness_commit", System.getProperty("iim.test.commit", "unspecified"));
            report.put("actions_run", System.getProperty("iim.test.run", "unspecified"));
            report.put("profile", System.getProperty("iim.packaged.profile", "storage-emi-jei-cobblemon"));
            report.put("required_scope", groups); report.put("required_checks", requiredChecks());
            report.put("loaded_mods", ModList.get().getMods().stream().map(mod -> mod.getModId() + "@" + mod.getVersion()).sorted().toList());
            write("runtime-identity-" + side + ".json", report);
            System.out.println("IIM_PACKAGED_RUNTIME_IDENTITY_PASS: " + side + " sha256=" + actual + " codeSource=" + codeSource);
        } catch (IOException error) { throw new IllegalStateException("Cannot hash the actually loaded IIM JAR", error); }
    }

    private void current(ServerPlayer player) {
        require(session != null && session.player.equals(player.getUUID()) && !session.finished, "No active packaged fixture for this player");
    }
    private void send(ServerPlayer player, String stage, String detail) {
        boolean stageFailed = stage.endsWith("_failed") || session.finished && session.failed;
        Status status = new Status(stage, detail, session.storage, session.fill, session.brew, session.sources, session.finished, stageFailed);
        PacketDistributor.sendToPlayer(player, status);
        session.checks.add(stage + ": " + detail);
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("status", status); report.put("recorded_at_utc", Instant.now().toString());
        report.put("harness_commit", System.getProperty("iim.test.commit", "unspecified"));
        report.put("production_commit", System.getProperty("iim.test.productionCommit", "unspecified"));
        report.put("actions_run", System.getProperty("iim.test.run", "unspecified"));
        report.put("iim_jar_sha256", verifiedIimSha256); report.put("source_generation", ServerCatalog.generation(player.server));
        report.put("checks", List.copyOf(session.checks)); report.put("failure", session.failure);
        report.put("failures", List.copyOf(session.failures)); report.put("overall_failed", session.failed);
        report.put("required_scope", groups); report.put("required_checks", requiredChecks());
        report.put("tested_flags", Map.of("storage", session.storage, "fill", session.fill, "brew", session.brew, "sources", session.sources,
            "cursor_refusal", session.cursorRefusal));
        report.put("check_outcomes", Map.of(
            "storage", guideOnly() || guideChestOnly() || fillShortageOnly() || fillPartialOnly() ? "not_executed" : session.storage ? "passed" : "not_passed",
            "fill", guideOnly() || focusOnly() || guideChestOnly() || fillShortageOnly() || fillPartialOnly() ? "not_executed" : session.fill ? "passed" : "not_passed",
            "brew", guideOnly() || limitedInputFixture() ? "not_executed" : session.brew ? "passed" : "not_passed",
            "sources", limitedInputFixture() && !guideChestOnly() ? "not_executed" : session.sources ? "passed" : "not_passed",
            "cursor_refusal", !fillRecoveryOnly() ? "not_executed" : session.cursorRefusal ? "passed" : "not_passed",
            "fill_shortage", !fillShortageOnly() ? "not_executed" : session.shortage ? "passed" : "not_passed",
            "partial_grid_safety", !fillPartialOnly() ? "not_executed" : partialFill != null && partialFill.passed() ? "passed" : "not_passed"));
        if (fillRecoveryOnly()) report.put("fill_recovery", Map.of("original_menu_id", session.fillMenuId,
            "current_menu_id", player.containerMenu.containerId, "cursor_refusal_verified", session.cursorRefusal,
            "same_menu_retry_verified", session.fill && session.cursorRefusal && player.containerMenu.containerId == session.fillMenuId,
            "storage_ui_executed", session.storageOpened, "storage_fill_executed", false,
            "fixture_command_inventory_writes_after_prepare", false));
        report.put("reference_scope", fillPartialOnly() ? "One ordinary Fill on a natively placed compatible partial grid; empty-grid requirement and item/component preservation, not automatic completion"
            : fillShortageOnly() ? "One ordinary missing-chest hopper fill; prior positive fill and cursor cases reused"
            : guideChestOnly() ? "Unchanged synthetic enabled/disabled resources and a loaded vanilla same-item chest source; not live-pack rules or a naturally generated structure"
            : "Original November 11 Pasture rule in a fresh hosted world; not a claim about live-pack installation");
        if (guideChestOnly()) report.put("guide_chest_acquisition_passed", guideChest != null && guideChest.passed());
        report.put("actual_storage_block", "anyastorage:uwu_cube"); report.put("actual_storage_class", "dev.anya.storage.StoreMenu");
        report.put("brew_inputs_inserted_by_client", session.brewStartedTick >= 0); report.put("headless_results_are_not_screenshots", true);
        write("server-fixture.json", report);
    }
    private void fail(ServerPlayer player, String stage, RuntimeException error) {
        if (session == null) session = new Session(player);
        session.failed = true; session.failure = stage + ": " + error;
        session.failures.add(session.failure);
        System.out.println("IIM_PACKAGED_SERVER_FAIL: " + session.failure); error.printStackTrace();
        String detail = session.failure.length() > 1000 ? session.failure.substring(0, 1000) : session.failure;
        send(player, stage + "_failed", detail);
    }
    private void write(String name, Object report) {
        try { Files.createDirectories(output); Files.writeString(output.resolve(name), JSON.toJson(report), StandardCharsets.UTF_8); }
        catch (IOException error) { throw new IllegalStateException("Cannot write packaged verification evidence", error); }
    }

    private static Container storageContainer(ServerPlayer player) {
        var block = player.serverLevel().getBlockEntity(STORAGE);
        require(block != null && block.getClass().getName().equals("dev.anya.storage.StorageEntity") && block instanceof Container,
            "The fixture does not contain the actual StorageEntity");
        return (Container) block;
    }
    private static BrewingStandBlockEntity stand(ServerPlayer player) {
        var block = player.serverLevel().getBlockEntity(BREWING);
        require(block instanceof BrewingStandBlockEntity, "The actual brewing stand block entity is absent");
        return (BrewingStandBlockEntity) block;
    }
    private static List<ItemStack> inventory(ServerPlayer player) { return contents(player.getInventory()); }
    private static List<ItemStack> combined(ServerPlayer player, Container container) {
        List<ItemStack> result = inventory(player); result.addAll(contents(container));
        if (!player.containerMenu.getCarried().isEmpty()) result.add(player.containerMenu.getCarried().copy());
        return result;
    }
    private static List<ItemStack> contents(Container container) {
        require(container.getContainerSize() <= 512, "Fixture container exceeds bounded snapshot size");
        List<ItemStack> result = new ArrayList<>();
        for (int slot = 0; slot < container.getContainerSize(); slot++) if (!container.getItem(slot).isEmpty()) result.add(container.getItem(slot).copy());
        return result;
    }
    private static List<ItemStack> copies(List<ItemStack> stacks) { return new ArrayList<>(stacks.stream().map(ItemStack::copy).toList()); }
    private static long count(List<ItemStack> stacks, Item item) { return stacks.stream().filter(stack -> stack.is(item)).mapToLong(ItemStack::getCount).sum(); }
    private static void consumeOne(List<ItemStack> stacks, Item item) {
        for (ItemStack stack : stacks) if (stack.is(item) && !stack.isEmpty()) { stack.shrink(1); return; }
        throw new IllegalStateException("Expected brewing input absent from original inventory: " + BuiltInRegistries.ITEM.getKey(item));
    }
    private static boolean sameTotals(List<ItemStack> expected, List<ItemStack> actual) {
        List<ItemStack> remainder = copies(actual);
        for (ItemStack original : expected) {
            int needed = original.getCount();
            for (ItemStack candidate : remainder) if (ItemStack.isSameItemSameComponents(original, candidate)) {
                int take = Math.min(needed, candidate.getCount()); needed -= take; candidate.shrink(take);
                if (needed == 0) break;
            }
            if (needed != 0) return false;
        }
        return remainder.stream().allMatch(ItemStack::isEmpty);
    }
    private static Block requiredBlock(String name) {
        ResourceLocation id = ResourceLocation.parse(name); require(BuiltInRegistries.BLOCK.containsKey(id), "Missing actual fixture block " + id);
        return BuiltInRegistries.BLOCK.get(id);
    }
    private static Item requiredItem(String name) {
        ResourceLocation id = ResourceLocation.parse(name); require(BuiltInRegistries.ITEM.containsKey(id), "Missing actual fixture item " + id);
        return BuiltInRegistries.ITEM.get(id);
    }
    private static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ID, path); }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }
    private static final class Session {
        final java.util.UUID player;
        final int startedTick;
        final List<String> checks = new ArrayList<>();
        final List<String> failures = new ArrayList<>();
        List<ItemStack> storageBaseline, fillBaseline, brewBaseline, shortageSlots;
        int brewStartedTick = -1;
        int fillMenuId = -1;
        boolean storageOpened, brewOpened, storage, fill, brew, sources, finished, failed;
        boolean cursorRefusal, shortage;
        boolean sourceCheckAttempted, brewWatchFailed, watchExpired;
        String failure = "";
        Session(ServerPlayer player) { this.player = player.getUUID(); startedTick = player.server.getTickCount(); }
    }
}

