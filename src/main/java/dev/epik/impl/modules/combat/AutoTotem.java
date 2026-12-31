// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.combat;

import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.mixin.ContainerHoverAccessor;
import dev.epik.setting.BooleanSetting;
import dev.epik.setting.DragSetting;
import dev.epik.setting.ModeSetting;
import dev.epik.setting.NumberSetting;
import dev.epik.setting.Setting;
import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Items;

public final class AutoTotem extends Module {
    private final ModeSetting inventoryMode = addSetting(new ModeSetting("Inventory Mode",
        "Totem + Open/Close Inventory", "Totem + Open/Close Inventory", "Totem Only", "Legit"));
    private final BooleanSetting closeInventory = addSetting(new BooleanSetting("Close After Equip", true));
    private final BooleanSetting randomSlot = addSetting(new BooleanSetting("Random Totem Slot", false));
    private final BooleanSetting hotbarRefill = addSetting(new BooleanSetting("Hotbar Totem Refill", false));
    private final NumberSetting totemSlot = addSetting(new NumberSetting("Totem Slot", 1, 1, 9, 1));
    private final DragSetting delay = addSetting(new DragSetting("Swap Delay", 75, 125, 0, 500));
    private final BooleanSetting extraTiming = addSetting(new BooleanSetting("Anti Totem Guard", true));
    private long nextSwap;
    private boolean openedInventory;
    private boolean closePending;
    private boolean swapScheduled;
    private boolean refillPending;
    private boolean longerDelay;
    private int scheduledSlot = -1;
    private long nextLegitSwap;
    private int legitSlot = -1;

    public AutoTotem() {
        super("auto_totem", "Auto Totem", "Automatically moves a totem into your offhand", Category.COMBAT);
    }

    @Override
    public boolean shouldShowSetting(Setting<?> setting) {
        return setting != totemSlot || hotbarRefill.getValue();
    }

    public boolean needsInput(Minecraft client) {
        if (!isEnabled() || client.player == null || client.level == null || client.gameMode == null) {
            return false;
        }

        boolean inventoryOpen = client.screen instanceof InventoryScreen;
        if (client.screen != null && !inventoryOpen) {
            return false;
        }

        String mode = inventoryMode.getValue();
        if (mode.equals("Legit") || !inventoryOpen && mode.equals("Totem Only")) {
            return false;
        }

        if (closePending) {
            return true;
        }

        boolean offhandReady = client.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
        boolean refill = offhandReady && needsHotbarRefill(client);
        if (offhandReady && !refill) {
            return false;
        }

        for (int slot = 9; slot < 45; slot++) {
            if ((!refill || slot != 36 + hotbarIndex())
                && client.player.inventoryMenu.getSlot(slot).getItem().is(Items.TOTEM_OF_UNDYING)) {
                return true;
            }
        }

        return false;
    }

    public void tick(Minecraft client) {
        if (AnchorAura.ownsInput()) {
            return;
        }

        if (!isEnabled() || client.player == null || client.level == null || client.gameMode == null) {
            resetSwap();
            refillPending = false;
            return;
        }

        if (inventoryMode.getValue().equals("Legit")) {
            resetSwap();
            return;
        }

        boolean inventoryOpen = client.screen instanceof InventoryScreen;
        if (client.screen != null && !inventoryOpen) {
            resetSwap();
            return;
        }

        if (closePending) {
            if (openedInventory && closeInventory.getValue() && inventoryOpen) {
                client.player.closeContainer();
            }

            closePending = false;
            openedInventory = false;
            resetSwap();
            return;
        }

        boolean offhandReady = client.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
        boolean refill = offhandReady && needsHotbarRefill(client);
        if (!refill) {
            refillPending = false;
        }
        if (offhandReady && !refill) {
            resetSwap();
            if (openedInventory) {
                closePending = true;
            }
            return;
        }

        ArrayList<Integer> slots = new ArrayList<>();
        for (int slot = 9; slot < 45; slot++) {
            if ((!refill || slot != 36 + hotbarIndex())
                && client.player.inventoryMenu.getSlot(slot).getItem().is(Items.TOTEM_OF_UNDYING)) {
                slots.add(slot);
            }
        }

        if (slots.isEmpty()) {
            resetSwap();
            if (refill) {
                refillPending = false;
                closePending = openedInventory;
            }
            return;
        }

        String mode = inventoryMode.getValue();
        if (!inventoryOpen) {
            resetSwap();
            if (mode.equals("Totem + Open/Close Inventory")) {
                client.setScreen(new InventoryScreen(client.player));
                openedInventory = true;
            }
            return;
        }

        int slot;
        if (swapScheduled && slots.contains(scheduledSlot)) {
            slot = scheduledSlot;
        } else if (randomSlot.getValue()) {
            slot = slots.get(ThreadLocalRandom.current().nextInt(slots.size()));
        } else {
            slot = slots.getFirst();
        }

        if (!swapScheduled || scheduledSlot != slot) {
            schedule(slot);
        }

        if (System.currentTimeMillis() < nextSwap) {
            return;
        }

        swapTotem(client, slot, refill);
        longerDelay = !longerDelay;
        resetSwap();
        closePending = openedInventory && !needsHotbarRefill(client);
    }

    public void frame(Minecraft client) {
        if (!isEnabled() || !inventoryMode.getValue().equals("Legit") || client.player == null
            || client.level == null || client.gameMode == null || !client.isWindowActive()
            || !(client.screen instanceof InventoryScreen)) {
            resetLegitSwap();
            return;
        }

        boolean offhandReady = client.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
        boolean refill = offhandReady && hotbarSlotNeedsTotem(client);
        if (!refill) {
            refillPending = false;
        }
        int slot = offhandReady && !refill ? -1 : hoveredTotemSlot(client);
        if (slot < 0 || (refill && slot == 36 + hotbarIndex())) {
            resetLegitSwap();
            return;
        }

        if (slot != legitSlot) {
            legitSlot = slot;
            nextLegitSwap = System.nanoTime() + (long) (delay.getRandomValue() * 1_000_000);
        }

        if (System.nanoTime() < nextLegitSwap) {
            return;
        }

        swapTotem(client, slot, refill);
        resetLegitSwap();
    }

    private int hotbarIndex() {
        return totemSlot.getValue().intValue() - 1;
    }

    private boolean needsHotbarRefill(Minecraft client) {
        return refillPending && hotbarSlotNeedsTotem(client);
    }

    private boolean hotbarSlotNeedsTotem(Minecraft client) {
        return hotbarRefill.getValue()
            && !client.player.getInventory().getItem(hotbarIndex()).is(Items.TOTEM_OF_UNDYING);
    }

    private void swapTotem(Minecraft client, int source, boolean refill) {
        client.gameMode.handleInventoryMouseClick(client.player.inventoryMenu.containerId, source,
            refill ? hotbarIndex() : 40, ClickType.SWAP, client.player);
        refillPending = !refill && hotbarRefill.getValue();
    }

    private int hoveredTotemSlot(Minecraft client) {
        if (!(client.screen instanceof InventoryScreen screen) || !client.isWindowActive()) {
            return -1;
        }

        double mouseX = client.mouseHandler.xpos() * screen.width / client.getWindow().getScreenWidth();
        double mouseY = client.mouseHandler.ypos() * screen.height / client.getWindow().getScreenHeight();
        Slot hovered = ((ContainerHoverAccessor) screen).lucid$getHoveredSlot(mouseX, mouseY);
        if (hovered == null) {
            return -1;
        }

        for (int slot = 9; slot < 45; slot++) {
            if (client.player.inventoryMenu.getSlot(slot) == hovered
                && hovered.getItem().is(Items.TOTEM_OF_UNDYING)) {
                return slot;
            }
        }

        return -1;
    }

    private void schedule(int slot) {
        long variance = 0;
        if (extraTiming.getValue()) {
            variance = longerDelay ? ThreadLocalRandom.current().nextLong(110, 151)
                                   : ThreadLocalRandom.current().nextLong(0, 21);
        }

        nextSwap = System.currentTimeMillis() + (long) delay.getRandomValue() + variance;
        scheduledSlot = slot;
        swapScheduled = true;
    }

    private void resetSwap() {
        nextSwap = 0;
        scheduledSlot = -1;
        swapScheduled = false;
    }

    private void resetLegitSwap() {
        nextLegitSwap = 0;
        legitSlot = -1;
    }

    @Override
    protected void onDisable() {
        resetSwap();
        resetLegitSwap();
        longerDelay = ThreadLocalRandom.current().nextBoolean();
        closePending = false;
        openedInventory = false;
        refillPending = false;
    }
}
