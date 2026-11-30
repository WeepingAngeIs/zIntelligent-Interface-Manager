package dev.anya.iim.gametest;

import com.mojang.authlib.GameProfile;
import dev.anya.iim.network.IimNetwork;
import dev.anya.iim.server.SafeRecipeFill;
import dev.anya.iim.server.ServerCatalog;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.PacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Exercises the real native recipe placement handler inside a hosted Minecraft server. */
@GameTestHolder(IimTestMod.ID)
@PrefixGameTestTemplate(false)
public final class FillSafetyGameTests {
    private static final ResourceLocation PLANKS = ResourceLocation.parse("minecraft:oak_planks");
    private FillSafetyGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void nativeFillConservesInputsAndDoesNotTakeOutput(GameTestHelper helper) {
        helper.succeedWhen(() -> {
            helper.assertTrue(ServerCatalog.isReady(helper.getLevel().getServer()), "Wait for the actual catalog");
            FakePlayer player = player(helper);
            player.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 2));
            player.awardRecipes(List.of(helper.getLevel().getServer().getRecipeManager().byKey(PLANKS).orElseThrow()));
            var result = SafeRecipeFill.fill(player, request(player, player.containerMenu.containerId, PLANKS));
            helper.assertTrue(result.success(), "Native fill succeeds: " + result.message());
            int inventoryLogs = player.getInventory().items.stream().filter(s -> s.is(Items.OAK_LOG)).mapToInt(ItemStack::getCount).sum();
            int gridLogs = 0;
            for (int i = 1; i <= 4; i++) {
                ItemStack stack = player.containerMenu.getSlot(i).getItem();
                if (stack.is(Items.OAK_LOG)) gridLogs += stack.getCount();
            }
            helper.assertTrue(inventoryLogs == 1 && gridLogs == 1, "One actual log moves; the other is preserved");
            helper.assertTrue(player.getInventory().items.stream().noneMatch(s -> s.is(Items.OAK_PLANKS)),
                    "Filling does not give or extract crafting output");
            helper.assertTrue(player.containerMenu.getSlot(0).getItem().is(Items.OAK_PLANKS), "Native result preview remains available");
            SafeRecipeFill.forget(player.getUUID());
            System.out.println("IIM_FILL_CHECK_PASS: native player crafting fill conserves inventory and leaves output untaken");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void missingIngredientsDoNotChangeInventory(GameTestHelper helper) {
        helper.succeedWhen(() -> {
            helper.assertTrue(ServerCatalog.isReady(helper.getLevel().getServer()), "Wait for the actual catalog");
            FakePlayer player = player(helper);
            player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
            player.awardRecipes(List.of(helper.getLevel().getServer().getRecipeManager().byKey(PLANKS).orElseThrow()));
            var result = SafeRecipeFill.fill(player, request(player, player.containerMenu.containerId, PLANKS));
            helper.assertTrue(!result.success() && !result.missing().isEmpty(), "Missing ingredient feedback is explicit");
            helper.assertTrue(player.getInventory().getItem(0).is(Items.DIAMOND)
                    && player.getInventory().getItem(0).getCount() == 7, "Unrelated inventory remains identical");
            for (int i = 0; i <= 4; i++) helper.assertTrue(player.containerMenu.getSlot(i).getItem().isEmpty(), "No crafting stack was created");
            SafeRecipeFill.forget(player.getUUID());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void modifiedIngredientsAndCursorArePreserved(GameTestHelper helper) {
        helper.succeedWhen(() -> {
            helper.assertTrue(ServerCatalog.isReady(helper.getLevel().getServer()), "Wait for the actual catalog");
            FakePlayer player = player(helper);
            ItemStack special = new ItemStack(Items.OAK_LOG, 3);
            special.set(DataComponents.CUSTOM_NAME, Component.literal("Keep this log"));
            player.getInventory().setItem(0, special);
            player.getInventory().setItem(1, new ItemStack(Items.OAK_LOG, 2));
            player.awardRecipes(List.of(helper.getLevel().getServer().getRecipeManager().byKey(PLANKS).orElseThrow()));
            var result = SafeRecipeFill.fill(player, request(player, player.containerMenu.containerId, PLANKS));
            helper.assertTrue(!result.success(), "Ambiguous modified ingredients require manual transfer");
            helper.assertTrue(ItemStack.isSameItemSameComponents(special, player.getInventory().getItem(0))
                    && player.getInventory().getItem(0).getCount() == 3, "Modified log stack and its name are preserved");
            helper.assertTrue(player.getInventory().getItem(1).getCount() == 2, "Ordinary log stack is also unchanged");
            SafeRecipeFill.forget(player.getUUID());
            player.containerMenu.setCarried(new ItemStack(Items.EMERALD, 4));
            var cursorResult = SafeRecipeFill.fill(player, request(player, player.containerMenu.containerId, PLANKS));
            helper.assertTrue(!cursorResult.success(), "Nonempty cursor refuses transfer");
            helper.assertTrue(player.containerMenu.getCarried().is(Items.EMERALD)
                    && player.containerMenu.getCarried().getCount() == 4, "Cursor remains unchanged");
            SafeRecipeFill.forget(player.getUUID());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void staleMenuAndDisabledRecipeAreRefused(GameTestHelper helper) {
        helper.succeedWhen(() -> {
            helper.assertTrue(ServerCatalog.isReady(helper.getLevel().getServer()), "Wait for the actual catalog");
            FakePlayer player = player(helper);
            player.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 2));
            helper.assertTrue(!SafeRecipeFill.fill(player, request(player, 255, PLANKS)).success(),
                    "A stale container ID is refused");
            SafeRecipeFill.forget(player.getUUID());
            helper.assertTrue(!SafeRecipeFill.fill(player, request(player, player.containerMenu.containerId,
                    ResourceLocation.parse("iim_test:disabled_recipe"))).success(), "A condition-disabled recipe is refused");
            SafeRecipeFill.forget(player.getUUID());
            helper.assertTrue(!SafeRecipeFill.fill(player, new IimNetwork.FillRequest(player.containerMenu.containerId, PLANKS,
                    ServerCatalog.generation(player.server) - 1)).success(), "A stale catalog generation is refused");
            helper.assertTrue(player.getInventory().getItem(0).getCount() == 2, "Refused operations move no input");
            SafeRecipeFill.forget(player.getUUID());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void tableFillConservesItemsWithFullInventory(GameTestHelper helper) {
        helper.succeedWhen(() -> {
            helper.assertTrue(ServerCatalog.isReady(helper.getLevel().getServer()), "Wait for the actual catalog");
            FakePlayer player = player(helper);
            BlockPos relative = new BlockPos(1, 1, 1);
            helper.setBlock(relative, Blocks.CRAFTING_TABLE);
            BlockPos table = helper.absolutePos(relative);
            player.setPos(table.getX() + .5, table.getY() + 1, table.getZ() + .5);
            player.containerMenu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), table));
            player.getInventory().setItem(0, new ItemStack(Items.OAK_PLANKS, 8));
            for (int i = 1; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.COBBLESTONE, 64));
            ResourceLocation chest = ResourceLocation.parse("minecraft:chest");
            player.awardRecipes(List.of(helper.getLevel().getServer().getRecipeManager().byKey(chest).orElseThrow()));
            var result = SafeRecipeFill.fill(player, request(player, 1, chest));
            helper.assertTrue(result.success(), "Native 3x3 placement succeeds with a full inventory: " + result.message());
            int placed = 0;
            for (int i = 1; i <= 9; i++) {
                ItemStack stack = player.containerMenu.getSlot(i).getItem();
                if (stack.is(Items.OAK_PLANKS)) placed += stack.getCount();
            }
            helper.assertTrue(placed == 8 && player.getInventory().getItem(0).isEmpty(), "Exactly eight real planks move");
            helper.assertTrue(player.containerMenu.getSlot(0).getItem().is(Items.CHEST), "Native chest preview exists");
            for (int i = 1; i < 36; i++) helper.assertTrue(player.getInventory().getItem(i).is(Items.COBBLESTONE)
                && player.getInventory().getItem(i).getCount() == 64, "Full inventory items are never cleared or dropped");
            SafeRecipeFill.forget(player.getUUID());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void occupiedGridAndModdedMenuRequireManualTransfer(GameTestHelper helper) {
        helper.succeedWhen(() -> {
            helper.assertTrue(ServerCatalog.isReady(helper.getLevel().getServer()), "Wait for the actual catalog");
            FakePlayer player = player(helper);
            player.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 2));
            player.awardRecipes(List.of(helper.getLevel().getServer().getRecipeManager().byKey(PLANKS).orElseThrow()));
            player.containerMenu.getSlot(1).set(new ItemStack(Items.DIAMOND, 4));
            helper.assertTrue(!SafeRecipeFill.fill(player, request(player, 0, PLANKS)).success(), "Occupied grid is refused");
            helper.assertTrue(player.containerMenu.getSlot(1).getItem().is(Items.DIAMOND)
                && player.containerMenu.getSlot(1).getItem().getCount() == 4, "Grid stack survives unchanged");
            SafeRecipeFill.forget(player.getUUID());
            player.containerMenu = new CraftingMenu(7, player.getInventory()) {};
            helper.assertTrue(!SafeRecipeFill.fill(player, request(player, 7, PLANKS)).success(), "Custom menu subclasses are not assumed safe");
            helper.assertTrue(player.getInventory().getItem(0).getCount() == 2, "Refused modded menu moves nothing");
            SafeRecipeFill.forget(player.getUUID());
        });
    }

    private static IimNetwork.FillRequest request(FakePlayer player, int menu, ResourceLocation recipe) {
        return new IimNetwork.FillRequest(menu, recipe, ServerCatalog.generation(player.server));
    }

    private static FakePlayer player(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "IIMTest"));
        // FakePlayer's default listener deliberately discards recipe placement. Keep
        // native handlePlaceRecipe here and suppress only outbound network packets.
        player.connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND) {
            @Override public void setListenerForServerboundHandshake(PacketListener listener) {}
        }, player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        player.containerMenu = player.inventoryMenu;
        player.getInventory().clearContent();
        player.containerMenu.setCarried(ItemStack.EMPTY);
        return player;
    }
}
