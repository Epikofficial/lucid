// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import dev.epik.gui.LucidScreen;
import dev.epik.gui.hud.HudEditor;
import dev.epik.impl.modules.combat.AnchorMacro;
import dev.epik.impl.modules.combat.AutoTotem;
import dev.epik.impl.modules.combat.AutoCrystal;
import dev.epik.impl.modules.combat.SafeAnchor;
import dev.epik.impl.modules.hud.Watermark;
import dev.epik.client.LucidClient;
import dev.epik.impl.modules.mace.AutoMace;
import dev.epik.impl.modules.cart.AutoCart;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class ClientRenderMixin {
    @Inject(method = "runTick", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;updateDisplay(Lcom/mojang/blaze3d/TracyFrameCapture;)V"))
    private void lucidRenderGui(boolean tick, CallbackInfo info) {
        SafeAnchor.observeLegitAim(Minecraft.getInstance());
        if (!SafeAnchor.anyAnchorOwnsInput()) {
            if (!AutoCart.ownsInput()) {
                AnchorMacro.onFrame();
                AutoCrystal.onFrame();
                AutoMace.onFrame();
            }
            AutoCart.onFrame();
        }
        AutoTotem autoTotem = LucidClient.MODULE_MANAGER.getModule(AutoTotem.class);
        if (autoTotem != null) {
            autoTotem.frame(Minecraft.getInstance());
        }

        Minecraft client = Minecraft.getInstance();
        Watermark watermark = LucidClient.MODULE_MANAGER.getModule(Watermark.class);
        if (tick && watermark != null) {
            watermark.render(client);
        }

        HudEditor.render();

        if (client.screen instanceof LucidScreen screen) {
            screen.renderOverlay();
        }
    }
}
