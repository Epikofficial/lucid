// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import dev.epik.impl.modules.hud.Watermark;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class WatermarkTimeMixin {
    @Inject(method = "handleSetTime", at = @At("RETURN"))
    private void lucidRecordWatermarkTime(ClientboundSetTimePacket packet, CallbackInfo info) {
        Watermark.recordServerTime(Minecraft.getInstance().level, packet.gameTime());
    }
}
