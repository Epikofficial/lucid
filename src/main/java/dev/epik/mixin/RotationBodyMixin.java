// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import dev.epik.util.RotationUtil;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public abstract class RotationBodyMixin {
    @Inject(method = "tick", at = @At("RETURN"))
    private void lucidUpdateBodyRotation(CallbackInfo info) {
        RotationUtil.updateBodyRotation();
    }
}
