// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import dev.epik.impl.modules.combat.AnchorAura;
import dev.epik.impl.modules.combat.CrystalAura;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class CrystalAuraNetworkMixin {
    @Inject(method = "handleBlockChangedAck", at = @At("RETURN"))
    private void lucid$placementAcknowledged(
            ClientboundBlockChangedAckPacket packet, CallbackInfo info) {
        CrystalAura.acknowledgePlacement(packet.sequence());
        AnchorAura.acknowledgePlacement(packet.sequence());
    }

    @Inject(method = "handleRemoveEntities", at = @At("RETURN"))
    private void lucid$crystalsRemoved(ClientboundRemoveEntitiesPacket packet, CallbackInfo info) {
        for (int id : packet.getEntityIds()) {
            CrystalAura.forgetAttackedCrystal(id);
        }
    }

    @Inject(method = "handleAddEntity", at = @At("RETURN"))
    private void lucid$crystalSpawned(ClientboundAddEntityPacket packet, CallbackInfo info) {
        CrystalAura.forgetAttackedCrystal(packet.getId());
    }
}
