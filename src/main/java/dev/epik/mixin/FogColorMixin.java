// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.epik.client.LucidClient;
import dev.epik.impl.modules.render.CustomSky;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FogRenderer.class)
public abstract class FogColorMixin {
    @ModifyReturnValue(method = "computeFogColor", at = @At("RETURN"))
    private Vector4f lucidTintFog(Vector4f original, Camera camera, float partialTick, ClientLevel level,
        int renderDistance, float darken) {
        CustomSky sky = LucidClient.MODULE_MANAGER.getModule(CustomSky.class);
        return sky == null ? original : sky.tintFog(original, camera);
    }
}
