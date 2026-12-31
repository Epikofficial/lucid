// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.epik.client.LucidClient;
import dev.epik.impl.modules.render.HandShaders;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.LevelRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class HandWorldMixin {
    @ModifyReturnValue(method = "extractEntity", at = @At("RETURN"))
    private EntityRenderState lucidSplitPlayer(EntityRenderState state, Entity entity, float partialTick) {
        HandShaders shaders = LucidClient.MODULE_MANAGER.getModule(HandShaders.class);
        if (shaders != null) {
            shaders.splitPlayer(entity, partialTick, state);
        }

        return state;
    }

    @Inject(method = "method_62214", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/rendertype/RenderTypes;waterMask()Lnet/minecraft/client/renderer/rendertype/RenderType;"))
    private void lucidShadePlayers(CallbackInfo info, @Local(argsOnly = true) LevelRenderState state) {
        HandShaders shaders = LucidClient.MODULE_MANAGER.getModule(HandShaders.class);
        if (shaders != null) {
            shaders.renderWorld(state.cameraRenderState);
        }
    }
}
