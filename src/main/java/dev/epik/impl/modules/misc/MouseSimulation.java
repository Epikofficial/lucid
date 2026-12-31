// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.misc;

import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.util.input.NativeMouse;

public final class MouseSimulation extends Module {
    public MouseSimulation() {
        super("mouse_simulation", "Mouse Simulation", "Use native mouse input for module attacks and item use", Category.MISC);
    }

    @Override
    protected void onEnable() {
        NativeMouse.open();
    }

    @Override
    protected void onDisable() {
        NativeMouse.close();
    }
}
