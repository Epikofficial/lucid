// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import dev.epik.impl.modules.combat.SafeAnchor;
import dev.epik.impl.modules.mace.AutoMace;
import dev.epik.util.RotationUtil;
import dev.epik.util.rotation.RotationManager;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public abstract class MaceMovementMixin {
    @Shadow private double xLast;
    @Shadow private double yLast;
    @Shadow private double zLast;
    @Shadow private float yRotLast;
    @Shadow private float xRotLast;

    @Inject(method = "sendPosition", at = @At("HEAD"))
    private void lucidPrepareMaceRotation(CallbackInfo info) {
        if (!SafeAnchor.anyAnchorOwnsInput()) {
            AutoMace.onMovementPacket();
        }

        RotationUtil.applyToPlayer();
    }

    @Inject(method = "aiStep", at = @At("HEAD"))
    private void lucidStartMaceMovement(CallbackInfo info) {
        RotationUtil.applyMoveFix();
    }

    @Inject(method = "aiStep", at = @At("RETURN"))
    private void lucidEndMaceMovement(CallbackInfo info) {
        RotationUtil.restoreMoveFix();
    }

    @Inject(method = "sendPosition", at = @At("RETURN"))
    private void lucidRecordMaceRotation(CallbackInfo info) {
        RotationUtil.restorePlayer();
        RotationManager.recordMovementPacket(yRotLast, xRotLast);
        AutoMace.recordMovementPacket((LocalPlayer) (Object) this, xLast, yLast, zLast, yRotLast, xRotLast);
    }
}
