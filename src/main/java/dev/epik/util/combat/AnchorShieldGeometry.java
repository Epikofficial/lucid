// All Rights Reserved © Epik 2026
package dev.epik.util.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class AnchorShieldGeometry {
    public record Offset(int x, int z) {}

    public static List<Offset> candidates(double playerX, double playerZ, boolean diagonals) {
        if (!Double.isFinite(playerX) || !Double.isFinite(playerZ)) {
            return List.of();
        }
        double distance = Math.hypot(playerX, playerZ);
        if (distance < 1e-6) {
            return List.of();
        }
        List<Offset> offsets = new ArrayList<>();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                if ((x == 0 && z == 0) || (!diagonals && x != 0 && z != 0)) {
                    continue;
                }
                double dot = x * playerX + z * playerZ;

                if (dot / (distance * Math.hypot(x, z)) < Math.cos(Math.toRadians(67.5))
                        || 2 * dot < x * x + z * z) {
                    continue;
                }
                offsets.add(new Offset(x, z));
            }
        }
        offsets.sort(
                Comparator.comparingDouble(
                                (Offset o) ->
                                        -(o.x * playerX + o.z * playerZ) / Math.hypot(o.x, o.z))
                        .thenComparingInt(o -> o.x * o.x + o.z * o.z));
        return List.copyOf(offsets);
    }

    private AnchorShieldGeometry() {}
}
