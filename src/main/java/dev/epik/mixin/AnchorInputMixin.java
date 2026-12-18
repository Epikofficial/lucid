package dev.epik.mixin;

import dev.epik.impl.modules.combat.AnchorMacro;
import dev.epik.impl.modules.combat.AutoCrystal;
import dev.epik.impl.modules.player.FastExp;
import dev.epik.client.LucidClient;
import dev.epik.impl.modules.mace.AutoMace;
import dev.epik.impl.modules.cart.AutoCart;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class AnchorInputMixin {
    @Shadow private int rightClickDelay;

    @Redirect(method = "handleKeybinds", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;releaseUsingItem(Lnet/minecraft/world/entity/player/Player;)V"))
    private void lucidHoldCartBow(net.minecraft.client.multiplayer.MultiPlayerGameMode gameMode,
                                 net.minecraft.world.entity.player.Player player) {
        if (!AutoCart.holdsBow()) {
            gameMode.releaseUsingItem(player);
        }
    }

    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void lucidCommitAnchor(CallbackInfo info) {
        Minecraft client = Minecraft.getInstance();
        FastExp fastExp = LucidClient.MODULE_MANAGER.getModule(FastExp.class);
        if (fastExp != null && fastExp.ready(client)
            && !AnchorMacro.hasInputAction() && !AutoCrystal.hasInputAction()) {
            rightClickDelay = 0;
        }

        if (!AutoCart.ownsInput()) {
            AnchorMacro.beforeInput();
            AutoCrystal.beforeInput();
            AutoMace.onHandleInputEarly();
        }
        AutoCart.beforeInput();
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void lucidSuppressItemUse(CallbackInfo info) {
        Minecraft client = Minecraft.getInstance();
        FastExp fastExp = LucidClient.MODULE_MANAGER.getModule(FastExp.class);
        if (fastExp != null && fastExp.active(client) && !fastExp.ready(client)) {
            info.cancel();
            return;
        }

        if (AnchorMacro.shouldSuppressItemUse() || AutoCrystal.shouldSuppressItemUse()
            || AutoMace.shouldSuppressItemUse() || AutoCart.ownsInput()) {
            info.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("RETURN"))
    private void lucidRecordFastExp(CallbackInfo info) {
        Minecraft client = Minecraft.getInstance();
        FastExp fastExp = LucidClient.MODULE_MANAGER.getModule(FastExp.class);
        if (fastExp != null && fastExp.ready(client)) {
            fastExp.used(client);
        }
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void lucidSuppressAttack(CallbackInfoReturnable<Boolean> info) {
        if (AnchorMacro.hasInputAction() || AutoCrystal.hasInputAction()
            || AutoMace.ownsCombatInput() || AutoCart.ownsInput()) {
            info.setReturnValue(false);
        }
    }
}
