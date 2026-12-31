// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractContainerScreen.class)
public interface ContainerHoverAccessor {
    @Invoker("getHoveredSlot") Slot lucid$getHoveredSlot(double mouseX, double mouseY);
}
