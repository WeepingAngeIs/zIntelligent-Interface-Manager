package dev.anya.iim.visualtest;

import dev.anya.iim.server.ServerCatalog;
import java.util.List;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Only present on the isolated hosted visual source set, never in the product JAR. */
@Mod(IimVisualFixtures.ID)
public final class IimVisualFixtures {
    public static final String ID = "iim_visual";
    private static final BlockPos CHEST = new BlockPos(0, 64, 2);
    private static final BlockPos TABLE = new BlockPos(2, 64, 2);
    private static boolean reloadPending;

    public IimVisualFixtures(IEventBus ignored) {
        if (!Boolean.getBoolean("iim.visualTest")) throw new IllegalStateException("The visual fixture is restricted to its explicit isolated test run");
        NeoForge.EVENT_BUS.addListener(this::commands);
    }

    private void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("iim_visual")
                .requires(source -> Boolean.getBoolean("iim.visualTest")
                        && source.getEntity() instanceof ServerPlayer player
                        && player.getGameProfile().getName().equals("IIMVisualDemo"))
                .then(Commands.literal("prepare").executes(context -> prepare(context.getSource().getPlayerOrException())))
                .then(Commands.literal("chest").executes(context -> chest(context.getSource().getPlayerOrException())))
                .then(Commands.literal("craft").executes(context -> craft(context.getSource().getPlayerOrException())))
                .then(Commands.literal("reload").executes(context -> reload(context.getSource().getPlayerOrException()))));
    }

    private static int prepare(ServerPlayer player) {
        var level = player.serverLevel();
        player.closeContainer();
        player.setGameMode(GameType.SURVIVAL);
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++)
            level.setBlock(new BlockPos(x, 63, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        level.setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 3);
        level.setBlock(TABLE, Blocks.CRAFTING_TABLE.defaultBlockState(), 3);
        player.teleportTo(0.5, 64, -2.5);
        player.setYRot(0); player.setXRot(8);
        level.setDayTime(6000);
        level.setWeatherParameters(0, 6000, false, false);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 16));
        player.getInventory().setItem(1, new ItemStack(Items.OAK_PLANKS, 64));
        player.getInventory().setItem(2, new ItemStack(Items.IRON_INGOT, 16));
        player.getInventory().setItem(3, new ItemStack(Items.STICK, 32));
        player.getInventory().setItem(4, new ItemStack(Items.DIAMOND, 12));
        player.awardRecipes(java.util.List.of(player.server.getRecipeManager()
                .byKey(ResourceLocation.parse("minecraft:oak_planks")).orElseThrow()));
        player.inventoryMenu.broadcastChanges();
        ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(CHEST);
        if (chest == null) throw new IllegalStateException("The real chest block entity was not created");
        chest.clearContent();
        chest.setItem(0, new ItemStack(Items.DIAMOND, 24));
        chest.setItem(1, new ItemStack(Items.IRON_INGOT, 16));
        chest.setItem(2, new ItemStack(Items.APPLE, 8));
        chest.setItem(3, new ItemStack(Items.REDSTONE, 64));
        chest.setItem(4, new ItemStack(Items.BLAZE_POWDER, 4));
        chest.setChanged();
        System.out.println("IIM_VISUAL_FIXTURE_READY: actual fresh-world chest, crafting table and controlled test inventory");
        return 1;
    }

    private static int chest(ServerPlayer player) {
        var block = player.serverLevel().getBlockEntity(CHEST);
        if (!(block instanceof ChestBlockEntity chest)) throw new IllegalStateException("Prepare the isolated visual world first");
        player.openMenu(chest);
        return 1;
    }

    private static int craft(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider((id, inventory, who) ->
                new CraftingMenu(id, inventory, ContainerLevelAccess.create(player.serverLevel(), TABLE)),
                Component.literal("IIM visual crafting table")));
        return 1;
    }

    private static int reload(ServerPlayer player) {
        if (reloadPending) throw new IllegalStateException("The isolated lifecycle reload is already pending");
        var server = player.server;
        long previousGeneration = ServerCatalog.generation(server);
        List<String> selectedPacks = List.copyOf(server.getPackRepository().getSelectedIds());
        reloadPending = true;
        System.out.println("IIM_VISUAL_SERVER_RELOAD_BEGIN: generation=" + previousGeneration + " packs=" + selectedPacks);
        // Use the actual server reload pipeline. Joining this future on the server thread would deadlock it.
        server.reloadResources(selectedPacks).whenComplete((unused, failure) -> server.execute(() -> {
            reloadPending = false;
            if (failure != null) {
                System.out.println("IIM_VISUAL_SERVER_RELOAD_FAIL: " + failure);
                failure.printStackTrace();
            } else {
                System.out.println("IIM_VISUAL_SERVER_RELOAD_COMPLETE: previousGeneration=" + previousGeneration
                    + " currentGeneration=" + ServerCatalog.generation(server)
                    + " recipes=" + server.getRecipeManager().getRecipes().size());
            }
        }));
        return 1;
    }
}
