// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.player;

import dev.epik.impl.Category;
import dev.epik.impl.Module;
import net.minecraft.client.Minecraft;

public final class Sprint extends Module {
    public Sprint() {
        super("sprint", "Sprint", "Automatically sprints while moving forward", Category.MOVEMENT);
    }

    public void tick(Minecraft client) {
        if (!isEnabled() || client.player == null || client.level == null || client.screen != null) {
            return;
        }

        var player = client.player;
        if (!player.isAlive() || player.isSpectator() || player.isPassenger()
            || player.isCrouching() || player.isUsingItem() || player.horizontalCollision
            || !client.options.keyUp.isDown() || !player.input.hasForwardImpulse()
            || !player.getAbilities().mayfly && player.getFoodData().getFoodLevel() <= 6) {
            return;
        }

        if (!player.isSprinting()) {
            player.setSprinting(true);
        }
    }
}
