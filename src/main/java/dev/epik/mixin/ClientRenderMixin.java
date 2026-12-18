package dev.epik.mixin;

import dev.epik.gui.LucidScreen;
import dev.epik.impl.modules.combat.AnchorMacro;
import dev.epik.impl.modules.combat.AutoTotem;
import dev.epik.impl.modules.combat.AutoCrystal;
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
        if (!AutoCart.ownsInput()) {
            AnchorMacro.onFrame();
            AutoCrystal.onFrame();
            AutoMace.onFrame();
        }
        AutoCart.onFrame();
        AutoTotem autoTotem = LucidClient.MODULE_MANAGER.getModule(AutoTotem.class);
        if (autoTotem != null) {
            autoTotem.frame(Minecraft.getInstance());
        }

        if (Minecraft.getInstance().screen instanceof LucidScreen screen) {
            screen.renderOverlay();
        }
    }
}
