// All Rights Reserved © Epik 2026
package dev.epik.util.rotation;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;

public final class SilentMovementCorrection {
    private static final double STEP = Math.PI / 4;
    private static double lateralError;
    private static double lastAngle = Double.NaN;

    private SilentMovementCorrection() {}

    public static void reset() {
        lateralError = 0;
        lastAngle = Double.NaN;
    }

    public static Input correct(Input input, float cameraYaw, float movementYaw, boolean sprinting) {
        if (!Float.isFinite(cameraYaw) || !Float.isFinite(movementYaw)) {
            reset();
            return input;
        }
        int forward = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
        int sideways = (input.left() ? 1 : 0) - (input.right() ? 1 : 0);
        if (forward == 0 && sideways == 0) {
            reset();
            return input;
        }
        double angle =
            Math.atan2(sideways, forward) - Math.toRadians(Mth.wrapDegrees(cameraYaw - movementYaw));
        if (!Double.isNaN(lastAngle)
            && Math.abs(Math.atan2(Math.sin(angle - lastAngle), Math.cos(angle - lastAngle))) > STEP) {
            lateralError = 0;
        }
        lastAngle = angle;
        int low = (int) Math.floor(angle / STEP);
        double lowError = lateral(low, angle, sprinting, input.sprint());
        double highError = lateral(low + 1, angle, sprinting, input.sprint());
        boolean chooseLow = Math.abs(lateralError + lowError) <= Math.abs(lateralError + highError);
        int chosen = chooseLow ? low : low + 1;
        lateralError = Mth.clamp(lateralError + (chooseLow ? lowError : highError), -1.5, 1.5);
        int correctedForward = (int) Math.round(Math.cos(chosen * STEP));
        int correctedSideways = (int) Math.round(Math.sin(chosen * STEP));
        return new Input(correctedForward > 0, correctedForward < 0, correctedSideways > 0,
            correctedSideways < 0, input.jump(), input.shift(), input.sprint() && correctedForward > 0);
    }

    private static double lateral(int index, double angle, boolean sprinting, boolean sprintKey) {
        double direction = index * STEP;
        boolean forward = Math.round(Math.cos(direction)) > 0;
        return (forward && (sprinting || sprintKey) ? 1.3 : 1) * Math.sin(direction - angle);
    }
}
