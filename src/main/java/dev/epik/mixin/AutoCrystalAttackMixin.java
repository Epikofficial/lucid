// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import dev.epik.impl.modules.combat.AutoCrystal;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
public abstract class AutoCrystalAttackMixin {
    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void lucidReserveCrystalAttack(Player player, Entity target, CallbackInfo info) {
        if (!AutoCrystal.reserveCrystalAttack(target)) {
            info.cancel();
        }
    }
}
