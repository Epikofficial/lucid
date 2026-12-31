// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import dev.epik.util.rotation.RotationManager;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public abstract class MaceInputMixin extends ClientInput {
    @Inject(method = "tick", at = @At("RETURN"))
    private void lucidCorrectMaceMovement(CallbackInfo info) {
        Input corrected = RotationManager.correctKeyboardInput(keyPresses);
        if (corrected == keyPresses) {
            return;
        }

        keyPresses = corrected;
        float forward = (corrected.forward() ? 1 : 0) - (corrected.backward() ? 1 : 0);
        float sideways = (corrected.left() ? 1 : 0) - (corrected.right() ? 1 : 0);
        moveVector = new Vec2(sideways, forward).normalized();
    }
}
