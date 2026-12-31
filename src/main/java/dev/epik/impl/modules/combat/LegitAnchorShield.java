// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.combat;

import dev.epik.impl.Module;
import dev.epik.setting.DragSetting;
import dev.epik.util.combat.AnchorTargets;
import dev.epik.util.input.NativeMouse;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;

final class LegitAnchorShield {
    private final DragSetting delay;

    private LocalPlayer player;
    private ClientLevel level;
    private BlockPos anchor;
    private BlockPos aimedBlock;
    private BlockPos shieldSupport;
    private BlockPos shield;
    private long aimedSince;
    private long placementDelay;
    private boolean attempted;
    private boolean shieldPlaced;
    private int lastActionTick = Integer.MIN_VALUE;

    LegitAnchorShield(DragSetting delay) {
        this.delay = delay;
    }

    void track(Minecraft client, BlockPos position) {
        clear();
        player = client.player;
        level = client.level;
        anchor = position;
    }

    void observeAim(Minecraft client) {
        if (anchor == null) {
            return;
        }

        if (client.player != player || client.level != level
            || !level.getBlockState(anchor).is(Blocks.RESPAWN_ANCHOR)) {
            clear();
            return;
        }

        if (shieldPlaced) {
            if (!holdingRightMouse(client) || !(client.hitResult instanceof BlockHitResult hit)
                || !isShieldTarget(hit.getBlockPos())) {
                endHold();
            }
            return;
        }

        BlockHitResult hit = floorHit(client);
        if (hit == null) {
            resetAim();
            return;
        }

        BlockPos block = hit.getBlockPos();
        if (!block.equals(aimedBlock)) {
            aimedBlock = block.immutable();
            aimedSince = System.nanoTime();
            placementDelay = (long) (delay.getRandomValue() * 1_000_000);
            attempted = false;
        }
    }

    boolean placeIfReady(Minecraft client, Module owner) {
        observeAim(client);
        if (shieldPlaced || aimedBlock == null || attempted || actionThisTick(client)
            || System.nanoTime() - aimedSince < placementDelay) {
            return false;
        }

        BlockHitResult hit = floorHit(client);
        if (hit == null || !aimedBlock.equals(hit.getBlockPos())) {
            return false;
        }

        int slot = glowstoneSlot(client);
        if (slot < 0) {
            return false;
        }

        var inventory = player.getInventory();
        BlockPlaceContext placement = new BlockPlaceContext(
            player, InteractionHand.MAIN_HAND, inventory.getItem(slot), hit
        );
        BlockPos position = placement.getClickedPos().immutable();
        if (position.equals(anchor) || !placement.canPlace()
            || level.getBlockState(position).is(Blocks.GLOWSTONE)) {
            attempted = true;
            return false;
        }

        attempted = true;
        lastActionTick = player.tickCount;
        inventory.setSelectedSlot(slot);

        var result = client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        if (result.consumesAction() && level.getBlockState(position).is(Blocks.GLOWSTONE)) {
            shieldPlaced = true;
            shieldSupport = hit.getBlockPos().immutable();
            shield = position;
            player.swing(InteractionHand.MAIN_HAND);
            NativeMouse.mirrorUseClick(client, owner);
        }

        return true;
    }

    boolean suppressVanillaUse(Minecraft client) {
        if (actionThisTick(client)) {
            return true;
        }

        if (anchor == null || client.player != player || client.level != level
            || !holdingRightMouse(client) || !(client.hitResult instanceof BlockHitResult hit)
            || hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }

        BlockPos block = hit.getBlockPos();
        if (shieldPlaced) {
            return isShieldTarget(block);
        }

        return !attempted && block.equals(aimedBlock) && floorHit(client) != null
            && glowstoneSlot(client) >= 0;
    }

    boolean actionThisTick(Minecraft client) {
        return player != null && client.player == player && client.level == level
            && player.tickCount == lastActionTick;
    }

    void endHold() {
        shieldSupport = null;
        shield = null;
        resetAim();
    }

    private void resetAim() {
        aimedBlock = null;
        aimedSince = 0;
        placementDelay = 0;
        attempted = false;
    }

    void clear() {
        player = null;
        level = null;
        anchor = null;
        shieldPlaced = false;
        lastActionTick = Integer.MIN_VALUE;
        endHold();
    }

    private boolean isShieldTarget(BlockPos block) {
        return block.equals(shieldSupport) || block.equals(shield);
    }

    private BlockHitResult floorHit(Minecraft client) {
        if (!holdingRightMouse(client) || client.gameMode == null || player.isUsingItem()
            || player.isSpectator() || !player.isAlive() || client.gameMode.isDestroying()
            || !(client.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
            || hit.getDirection() != Direction.UP || hit.getBlockPos().equals(anchor)) {
            return null;
        }

        double reach = player.blockInteractionRange();
        var state = level.getBlockState(hit.getBlockPos());
        if (player.getEyePosition().distanceToSqr(hit.getLocation()) > reach * reach
            || AnchorTargets.isUsable(state)) {
            return null;
        }

        return hit;
    }

    private boolean holdingRightMouse(Minecraft client) {
        return client.getWindow() != null && client.screen == null && client.getOverlay() == null
            && client.isWindowActive() && !client.isPaused()
            && NativeMouse.physicalButtonDown(client, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
    }

    private int glowstoneSlot(Minecraft client) {
        var inventory = client.player.getInventory();
        int selected = inventory.getSelectedSlot();
        if (inventory.getItem(selected).is(Items.GLOWSTONE)) {
            return selected;
        }

        for (int slot = 0; slot < 9; slot++) {
            if (inventory.getItem(slot).is(Items.GLOWSTONE)) {
                return slot;
            }
        }

        return -1;
    }
}
