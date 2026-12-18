package dev.epik.impl.modules.combat;

import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.mixin.ContainerHoverAccessor;
import dev.epik.setting.BooleanSetting;
import dev.epik.setting.DragSetting;
import dev.epik.setting.ModeSetting;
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
    private final DragSetting delay = addSetting(new DragSetting("Swap Delay", 75, 125, 0, 500));
    private final BooleanSetting extraTiming = addSetting(new BooleanSetting("Anti Totem Guard", true));
    private long nextSwap;
    private boolean openedInventory;
    private boolean closePending;
    private boolean swapScheduled;
    private boolean longerDelay;
    private int scheduledSlot = -1;
    private long nextLegitSwap;
    private int legitSlot = -1;

    public AutoTotem() {
        super("auto_totem", "Auto Totem", "Automatically moves a totem into your offhand", Category.COMBAT);
    }

    public void tick(Minecraft client) {
        if (!isEnabled() || client.player == null || client.level == null || client.gameMode == null) {
            resetSwap();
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

        if (client.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) {
            resetSwap();
            if (openedInventory) {
                closePending = true;
            }
            return;
        }

        ArrayList<Integer> slots = new ArrayList<>();
        for (int slot = 9; slot < 45; slot++) {
            if (client.player.inventoryMenu.getSlot(slot).getItem().is(Items.TOTEM_OF_UNDYING)) {
                slots.add(slot);
            }
        }

        if (slots.isEmpty()) {
            resetSwap();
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

        client.gameMode.handleInventoryMouseClick(
            client.player.inventoryMenu.containerId, slot, 40, ClickType.SWAP, client.player);
        longerDelay = !longerDelay;
        resetSwap();
        closePending = openedInventory;
    }

    public void frame(Minecraft client) {
        if (!isEnabled() || !inventoryMode.getValue().equals("Legit") || client.player == null
            || client.level == null || client.gameMode == null || !client.isWindowActive()
            || !(client.screen instanceof InventoryScreen)
            || client.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) {
            resetLegitSwap();
            return;
        }

        int slot = hoveredTotemSlot(client);
        if (slot < 0) {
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

        client.gameMode.handleInventoryMouseClick(
            client.player.inventoryMenu.containerId, slot, 40, ClickType.SWAP, client.player
        );
        resetLegitSwap();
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
    }
}
