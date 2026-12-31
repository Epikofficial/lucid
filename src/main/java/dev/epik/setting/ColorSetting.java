// All Rights Reserved © Epik 2026
package dev.epik.setting;

import java.awt.Color;
import java.util.Locale;

public class ColorSetting extends Setting<Color> {
    private final Color defaultValue;
    private boolean themeable = true;

    public ColorSetting(String name, Color defaultValue) {
        super(name, defaultValue);
        this.defaultValue = defaultValue;
    }

    public boolean isDefault() {
        return defaultValue.equals(getValue());
    }

    public void reset() {
        setValue(defaultValue);
    }

    public ColorSetting notThemed() {
        themeable = false;
        return this;
    }

    public boolean isThemeable() {
        return themeable;
    }

    public int getRGB() {
        return getValue().getRGB();
    }

    public String getHex() {
        if (getAlpha() == 255) {
            return String.format(Locale.ROOT, "#%06X", getRGB() & 0xFFFFFF);
        }

        return String.format(Locale.ROOT, "#%08X", getRGB());
    }

    public int getRed() {
        return getValue().getRed();
    }

    public int getGreen() {
        return getValue().getGreen();
    }

    public int getBlue() {
        return getValue().getBlue();
    }

    public int getAlpha() {
        return getValue().getAlpha();
    }
}
