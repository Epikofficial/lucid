// All Rights Reserved © Epik 2026
package dev.epik.util.combat;

import dev.epik.util.rotation.RotationRaycast;
import dev.epik.util.rotation.RotationUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class AnchorTargets {
    private AnchorTargets() {}

    public static Player nearest(Minecraft client, boolean throughWalls) {
        if (client.player == null || client.level == null) {
            return null;
        }
        double range = client.player.blockInteractionRange() + 2;
        Player closest = null;
        double nearest = range * range;
        for (Player player : client.level.players()) {
            if (player == client.player
                    || !player.isAlive()
                    || player.isRemoved()
                    || player.isSpectator()
                    || !player.isPickable()
                    || client.level.getEntity(player.getId()) != player
                    || !throughWalls && !client.player.hasLineOfSight(player)) {
                continue;
            }
            double distance = client.player.distanceToSqr(player);
            if (distance < nearest) {
                closest = player;
                nearest = distance;
            }
        }
        return closest;
    }

    public static AABB predictedBounds(Player player) {
        Vec3 motion =
                new Vec3(
                        player.getX() - player.xo,
                        player.getY() - player.yo,
                        player.getZ() - player.zo);
        return player.getBoundingBox().expandTowards(motion.scale(3)).inflate(0.3);
    }

    public static List<BlockPos> nearbyPositions(Player player) {
        AABB box = player.getBoundingBox();
        AABB predicted = predictedBounds(player);
        Vec3 center = box.getCenter();
        BlockPos min =
                BlockPos.containing(predicted.minX - 1, predicted.minY - 1, predicted.minZ - 1);
        BlockPos max =
                BlockPos.containing(predicted.maxX + 1, predicted.maxY + 1, predicted.maxZ + 1);
        List<BlockPos> positions = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (!new AABB(pos).intersects(box)) {
                positions.add(pos.immutable());
            }
        }
        positions.sort(
                Comparator.comparingDouble(pos -> Vec3.atCenterOf(pos).distanceToSqr(center)));
        return positions;
    }

    public static boolean clearOfPlayers(Minecraft client, BlockPos position) {
        if (client.level == null) {
            return false;
        }
        AABB block = new AABB(position);
        for (Player player : client.level.players()) {
            if (player != client.player
                    && !player.isSpectator()
                    && block.intersects(predictedBounds(player))) {
                return false;
            }
        }
        return true;
    }

    public static List<BlockPos> nearbyAnchors(Minecraft client, Player target) {
        return nearbyAnchors(client, target, null);
    }

    public static List<BlockPos> nearbyAnchors(Minecraft client, Player target, BlockPos ignored) {
        if (client.level == null) {
            return List.of();
        }
        AABB area = target.getBoundingBox().inflate(3);
        Vec3 center = target.getBoundingBox().getCenter();
        List<BlockPos> anchors = new ArrayList<>();
        for (BlockPos pos :
                BlockPos.betweenClosed(
                        BlockPos.containing(area.minX, area.minY, area.minZ),
                        BlockPos.containing(area.maxX, area.maxY, area.maxZ))) {
            if (pos.equals(ignored)) {
                continue;
            }
            if (client.level.getBlockState(pos).is(Blocks.RESPAWN_ANCHOR)
                    && AnchorDamage.blastDamage(client, target, pos) > 1) {
                anchors.add(pos.immutable());
            }
        }
        anchors.sort(
                Comparator.comparing(
                                (BlockPos pos) ->
                                        client.level
                                                        .getBlockState(pos)
                                                        .getValue(
                                                                BlockStateProperties
                                                                        .RESPAWN_ANCHOR_CHARGES)
                                                == 0)
                        .thenComparingDouble(pos -> Vec3.atCenterOf(pos).distanceToSqr(center)));
        return anchors;
    }

    public static BlockHitResult placementFace(Minecraft client, BlockPos position) {
        if (client.player == null || client.level == null) {
            return null;
        }
        double reach = client.player.blockInteractionRange();
        if (new AABB(position).distanceToSqr(client.player.getEyePosition()) > reach * reach
                || !client.level.getBlockState(position).canBeReplaced()
                || !clearOfPlayers(client, position)
                || !client.level.noCollision(null, new AABB(position))) {
            return null;
        }
        Vec3 eyes = client.player.getEyePosition();
        for (Direction direction : Direction.values()) {
            BlockPos support = position.relative(direction);
            var state = client.level.getBlockState(support);
            if (state.canBeReplaced()
                    || isUsable(state)
                    || state.getShape(client.level, support).isEmpty()) {
                continue;
            }
            Vec3 aim =
                    Vec3.atCenterOf(position)
                            .add(
                                    direction.getStepX() * 0.5,
                                    direction.getStepY() * 0.5,
                                    direction.getStepZ() * 0.5);
            var rotation = dev.epik.util.rotation.Rotation.lookingAt(aim, eyes);
            BlockHitResult hit = RotationRaycast.blocks(rotation, reach, ClipContext.Fluid.NONE);
            if (hit != null
                    && hit.getType() == HitResult.Type.BLOCK
                    && hit.getBlockPos().equals(support)
                    && hit.getBlockPos().relative(hit.getDirection()).equals(position)) {
                return hit;
            }
        }
        return null;
    }

    public static boolean isUsable(BlockState state) {
        return state.is(Blocks.RESPAWN_ANCHOR)
                || state.is(BlockTags.DOORS)
                || state.is(BlockTags.TRAPDOORS)
                || state.is(BlockTags.BUTTONS)
                || state.is(BlockTags.FENCE_GATES)
                || state.is(BlockTags.BEDS)
                || state.is(BlockTags.SHULKER_BOXES)
                || state.is(Blocks.CHEST)
                || state.is(Blocks.TRAPPED_CHEST)
                || state.is(Blocks.ENDER_CHEST)
                || state.is(Blocks.BARREL)
                || state.is(Blocks.CRAFTING_TABLE)
                || state.is(Blocks.FURNACE)
                || state.is(Blocks.LEVER)
                || state.is(Blocks.ANVIL)
                || state.is(Blocks.ENCHANTING_TABLE)
                || state.is(Blocks.NOTE_BLOCK)
                || state.is(Blocks.LECTERN);
    }

    public static BlockHitResult visibleBlockFace(Minecraft client, BlockPos position) {
        if (client.player == null || client.level == null) {
            return null;
        }
        Vec3 eyes = client.player.getEyePosition();
        BlockHitResult best = null;
        double distance = Double.POSITIVE_INFINITY;
        for (Direction direction : Direction.values()) {
            Vec3 aim =
                    Vec3.atCenterOf(position)
                            .add(
                                    direction.getStepX() * 0.5,
                                    direction.getStepY() * 0.5,
                                    direction.getStepZ() * 0.5);
            BlockHitResult hit =
                    RotationRaycast.blocks(
                            RotationUtils.to(aim),
                            client.player.blockInteractionRange(),
                            ClipContext.Fluid.NONE);
            if (hit == null
                    || hit.getType() != HitResult.Type.BLOCK
                    || !hit.getBlockPos().equals(position)) {
                continue;
            }
            double candidate = eyes.distanceToSqr(hit.getLocation());
            if (candidate < distance) {
                best = hit;
                distance = candidate;
            }
        }
        return best;
    }
}
