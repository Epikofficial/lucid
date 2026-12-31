// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import dev.epik.util.combat.ClientPredictionState;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class ClientLevelPredictionMixin implements ClientPredictionState {
    @Shadow @Final private BlockStatePredictionHandler blockStatePredictionHandler;
    @Unique private int lucid$acknowledged = -1;

    @Override
    public int lucid$currentSequence() {
        return blockStatePredictionHandler.currentSequence();
    }

    @Override
    public int lucid$acknowledgedSequence() {
        return lucid$acknowledged;
    }

    @Inject(method = "handleBlockChangedAck", at = @At("RETURN"))
    private void lucid$afterPredictionCorrection(int sequence, CallbackInfo ci) {

        lucid$acknowledged = Math.max(lucid$acknowledged, sequence);
    }
}
