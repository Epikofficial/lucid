// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.combat;

import dev.epik.client.LucidClient;
import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.impl.modules.mace.AutoMace;
import dev.epik.setting.BooleanSetting;
import dev.epik.setting.DragSetting;
import dev.epik.setting.ModeSetting;
import dev.epik.setting.NumberSetting;
import dev.epik.setting.Setting;
import dev.epik.util.combat.AnchorDamage;
import dev.epik.util.combat.AnchorTargets;
import dev.epik.util.input.NativeMouse;
import dev.epik.util.rotation.RotationManager;
import dev.epik.util.rotation.RotationPriority;
import dev.epik.util.rotation.RotationRaycast;
import dev.epik.util.rotation.RotationSmoother;
import dev.epik.util.rotation.RotationTarget;
import dev.epik.util.rotation.RotationUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;

public final class AnchorAura extends Module {
    private static AnchorAura instance;
    private final NumberSetting explodeSlot =
            addSetting(new NumberSetting("Explode Slot", 1, 1, 9, 1));
    private final DragSetting delay = addSetting(new DragSetting("Delay", 10, 30, 0, 200));
    private final BooleanSetting protect = addSetting(new BooleanSetting("Protect", false));
    private final ModeSetting protectBlock =
            addSetting(
                    new ModeSetting("Protect Block", "Glowstone", "Glowstone", "Obsidian", "Any"));
    private LocalPlayer owner;
    private ClientLevel world;
    private int originalSlot = -1;
    private int selectedSlot = -1;
    private long nextUse;
    private BlockPos charged;
    private BlockPos detonating;
    private LocalPlayer detonationPlayer;
    private ClientLevel detonationWorld;
    private int detonationTick;
    private LocalPlayer actionPlayer;
    private ClientLevel actionWorld;
    private int lastActionTick = Integer.MIN_VALUE;
    private BlockPos protectedAnchor;
    private BlockPos pendingShield;
    private BlockPos pendingAnchor;
    private BlockPos shieldPosition;
    private Block shieldBlock;
    private Block pendingBlock;
    private int shieldAttemptTick;
    private int shieldSequence = -1;
    private int shieldAcknowledged = -1;
    private boolean placingShieldPacket;
    private ClientLevel shieldWorld;
    private PreparedShield preparedShield;
    private BlockPos unprotectedAnchor;
    private BlockPos protectionTarget;
    private int protectionStarted;

    private record Plan(BlockPos position, BlockHitResult hit, int slot, boolean placing) {}

    private record PreparedShield(
            BlockPos anchor, Plan plan, ClientLevel world, Vec3 eye, String mode, Item item) {}

    public AnchorAura() {
        super(
                "anchor_aura",
                "Anchor Aura",
                "Places and detonates anchors near players",
                Category.COMBAT);
        instance = this;
    }

    @Override
    public boolean shouldShowSetting(Setting<?> setting) {
        return setting != protectBlock || protect.getValue();
    }

    public static void beforeInput() {
        if (instance != null && instance.isEnabled()) {
            instance.tick(Minecraft.getInstance());
        }
    }

    public static boolean ownsInput() {
        Minecraft client = Minecraft.getInstance();
        return instance != null
                && instance.isEnabled()
                && instance.owner != null
                && instance.owner == client.player
                && instance.world == client.level;
    }

    public static void observeOutgoing(Packet<?> packet) {
        if (instance != null
                && instance.placingShieldPacket
                && packet instanceof ServerboundUseItemOnPacket interaction) {
            instance.shieldSequence = interaction.getSequence();
        }
    }

    public static void acknowledgePlacement(int sequence) {
        if (instance != null && instance.shieldWorld == Minecraft.getInstance().level) {
            instance.shieldAcknowledged = Math.max(instance.shieldAcknowledged, sequence);
        }
    }

    public void tick(Minecraft client) {
        if (!active(client)) {
            restore(client);
            return;
        }
        if (actionPlayer == client.player
                && actionWorld == client.level
                && lastActionTick == client.player.tickCount) {
            return;
        }
        if (owner != null
                && (owner != client.player
                        || world != client.level
                        || client.player.getInventory().getSelectedSlot() != selectedSlot)) {
            restore(client);
            return;
        }
        Plan plan = findPlan(client);
        if (plan == null) {
            restore(client);
            return;
        }
        float crystalPotential = CrystalAura.potential(client);
        if (crystalPotential > 0) {
            var enemy = AnchorTargets.nearest(client, false);
            BlockPos damagePosition = charged != null && plan.placing() ? charged : plan.position();
            if (enemy != null
                    && crystalPotential
                            > AnchorDamage.healthDamage(client, enemy, damagePosition)) {
                restore(client);
                return;
            }
        }
        if (owner == null) {
            owner = client.player;
            world = client.level;
            originalSlot = client.player.getInventory().getSelectedSlot();
            selectedSlot = originalSlot;
        }
        var serverRotation = RotationManager.serverRotation();
        var hit =
                RotationRaycast.blocks(
                        serverRotation,
                        client.player.blockInteractionRange(),
                        ClipContext.Fluid.NONE);
        boolean aligned = matches(plan, hit);
        var rotation = aligned ? serverRotation : RotationUtils.to(plan.hit().getLocation());
        var target =
                RotationTarget.to(rotation)
                        .smoother(RotationSmoother.instant())
                        .priority(RotationPriority.HIGH)
                        .ticksUntilReset(2)
                        .build();
        if (!RotationManager.requestAndResolve(this, target)) {
            return;
        }
        if (selectedSlot != plan.slot()) {
            selectedSlot = plan.slot();
            client.player.getInventory().setSelectedSlot(selectedSlot);
        }
        if (System.nanoTime() < nextUse) {
            return;
        }
        var actual = RotationManager.packetRotation().orElse(null);
        if (actual == null || !aligned) {
            return;
        }
        var plannedHit =
                actual.equals(serverRotation)
                        ? hit
                        : RotationRaycast.blocks(
                                actual,
                                client.player.blockInteractionRange(),
                                ClipContext.Fluid.NONE);
        if (!matches(plan, plannedHit) || !RotationManager.holdForAction(this, target, actual)) {
            return;
        }
        Item actionItem = client.player.getInventory().getItem(plan.slot()).getItem();
        boolean placingShield =
                protect.getValue()
                        && plan.placing()
                        && charged != null
                        && !plan.position().equals(charged)
                        && client.level.getBlockState(charged).is(Blocks.RESPAWN_ANCHOR);
        boolean chargingAnchor =
                protect.getValue()
                        && !plan.placing()
                        && actionItem == Items.GLOWSTONE
                        && client.level.getBlockState(plan.position()).is(Blocks.RESPAWN_ANCHOR)
                        && client.level
                                        .getBlockState(plan.position())
                                        .getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES)
                                == 0;
        lastActionTick = client.player.tickCount;
        actionPlayer = client.player;
        actionWorld = client.level;
        if (placingShield) {
            if (shieldWorld != client.level) {
                shieldAcknowledged = -1;
            }
            shieldSequence = -1;
            shieldWorld = client.level;
            placingShieldPacket = true;
        }
        boolean accepted;
        try {
            accepted =
                    client.gameMode
                            .useItemOn(client.player, InteractionHand.MAIN_HAND, hit)
                            .consumesAction();
        } finally {
            placingShieldPacket = false;
        }
        nextUse = deadline(delay);
        if (accepted) {
            client.player.swing(InteractionHand.MAIN_HAND);
            NativeMouse.mirrorUseClick(client, this);
            if (chargingAnchor) {
                prepareShield(client, plan.position());
            }
            if (!plan.placing()
                    && plan.position().equals(charged)
                    && client.level.getBlockState(charged).is(Blocks.RESPAWN_ANCHOR)) {
                detonating = charged;
                detonationPlayer = client.player;
                detonationWorld = client.level;
                detonationTick = client.player.tickCount;
            }
            if (placingShield && actionItem instanceof BlockItem blockItem) {
                preparedShield = null;
                pendingAnchor = charged;
                pendingShield = plan.position();
                pendingBlock = blockItem.getBlock();
                shieldAttemptTick = client.player.tickCount;
            }
        } else if (placingShield) {
            preparedShield = null;
            unprotectedAnchor = charged;
        }
    }

    private boolean matches(Plan plan, BlockHitResult hit) {
        return hit != null
                && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().equals(plan.hit().getBlockPos())
                && (!plan.placing() || hit.getDirection() == plan.hit().getDirection());
    }

    private Plan findPlan(Minecraft client) {
        if (detonating != null
                && (detonationPlayer != client.player
                        || detonationWorld != client.level
                        || !client.level.getBlockState(detonating).is(Blocks.RESPAWN_ANCHOR)
                        || client.player.tickCount - detonationTick >= 6)) {
            detonating = null;
            detonationPlayer = null;
            detonationWorld = null;
        }
        if (detonating != null && moving(client)) {
            return null;
        }
        if (unprotectedAnchor != null
                && !client.level.getBlockState(unprotectedAnchor).is(Blocks.RESPAWN_ANCHOR)) {
            unprotectedAnchor = null;
        }
        if (protectedAnchor != null
                && (!client.level.getBlockState(protectedAnchor).is(Blocks.RESPAWN_ANCHOR)
                        || shieldPosition == null
                        || !client.level.getBlockState(shieldPosition).is(shieldBlock))) {
            protectedAnchor = shieldPosition = null;
            shieldBlock = null;
        }
        var enemy = AnchorTargets.nearest(client, false);
        if (enemy == null
                || client.level
                        .environmentAttributes()
                        .getValue(
                                EnvironmentAttributes.RESPAWN_ANCHOR_WORKS,
                                enemy.blockPosition())) {
            return null;
        }
        for (BlockPos anchor : AnchorTargets.nearbyAnchors(client, enemy, detonating)) {
            int charges =
                    client.level
                            .getBlockState(anchor)
                            .getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES);
            if (charges == 0) {
                var hit = AnchorTargets.visibleBlockFace(client, anchor);
                if (hit == null) {
                    continue;
                }
                charged = null;
                if (anchor.equals(unprotectedAnchor)) {
                    unprotectedAnchor = null;
                }
                protectionTarget = null;
                int slot = hotbar(client, Items.GLOWSTONE);
                return slot < 0 ? null : new Plan(anchor, hit, slot, false);
            }
            charged = anchor;
            if (protect.getValue()
                    && !anchor.equals(protectedAnchor)
                    && !anchor.equals(unprotectedAnchor)) {
                if (!anchor.equals(protectionTarget)) {
                    protectionTarget = anchor;
                    protectionStarted = client.player.tickCount;
                }
                if (anchor.equals(pendingAnchor) && pendingShield != null) {
                    if (pendingBlock != null
                            && client.level.getBlockState(pendingShield).is(pendingBlock)) {
                        protectedAnchor = anchor;
                        shieldPosition = pendingShield;
                        shieldBlock = pendingBlock;
                        pendingAnchor = pendingShield = null;
                        pendingBlock = null;
                    } else if ((shieldSequence < 0 || shieldAcknowledged < shieldSequence)
                            && client.player.tickCount - shieldAttemptTick < 4) {
                        return null;
                    } else {
                        pendingAnchor = pendingShield = null;
                        pendingBlock = null;
                        unprotectedAnchor = anchor;
                    }
                }
                if (!anchor.equals(protectedAnchor) && !anchor.equals(unprotectedAnchor)) {
                    Plan shield = takePreparedShield(client, anchor);
                    if (shield == null) {
                        shield = protectionPlan(client, anchor);
                    }
                    if (shield != null && client.player.tickCount - protectionStarted < 8) {
                        return shield;
                    }
                    unprotectedAnchor = anchor;
                }
            }
            int slot = explodeSlot.getValue().intValue() - 1;
            if (client.player.getInventory().getItem(slot).is(Items.GLOWSTONE)
                    || charges < 4 && client.player.getOffhandItem().is(Items.GLOWSTONE)) {
                return null;
            }
            var hit = AnchorTargets.visibleBlockFace(client, anchor);
            if (hit == null) {
                continue;
            }
            return new Plan(anchor, hit, slot, false);
        }
        int slot = hotbar(client, Items.RESPAWN_ANCHOR);
        charged = null;
        if (slot < 0) {
            return null;
        }
        Plan best = null;
        float bestDamage = -1;
        var damageProfile = new AnchorDamage.Profile(client, enemy);
        for (BlockPos position : AnchorTargets.nearbyPositions(enemy)) {
            var hit = AnchorTargets.placementFace(client, position);
            if (hit == null) {
                continue;
            }
            float damage = damageProfile.healthDamage(position, null, null);
            if (damage > bestDamage) {
                bestDamage = damage;
                best = new Plan(position, hit, slot, true);
            }
        }
        return best;
    }

    private Plan protectionPlan(Minecraft client, BlockPos anchor) {
        var slots = new ArrayList<Integer>();
        String blockMode = protectBlock.getValue();
        for (int slot = 0; slot < 9; slot++) {
            var stack = client.player.getInventory().getItem(slot);
            if (!(stack.getItem() instanceof BlockItem)) {
                continue;
            }
            if (blockMode.equals("Glowstone") && !stack.is(Items.GLOWSTONE)) {
                continue;
            }
            if (blockMode.equals("Obsidian") && !stack.is(Items.OBSIDIAN)) {
                continue;
            }
            slots.add(slot);
        }
        if (slots.isEmpty()) {
            return null;
        }

        Vec3 center = Vec3.atCenterOf(anchor);
        double dx = client.player.getX() - center.x;
        double dz = client.player.getZ() - center.z;
        double distance = Math.hypot(dx, dz);
        if (distance < 1e-6) {
            return null;
        }
        var positions = new ArrayList<BlockPos>();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                if (x == 0 && z == 0) {
                    continue;
                }
                double dot = x * dx + z * dz;
                if (dot / (distance * Math.hypot(x, z)) < 0.3826834323650898
                        || 2 * dot < x * x + z * z) {
                    continue;
                }
                positions.add(anchor.offset(x, 0, z));
            }
        }
        positions.sort(
                Comparator.comparingDouble(
                        position -> {
                            int x = position.getX() - anchor.getX();
                            int z = position.getZ() - anchor.getZ();
                            return -(x * dx + z * dz) / Math.hypot(x, z);
                        }));
        for (BlockPos position : positions) {
            for (int slot : slots) {
                var blockItem = (BlockItem) client.player.getInventory().getItem(slot).getItem();
                var shape =
                        blockItem
                                .getBlock()
                                .defaultBlockState()
                                .getCollisionShape(client.level, position);
                if (!Block.isShapeFullBlock(shape)) {
                    continue;
                }
                var hit = AnchorTargets.placementFace(client, position);
                if (hit != null) {
                    return new Plan(position, hit, slot, true);
                }
                break;
            }
        }
        return null;
    }

    private void prepareShield(Minecraft client, BlockPos anchor) {
        Plan plan = protectionPlan(client, anchor);
        if (plan == null) {
            preparedShield = null;
            return;
        }
        Item item = client.player.getInventory().getItem(plan.slot()).getItem();
        preparedShield =
                new PreparedShield(
                        anchor,
                        plan,
                        client.level,
                        client.player.getEyePosition(),
                        protectBlock.getValue(),
                        item);
    }

    private Plan takePreparedShield(Minecraft client, BlockPos anchor) {
        PreparedShield prepared = preparedShield;
        if (prepared == null
                || !prepared.anchor().equals(anchor)
                || prepared.world() != client.level
                || !prepared.eye().equals(client.player.getEyePosition())
                || !prepared.mode().equals(protectBlock.getValue())) {
            preparedShield = null;
            return null;
        }
        var stack = client.player.getInventory().getItem(prepared.plan().slot());
        if (stack.isEmpty()
                || stack.getItem() != prepared.item()
                || !(stack.getItem() instanceof BlockItem blockItem)) {
            preparedShield = null;
            return null;
        }
        var shape =
                blockItem
                        .getBlock()
                        .defaultBlockState()
                        .getCollisionShape(client.level, prepared.plan().position());
        if (!Block.isShapeFullBlock(shape)) {
            preparedShield = null;
            return null;
        }
        BlockHitResult hit = AnchorTargets.placementFace(client, prepared.plan().position());
        if (hit == null) {
            preparedShield = null;
            return null;
        }
        return new Plan(prepared.plan().position(), hit, prepared.plan().slot(), true);
    }

    private int hotbar(Minecraft client, Item item) {
        for (int i = 0; i < 9; i++) {
            if (client.player.getInventory().getItem(i).is(item)) {
                return i;
            }
        }
        return -1;
    }

    private boolean moving(Minecraft client) {
        var input = client.player.input.keyPresses;
        Vec3 velocity = client.player.getDeltaMovement();
        return !client.player.onGround()
                || input.forward()
                || input.backward()
                || input.left()
                || input.right()
                || input.jump()
                || client.options.keyUp.isDown()
                || client.options.keyDown.isDown()
                || client.options.keyLeft.isDown()
                || client.options.keyRight.isDown()
                || client.options.keyJump.isDown()
                || velocity.x * velocity.x + velocity.z * velocity.z > 0.0001;
    }

    private long deadline(DragSetting setting) {
        return System.nanoTime() + (long) (setting.getRandomValue() * 1_000_000);
    }

    private boolean active(Minecraft client) {
        AutoTotem autoTotem = LucidClient.MODULE_MANAGER.getModule(AutoTotem.class);
        return isEnabled()
                && client.player != null
                && client.level != null
                && client.gameMode != null
                && client.screen == null
                && client.isWindowActive()
                && client.player.isAlive()
                && !client.player.isSpectator()
                && !client.player.isUsingItem()
                && client.player.containerMenu == client.player.inventoryMenu
                && !AnchorMacro.hasInputAction()
                && !AutoCrystal.hasInputAction()
                && (autoTotem == null || !autoTotem.needsInput(client))
                && !AutoMace.ownsCombatInput();
    }

    private void restore(Minecraft client) {
        if (owner != null
                && owner == client.player
                && world == client.level
                && client.player.getInventory().getSelectedSlot() == selectedSlot
                && originalSlot >= 0) {
            client.player.getInventory().setSelectedSlot(originalSlot);
        }
        owner = null;
        world = null;
        originalSlot = selectedSlot = -1;
        RotationManager.clear(this);
    }

    @Override
    protected void onDisable() {
        restore(Minecraft.getInstance());
        charged = null;
        detonating = null;
        detonationPlayer = null;
        detonationWorld = null;
        actionPlayer = null;
        actionWorld = null;
        lastActionTick = Integer.MIN_VALUE;
        protectedAnchor = pendingAnchor = pendingShield = null;
        unprotectedAnchor = protectionTarget = null;
        shieldPosition = null;
        shieldBlock = pendingBlock = null;
        preparedShield = null;
        shieldSequence = -1;
        shieldAcknowledged = -1;
        shieldWorld = null;
        placingShieldPacket = false;
        nextUse = 0;
    }
}
