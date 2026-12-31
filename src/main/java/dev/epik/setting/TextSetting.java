// All Rights Reserved © Epik 2026
package dev.epik.setting;

public class TextSetting extends Setting<String> {
    public TextSetting(String name, String defaultValue) {
        super(name, defaultValue == null ? "" : defaultValue);
    }

    @Override
    public void setValue(String value) {
        super.setValue(value == null ? "" : value);
    }
}
