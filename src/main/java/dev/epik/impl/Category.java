package dev.epik.impl;

public enum Category {
    MOVEMENT("Movement"),
    COMBAT("Combat"),
    PLAYER("Player"),
    RENDER("Render"),
    WORLD("World"),
    HUD("HUD"),
    DONUT("Donut"),
    CRYSTAL("Crystal"),
    CART("Cart"),
    MACE("Mace"),
    BLATANT("Blatant"),
    MISC("Misc"),
    VISUALS("Visuals"),
    SECURITY("Security"),
    DONUT_SMP("Donut SMP"),
    THEMES("Themes");

    private final String displayName;

    Category(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
