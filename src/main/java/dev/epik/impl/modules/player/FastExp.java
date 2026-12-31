// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.player;

import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.setting.DragSetting;
import dev.epik.util.input.NativeMouse;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Items;

public final class FastExp extends Module {
    private final DragSetting delay = addSetting(new DragSetting("Delay", 20, 60, 0, 200));
    private long nextUse;
    private int lastTick = Integer.MIN_VALUE;

    public FastExp() {
        super("fast_exp", "Fast EXP", "Throws experience bottles faster while holding use", Category.PLAYER);
    }

    public boolean active(Minecraft client) {
        return isEnabled() && client.player != null && client.level != null && client.gameMode != null
            && client.screen == null && client.isWindowActive() && client.options.keyUse.isDown()
            && !client.player.isSpectator() && client.player.isAlive()
            && (client.player.getMainHandItem().is(Items.EXPERIENCE_BOTTLE)
            || client.player.getOffhandItem().is(Items.EXPERIENCE_BOTTLE));
    }

    public boolean ready(Minecraft client) {
        return active(client) && client.player.tickCount != lastTick && System.nanoTime() >= nextUse;
    }

    public void used(Minecraft client) {
        NativeMouse.mirrorUseClick(client, this);
        lastTick = client.player.tickCount;
        nextUse = System.nanoTime() + (long) (delay.getRandomValue() * 1_000_000);
    }

    @Override
    protected void onDisable() {
        nextUse = 0;
        lastTick = Integer.MIN_VALUE;
    }
}
