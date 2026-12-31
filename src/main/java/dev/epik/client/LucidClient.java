// All Rights Reserved © Epik 2026
package dev.epik.client;

import dev.epik.impl.ModuleManager;
import dev.epik.impl.modules.combat.AutoTotem;
import dev.epik.impl.modules.combat.SafeAnchor;
import dev.epik.impl.modules.player.Sprint;
import dev.epik.gui.LucidScreen;
import dev.epik.util.rotation.RotationManager;
import dev.epik.util.input.NativeMouse;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.lwjgl.glfw.GLFW;

public final class LucidClient implements ClientModInitializer {
    public static final ModuleManager MODULE_MANAGER = new ModuleManager();
    private static final int GUI_KEY = GLFW.GLFW_KEY_RIGHT_SHIFT;

    private static boolean guiRequested;

    public static void onKeyPress(int key) {
        if (key == GUI_KEY) {
            guiRequested = true;
        }
    }

    @Override
    public void onInitializeClient() {
        MODULE_MANAGER.init();
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> NativeMouse.shutdown());
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            SafeAnchor.tick(client);
            RotationManager.tick(client);
            SafeAnchor.postRotationTick(client);
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            NativeMouse.tick(client);
            MODULE_MANAGER.pollMouse(client);
            Sprint sprint = MODULE_MANAGER.getModule(Sprint.class);
            if (sprint != null) {
                sprint.tick(client);
            }
            AutoTotem autoTotem = MODULE_MANAGER.getModule(AutoTotem.class);
            if (autoTotem != null) {
                autoTotem.tick(client);
            }

            if (guiRequested) {
                guiRequested = false;
                if (client.screen == null) {
                    client.setScreen(new LucidScreen(MODULE_MANAGER));
                }
            }
        });
    }
}
