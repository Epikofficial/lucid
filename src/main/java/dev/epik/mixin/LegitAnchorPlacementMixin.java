// All Rights Reserved © Epik 2026
package dev.epik.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.epik.impl.modules.combat.SafeAnchor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(MultiPlayerGameMode.class)
public abstract class LegitAnchorPlacementMixin {
    @WrapMethod(method = "useItemOn")
    private InteractionResult lucidTrackLegitAnchor(
        LocalPlayer player, InteractionHand hand, BlockHitResult hit, Operation<InteractionResult> original
    ) {
        Minecraft client = Minecraft.getInstance();
        if (!SafeAnchor.legitEnabled() || player != client.player || client.level == null
            || !player.getItemInHand(hand).is(Items.RESPAWN_ANCHOR)) {
            return original.call(player, hand, hit);
        }

        BlockPlaceContext placement = new BlockPlaceContext(player, hand, player.getItemInHand(hand), hit);
        if (!placement.canPlace()) {
            return original.call(player, hand, hit);
        }

        var level = client.level;
        BlockPos position = placement.getClickedPos().immutable();
        boolean alreadyAnchor = level.getBlockState(position).is(Blocks.RESPAWN_ANCHOR);
        InteractionResult result = original.call(player, hand, hit);
        if (!alreadyAnchor && client.level == level && result.consumesAction()
            && level.getBlockState(position).is(Blocks.RESPAWN_ANCHOR)) {
            SafeAnchor.trackLegitAnchor(client, position);
        }

        return result;
    }
}
