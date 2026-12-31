// All Rights Reserved © Epik 2026
package dev.epik.util.rotation;

import dev.epik.util.RotationUtil;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;

public final class RotationManager {
    private static Request activeRequest;
    private static Object rotationOwner;
    private static RotationTarget returnTarget;
    private static Rotation currentRotation;
    private static Rotation previousRotation;
    private static Rotation playerRotation;
    private static Rotation serverRotation = Rotation.ZERO;
    private static boolean serverRotationInitialized;
    private static Rotation actionRotation;
    private static RotationTarget actionTarget;
    private static LocalPlayer actionPlayer;
    private static Object actionLevel;
    private static int actionTick;
    private static Rotation tickStartRotation;
    private static LocalPlayer steppedPlayer;
    private static int steppedTick;
    private static LocalPlayer trackedPlayer;
    private static Object trackedWorld;

    public static synchronized boolean request(Object owner, RotationTarget target) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(target, "target");

        if (hasActionHold()) {
            return false;
        }

        if (activeRequest != null && activeRequest.owner != owner
            && activeRequest.target.priority().value() > target.priority().value()) {
            return false;
        }

        activeRequest = new Request(owner, target, target.ticksUntilReset());
        rotationOwner = owner;
        returnTarget = null;
        return true;
    }

    public static synchronized boolean request(Object owner, Rotation rotation) {
        return request(owner, RotationTarget.to(rotation).build());
    }

    public static synchronized boolean hasHeldAction() {
        return hasActionHold();
    }

    public static synchronized boolean requestAndResolve(Object owner, RotationTarget target) {
        if (!request(owner, target)) {
            return false;
        }
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        if (steppedPlayer != player || steppedTick != player.tickCount || tickStartRotation == null) {
            tickStartRotation = currentRotation != null ? currentRotation
                : serverRotationInitialized             ? serverRotation
                                                        : RotationUtils.playerRotation();
            steppedPlayer = player;
            steppedTick = player.tickCount;
        }
        currentRotation = step(tickStartRotation, target.rotation(), target);
        return true;
    }

    public static synchronized void clear(Object owner) {
        if (activeRequest != null && activeRequest.owner == owner) {
            beginReset(activeRequest.target);
        }
    }

    public static synchronized boolean isOwnedBy(Object owner) {
        return owner != null && rotationOwner == owner;
    }

    public static synchronized void cancel(Object owner) {
        if (rotationOwner != owner) {
            return;
        }
        clearActionHold();
        activeRequest = null;
        returnTarget = null;
        rotationOwner = null;
        currentRotation = previousRotation = tickStartRotation = null;
        steppedPlayer = null;
    }

    public static synchronized void reset() {
        SilentMovementCorrection.reset();
        trackedPlayer = null;
        trackedWorld = null;
        clearActionHold();
        tickStartRotation = null;
        steppedPlayer = null;
        activeRequest = null;
        rotationOwner = null;
        returnTarget = null;
        currentRotation = null;
        previousRotation = null;
        playerRotation = null;
        serverRotation = Rotation.ZERO;
        serverRotationInitialized = false;
    }

    public static synchronized void tick(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            reset();
            return;
        }
        if (trackedPlayer != player || trackedWorld != minecraft.level) {
            reset();
            trackedPlayer = player;
            trackedWorld = minecraft.level;
        }
        if (hasActionHold()) {
            return;
        }

        Rotation viewRotation = new Rotation(player.getYRot(), player.getXRot()).normalized();
        if (!serverRotationInitialized) {
            serverRotation = viewRotation;
            serverRotationInitialized = true;
        }
        Rotation continuousViewRotation = viewRotation.nearestTo(serverRotation);
        playerRotation = continuousViewRotation;

        boolean alreadyResolved =
            steppedPlayer == player && steppedTick == player.tickCount && tickStartRotation != null;
        previousRotation = alreadyResolved ? tickStartRotation : currentRotation;
        if (!alreadyResolved) {
            tickStartRotation = currentRotation == null ? serverRotation : currentRotation;
        }
        steppedPlayer = player;
        steppedTick = player.tickCount;

        if (activeRequest != null) {
            RotationTarget target = activeRequest.target;
            currentRotation = step(tickStartRotation, target.rotation(), target);

            activeRequest.ticksRemaining--;
            if (activeRequest.ticksRemaining <= 0) {
                beginReset(target);
            }
            return;
        }

        if (currentRotation != null && returnTarget != null) {
            currentRotation = step(tickStartRotation, continuousViewRotation, returnTarget);

            if (currentRotation.distanceTo(continuousViewRotation) <= returnTarget.resetThreshold()) {
                currentRotation = null;
                previousRotation = null;
                returnTarget = null;
                rotationOwner = null;
            }
        }
    }

    public static synchronized Optional<Rotation> packetRotation() {
        if (hasActionHold()) {
            return Optional.of(actionRotation);
        }
        if (currentRotation == null) {
            return Optional.empty();
        }

        RotationMode mode = mode();
        if (mode != RotationMode.SILENT && mode != RotationMode.CHANGE_LOOK) {
            return Optional.empty();
        }

        return Optional.of(
            serverRotationInitialized ? currentRotation.nearestTo(serverRotation) : currentRotation);
    }

    public static synchronized float packetYaw(float vanillaYaw) {
        Rotation rotation = packetRotation().orElse(new Rotation(vanillaYaw, 0f));
        return continuousYaw(rotation.yaw());
    }

    public static synchronized float continuousYaw(float yaw) {
        return serverRotationInitialized ? ContinuousYaw.nearest(yaw, serverRotation.yaw()) : yaw;
    }

    public static synchronized float packetPitch(float vanillaPitch) {
        return packetRotation().map(Rotation::pitch).orElse(Mth.clamp(vanillaPitch, -90f, 90f));
    }

    public static synchronized Rotation currentRotation() {
        return currentRotation;
    }

    public static synchronized Rotation previousRotation() {
        return previousRotation;
    }

    public static synchronized Rotation playerRotation() {
        return playerRotation;
    }

    public static synchronized Rotation serverRotation() {
        return serverRotation;
    }

    public static synchronized Rotation targetingRotation() {
        return currentRotation == null ? RotationUtils.playerRotation() : currentRotation;
    }

    public static synchronized RotationTarget activeTarget() {
        return activeRequest == null ? null : activeRequest.target;
    }

    public static synchronized boolean isRotating() {
        return currentRotation != null;
    }

    public static synchronized RotationMode mode() {
        if (hasActionHold()) {
            return actionTarget.mode();
        }
        if (activeRequest != null) {
            return activeRequest.target.mode();
        }
        return returnTarget == null ? RotationMode.SILENT : returnTarget.mode();
    }

    public static synchronized RotationMovementCorrection movementCorrection() {
        if (hasActionHold()) {
            return actionTarget.movementCorrection();
        }
        if (activeRequest != null) {
            return activeRequest.target.movementCorrection();
        }
        return returnTarget == null ? RotationMovementCorrection.OFF : returnTarget.movementCorrection();
    }

    public static synchronized float movementYaw(float playerYaw) {
        RotationMovementCorrection correction = movementCorrection();
        if (hasActionHold() && correction != RotationMovementCorrection.OFF) {
            return actionRotation.yaw();
        }
        return currentRotation != null && correction != RotationMovementCorrection.OFF ? currentRotation.yaw()
                                                                                       : playerYaw;
    }

    public static synchronized Input correctKeyboardInput(Input input) {
        LocalPlayer player = Minecraft.getInstance().player;
        RotationMovementCorrection correction = movementCorrection();
        if (player == null || player.isPassenger()
            || (correction != RotationMovementCorrection.STRICT
                && correction != RotationMovementCorrection.SILENT)) {
            SilentMovementCorrection.reset();
            return input;
        }
        float visualYaw = RotationUtil.getVisualYaw();
        if (correction == RotationMovementCorrection.SILENT) {
            return SilentMovementCorrection.correct(
                input, visualYaw, movementYaw(visualYaw), player.isSprinting());
        }
        SilentMovementCorrection.reset();
        return RotationUtils.correctKeyboardInput(input, visualYaw, movementYaw(visualYaw));
    }

    public static synchronized void handleMouseTurn(double cursorDeltaX, double cursorDeltaY) {
        if (hasActionHold()) {
            return;
        }
        RotationTarget target = activeRequest != null ? activeRequest.target : returnTarget;
        if (target == null || target.movementCorrection() != RotationMovementCorrection.CHANGE_LOOK) {
            return;
        }

        if (playerRotation != null) {
            playerRotation = RotationUtils.applyMouseTurnDelta(playerRotation, cursorDeltaX, cursorDeltaY);
        }

        if (currentRotation != null) {
            currentRotation = RotationUtils.applyMouseTurnDelta(currentRotation, cursorDeltaX, cursorDeltaY);
        }
    }

    public static synchronized void recordMovementPacket(float vanillaYaw, float vanillaPitch) {
        serverRotation = new Rotation(vanillaYaw, vanillaPitch).normalized();
        serverRotationInitialized = true;
        clearActionHold();
    }

    public static synchronized boolean holdForAction(
        Object owner, RotationTarget expectedTarget, Rotation expectedRotation) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null || activeRequest == null
            || activeRequest.owner != owner || activeRequest.target != expectedTarget
            || expectedRotation == null || !packetRotation().filter(expectedRotation::equals).isPresent()) {
            return false;
        }
        actionRotation = expectedRotation;
        actionTarget = expectedTarget;
        actionPlayer = client.player;
        actionLevel = client.level;
        actionTick = client.player.tickCount;
        return true;
    }

    public static synchronized Rotation previewForAction(
        Object owner, RotationTarget expectedTarget, RotationTarget replacement) {
        Minecraft client = Minecraft.getInstance();
        if (actionHoldActive(client) || client.player == null || steppedPlayer != client.player
            || steppedTick != client.player.tickCount || tickStartRotation == null || activeRequest == null
            || activeRequest.owner != owner || activeRequest.target != expectedTarget
            || replacement == null) {
            return null;
        }
        return step(tickStartRotation, replacement.rotation(), replacement);
    }

    public static synchronized boolean retargetForAction(
        Object owner, RotationTarget expectedTarget, RotationTarget replacement) {
        Rotation preview = previewForAction(owner, expectedTarget, replacement);
        if (preview == null) {
            return false;
        }
        if (!request(owner, replacement)) {
            return false;
        }
        currentRotation = preview;
        return true;
    }

    private static boolean hasActionHold() {
        if (actionRotation == null) {
            return false;
        }
        if (!actionHoldActive(Minecraft.getInstance())) {
            clearActionHold();
            return false;
        }
        return true;
    }

    private static boolean actionHoldActive(Minecraft client) {
        return actionRotation != null && actionPlayer != null && client.player == actionPlayer
            && client.level == actionLevel && actionPlayer.tickCount >= actionTick
            && actionPlayer.tickCount <= actionTick + 1;
    }

    private static void clearActionHold() {
        actionRotation = null;
        actionTarget = null;
        actionPlayer = null;
        actionLevel = null;
    }

    public static synchronized void applyChangeLookRotation(float partialTicks) {
        RotationTarget target = activeRequest != null ? activeRequest.target : returnTarget;
        if (target == null || currentRotation == null || playerRotation == null) {
            return;
        }
        if (target.mode() != RotationMode.CHANGE_LOOK
            && target.movementCorrection() != RotationMovementCorrection.CHANGE_LOOK) {
            return;
        }

        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }

        Rotation desired =
            target.lookRotation() != null ? target.lookRotation().at(partialTicks) : currentRotation;
        Rotation interpolated = target.instantLook()
            ? desired.nearestTo(playerRotation)
            : playerRotation.interpolate(desired, partialTicks, partialTicks);
        Rotation normalized = interpolated.normalized();
        float previousYaw = player.getYRot();
        player.xRotO = player.getXRot();
        player.yRotO = previousYaw;
        player.yBodyRot = previousYaw;
        player.yBodyRotO = previousYaw;
        player.setYRot(normalized.yaw());
        player.setXRot(normalized.pitch());
    }

    public static synchronized void acceptServerRotation(
        float yaw, float pitch, boolean relativeYaw, boolean relativePitch) {
        clearActionHold();
        float resolvedYaw = yaw + (relativeYaw ? serverRotation.yaw() : 0f);
        float resolvedPitch = pitch + (relativePitch ? serverRotation.pitch() : 0f);
        Rotation resolved = new Rotation(resolvedYaw, Mth.clamp(Mth.wrapDegrees(resolvedPitch), -90f, 90f));
        serverRotation = resolved.normalized();
        serverRotationInitialized = true;
    }

    private static Rotation step(Rotation from, Rotation to, RotationTarget target) {
        Rotation next = target.smoother().smooth(from, to.nearestTo(from)).normalized();
        return target.sensitivityFix() ? RotationUtils.snapToSensitivity(next, from) : next;
    }

    private static void beginReset(RotationTarget target) {
        activeRequest = null;
        returnTarget = target;
    }

    private static final class Request {
        private final Object owner;
        private final RotationTarget target;
        private int ticksRemaining;

        private Request(Object owner, RotationTarget target, int ticksRemaining) {
            this.owner = owner;
            this.target = target;
            this.ticksRemaining = ticksRemaining;
        }
    }

    private RotationManager() {}
}
