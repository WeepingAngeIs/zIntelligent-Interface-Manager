package dev.anya.iim.client.mixin;

import dev.anya.iim.client.IimClient;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Claim only IIM-owned input before overlays that intercept outside ScreenEvent. */
@Mixin(value = KeyboardHandler.class, priority = 2000)
public abstract class IimKeyboardMixin {
    // Preserve vanilla global processing (including fullscreen/screenshot) before screen dispatch.
    @Inject(method = "keyPress(JIIII)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/Screen;wrapScreenError(Ljava/lang/Runnable;Ljava/lang/String;Ljava/lang/String;)V"),
            cancellable = true, require = 1)
    private void iim$ownedKey(long window, int key, int scan, int action, int modifiers, CallbackInfo ci) {
        if (IimClient.routeKeyboard(window, key, scan, action, modifiers)) ci.cancel();
    }

    @Inject(method = "charTyped(JII)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void iim$ownedCharacter(long window, int codePoint, int modifiers, CallbackInfo ci) {
        if (IimClient.routeCharacter(window, codePoint, modifiers)) ci.cancel();
    }
}
