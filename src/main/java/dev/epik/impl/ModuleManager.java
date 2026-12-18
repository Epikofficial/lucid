package dev.epik.impl;

import dev.epik.impl.modules.combat.AnchorMacro;
import dev.epik.impl.modules.combat.AutoCrystal;
import dev.epik.impl.modules.combat.AutoTotem;
import dev.epik.impl.modules.player.FastExp;
import dev.epik.impl.modules.player.Sprint;
import dev.epik.impl.modules.cart.AutoCart;
import dev.epik.impl.modules.mace.AutoMace;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

public final class ModuleManager {
    private final List<Module> modules = new ArrayList<>();
    private final boolean[] mouseDown = new boolean[GLFW.GLFW_MOUSE_BUTTON_LAST + 1];
    private int heldCrystalBind;
    private boolean initialized;

    public void init() {
        if (initialized) {
            return;
        }

        register(new AnchorMacro());
        register(new AutoCrystal());
        register(new AutoTotem());
        register(new FastExp());
        register(new Sprint());
        register(new AutoMace());
        register(new AutoCart());
        initialized = true;
    }

    public void register(Module module) {
        Objects.requireNonNull(module, "module");

        boolean duplicateId = modules.stream()
            .anyMatch(existing -> existing.getId().equals(module.getId()));

        if (duplicateId) {
            throw new IllegalArgumentException("Duplicate module id: " + module.getId());
        }

        modules.add(module);
    }

    public void unregister(Module module) {
        if (!modules.contains(module)) {
            return;
        }

        module.disable();
        modules.remove(module);
    }

    public List<Module> getModules() {
        return List.copyOf(modules);
    }

    public List<Module> getModulesByCategory(Category category) {
        Objects.requireNonNull(category, "category");

        return modules.stream()
            .filter(module -> module.getCategory() == category)
            .toList();
    }

    public Module getModuleById(String id) {
        return modules.stream()
            .filter(module -> module.getId().equals(id))
            .findFirst()
            .orElse(null);
    }

    public Module getModuleByName(String name) {
        return modules.stream()
            .filter(module -> module.getName().equalsIgnoreCase(name))
            .findFirst()
            .orElse(null);
    }

    public <T extends Module> T getModule(Class<T> type) {
        Objects.requireNonNull(type, "type");

        return modules.stream()
            .filter(module -> module.getClass() == type)
            .map(type::cast)
            .findFirst()
            .orElse(null);
    }

    public void onKeyPress(int key) {
        if (key <= 0) {
            return;
        }

        toggleBoundModules(key);
    }

    public void onMousePress(int button) {
        if (button < 0 || button > Integer.MAX_VALUE - 2) {
            return;
        }

        toggleBoundModules(-button - 2);
    }

    public void onKeyRelease(int key) {
        releaseCrystalBind(key);
    }

    public void setBinding(Module module, int key) {
        if (!modules.contains(module)) {
            return;
        }

        if (module instanceof AutoCrystal) {
            releaseCrystalBind(heldCrystalBind);
        }

        module.setKeyBind(key);
    }

    public void pollMouse(Minecraft client) {
        if (client.getWindow() == null) {
            return;
        }

        if (heldCrystalBind != 0 && (!client.isWindowActive() || client.screen != null)) {
            releaseCrystalBind(heldCrystalBind);
        }

        for (int button = 0; button < mouseDown.length; button++) {
            boolean pressed = GLFW.glfwGetMouseButton(client.getWindow().handle(), button) == GLFW.GLFW_PRESS;
            boolean windowReady = client.screen == null && client.isWindowActive();

            if (pressed && !mouseDown[button] && windowReady) {
                onMousePress(button);
            }

            if (!pressed && mouseDown[button]) {
                releaseCrystalBind(-button - 2);
            }

            mouseDown[button] = pressed;
        }
    }

    private void toggleBoundModules(int keyBind) {
        for (Module module : List.copyOf(modules)) {
            if (module.getKeyBind() == keyBind) {
                if (module instanceof AutoCrystal) {
                    heldCrystalBind = keyBind;
                    module.enable();
                } else {
                    module.toggle();
                }
            }
        }
    }

    private void releaseCrystalBind(int keyBind) {
        if (keyBind == 0 || heldCrystalBind != keyBind) {
            return;
        }

        heldCrystalBind = 0;
        AutoCrystal crystal = getModule(AutoCrystal.class);
        if (crystal != null) {
            crystal.disable();
        }
    }
}
