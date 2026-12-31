// All Rights Reserved © Epik 2026
package dev.epik.render;

public final class ShaderClock {
    private double time;
    private long last;

    public float advance(double speed) {
        long now = System.nanoTime();
        if (last != 0) {
            time += Math.min(0.25, (now - last) * 1e-9) * speed;
        }

        last = now;
        return (float) time;
    }

    public void pause() {
        last = 0;
    }
}
