package dev.epik.client;

import dev.epik.impl.ModuleManager;
import dev.epik.impl.modules.combat.AutoTotem;
import dev.epik.impl.modules.player.Sprint;
import dev.epik.gui.LucidScreen;
import dev.epik.util.rotation.RotationManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public final class LucidClient implements ClientModInitializer {
    public static final ModuleManager MODULE_MANAGER = new ModuleManager();

    @Override
    public void onInitializeClient() {
        MODULE_MANAGER.init();
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("lucid", "general"));
        KeyMapping openGui = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.lucid.open_gui", GLFW.GLFW_KEY_RIGHT_SHIFT, category)
        );
        ClientTickEvents.START_CLIENT_TICK.register(RotationManager::tick);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            MODULE_MANAGER.pollMouse(client);
            Sprint sprint = MODULE_MANAGER.getModule(Sprint.class);
            if (sprint != null) {
                sprint.tick(client);
            }
            AutoTotem autoTotem = MODULE_MANAGER.getModule(AutoTotem.class);
            if (autoTotem != null) {
                autoTotem.tick(client);
            }

            while (openGui.consumeClick()) {
                if (client.screen == null) {
                    client.setScreen(new LucidScreen(MODULE_MANAGER));
                }
            }
        });
    }
}
