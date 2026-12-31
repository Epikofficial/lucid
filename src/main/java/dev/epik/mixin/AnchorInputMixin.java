// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import dev.epik.impl.modules.combat.AnchorAura;
import dev.epik.impl.modules.combat.AnchorMacro;
import dev.epik.impl.modules.combat.AutoCrystal;
import dev.epik.impl.modules.combat.CrystalAura;
import dev.epik.impl.modules.combat.SafeAnchor;
import dev.epik.impl.modules.player.FastExp;
import dev.epik.client.LucidClient;
import dev.epik.impl.modules.mace.AutoMace;
import dev.epik.impl.modules.cart.AutoCart;
import dev.epik.util.input.NativeMouse;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class AnchorInputMixin {
    @Shadow private int rightClickDelay;
    @Shadow public int missTime;

    @Invoker("startAttack")
    protected abstract boolean lucid$startAttack();

    @Inject(method = "setWindowActive", at = @At("HEAD"))
    private void lucidClearUnfocusedMouseInput(boolean active, CallbackInfo info) {
        if (!active) {
            SafeAnchor.onInputUnavailable();
            NativeMouse.onFocusLost();
        }
    }

    @Inject(method = "setScreen", at = @At("HEAD"))
    private void lucidClearScreenMouseInput(Screen screen, CallbackInfo info) {
        if (screen != null) {
            SafeAnchor.onInputUnavailable();
            NativeMouse.cancelInput();
        }
    }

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
        CrystalAura.refreshCrystals(client);
        if (SafeAnchor.anyAnchorOwnsInput()) {
            return;
        }

        if (!AutoCart.ownsInput()) {
            CrystalAura.beforeManualAttack(client, this::lucid$startAttack);
        }

        FastExp fastExp = LucidClient.MODULE_MANAGER.getModule(FastExp.class);
        if (fastExp != null && fastExp.ready(client)
            && !AnchorMacro.hasInputAction() && !AutoCrystal.hasInputAction()
            && !AnchorAura.ownsInput() && !CrystalAura.ownsInput()) {
            rightClickDelay = 0;
        }

        if (!AutoCart.ownsInput()) {
            if (!AnchorAura.ownsInput() && !CrystalAura.ownsInput()) {
                AnchorMacro.beforeInput();
                if (!AnchorMacro.hasInputAction() && !AutoMace.ownsCombatInput()
                    && SafeAnchor.placeLegitShield(client)) {
                    return;
                }

                AutoCrystal.beforeInput();
                AutoMace.onHandleInputEarly();
            }

            if (!CrystalAura.ownsInput()) {
                AnchorAura.beforeInput();
            }

            if (!AnchorAura.ownsInput()) {
                CrystalAura.beforeInput();
            }
        }

        if (!AnchorAura.ownsInput() && !CrystalAura.ownsInput()) {
            AutoCart.beforeInput();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void lucidSuppressItemUse(CallbackInfo info) {
        Minecraft client = Minecraft.getInstance();
        FastExp fastExp = LucidClient.MODULE_MANAGER.getModule(FastExp.class);
        if (SafeAnchor.anyAnchorOwnsInput() || SafeAnchor.suppressLegitUse(client)
            || AnchorAura.ownsInput() || CrystalAura.ownsInput()
            || AnchorMacro.shouldSuppressItemUse() || AutoCrystal.shouldSuppressItemUse()
            || AutoMace.shouldSuppressItemUse() || AutoCart.ownsInput()) {
            info.cancel();
            return;
        }

        if (fastExp != null && fastExp.active(client) && !fastExp.ready(client)) {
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

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void lucidSuppressMiningAfterLegitShield(boolean held, CallbackInfo info) {
        if (held && (SafeAnchor.legitActionThisTick(Minecraft.getInstance()) || AutoCrystal.hasInputAction())) {
            info.cancel();
        }
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void lucidSuppressAttack(CallbackInfoReturnable<Boolean> info) {
        if (SafeAnchor.legitActionThisTick(Minecraft.getInstance())) {
            info.setReturnValue(false);
            return;
        }

        if (CrystalAura.dispatchingManualAttack() || SafeAnchor.anyAnchorOwnsInput()) {
            return;
        }

        if (!AutoCart.ownsInput() && missTime <= 0 && CrystalAura.queueManualAttack(Minecraft.getInstance())) {
            info.setReturnValue(false);
            return;
        }

        if (AnchorAura.ownsInput() || CrystalAura.ownsInput()
            || AnchorMacro.hasInputAction() || AutoCrystal.hasInputAction()
            || AutoMace.ownsCombatInput() || AutoCart.ownsInput()) {
            info.setReturnValue(false);
        }
    }
}
