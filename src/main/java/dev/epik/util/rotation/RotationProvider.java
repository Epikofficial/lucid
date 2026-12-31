// All Rights Reserved © Epik 2026
package dev.epik.util.rotation;

@FunctionalInterface
public interface RotationProvider {
    Rotation at(float partialTicks);
}
