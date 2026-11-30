package dev.anya.iim.client.mixin;

import dev.anya.iim.client.api.ScreenSpaces;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.DispenserScreen;
import net.minecraft.client.gui.screens.inventory.HopperScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * The four audited native renderers compute their background X from the window
 * width. Replace only that blit argument during a certified IIM placement; native
 * leftPos already drives their slots, labels, hover state and click coordinates.
 */
@Mixin({ContainerScreen.class, HopperScreen.class, ShulkerBoxScreen.class, DispenserScreen.class})
public abstract class NativeContainerBackgroundMixin {
    @ModifyArg(method = "renderBg", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIIIII)V"),
            index = 1, require = 1)
    private int iim$alignNativeBackground(int centeredX) {
        return ScreenSpaces.nativeBackgroundX((Screen) (Object) this, centeredX);
    }
}
