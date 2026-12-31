// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.epik.util.input.NativeMouse;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(GameRenderer.class)
public abstract class MouseOverlayMixin {
    @WrapMethod(method = "render")
    private void lucidShowMirroredMouseButtons(DeltaTracker delta, boolean tick, Operation<Void> original) {
        Minecraft client = Minecraft.getInstance();
        boolean showAttack = NativeMouse.showSimulatedPress(client, true);
        boolean showUse = NativeMouse.showSimulatedPress(client, false);
        if (!showAttack && !showUse) {
            original.call(delta, tick);
            return;
        }

        var attack = client.options.keyAttack;
        var use = client.options.keyUse;
        boolean attackDown = attack.isDown();
        boolean useDown = use.isDown();
        try {
            if (showAttack) {
                attack.setDown(true);
            }
            if (showUse) {
                use.setDown(true);
            }
            original.call(delta, tick);
        } finally {
            if (showAttack) {
                attack.setDown(attackDown);
            }
            if (showUse) {
                use.setDown(useDown);
            }
        }
    }
}
