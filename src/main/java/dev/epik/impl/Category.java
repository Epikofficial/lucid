// All Rights Reserved © Epik 2026
package dev.epik.impl;

public enum Category {
    MOVEMENT("Movement"),
    COMBAT("Combat"),
    PLAYER("Player"),
    RENDER("Render"),
    WORLD("World"),
    HUD("HUD"),
    CART("Cart"),
    MACE("Mace"),
    MISC("Misc");

    private final String displayName;

    Category(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
