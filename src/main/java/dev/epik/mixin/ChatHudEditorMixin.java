// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import dev.epik.gui.hud.HudEditor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
public abstract class ChatHudEditorMixin {
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void lucidDragHud(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> info) {
        if (HudEditor.click(event.x(), event.y(), event.button())) {
            info.setReturnValue(true);
        }
    }
}
