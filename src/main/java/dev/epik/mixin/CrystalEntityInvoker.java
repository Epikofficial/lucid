// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Entity.class)
public interface CrystalEntityInvoker {
    @Invoker("unsetRemoved")
    void lucid$unsetRemoved();
}
