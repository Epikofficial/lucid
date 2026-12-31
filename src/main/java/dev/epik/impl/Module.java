// All Rights Reserved © Epik 2026
package dev.epik.impl;

import dev.epik.setting.Setting;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

public abstract class Module {
    private static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9]+(?:_[a-z0-9]+)*");

    private final String id;
    private final String name;
    private final String description;
    private final Category category;
    private final List<Setting<?>> settings = new ArrayList<>();
    private boolean enabled;
    private int keyBind;

    protected Module(String id, String name, String description, Category category) {
        this.id = requireText(id, "id");

        if (!ID_PATTERN.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid module id: " + id);
        }
        this.name = requireText(name, "name");
        this.description = Objects.requireNonNull(description, "description");
        this.category = Objects.requireNonNull(category, "category");
    }

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " cannot be blank");
        }

        return value;
    }

    public final void toggle() {
        if (enabled) {
            disable();
            return;
        }

        enable();
    }

    public final void enable() {
        if (enabled) {
            return;
        }

        enabled = true;

        try {
            onEnable();
        } catch (RuntimeException | Error failure) {
            enabled = false;
            throw failure;
        }
    }

    public final void disable() {
        if (!enabled) {
            return;
        }

        enabled = false;
        onDisable();
    }

    protected void onEnable() {
    }

    protected void onDisable() {
    }

    protected final <T extends Setting<?>> T addSetting(T setting) {
        settings.add(Objects.requireNonNull(setting, "setting"));
        return setting;
    }

    public final List<Setting<?>> getSettings() {
        return List.copyOf(settings);
    }

    public boolean shouldShowSetting(Setting<?> setting) {
        return true;
    }

    public final String getId() {
        return id;
    }

    public final String getName() {
        return name;
    }

    public final String getDescription() {
        return description;
    }

    public final Category getCategory() {
        return category;
    }

    public final boolean isEnabled() {
        return enabled;
    }

    public final int getKeyBind() {
        return keyBind;
    }

    public final void setKeyBind(int keyBind) {
        if (keyBind == -1) {
            throw new IllegalArgumentException("Invalid key bind");
        }

        this.keyBind = keyBind;
    }
}
