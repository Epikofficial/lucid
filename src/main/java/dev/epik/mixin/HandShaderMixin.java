// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.epik.client.LucidClient;
import dev.epik.impl.modules.render.HandShaders;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
public abstract class HandShaderMixin {
    @WrapOperation(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V"))
    private void lucidShadeHand(ItemInHandRenderer renderer, float partialTick, PoseStack pose,
        SubmitNodeCollector collector, LocalPlayer player, int light, Operation<Void> original) {
        HandShaders shaders = LucidClient.MODULE_MANAGER.getModule(HandShaders.class);
        if (shaders == null || !shaders.isEnabled()) {
            original.call(renderer, partialTick, pose, collector, player, light);
            return;
        }

        shaders.beforeHand();
        original.call(renderer, partialTick, pose, collector, player, light);
        shaders.afterHand();
    }
}
