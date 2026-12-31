// All Rights Reserved © Epik 2026
package dev.epik.util.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class AnchorDamage {
    private static final EquipmentSlot[] ARMOR = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private AnchorDamage() {}

    public static float healthDamage(Minecraft client, Player target, BlockPos anchor) {
        return healthDamage(client, target, anchor, null, null);
    }

    public static float healthDamage(
            Minecraft client,
            Player target,
            BlockPos anchor,
            BlockPos shield,
            VoxelShape shieldShape) {
        return new Profile(client, target).healthDamage(anchor, shield, shieldShape);
    }

    public static final class Profile {
        private final Minecraft client;
        private final Player target;
        private final float armor;
        private final float toughness;
        private final float resistanceFactor;
        private final float protectionFactor;
        private final float absorption;
        private final boolean harmless;

        public Profile(Minecraft client, Player target) {
            this.client = client;
            this.target = target;
            harmless =
                    client.level == null
                            || target.isCreative()
                            || target.isSpectator()
                            || target.getAbilities().invulnerable
                            || client.level.getDifficulty() == Difficulty.PEACEFUL;
            armor = target.getArmorValue();
            toughness = (float) target.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
            var resistance = target.getEffect(MobEffects.RESISTANCE);
            resistanceFactor =
                    resistance == null
                            ? 1
                            : Math.max(0, 1 - (resistance.getAmplifier() + 1) * 0.2f);
            int protection = 0;
            if (!harmless) {
                for (EquipmentSlot slot : ARMOR) {
                    ItemStack stack = target.getItemBySlot(slot);
                    protection += enchantment(client, stack, Enchantments.PROTECTION);
                    protection += enchantment(client, stack, Enchantments.BLAST_PROTECTION) * 2;
                }
            }
            protectionFactor = 1 - Mth.clamp(protection, 0, 20) / 25f;
            absorption = target.getAbsorptionAmount();
        }

        public float healthDamage(BlockPos anchor, BlockPos shield, VoxelShape shieldShape) {
            if (harmless) {
                return 0;
            }
            float damage = blastDamage(client, target, anchor, shield, shieldShape);
            return reduce(damage);
        }

        public float crystalDamage(Vec3 center) {
            return crystalDamage(center, Vec3.ZERO);
        }

        public float crystalDamage(Vec3 center, Vec3 offset) {
            return crystalDamage(center, offset, null, null);
        }

        public float crystalDamage(
                Vec3 center, Vec3 offset, BlockPos shield, VoxelShape shieldShape) {
            if (harmless) {
                return 0;
            }
            return reduce(
                    blastDamage(client, target, center, 12, null, shield, shieldShape, offset));
        }

        private float reduce(float damage) {
            float effectiveArmor =
                    Mth.clamp(armor - damage / (2 + toughness / 4), armor * 0.2f, 20);
            damage *= 1 - effectiveArmor / 25;
            damage *= resistanceFactor;
            damage *= protectionFactor;
            return Math.max(0, damage - absorption);
        }
    }

    public static float blastDamage(Minecraft client, Player target, BlockPos anchor) {
        return blastDamage(client, target, anchor, null, null);
    }

    private static float blastDamage(
            Minecraft client,
            Player target,
            BlockPos anchor,
            BlockPos shield,
            VoxelShape shieldShape) {
        return blastDamage(
                client, target, Vec3.atCenterOf(anchor), 10, anchor, shield, shieldShape);
    }

    private static float blastDamage(
            Minecraft client,
            Player target,
            Vec3 center,
            double radius,
            BlockPos anchor,
            BlockPos shield,
            VoxelShape shieldShape) {
        return blastDamage(client, target, center, radius, anchor, shield, shieldShape, Vec3.ZERO);
    }

    private static float blastDamage(
            Minecraft client,
            Player target,
            Vec3 center,
            double radius,
            BlockPos anchor,
            BlockPos shield,
            VoxelShape shieldShape,
            Vec3 offset) {
        if (client.level == null) {
            return 0;
        }
        double distance =
                Math.sqrt(
                                center.distanceToSqr(
                                        target.getX() + offset.x,
                                        target.getY() + offset.y,
                                        target.getZ() + offset.z))
                        / radius;
        if (distance > 1) {
            return 0;
        }
        double impact =
                (1 - distance)
                        * exposure(client, target, anchor, center, shield, shieldShape, offset);
        float damage = (float) ((impact * impact + impact) * 3.5 * radius + 1);
        if (client.level.getDifficulty() == Difficulty.EASY) {
            damage = Math.min(damage / 2 + 1, damage);
        } else if (client.level.getDifficulty() == Difficulty.HARD) {
            damage *= 1.5f;
        }
        return damage;
    }

    private static int enchantment(
            Minecraft client, ItemStack stack, ResourceKey<Enchantment> key) {
        return EnchantmentHelper.getItemEnchantmentLevel(
                client.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key),
                stack);
    }

    private static float exposure(
            Minecraft client,
            Player target,
            BlockPos anchor,
            Vec3 center,
            BlockPos shield,
            VoxelShape shieldShape,
            Vec3 offset) {
        AABB box = target.getBoundingBox().move(offset);
        double sx = 1 / (box.getXsize() * 2 + 1);
        double sy = 1 / (box.getYsize() * 2 + 1);
        double sz = 1 / (box.getZsize() * 2 + 1);
        double ox = (1 - Math.floor(1 / sx) * sx) / 2;
        double oz = (1 - Math.floor(1 / sz) * sz) / 2;
        var context = CollisionContext.of(target);
        int clear = 0;
        int total = 0;
        for (double x = 0; x <= 1; x += sx) {
            for (double y = 0; y <= 1; y += sy) {
                for (double z = 0; z <= 1; z += sz) {
                    Vec3 point =
                            new Vec3(
                                    Mth.lerp(x, box.minX, box.maxX) + ox,
                                    Mth.lerp(y, box.minY, box.maxY),
                                    Mth.lerp(z, box.minZ, box.maxZ) + oz);
                    boolean blocked =
                            BlockGetter.traverseBlocks(
                                    point,
                                    center,
                                    client.level,
                                    (world, pos) -> {
                                        if (pos.equals(anchor)) {
                                            return null;
                                        }
                                        if (pos.equals(shield) && shieldShape != null) {
                                            return shieldShape.clip(point, center, pos) == null
                                                    ? null
                                                    : Boolean.TRUE;
                                        }
                                        var shape =
                                                world.getBlockState(pos)
                                                        .getCollisionShape(world, pos, context);
                                        return shape.clip(point, center, pos) == null
                                                ? null
                                                : Boolean.TRUE;
                                    },
                                    world -> Boolean.FALSE);
                    if (!blocked) {
                        clear++;
                    }
                    total++;
                }
            }
        }
        return (float) clear / total;
    }
}
