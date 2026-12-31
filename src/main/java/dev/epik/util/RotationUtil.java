// All Rights Reserved © Epik 2026
package dev.epik.util;

import dev.epik.util.rotation.*;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

public final class RotationUtil {
    private static final Object LEGACY_OWNER = new Object();
    private static RotationTarget legacyTarget;
    private static long revision, heldRevision = -1;
    private static boolean applied, movementApplied, packetApplied, override, full, consistent;
    private static float savedYaw, savedPitch, movementYaw, movementPitch, packetYaw, packetPitch;
    private static float overrideYaw, fullYaw, fullPitch;
    private static Rotation visualTarget;
    private static int visualTicks;
    private static Minecraft client() {
        return Minecraft.getInstance();
    }
    public static void resetAll() {
        restorePlayer();
        restoreMoveFix();
        restorePacketOverride();
        RotationManager.reset();
        legacyTarget = null;
        heldRevision = -1;
        override = full = consistent = false;
        visualTarget = null;
        visualTicks = 0;
        revision++;
    }
    public static void resetRotation() {
        RotationManager.clear(LEGACY_OWNER);
        legacyTarget = null;
        consistent = false;
        revision++;
    }
    public static void startSmoothReturn() {
        resetRotation();
    }
    public static long getRotationRevision() {
        return revision;
    }
    public static boolean ownsRotation(long value) {
        return value == revision && legacyTarget != null && RotationManager.isOwnedBy(LEGACY_OWNER)
            && RotationManager.activeTarget() == legacyTarget;
    }
    public static boolean hasPendingActionRotation(long value) {
        return value == heldRevision && RotationManager.hasHeldAction();
    }
    public static boolean holdRotationForAction(long value) {
        Rotation current = RotationManager.packetRotation().orElse(null);
        if (value != revision || legacyTarget == null || current == null) {
            return false;
        }
        if (!RotationManager.holdForAction(LEGACY_OWNER, legacyTarget, current)) {
            return false;
        }
        heldRevision = value;
        return true;
    }
    public static boolean isSmoothReturning() {
        return RotationManager.isRotating() && RotationManager.activeTarget() == null;
    }
    public static boolean isSmoothReturnFinishing() {
        return false;
    }
    public static boolean isRotationActive() {
        return RotationManager.isRotating() || RotationManager.hasHeldAction();
    }
    public static float getServerYaw() {
        return RotationManager.packetYaw(getVisualYaw());
    }
    public static float getServerPitch() {
        return RotationManager.packetPitch(getVisualPitch());
    }
    public static float getVisualYaw() {
        if (movementApplied) {
            return movementYaw;
        }
        if (packetApplied) {
            return packetYaw;
        }
        if (applied) {
            return savedYaw;
        }
        return client().player == null ? 0 : client().player.getYRot();
    }
    public static float getVisualPitch() {
        if (movementApplied && full) {
            return movementPitch;
        }
        if (packetApplied) {
            return packetPitch;
        }
        if (applied) {
            return savedPitch;
        }
        return client().player == null ? 0 : client().player.getXRot();
    }
    public static void setSilentRotation(float yaw, float pitch) {
        setSilentRotation(yaw, pitch, 90, 45);
    }
    public static void setSilentRotation(float yaw, float pitch, float yawSpeed, float pitchSpeed) {
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || !Float.isFinite(yawSpeed)
            || !Float.isFinite(pitchSpeed) || client().player == null) {
            return;
        }
        float smoothYawSpeed = Mth.clamp(yawSpeed, 1, 90);
        float smoothPitchSpeed = Mth.clamp(pitchSpeed, 1, 45);
        RotationTarget target = RotationTarget.to(new Rotation(yaw, pitch))
                                    .smoother(RotationSmoother.eased(smoothYawSpeed, smoothPitchSpeed, 0.8f))
                                    .movementCorrection(RotationMovementCorrection.STRICT)
                                    .ticksUntilReset(2)
                                    .build();
        if (RotationManager.requestAndResolve(LEGACY_OWNER, target)) {
            legacyTarget = target;
            revision++;
            consistent = false;
        }
    }
    public static void sendSilentLook(float yaw, float pitch) {
        setSilentRotation(yaw, pitch, 90, 45);
    }
    public static void tickSmoothReturn() {}
    public static void applyToPlayer() {
        var player = client().player;
        Rotation rotation = RotationManager.packetRotation().orElse(null);
        if (player == null || rotation == null) {
            return;
        }
        savedYaw = player.getYRot();
        savedPitch = player.getXRot();
        applied = true;
        player.setYRot(rotation.yaw());
        player.setXRot(rotation.pitch());
    }
    public static void restorePlayer() {
        if (applied && client().player != null) {
            client().player.setYRot(savedYaw);
            client().player.setXRot(savedPitch);
        }
        applied = false;
    }
    public static void applyPacketOverride(float yaw, float pitch) {
        var player = client().player;
        if (player == null) {
            return;
        }
        if (!packetApplied) {
            packetYaw = player.getYRot();
            packetPitch = player.getXRot();
            packetApplied = true;
        }
        player.setYRot(yaw);
        player.setXRot(pitch);
    }
    public static void restorePacketOverride() {
        if (packetApplied && client().player != null) {
            client().player.setYRot(packetYaw);
            client().player.setXRot(packetPitch);
        }
        packetApplied = false;
    }
    public static void restoreServerRotation() {
        restorePlayer();
        resetRotation();
    }
    public static void ensureYawContinuity() {
        var player = client().player;
        if (player == null) {
            return;
        }
        player.setYRot(RotationManager.continuousYaw(player.getYRot()));
    }
    public static float[] preparePreMovementRotation(float yaw, float pitch) {
        Rotation rotation =
            RotationUtils.snapToSensitivity(new Rotation(yaw, pitch), RotationManager.serverRotation());
        return new float[] {rotation.yaw(), rotation.pitch()};
    }
    public static void quantizeToSensitivityLattice() {
        var player = client().player;
        if (player == null) {
            return;
        }
        Rotation planned = RotationManager.packetRotation().orElse(null);
        if (planned != null && Math.abs(Mth.wrapDegrees(player.getYRot() - planned.yaw())) < .001f
            && Math.abs(player.getXRot() - planned.pitch()) < .001f) {
            return;
        }
        float[] quantized = preparePreMovementRotation(player.getYRot(), player.getXRot());
        player.setYRot(quantized[0]);
        player.setXRot(quantized[1]);
    }
    public static void requestMovementConsistency() {
        consistent = true;
    }
    public static void prepareConsistentMovement() {}
    public static Input correctConsistentMovement(Input original, Vec2 raw) {
        return consistent && isRotationActive() && !override && !full
            ? RotationManager.correctKeyboardInput(original)
            : null;
    }
    public static void applyMoveFixOverride(float yaw) {
        override = true;
        overrideYaw = yaw;
    }
    public static void clearMoveFixOverride() {
        override = false;
    }
    public static boolean isMoveFixOverrideActive() {
        return override;
    }
    public static void applyMoveFixFull(float yaw, float pitch) {
        full = true;
        fullYaw = yaw;
        fullPitch = pitch;
    }
    public static void clearMoveFixFull() {
        full = false;
    }
    public static boolean isMoveFixFullActive() {
        return full;
    }
    public static void applyMoveFix() {
        var player = client().player;
        if (player == null) {
            return;
        }
        if (!override && !full) {
            if (!isRotationActive()) {
                return;
            }
            RotationMovementCorrection correction = RotationManager.movementCorrection();
            if (correction != RotationMovementCorrection.STRICT
                && correction != RotationMovementCorrection.SILENT) {
                return;
            }
        }
        movementYaw = player.getYRot();
        movementPitch = player.getXRot();
        movementApplied = true;
        player.setYRot(full ? fullYaw : override ? overrideYaw : getServerYaw());
        if (full) {
            player.setXRot(fullPitch);
        }
    }
    public static void restoreMoveFix() {
        if (movementApplied && client().player != null) {
            client().player.setYRot(movementYaw);
            client().player.setXRot(movementPitch);
        }
        movementApplied = false;
    }

    public static void updateHandRotation() {
        var player = client().player;
        if (!movementApplied || player == null) {
            return;
        }

        player.xBob = player.xBobO + (movementPitch - player.xBobO) * 0.5f;
        player.yBob = player.yBobO + (movementYaw - player.yBobO) * 0.5f;
    }

    public static void updateBodyRotation() {
        var player = client().player;
        if (player == null || !isRotationActive()) {
            return;
        }

        player.yBodyRot = Mth.rotLerp(0.5f, player.yBodyRotO, getServerYaw());
    }
    public static void setVisualTarget(Vec3 target) {
        visualTarget = RotationUtils.to(target);
        visualTicks = 4;
    }
    public static void tickVisualRotation() {
        if (visualTicks > 0 && --visualTicks == 0) {
            visualTarget = null;
        }
    }
    public static boolean isVisualActive() {
        return visualTarget != null;
    }
    public static float getRenderYaw() {
        return visualTarget == null ? getVisualYaw() : visualTarget.yaw();
    }
    public static float getRenderPitch() {
        return visualTarget == null ? getVisualPitch() : visualTarget.pitch();
    }
    public static float[] getRotationsToPos(Vec3 target) {
        Rotation r = RotationUtils.to(target);
        return new float[] {r.yaw(), r.pitch()};
    }
    public static float[] getRotationsToBlock(double x, double y, double z) {
        return getRotationsToPos(new Vec3(x + .5, y + .5, z + .5));
    }
    private RotationUtil() {}
}
