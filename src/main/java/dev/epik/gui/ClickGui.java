// All Rights Reserved © Epik 2026

// test

package dev.epik.gui;

import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.impl.ModuleManager;
import java.io.IOException;
import dev.epik.setting.*;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.nanovg.NVGColor;
import org.lwjgl.nanovg.NVGPaint;
import org.lwjgl.nanovg.NanoVG;

public final class ClickGui {
    private static final Category[] CATEGORIES = {
        Category.COMBAT, Category.MOVEMENT, Category.PLAYER, Category.RENDER,
        Category.WORLD, Category.MACE, Category.CART, Category.HUD, Category.MISC
    };
    private static final int ACCENT = 0xFFB19AFB;
    private static final float HEADER_HEIGHT = 34;
    private static final float SEARCH_TOP = 17;
    private static final float SEARCH_HEIGHT = 28;
    private static final float MODULE_LIST_TOP = 72;
    private static final float MODULE_LIST_BOTTOM_MARGIN = 14;
    private static final float OPEN_TIME = 0.42f;
    private static final float CLOSE_TIME = 0.18f;
    private static final float ENTER_TIME = 0.32f;
    private static final float SETTLE_TIME = 0.8f;
    private static final float START_SCALE = 0.6f;
    private static final float END_SCALE = 0.7f;
    private final java.util.Map<String, Integer> icons = new java.util.HashMap<>();
    private final java.util.Map<Object, Motion> motions = new java.util.IdentityHashMap<>();
    private final java.util.Set<Module> expanded = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private final ColorPicker colorPicker = new ColorPicker();
    private Module binding;
    private Setting<?> openDropdown;
    private long previous;
    private float elapsed;
    private float blend;
    private float openTime;
    private float closeTime;
    private float scale = START_SCALE;
    private float opacity;
    private float closeScale;
    private float closeOpacity;
    private float reveal;
    private float targetScroll;
    private double mouseX;
    private double mouseY;
    private boolean closing;

    private static final class Motion {
        float hover;
        float active;
        float first;
        float last;
        float pulse;
        float expansion;
        float dropdown;
    }

    private float approach(float value, float target) {
        if (Math.abs(value - target) < 0.001f) {
            return target;
        }

        return value + (target - value) * blend;
    }

    private Motion animate(Object key, boolean hovered, boolean active) {
        Motion motion = motions.computeIfAbsent(key, ignored -> new Motion());
        motion.hover = approach(motion.hover, hovered ? 1 : 0);
        motion.active = approach(motion.active, active ? 1 : 0);
        return motion;
    }

    private boolean over(float x, float y, float w, float h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    public void pointer(double x, double y) {
        mouseX = x;
        mouseY = y;
    }

    public void close() {
        if (closing) {
            return;
        }

        closing = true;
        closeScale = scale;
        closeOpacity = opacity;
    }

    public boolean finished() {
        return closing && closeTime >= CLOSE_TIME;
    }

    public void advance() {
        long now = System.nanoTime();
        elapsed = previous == 0 ? 0 : Math.min(0.1f, (now - previous) * 1e-9f);
        previous = now;
        float step = Math.min(elapsed, 1 / 30f);
        openTime = Math.min(SETTLE_TIME, openTime + step);
        if (closing) {
            closeTime += step;
            float progress = Math.min(1, closeTime / CLOSE_TIME);
            scale = closeScale * (1 - (1 - END_SCALE) * progress * progress);
            opacity = closeOpacity * (1 - progress * progress);
            return;
        }

        float remaining = Math.min(1, openTime / OPEN_TIME) - 1;
        float spring = 1 + 2.3f * remaining * remaining * remaining + 1.3f * remaining * remaining;
        scale = START_SCALE + (1 - START_SCALE) * spring;
        opacity = easeOut(openTime / (OPEN_TIME * 0.55f));
    }

    public boolean transitioning() {
        return closing || openTime < OPEN_TIME;
    }

    public float scale() {
        return scale;
    }

    public float opacity() {
        return opacity;
    }

    private float entrance(int index) {
        return easeOut((openTime - 0.07f - Math.min(index, 8) * 0.03f) / ENTER_TIME);
    }

    private static float easeOut(float value) {
        return 1 - (float) Math.pow(1 - Math.clamp(value, 0, 1), 3);
    }

    private boolean searching;
    private String query = "";
    private final ModuleManager modules;
    private Category selected = Category.COMBAT;
    private float left;
    private float top;
    private float width;
    private float height;
    private float sidebar;
    private int logo;
    private float scroll;
    private float limit;
    private final List<Row> rows = new ArrayList<>();
    private Setting<?> editing;
    private String draft = "";
    private Row dragging;
    private boolean second;
    private boolean choosingRangeHandle;
    private double rangeDragStartX;

    private record Row(float x, float y, float width, Module module, Setting<?> setting,
                       float rowHeight, float visibleBottom) {
        float height() {
            return rowHeight;
        }

        static float heightFor(Setting<?> setting) {
            if (setting == null) {
                return HEADER_HEIGHT;
            }

            if (setting instanceof BooleanSetting) {
                return 30;
            }

            return setting instanceof NumberSetting || setting instanceof DragSetting ? 46 : 62;
        }
    }

    public ClickGui(ModuleManager modules) {
        this.modules = modules;
    }

    public void loadFonts(NvgRenderer renderer) throws IOException {
        int font = renderer.loadFontResource("gui", "/assets/lucid/fonts/inter-semibold.ttf");

        for (String name : List.of(
            "swords", "footprints", "user", "eye", "globe", "hammer", "minecart", "monitor", "boxes", "search", "x"
        )) {
            int handle = renderer.createImageMipmapped("/assets/lucid/icons/" + name + ".png");
            if (handle <= 0) {
                throw new IOException("Cannot load icon " + name);
            }

            icons.put(name, handle);
        }

        logo = renderer.createImageMipmapped("/assets/lucid/wordmark.png");

        if (font < 0 || logo <= 0) {
            throw new IOException("Could not load GUI fonts");
        }

        colorPicker.load(renderer, "gui");
    }

    public void dispose() {
        colorPicker.dispose();
    }

    public void render(NvgRenderer renderer, float screenWidth, float screenHeight, int backdrop) {
        colorPicker.update(elapsed);
        float pickerSpace = (ColorPicker.WIDTH + 10) * colorPicker.progress();
        width = Math.min(896, screenWidth - 72 - pickerSpace);
        height = Math.min(584, screenHeight - 72);

        if (width <= 0 || height <= 0) {
            return;
        }

        blend = 1 - (float) Math.exp(-18 * elapsed);
        reveal = approach(reveal, 1);

        left = (screenWidth - width - pickerSpace) / 2;
        top = (screenHeight - height) / 2;
        sidebar = Math.min(210, width * 0.26f);

        shadow(renderer);
        renderer.glassPanel(backdrop, screenWidth, screenHeight, left, top, width, height, 21);
        renderer.save();
        renderer.scissor(left, top, width, height);
        renderer.rect(left + sidebar, top, 1.5f, height, 0xFF2D2D2D);
        renderer.image(logo, left + (sidebar - 118) / 2, top + 8, 118, 48, 1);
        float titleX = left + sidebar + 18;
        float searchTop = top + SEARCH_TOP;
        float headerCenterY = searchTop + SEARCH_HEIGHT / 2;
        renderer.save();
        renderer.globalAlpha(reveal);
        renderer.tintedImage(icons.get(symbol(selected)), titleX, headerCenterY - 9, 18, 18, ACCENT, 1);
        renderer.textVisualMiddle("gui", 18, titleX + 26 + 6 * (1 - reveal), headerCenterY,
            0xFFF5F5FA, selected.getDisplayName(), "Combat");
        renderer.restore();

        float searchX = left + width - 211;
        Motion search = animate(this, over(searchX, searchTop, 192, SEARCH_HEIGHT), searching);
        renderer.roundedRect(searchX, searchTop, 192, SEARCH_HEIGHT, 10, 0xCC232327);
        renderer.roundedBorder(searchX, searchTop, 192, SEARCH_HEIGHT, 10, 1, 0xFF303036);
        renderer.roundedBorder(searchX, searchTop, 192, SEARCH_HEIGHT, 10, 1,
            (int) (220 * search.active + 35 * search.hover) << 24 | 0xB19AFB);
        icon(renderer, "search", searchX + 11, headerCenterY, 0xFFBCBCC1);
        String hint = searching ? query + "|" : query.isEmpty() ? "Search modules" : query;
        label(renderer, hint, searchX + 33 + search.active * 2, headerCenterY, 126, false);
        if (!query.isEmpty()) {
            icon(renderer, "x", searchX + 167, headerCenterY, ACCENT);
        }

        renderer.text("gui", 12, left + 17, top + 85, 0xFF98989F, "Main");
        for (int index = 0; index < CATEGORIES.length; index++) {
            Category category = CATEGORIES[index];
            float y = categoryY(index);
            Motion motion = animate(category, over(left + 12, y, sidebar - 24, 36), category == selected);
            float enter = entrance(index);
            float shift = 2 * motion.hover + 2 * motion.active;
            renderer.save();
            renderer.translate(-22 * (1 - enter), 0);
            renderer.save();
            renderer.globalAlpha(enter * Math.max(motion.active, motion.hover * 0.6f));
            renderer.roundedRect(left + 12, y, sidebar - 24, 36, 10, 0xFF222226);
            renderer.roundedBorder(left + 12, y, sidebar - 24, 36, 10, 1, 0xFF303035);
            renderer.restore();
            renderer.globalAlpha(enter);
            icon(renderer, symbol(category), left + 23 + shift, y + 18, ACCENT);
            label(renderer, category.getDisplayName(), left + 46 + shift, y + 18, sidebar - 64, true);
            renderer.restore();
        }

        renderer.globalAlpha(reveal);
        renderCards(renderer);
        renderer.restore();
        colorPicker.render(renderer, "gui", left + width, top + 32, backdrop, screenWidth, screenHeight);
    }

    private float categoryY(int index) {
        if (index >= CATEGORIES.length - 2) {
            return top + height - 91 + (index - CATEGORIES.length + 2) * 39;
        }

        return top + 93 + index * 39;
    }

    private String symbol(Category category) {
        return switch (category) {
            case COMBAT -> "swords";
            case MOVEMENT -> "footprints";
            case PLAYER -> "user";
            case RENDER -> "eye";
            case WORLD -> "globe";
            case MACE -> "hammer";
            case CART -> "minecart";
            case HUD -> "monitor";
            default -> "boxes";
        };
    }

    private void icon(NvgRenderer r, String name, float x, float center, int color) {
        r.tintedImage(icons.get(name), x, center - 7.5f, 15, 15, color, 1);
    }

    private void shadow(NvgRenderer renderer) {
        long context = renderer.getContext();
        float shadowTop = top + 6;
        float feather = 56;
        float spread = 72;
        try (NVGColor inner = NVGColor.calloc();
             NVGColor outer = NVGColor.calloc();
             NVGPaint paint = NVGPaint.calloc()) {
            inner.a(0.20f);
            outer.a(0);
            NanoVG.nvgBoxGradient(context, left, shadowTop, width, height, 21, feather, inner, outer, paint);
            NanoVG.nvgBeginPath(context);
            NanoVG.nvgRect(context, left - spread, shadowTop - spread,
                width + spread * 2, height + spread * 2);
            NanoVG.nvgFillPaint(context, paint);
            NanoVG.nvgFill(context);
        }
    }

    private void renderCards(NvgRenderer r) {
        float start = left + sidebar + 14;
        float area = width - sidebar - 28;
        int columns = area >= 540 ? 2 : 1;
        float cardWidth = (area - (columns - 1) * 10) / columns;
        float[] bottoms = new float[columns];
        float viewport = height - MODULE_LIST_TOP - MODULE_LIST_BOTTOM_MARGIN;
        int visibleIndex = 0;
        rows.clear();

        for (Module module : modules.getModules()) {
            if (query.isEmpty() && module.getCategory() != selected) {
                continue;
            }

            if (!module.getName().toLowerCase(java.util.Locale.ROOT).contains(query.toLowerCase(java.util.Locale.ROOT))) {
                continue;
            }

            int column = visibleIndex++ % columns;
            float x = start + column * (cardWidth + 10);
            float y = bottoms[column];
            List<Setting<?>> visibleSettings = new ArrayList<>();
            List<Float> settingHeights = new ArrayList<>();
            float settingsHeight = 0;
            for (Setting<?> setting : module.getSettings()) {
                if (module.shouldShowSetting(setting)) {
                    visibleSettings.add(setting);
                    float settingHeight = Row.heightFor(setting);
                    List<String> options = choices(setting);
                    if (!options.isEmpty()) {
                        Motion settingMotion = motions.computeIfAbsent(setting, ignored -> new Motion());
                        settingMotion.dropdown = approach(settingMotion.dropdown,
                            openDropdown == setting ? 1 : 0);
                        settingHeight += 24 * options.size() * settingMotion.dropdown;
                    }

                    settingHeights.add(settingHeight);
                    settingsHeight += settingHeight;
                }
            }

            if (!visibleSettings.isEmpty()) {
                settingsHeight += 8;
            }

            Motion motion = motions.computeIfAbsent(module, ignored -> new Motion());
            motion.expansion = approach(motion.expansion, expanded.contains(module) ? 1 : 0);
            float visibleBottom = y + HEADER_HEIGHT + settingsHeight * motion.expansion;
            rows.add(new Row(x, y, cardWidth, module, null, HEADER_HEIGHT, visibleBottom));
            float settingY = y + HEADER_HEIGHT;
            for (int index = 0; index < visibleSettings.size(); index++) {
                float settingHeight = settingHeights.get(index);
                rows.add(new Row(x, settingY, cardWidth, module, visibleSettings.get(index),
                    settingHeight, visibleBottom));
                settingY += settingHeight;
            }

            bottoms[column] = visibleBottom + 12;
        }

        float content = Math.max(bottoms[0], bottoms[columns - 1]) - 10;
        limit = Math.max(0, content - viewport);
        targetScroll = Math.min(targetScroll, limit);
        scroll = Math.min(approach(scroll, targetScroll), limit);

        if (rows.isEmpty()) {
            String message = query.isEmpty() ? "No modules in " + selected.getDisplayName() : "No matching modules";
            float x = start + (area - r.textWidth("gui", 14, message)) / 2;
            r.textMiddle("gui", 14, x, top + MODULE_LIST_TOP + viewport / 2, 0xFF888990, message);
            return;
        }

        float viewportTop = top + MODULE_LIST_TOP;
        float viewportBottom = viewportTop + viewport;
        r.scissor(start - 1, viewportTop, area + 2, viewport);
        int card = 0;
        float lift = 0;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.setting == null) {
                float enter = entrance(card++ + 1);
                lift = 26 * (1 - enter);
                r.globalAlpha(reveal * enter);
            }

            float y = viewportTop + row.y - scroll + lift;
            if (row.setting == null) {
                float h = row.visibleBottom - row.y;
                Motion motion = animate(row.module,
                    mouseY >= viewportTop && mouseY < viewportBottom && over(row.x, y, cardWidth, h),
                    row.module.isEnabled());
                motion.pulse = approach(motion.pulse, binding == row.module ? 1 : 0);
                if (y + h <= viewportTop || y >= viewportBottom) {
                    continue;
                }

                r.roundedRect(row.x, y, cardWidth, h, 11, 0x91171719);
                r.roundedBorder(row.x, y, cardWidth, h, 11, 1, 0xFF2B2B30);
                if (y + HEADER_HEIGHT <= viewportTop) {
                    continue;
                }

                label(r, row.module.getName(), row.x + 13, y + HEADER_HEIGHT / 2,
                    cardWidth - 114, true);
                bindBadge(r, row.module, row.x + cardWidth - 93, y + HEADER_HEIGHT / 2);
                toggle(r, row.x + cardWidth - 39, y + HEADER_HEIGHT / 2, motion);
            } else {
                float cardBottom = viewportTop + row.visibleBottom - scroll + lift;
                float clipTop = Math.max(y, viewportTop);
                float clipBottom = Math.min(Math.min(y + row.height(), cardBottom), viewportBottom);
                if (clipBottom > clipTop) {
                    r.save();
                    r.scissor(row.x, clipTop, row.width, clipBottom - clipTop);
                    drawSetting(r, row, y);
                    r.restore();
                }
            }
        }

        r.globalAlpha(reveal);
        r.resetScissor();
        if (limit > 0) {
            float thumb = viewport * viewport / content;
            r.roundedRect(left + width - 7, top + MODULE_LIST_TOP + scroll * viewport / content, 2, thumb, 1, 0xFF56565C);
        }
    }

    private void label(NvgRenderer r, String text, float x, float y, float space, boolean bold) {
        text = fittedLabel(r, text, space, bold);
        r.textMiddle("gui", bold ? 14 : 12, x, y, bold ? 0xFFF3F3F5 : 0xFFB9B9BF, text);
    }

    private String fittedLabel(NvgRenderer r, String text, float space, boolean bold) {
        String face = "gui";
        float size = bold ? 14 : 12;
        if (r.textWidth(face, size, text) > space) {
            int end = Math.min(text.length(), 100);
            while (end > 0 && r.textWidth(face, size, text.substring(0, end) + "…") > space) {
                end--;
            }

            text = text.substring(0, end) + "…";
        }

        return text;
    }

    private List<String> choices(Setting<?> setting) {
        if (setting instanceof ModeSetting mode) {
            return mode.getModes();
        }

        if (setting instanceof DropdownSetting dropdown) {
            return dropdown.getOptions();
        }

        return List.of();
    }

    private void toggle(NvgRenderer r, float x, float y, Motion motion) {
        r.roundedRect(x, y - 8, 26, 16, 8, 0xFF27272C);
        int alpha = (int) (255 * motion.active) << 24;
        r.horizontalGradientRounded(x, y - 8, 26, 16, 8, alpha | 0x987DF9, alpha | 0xC1ACFF);
        float center = x + 8 + motion.active * 10;
        float radius = 5.5f + motion.hover * 0.6f;
        r.circle(center, y, radius, 0xFF696970);
        r.circle(center, y, radius, alpha | 0xFFFFFF);
    }

    private void bindBadge(NvgRenderer r, Module module, float x, float centerY) {
        Motion motion = motions.get(module);
        r.roundedRect(x, centerY - 8, 38, 16, 5, 0xFF25252A);
        r.roundedBorder(x, centerY - 8, 38, 16, 5, 1, 0xFF3A3A40);
        r.roundedBorder(x, centerY - 8, 38, 16, 5, 1,
            (int) (255 * motion.pulse) << 24 | 0x8D79CB);
        String name = binding == module ? "..." : bindingName(module.getKeyBind());
        int end = name.length();
        while (end > 0 && r.textWidth("gui", 9, name.substring(0, end)) > 34) {
            end--;
        }

        name = name.substring(0, end);
        float textX = x + (38 - r.textWidth("gui", 9, name)) / 2;
        r.textMiddle("gui", 9, textX, centerY, 0xFFBCBCC5, name);
    }

    private String bindingName(int key) {
        if (key == 0) {
            return "None";
        }

        if (key < 0) {
            return switch (key) {
                case -2 -> "LMB";
                case -3 -> "RMB";
                case -4 -> "MMB";
                default -> "M" + (-key - 1);
            };
        }

        String special = switch (key) {
            case GLFW.GLFW_KEY_LEFT_SHIFT -> "LSHIFT";
            case GLFW.GLFW_KEY_RIGHT_SHIFT -> "RSHIFT";
            case GLFW.GLFW_KEY_LEFT_CONTROL -> "LCTRL";
            case GLFW.GLFW_KEY_RIGHT_CONTROL -> "RCTRL";
            case GLFW.GLFW_KEY_LEFT_ALT -> "LALT";
            case GLFW.GLFW_KEY_RIGHT_ALT -> "RALT";
            case GLFW.GLFW_KEY_SPACE -> "SPACE";
            default -> null;
        };
        if (special != null) {
            return special;
        }

        String name = GLFW.glfwGetKeyName(key, 0);
        if (name != null) {
            return name.toUpperCase(java.util.Locale.ROOT);
        }

        if (key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F25) {
            return "F" + (key - GLFW.GLFW_KEY_F1 + 1);
        }

        return Integer.toString(key);
    }

    private void drawSetting(NvgRenderer r, Row row, float y) {
        Setting<?> setting = row.setting;
        float x = row.x + 13;
        float w = row.width - 26;
        boolean active = editing == setting || dragging != null && dragging.setting == setting
            || setting instanceof ColorSetting color && colorPicker.isEditing(color);
        if (setting instanceof BooleanSetting flag) {
            active = flag.getValue();
        }

        Motion motion = animate(setting, over(x, y, w, row.height()), active);
        float shift = motion.hover * 1.5f;
        if (setting instanceof BooleanSetting flag) {
            label(r, flag.getName(), x + shift, y + 15, w - 36, true);
            toggle(r, x + w - 26, y + 15, motion);
            return;
        }

        String value = String.valueOf(setting.getValue());
        if (setting instanceof NumberSetting number) {
            slider(r, row, y, number.getMin(), number.getMax(), number.getMin(), number.getValue());
            value = format(number.getValue());
        } else if (setting instanceof DragSetting range) {
            slider(r, row, y, range.getRangeMin(), range.getRangeMax(), range.getFirst(), range.getSecond());
            value = format(range.getFirst()) + " – " + format(range.getSecond());
        } else {
            label(r, setting.getName(), x + shift, y + 14, w - 2, true);
            r.roundedRect(x, y + 26, w, 30, 6, 0xFF202023);
            r.roundedBorder(x, y + 26, w, 30, 6, 1, 0xFF303035);
            float focus = Math.max(motion.active, motion.pulse);
            r.roundedBorder(x, y + 26, w, 30, 6, 1,
                (int) (190 * focus + 60 * motion.hover) << 24 | 0xB19AFB);
            if (setting instanceof ColorSetting color) {
                value = color.getHex();
                r.circle(x + w - 12, y + 41, 6, color.getRGB());
            } else if (setting instanceof KeybindSetting key) {
                int code = key.getValue();
                if (code < -1) {
                    value = "Mouse " + (-code - 1);
                } else {
                    value = code == 0 ? "Unbound" : "Key " + code;
                }
            }

            List<String> options = choices(setting);
            if (!options.isEmpty()) {
                r.save();
                r.translate(x + w - 15, y + 41);
                NanoVG.nvgRotate(r.getContext(), motion.dropdown * (float) Math.PI);
                r.line(-4, -2, 0, 2, 1.3f, 0xFFA798C8);
                r.line(0, 2, 4, -2, 1.3f, 0xFFA798C8);
                r.restore();
                drawDropdown(r, setting, options, x, y, w, motion.dropdown);
            }

            label(r, editing == setting ? draft + "|" : value,
                x + 9 + motion.pulse * 5, y + 41, options.isEmpty() ? w - 34 : w - 47, false);
            return;
        }

        float valueWidth = Math.min(w * 0.55f, r.textWidth("gui", 12, value));
        label(r, setting.getName(), x + shift, y + 14, w - valueWidth - 10, true);
        label(r, value, x + w - valueWidth, y + 14, valueWidth, false);
    }

    private void drawDropdown(NvgRenderer r, Setting<?> setting, List<String> options,
                              float x, float y, float width, float progress) {
        if (progress <= 0.001f) {
            return;
        }

        float listY = y + 62;
        r.roundedRect(x, listY, width, 24 * options.size() * progress, 6, 0xFF202023);
        for (int index = 0; index < options.size(); index++) {
            float optionY = listY + index * 24;
            if (over(x, optionY, width, 24)) {
                r.roundedRect(x + 3, optionY + 2, width - 6, 20, 4, 0xFF2D2D34);
            }

            String option = options.get(index);
            int color = option.equals(setting.getValue()) ? ACCENT : 0xFFB9B9BF;
            r.textMiddle("gui", 12, x + 9, optionY + 12, color,
                fittedLabel(r, option, width - 18, false));
        }
    }

    private String format(double value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }

    private void slider(NvgRenderer r, Row row, float y, double min, double max, double a, double b) {
        float x = row.x + 17;
        float width = row.width - 34;
        double span = max > min ? max - min : 1;
        float first = (float) Math.clamp((a - min) / span, 0, 1) * width;
        float last = (float) Math.clamp((b - min) / span, 0, 1) * width;
        Motion motion = motions.get(row.setting);
        motion.first = approach(motion.first, first);
        motion.last = approach(motion.last, last);
        first = Math.min(width, motion.first);
        last = Math.min(width, motion.last);
        float from = x + Math.min(first, last);
        float length = Math.abs(last - first);

        r.gradientRect(x, y + 30, width, 5, 2.5f, 0xFF222226, 0xFF303035);
        if (length > 0) {
            r.horizontalGradientRounded(from, y + 30, length, 5, 2.5f, 0xFF8464FF, 0xFF60DEFA);
            r.gradientRect(from, y + 30, length, 5, 2.5f, 0x55FFFFFF, 0x00FFFFFF);
        }

        float glow = motion.hover * 0.4f + motion.active;
        if (row.setting instanceof DragSetting) {
            handle(r, x + first, y + 32.5f, second ? motion.hover * 0.4f : glow);
        }

        handle(r, x + last, y + 32.5f, second || row.setting instanceof NumberSetting ? glow : 0);
    }

    private void handle(NvgRenderer r, float x, float y, float glow) {
        r.circle(x, y, 5 + glow, ACCENT);
        r.circle(x, y, 3 + glow, 0xFFFFFFFF);
    }

    public boolean click(double x, double y, int button) {
        if (closing) {
            return true;
        }

        if (colorPicker.click(x, y, button)) {
            return true;
        }

        if (binding != null) {
            if (button >= 0 && button <= GLFW.GLFW_MOUSE_BUTTON_LAST) {
                modules.setBinding(binding, -button - 2);
                binding = null;
            }
            return true;
        }

        if (button == 1 && y >= top + MODULE_LIST_TOP && y < top + height - MODULE_LIST_BOTTOM_MARGIN) {
            for (Row row : rows) {
                float rowY = top + MODULE_LIST_TOP + row.y - scroll;
                if (row.setting != null || x < row.x || x >= row.x + row.width
                    || y < rowY || y >= rowY + HEADER_HEIGHT || y < top + MODULE_LIST_TOP) {
                    continue;
                }

                if (expanded.contains(row.module)) {
                    expanded.remove(row.module);
                    if (openDropdown != null && row.module.getSettings().contains(openDropdown)) {
                        openDropdown = null;
                    }
                } else {
                    expanded.add(row.module);
                }

                if (editing != null && row.module.getSettings().contains(editing)) {
                    editing = null;
                }
                dragging = null;
                return true;
            }
        }

        if (editing instanceof KeybindSetting key) {
            key.setValue(-button - 2);
            editing = null;
            return true;
        }

        editing = null;
        dragging = null;
        choosingRangeHandle = false;
        if (button != 0) {
            return false;
        }

        searching = x >= left + width - 211 && x <= left + width - 19 && y >= top + SEARCH_TOP && y <= top + SEARCH_TOP + SEARCH_HEIGHT;
        if (searching) {
            if (x >= left + width - 47) {
                query = "";
                scroll = targetScroll = 0;
            }

            return true;
        }

        for (int index = 0; index < CATEGORIES.length; index++) {
            float rowY = categoryY(index);

            if (x >= left + 12 && x < left + sidebar - 12 && y >= rowY && y < rowY + 36) {
                scroll = targetScroll = 0;
                rows.clear();
                query = "";
                selected = CATEGORIES[index];
                openDropdown = null;
                reveal = 0;
                return true;
            }
        }

        if (y < top + MODULE_LIST_TOP || y >= top + height - MODULE_LIST_BOTTOM_MARGIN) {
            return false;
        }

        for (Row row : rows) {
            double offset = y - top - MODULE_LIST_TOP + scroll - row.y;
            if (x < row.x || x >= row.x + row.width || offset < 0 || offset >= row.height()) {
                continue;
            }

            if (row.setting != null && row.y + offset >= row.visibleBottom) {
                continue;
            }

            Setting<?> setting = row.setting;
            if (setting == null) {
                if (x >= row.x + row.width - 44 && offset < HEADER_HEIGHT) {
                    row.module.toggle();
                } else if (x >= row.x + row.width - 93 && x < row.x + row.width - 55
                    && offset < HEADER_HEIGHT) {
                    binding = row.module;
                }
            } else if (setting instanceof BooleanSetting flag) {
                openDropdown = null;
                flag.toggle();
            } else if (setting instanceof ModeSetting || setting instanceof DropdownSetting) {
                if (offset < Row.heightFor(setting)) {
                    openDropdown = openDropdown == setting ? null : setting;
                } else if (openDropdown == setting) {
                    int option = (int) ((offset - Row.heightFor(setting)) / 24);
                    List<String> options = choices(setting);
                    if (option >= 0 && option < options.size()) {
                        if (setting instanceof ModeSetting mode) {
                            mode.setValue(options.get(option));
                        } else if (setting instanceof DropdownSetting dropdown) {
                            dropdown.setValue(options.get(option));
                        }

                        openDropdown = null;
                    }
                }
            } else if (setting instanceof NumberSetting || setting instanceof DragSetting) {
                openDropdown = null;
                if (offset < 20) {
                    return false;
                }

                dragging = row;
                if (setting instanceof DragSetting range) {
                    double value = position(x, range.getRangeMin(), range.getRangeMax());
                    boolean overlapping = range.getFirst() == range.getSecond();
                    second = overlapping ? value > range.getSecond()
                        : Math.abs(value - range.getSecond()) < Math.abs(value - range.getFirst());
                    double span = range.getRangeMax() - range.getRangeMin();
                    double fraction = span > 0 ? (range.getFirst() - range.getRangeMin()) / span : 0;
                    double handleX = row.x + 17 + fraction * (row.width - 34);
                    choosingRangeHandle = overlapping && Math.abs(x - handleX) <= 6;
                    rangeDragStartX = x;
                }

                drag(x);
            } else if (setting instanceof ColorSetting color) {
                openDropdown = null;
                colorPicker.open(color, row.x + row.width - 29,
                    top + MODULE_LIST_TOP + row.y - scroll + 41);
            } else {
                openDropdown = null;
                editing = setting;
                draft = setting instanceof TextSetting text ? text.getValue() : "";
            }

            return true;
        }

        openDropdown = null;
        return false;
    }

    private double position(double x, double min, double max) {
        double fraction = Math.clamp((x - dragging.x - 17) / (dragging.width - 34), 0, 1);
        return min + fraction * (max - min);
    }

    public void drag(double x, double y) {
        if (!colorPicker.drag(x, y)) {
            drag(x);
        }
    }

    private void drag(double x) {
        if (dragging == null) {
            return;
        }

        if (dragging.setting instanceof NumberSetting number) {
            number.setValue(position(x, number.getMin(), number.getMax()));
        } else if (dragging.setting instanceof DragSetting range) {
            if (choosingRangeHandle) {
                if (x == rangeDragStartX) {
                    return;
                }
                second = x > rangeDragStartX;
                choosingRangeHandle = false;
            }
            double value = position(x, range.getRangeMin(), range.getRangeMax());
            if (second) {
                range.setSecond(value);
            } else {
                range.setFirst(value);
            }
        }
    }

    public void release() {
        colorPicker.release();
        dragging = null;
        choosingRangeHandle = false;
    }

    public void scroll(double amount) {
        targetScroll = Math.clamp((float) (targetScroll - amount * 36), 0, limit);
    }

    public boolean type(int codepoint) {
        if (colorPicker.type(codepoint)) {
            return true;
        }

        if (searching) {
            query += Character.toString(codepoint);
            scroll = targetScroll = 0;
            return true;
        }

        if (editing instanceof TextSetting) {
            draft += Character.toString(codepoint);
            return true;
        }

        return false;
    }

    public boolean key(int code) {
        if (closing) {
            return true;
        }

        if (colorPicker.key(code)) {
            return true;
        }

        if (binding != null) {
            if (code == GLFW.GLFW_KEY_ESCAPE || code == GLFW.GLFW_KEY_DELETE) {
                modules.setBinding(binding, 0);
            } else if (code > 0 && code <= GLFW.GLFW_KEY_LAST) {
                modules.setBinding(binding, code);
            } else {
                return true;
            }

            binding = null;
            return true;
        }

        if (searching) {
            if (code == GLFW.GLFW_KEY_BACKSPACE && !query.isEmpty()) {
                query = query.substring(0, query.offsetByCodePoints(query.length(), -1));
                scroll = targetScroll = 0;
            } else if (code == GLFW.GLFW_KEY_ESCAPE || code == GLFW.GLFW_KEY_ENTER) {
                searching = false;
            }

            return true;
        }

        if (editing == null) {
            return false;
        }

        if (code == GLFW.GLFW_KEY_ESCAPE) {
            editing = null;
        } else if (editing instanceof KeybindSetting bind && code > 0) {
            bind.setValue(code == GLFW.GLFW_KEY_DELETE ? 0 : code);
            editing = null;
        } else if (code == GLFW.GLFW_KEY_BACKSPACE && !draft.isEmpty()) {
            draft = draft.substring(0, draft.offsetByCodePoints(draft.length(), -1));
        } else if (code == GLFW.GLFW_KEY_ENTER) {
            if (editing instanceof TextSetting text) {
                text.setValue(draft);
            }

            editing = null;
        }

        return true;
    }
}
