// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import dev.epik.impl.modules.combat.AnchorAura;
import dev.epik.impl.modules.combat.AnchorMacro;
import dev.epik.impl.modules.combat.AutoCrystal;
import dev.epik.impl.modules.combat.CrystalAura;
import dev.epik.impl.modules.cart.AutoCart;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public abstract class AnchorConnectionMixin {
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"))
    private void lucidObserveAction(Packet<?> packet, CallbackInfo info) {
        AnchorMacro.onOutgoingPacket(packet);
        AutoCrystal.onOutgoingPacket(packet);
        AutoCart.onOutgoingPacket(packet);
        CrystalAura.observeOutgoing(packet);
        AnchorAura.observeOutgoing(packet);
    }
}
