package tactcraft.mod.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tactcraft.mod.client.KeyGrabber;

/** Minecraft takes screenshots, changes to the full screen and more before it asks the open screen about a key. */
@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void tactcraft$keyForComputer(long window, int key, int scan, int action, int modifiers, CallbackInfo info) {
        Minecraft minecraft = Minecraft.getInstance();
        if (window == minecraft.getWindow().getWindow() && minecraft.screen instanceof KeyGrabber grabber
                && grabber.grabKey(key, scan, action, modifiers)) {
            info.cancel();
        }
    }
}
