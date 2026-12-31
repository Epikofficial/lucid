// All Rights Reserved © Epik 2026
package dev.epik.setting;

import java.util.ArrayList;
import java.util.List;

public class DropdownSetting extends Setting<String> {
    private final List<String> options;

    public DropdownSetting(String name, String defaultValue, List<String> options) {
        super(name, defaultValue);
        this.options = new ArrayList<>(options);

        if (!this.options.contains(defaultValue) && !this.options.isEmpty()) {
            setValue(this.options.get(0));
        }
    }

    public DropdownSetting(String name, String defaultValue, String... options) {
        this(name, defaultValue, List.of(options));
    }

    public List<String> getOptions() {
        return options;
    }

    @Override
    public void setValue(String value) {
        if (value != null && options.contains(value)) {
            super.setValue(value);
        }
    }
}
