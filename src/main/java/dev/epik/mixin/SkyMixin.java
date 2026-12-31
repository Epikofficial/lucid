// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import dev.epik.client.LucidClient;
import dev.epik.impl.modules.render.CustomSky;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.SkyRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class SkyMixin {
    @Inject(method = "method_62215", at = @At("HEAD"), cancellable = true)
    private static void lucidRenderSky(GpuBufferSlice fog, SkyRenderState state, SkyRenderer renderer, CallbackInfo info) {
        CustomSky sky = LucidClient.MODULE_MANAGER.getModule(CustomSky.class);
        if (sky != null && sky.isEnabled()) {
            sky.render();
            info.cancel();
        }
    }

    @Inject(method = "addCloudsPass", at = @At("HEAD"), cancellable = true)
    private void lucidHideClouds(CallbackInfo info) {
        CustomSky sky = LucidClient.MODULE_MANAGER.getModule(CustomSky.class);
        if (sky != null && sky.hidesClouds()) {
            info.cancel();
        }
    }
}
