package dev.epik.util.rotation;

public final class ContinuousYaw {
    private ContinuousYaw() {}

    public static float nearest(float yaw, float reference) {
        float delta = (yaw - reference) % 360f;
        if (delta >= 180f) {
            delta -= 360f;
        }
        if (delta < -180f) {
            delta += 360f;
        }
        return reference + delta;
    }
}
