// All Rights Reserved © Epik 2026
package dev.epik.impl;

import dev.epik.impl.modules.cart.AutoCart;
import dev.epik.impl.modules.combat.AnchorAura;
import dev.epik.impl.modules.combat.AnchorMacro;
import dev.epik.impl.modules.combat.AutoCrystal;
import dev.epik.impl.modules.combat.AutoTotem;
import dev.epik.impl.modules.combat.CrystalAura;
import dev.epik.impl.modules.combat.SafeAnchor;
import dev.epik.impl.modules.hud.Watermark;
import dev.epik.impl.modules.mace.AutoMace;
import dev.epik.impl.modules.misc.MouseSimulation;
import dev.epik.impl.modules.player.FastExp;
import dev.epik.impl.modules.player.Sprint;
import dev.epik.impl.modules.render.CustomSky;
import dev.epik.impl.modules.render.HandShaders;
import dev.epik.util.input.NativeMouse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

public final class ModuleManager {
    private static final int NO_BIND = 0;

    private final Map<String, Module> modules = new LinkedHashMap<>();
    private final boolean[] mouseDown = new boolean[GLFW.GLFW_MOUSE_BUTTON_LAST + 1];
    private int heldCrystalBind;
    private boolean initialized;

    public void init() {
        if (initialized) {
            return;
        }

        register(new AnchorMacro());
        register(new SafeAnchor());
        register(new AnchorAura());
        register(new CrystalAura());
        register(new AutoCrystal());
        register(new AutoTotem());
        register(new FastExp());
        register(new Sprint());
        register(new AutoMace());
        register(new AutoCart());
        register(new MouseSimulation());
        register(new Watermark());
        register(new CustomSky());
        register(new HandShaders());
        initialized = true;
    }

    public void register(Module module) {
        Objects.requireNonNull(module, "module");

        if (modules.putIfAbsent(module.getId(), module) != null) {
            throw new IllegalArgumentException("Duplicate module id: " + module.getId());
        }
    }

    public void unregister(Module module) {
        if (!isRegistered(module)) {
            return;
        }

        module.disable();
        modules.remove(module.getId(), module);
    }

    public List<Module> getModules() {
        return List.copyOf(modules.values());
    }

    public List<Module> getModulesByCategory(Category category) {
        Objects.requireNonNull(category, "category");

        return modules.values().stream()
            .filter(module -> module.getCategory() == category)
            .toList();
    }

    public Module getModuleById(String id) {
        return modules.get(id);
    }

    public Module getModuleByName(String name) {
        return modules.values().stream()
            .filter(module -> module.getName().equalsIgnoreCase(name))
            .findFirst()
            .orElse(null);
    }

    public <T extends Module> T getModule(Class<T> type) {
        Objects.requireNonNull(type, "type");

        return modules.values().stream()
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

        toggleBoundModules(mouseBinding(button));
    }

    public void onKeyRelease(int key) {
        releaseCrystalBind(key);
    }

    public void setBinding(Module module, int key) {
        if (!isRegistered(module)) {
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

        if (heldCrystalBind != NO_BIND && !isGameplayInput(client)) {
            releaseCrystalBind(heldCrystalBind);
        }

        for (int button = 0; button < mouseDown.length; button++) {
            boolean pressed = NativeMouse.physicalButtonDown(client, button);
            if (pressed && !mouseDown[button] && isGameplayInput(client)) {
                onMousePress(button);
            }

            if (!pressed && mouseDown[button]) {
                releaseCrystalBind(mouseBinding(button));
            }

            mouseDown[button] = pressed;
        }
    }

    private boolean isRegistered(Module module) {
        return module != null && modules.get(module.getId()) == module;
    }

    private static boolean isGameplayInput(Minecraft client) {
        return client.screen == null && client.isWindowActive();
    }

    private static int mouseBinding(int button) {
        return -button - 2;
    }

    private void toggleBoundModules(int keyBind) {
        for (Module module : getModules()) {
            if (module.getKeyBind() != keyBind) {
                continue;
            }

            if (module instanceof AutoCrystal) {
                heldCrystalBind = keyBind;
                module.enable();
            } else {
                module.toggle();
            }
        }
    }

    private void releaseCrystalBind(int keyBind) {
        if (keyBind == NO_BIND || heldCrystalBind != keyBind) {
            return;
        }

        heldCrystalBind = NO_BIND;
        AutoCrystal crystal = getModule(AutoCrystal.class);
        if (crystal != null) {
            crystal.disable();
        }
    }
}
