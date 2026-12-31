// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import dev.epik.client.LucidClient;
import dev.epik.impl.modules.combat.SafeAnchor;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class ModuleKeybindMixin {
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void lucidHandleModuleKey(long window, int action, KeyEvent event, CallbackInfo info) {
        Minecraft client = Minecraft.getInstance();
        if (client.getWindow() == null || window != client.getWindow().handle()) {
            return;
        }

        SafeAnchor.onTriggerInput(event.key(), action);
        if (action == GLFW.GLFW_RELEASE) {
            LucidClient.MODULE_MANAGER.onKeyRelease(event.key());
        } else if (action == GLFW.GLFW_PRESS && client.screen == null && client.isWindowActive()) {
            LucidClient.onKeyPress(event.key());
            LucidClient.MODULE_MANAGER.onKeyPress(event.key());
        }
    }
}
