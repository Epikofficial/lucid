package dev.epik.setting;

import java.awt.Color;

public class ColorSetting extends Setting<Color> {
    private boolean themeable = true;

    public ColorSetting(String name, Color defaultValue) {
        super(name, defaultValue);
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
