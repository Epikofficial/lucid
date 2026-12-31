// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.epik.util.input.NativeMouse;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MouseHandler.class, priority = 500)
public abstract class MousePressNotificationMixin {
    @WrapMethod(method = "onButton")
    private void lucidFilterReportedPress(
        long window, MouseButtonInfo button, int action, Operation<Void> original
    ) {
        if (!NativeMouse.notifyingPress() && action == GLFW.GLFW_PRESS
            && NativeMouse.consumeReportedPress(Minecraft.getInstance(), window, button.button())) {
            return;
        }

        original.call(window, button, action);
    }

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true, order = 1100)
    private void lucidStopReportedPressBeforeGameplay(
        long window, MouseButtonInfo button, int action, CallbackInfo info
    ) {
        if (NativeMouse.notifyingPress()) {
            info.cancel();
        }
    }
}
