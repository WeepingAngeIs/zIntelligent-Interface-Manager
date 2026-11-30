package dev.anya.iim.visualtest;

import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;

/**
 * An intentionally unknown custom subclass around an actual server-opened chest.
 * This is not an Anya Storage mock or a claim about any third-party screen.
 */
public final class UnknownFixtureScreen extends ContainerScreen {
    private int removedCalls;
    public UnknownFixtureScreen(ChestMenu menu, Inventory inventory) {
        super(menu, inventory, Component.literal("Unknown-screen fixture: real chest menu"));
    }
    @Override public void removed() { removedCalls++; super.removed(); }
    public int removedCalls() { return removedCalls; }
}
