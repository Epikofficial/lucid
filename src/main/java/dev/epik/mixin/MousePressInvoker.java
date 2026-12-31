// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MouseHandler.class)
public interface MousePressInvoker {
    @Invoker("onButton")
    void lucid$notifyMouseButton(long window, MouseButtonInfo button, int action);
}
