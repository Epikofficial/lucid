// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.epik.impl.modules.combat.SafeAnchor;
import dev.epik.util.input.NativeMouse;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class NativeMouseMixin {
    @Unique
    private boolean lucidNativeAction;

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void lucidReadNativeAction(long window, MouseButtonInfo button, int action, CallbackInfo info) {
        if (NativeMouse.notifyingPress()) {
            return;
        }

        Minecraft client = Minecraft.getInstance();
        lucidNativeAction = NativeMouse.onButton(client, window, button.button(), action == GLFW.GLFW_PRESS);
        if (!lucidNativeAction && window == client.getWindow().handle()) {
            SafeAnchor.onTriggerInput(-button.button() - 2, action);
            if (button.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && action == GLFW.GLFW_RELEASE) {
                SafeAnchor.onRightMouseRelease();
            }
        }

        if (lucidNativeAction && (client.screen != null || !client.isWindowActive())) {
            info.cancel();
        }
    }

    @Redirect(method = "onButton", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/KeyMapping;set(Lcom/mojang/blaze3d/platform/InputConstants$Key;Z)V"))
    private void lucidSetPhysicalBinding(InputConstants.Key key, boolean down) {
        if (!lucidNativeAction) {
            KeyMapping.set(key, down);
        }
    }

    @Redirect(method = "onButton", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/KeyMapping;click(Lcom/mojang/blaze3d/platform/InputConstants$Key;)V"))
    private void lucidQueuePhysicalBinding(InputConstants.Key key) {
        if (!lucidNativeAction) {
            KeyMapping.click(key);
        }
    }
}
