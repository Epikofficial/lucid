// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.cart;

import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.util.input.NativeMouse;
import dev.epik.impl.modules.combat.AnchorAura;
import dev.epik.impl.modules.combat.AnchorMacro;
import dev.epik.impl.modules.combat.AutoCrystal;
import dev.epik.impl.modules.combat.CrystalAura;
import dev.epik.impl.modules.mace.AutoMace;
import dev.epik.setting.ModeSetting;
import dev.epik.util.RotationUtil;
import dev.epik.util.rotation.RotationManager;
import dev.epik.util.rotation.Rotation;
import dev.epik.util.rotation.RotationSmoother;
import dev.epik.util.rotation.RotationUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;


public final class AutoCart extends Module {
    private static final Minecraft mc = Minecraft.getInstance();
    private static final int MIN_BOW_DRAW_TICKS = 4;
    private static final int MAX_BOW_DRAW_TICKS = 12;
    private static AutoCart instance;
    private final ModeSetting mode = addSetting(new ModeSetting("Mode", "Bow Cart", "Bow Cart", "XBow"));
    private final ModeSetting trigger = addSetting(
        new ModeSetting("Trigger", "Keybind", "Always On", "Keybind")
    );
    private final ModeSetting placement = addSetting(
        new ModeSetting("Placement", "Crosshair", "Crosshair", "Most Damage")
    );
    private Phase phase = Phase.IDLE;
    private boolean requiresTarget = true;
    private Player target;
    private Vec3 targetPosition;
    private Vec3 targetPlacementOffset;
    private Plan plan;
    private int originalSlot = -1;
    private int ownedSlot = -1;
    private int startTick;
    private int lastActionTick = -1;
    private int nextAttemptTick;
    private long rotationRevision = -1;
    private float shotYaw;
    private float shotPitch;
    private int shotFlightTicks;
    private int shotTick;
    private int bowSlot = -1;
    private int bowDrawTicks;
    private int crossbowSlot = -1;
    private int cartPlacedTick;
    private boolean drawStarted;
    private boolean bowCommitted;
    private MinecartTNT placedCart;
    private int cancelledDrawSlot = -1;
    private int cancelledDrawRestoreSlot = -1;
    private int cancelledDrawRestoreTick;
    private net.minecraft.client.player.LocalPlayer cancelledDrawPlayer;
    private net.minecraft.client.multiplayer.ClientLevel cancelledDrawWorld;
    private boolean shotValid;
    private Phase readyPhase;
    private BlockHitResult readyHit;
    private int readySlot = -1;
    private boolean dispatchingAction;
    private boolean inputActionSeen;
    private net.minecraft.client.player.LocalPlayer sequencePlayer;
    private net.minecraft.client.multiplayer.ClientLevel sequenceWorld;

    private enum Phase {
        IDLE, DRAW, RELEASE, RETRY_BOW, RAIL, FIRE, CART, CONFIRM_CART, SHOOT, WAIT, RELOAD, FINISH_RELOAD
    }

    private record Plan(BlockPos rail, BlockPos fire, double score) {}

    public AutoCart() {
        super("auto_cart", "Auto Cart", "Performs bow and crossbow TNT minecart combos", Category.CART);
        instance = this;
    }

    @Override
    protected void onEnable() {
        if (!available() || !acquire()) {
            if (trigger.getValue().equals("Keybind")) {
                disable();
            }
        }
    }

    @Override
    protected void onDisable() {
        NativeMouse.cancelHold(this);
        if (sequencePlayer == mc.player && sequenceWorld == mc.level && mc.player != null) {
            boolean cancelDraw = (phase == Phase.DRAW || phase == Phase.RELEASE || phase == Phase.RELOAD
                || phase == Phase.FINISH_RELOAD) && mc.player.isUsingItem();
            if (cancelDraw) {
                mc.player.stopUsingItem();
            }
            if (mc.player.getInventory().getSelectedSlot() == ownedSlot && originalSlot >= 0) {
                if (cancelDraw && originalSlot == ownedSlot) {
                    queueDrawReset(originalSlot);
                } else {
                    mc.player.getInventory().setSelectedSlot(originalSlot);
                }
            }
        }
        if (rotationRevision == RotationUtil.getRotationRevision()) {
            RotationUtil.startSmoothReturn();
        }
        phase = Phase.IDLE;
        target = null;
        targetPosition = null;
        targetPlacementOffset = null;
        plan = null;
        originalSlot = -1;
        ownedSlot = -1;
        sequencePlayer = null;
        sequenceWorld = null;
        rotationRevision = -1;
        drawStarted = false;
        bowCommitted = false;
        bowSlot = -1;
        bowDrawTicks = 0;
        crossbowSlot = -1;
        placedCart = null;
        clearReadyAction();
    }

    public static boolean ownsInput() {
        return instance != null && instance.isEnabled() && mc.player != null
            && (instance.phase != Phase.IDLE || instance.lastActionTick == mc.player.tickCount);
    }

    public static boolean holdsBow() {
        return ownsInput() && (instance.phase == Phase.DRAW || instance.phase == Phase.RELEASE
            || instance.phase == Phase.RELOAD || instance.phase == Phase.FINISH_RELOAD);
    }

    public static void onFrame() {
        if (instance != null && instance.isEnabled()) {
            instance.prepare();
        }
    }

    public static void beforeInput() {
        if (instance == null) {
            return;
        }
        instance.restoreCancelledDraw();
        if (instance.isEnabled()) {
            instance.commit();
        }
    }

    private void restoreCancelledDraw() {
        if (cancelledDrawRestoreSlot < 0) {
            return;
        }
        if (mc.player != cancelledDrawPlayer || mc.level != cancelledDrawWorld) {
            cancelledDrawRestoreSlot = -1;
            cancelledDrawPlayer = null;
            cancelledDrawWorld = null;
            return;
        }
        if (mc.player.tickCount < cancelledDrawRestoreTick) {
            return;
        }
        if (mc.player.getInventory().getSelectedSlot() == cancelledDrawSlot) {
            mc.player.getInventory().setSelectedSlot(cancelledDrawRestoreSlot);
            if (phase == Phase.RETRY_BOW) {
                ownedSlot = cancelledDrawRestoreSlot;
            }
        }
        cancelledDrawRestoreSlot = -1;
        cancelledDrawPlayer = null;
        cancelledDrawWorld = null;
    }

    private void queueDrawReset(int restoreSlot) {
        cancelledDrawSlot = (restoreSlot + 1) % 9;
        cancelledDrawRestoreSlot = restoreSlot;
        cancelledDrawRestoreTick = mc.player.tickCount + 2;
        cancelledDrawPlayer = mc.player;
        cancelledDrawWorld = mc.level;
        mc.player.getInventory().setSelectedSlot(cancelledDrawSlot);
    }

    private void retryBowDraw() {
        NativeMouse.cancelHold(this);
        mc.player.stopUsingItem();
        queueDrawReset(bowSlot);
        ownedSlot = cancelledDrawSlot;
        drawStarted = false;
        phase = Phase.RETRY_BOW;
        clearReadyAction();
    }

    private boolean prepareBowRetry() {
        if (cancelledDrawRestoreSlot >= 0) {
            return false;
        }
        if (requiresTarget && (target == null || !target.isAlive() || target.isRemoved()
            || target.distanceToSqr(mc.player) > 64)) {
            finish();
            return false;
        }
        Plan updated;
        if (!requiresTarget) {
            updated = nearbyCrosshairPlan(plan.rail, null);
        } else if (placement.getValue().equals("Most Damage")) {
            updated = choosePlan(target);
        } else {
            BlockPos origin = BlockPos.containing(target.position().add(targetPlacementOffset));
            updated = nearbyCrosshairPlan(origin, target);
        }
        if (updated == null) {
            return false;
        }
        plan = updated;
        bowDrawTicks = 0;
        bowSlot = weaponSlot();
        if (bowSlot < 0 || !solveShot()) {
            return false;
        }
        phase = Phase.DRAW;
        return true;
    }

    public static void onOutgoingPacket(Packet<?> packet) {
        if (instance == null || !instance.isEnabled()) {
            return;
        }
        if (packet instanceof ServerboundMovePlayerPacket
            || packet instanceof ServerboundClientTickEndPacket) {
            instance.inputActionSeen = false;
        } else if (!instance.dispatchingAction && (packet instanceof ServerboundInteractPacket
            || packet instanceof ServerboundUseItemOnPacket || packet instanceof ServerboundUseItemPacket
            || packet instanceof ServerboundPlayerActionPacket)) {
            instance.inputActionSeen = true;
        }
    }

    private boolean available() {
        return mc.player != null && mc.level != null && mc.gameMode != null
            && mc.player.isAlive() && !mc.player.isSpectator() && mc.screen == null
            && mc.isWindowActive() && !mc.isPaused();
    }

    private boolean crossbow() {
        return mode.getValue().equals("XBow");
    }

    private void prepare() {
        clearReadyAction();
        if (!available()) {
            return;
        }
        if (phase == Phase.IDLE) {
            if (mc.player.tickCount < nextAttemptTick) {
                return;
            }
            if (!acquire()) {
                if (trigger.getValue().equals("Keybind")) {
                    disable();
                }
                return;
            }
        }
        if (!sequenceValid()) {
            finish();
            return;
        }
        if (phase == Phase.RETRY_BOW && !prepareBowRetry()) {
            return;
        }
        if (phase == Phase.WAIT) {
            if (mc.player.tickCount >= shotTick + shotFlightTicks + 3) {
                if (crossbow()) {
                    phase = Phase.RELOAD;
                    drawStarted = false;
                } else {
                    finish();
                }
            }
            return;
        }
        if (phase == Phase.CONFIRM_CART) {
            placedCart = findPlacedCart();
            if (placedCart != null) {
                phase = Phase.WAIT;
            } else if (mc.player.tickCount - cartPlacedTick >= 12) {
                finish();
            }
            return;
        }
        if (phase == Phase.RELOAD || phase == Phase.FINISH_RELOAD) {
            prepareReload();
            return;
        }
        if (!crossbow() && (phase == Phase.RAIL || phase == Phase.CART)
            && mc.player.tickCount >= shotTick + shotFlightTicks) {
            finish();
            return;
        }
        if ((phase == Phase.DRAW || phase == Phase.RELEASE) && drawStarted && !usingBow()) {
            retryBowDraw();
            return;
        }
        if ((phase == Phase.DRAW || phase == Phase.RELEASE) && usingBow()
            && mc.player.getTicksUsingItem() > MAX_BOW_DRAW_TICKS) {
            retryBowDraw();
            return;
        }
        if (phase == Phase.DRAW && usingBow() && mc.player.getTicksUsingItem() >= bowDrawTicks) {
            phase = Phase.RELEASE;
        }
        if (phase == Phase.RELEASE && lastActionTick != mc.player.tickCount && !inputActionSeen
            && !AnchorMacro.hasInputAction() && !AutoCrystal.hasInputAction()
            && !AutoMace.ownsCombatInput() && bowShotReady()) {
            readySlot = bowSlot;
            readyPhase = Phase.RELEASE;
            return;
        }
        if (!crossbow() && (phase == Phase.DRAW || phase == Phase.RELEASE) && !refreshBowPlan()) {
            return;
        }
        if (phase == Phase.RAIL && isRail(plan.rail)) {
            phase = crossbow() ? Phase.FIRE : Phase.CART;
        }
        if (phase == Phase.FIRE && mc.level.getBlockState(plan.fire).is(Blocks.FIRE)) {
            phase = Phase.CART;
        }
        if (phase == Phase.DRAW || phase == Phase.RELEASE || phase == Phase.SHOOT) {
            shotValid = solveShot();
            RotationUtil.setSilentRotation(shotYaw, shotPitch);
        } else if (phase == Phase.RAIL || phase == Phase.CART || phase == Phase.FIRE) {
            BlockPos cell = phase == Phase.FIRE ? plan.fire : plan.rail;
            aim(placementAim(cell, phase == Phase.CART));
        } else {
            return;
        }
        RotationUtil.requestMovementConsistency();
        rotationRevision = RotationUtil.getRotationRevision();

        if (lastActionTick == mc.player.tickCount || inputActionSeen || AnchorMacro.hasInputAction()
            || AutoCrystal.hasInputAction() || AutoMace.ownsCombatInput()) {
            return;
        }
        if (phase == Phase.DRAW) {
            if (!drawStarted && !mc.player.isUsingItem()) {
                readySlot = bowSlot;
                readyPhase = phase;
            }
            return;
        }
        if (phase == Phase.RELEASE || phase == Phase.SHOOT) {
            boolean aligned = phase == Phase.RELEASE ? bowShotReady() : shotValid && shotAligned();
            if (aligned) {
                readySlot = phase == Phase.SHOOT ? weaponSlot() : ownedSlot;
                readyPhase = phase;
            }
            return;
        }
        BlockPos cell = phase == Phase.FIRE ? plan.fire : plan.rail;
        if (!clearPlacement(plan.rail) || phase == Phase.FIRE
            && !mc.level.getEntities((net.minecraft.world.entity.Entity) null,
                new AABB(cell), entity -> entity instanceof Player).isEmpty()) {
            if (crossbow()) {
                finish();
            }
            return;
        }
        if (phase == Phase.CART && !isRail(plan.rail)) {
            return;
        }
        readyHit = placementHit(cell, phase == Phase.CART);
        if (readyHit == null) {
            return;
        }
        readySlot = phase == Phase.RAIL ? railSlot()
            : phase == Phase.FIRE ? slot(Items.FLINT_AND_STEEL) : slot(Items.TNT_MINECART);
        readyPhase = phase;
    }

    private boolean sequenceValid() {
        if (sequencePlayer != mc.player || sequenceWorld != mc.level
            || mc.player.tickCount - startTick > 180
            || mc.player.getInventory().getSelectedSlot() != ownedSlot) {
            return false;
        }
        if (!requiresTarget || !crossbow() && bowCommitted || phase == Phase.WAIT
            || phase == Phase.CONFIRM_CART || phase == Phase.RELOAD || phase == Phase.FINISH_RELOAD) {
            return true;
        }
        return target != null && target.isAlive() && !target.isRemoved()
            && target.distanceToSqr(mc.player) <= 64;
    }

    private void clearReadyAction() {
        readyPhase = null;
        readyHit = null;
        readySlot = -1;
    }

    private boolean usingBow() {
        return mc.player.isUsingItem() && mc.player.getUsedItemHand() == InteractionHand.MAIN_HAND
            && mc.player.getUseItem().is(Items.BOW)
            && mc.player.getInventory().getSelectedSlot() == bowSlot;
    }

    private void prepareReload() {
        if (crossbowSlot < 0) {
            finish();
            return;
        }

        ItemStack stack = mc.player.getInventory().getItem(crossbowSlot);
        if (!stack.is(Items.CROSSBOW)) {
            finish();
            return;
        }
        if (net.minecraft.world.item.CrossbowItem.isCharged(stack)) {
            if (!mc.player.isUsingItem()) {
                finish();
                return;
            }
            phase = Phase.FINISH_RELOAD;
            if (lastActionTick != mc.player.tickCount && !inputActionSeen) {
                readySlot = crossbowSlot;
                readyPhase = phase;
            }
            return;
        }
        if (drawStarted) {
            if (!mc.player.isUsingItem() || mc.player.getUsedItemHand() != InteractionHand.MAIN_HAND
                || !mc.player.getUseItem().is(Items.CROSSBOW)) {
                finish();
            }
            return;
        }
        if (mc.player.getProjectile(stack).isEmpty()) {
            finish();
            return;
        }
        if (lastActionTick != mc.player.tickCount && !inputActionSeen) {
            readySlot = crossbowSlot;
            readyPhase = Phase.RELOAD;
        }
    }

    private MinecartTNT findPlacedCart() {
        for (var entity : mc.level.getEntities((net.minecraft.world.entity.Entity) null,
            cartBounds(plan.rail).inflate(0.5), candidate -> candidate instanceof MinecartTNT)) {
            return (MinecartTNT) entity;
        }
        return null;
    }

    private Vec3 placementAim(BlockPos cell, boolean cart) {
        if (!cart) {
            return Vec3.atBottomCenterOf(cell);
        }

        var shape = mc.level.getBlockState(cell).getShape(mc.level, cell);
        if (shape.isEmpty()) {
            return Vec3.atBottomCenterOf(cell);
        }
        return shape.bounds().getCenter().add(cell.getX(), cell.getY(), cell.getZ());
    }

    private double railHeight(BlockPos pos) {
        var state = mc.level.getBlockState(pos);
        if (state.getBlock() instanceof BaseRailBlock rail
            && state.getValue(rail.getShapeProperty()).isSlope()) {
            return 0.5625;
        }
        return 0.0625;
    }

    private AABB cartBounds(BlockPos pos) {
        Vec3 bottom = Vec3.atBottomCenterOf(pos).add(0, railHeight(pos), 0);
        return new AABB(bottom.x - 0.49, bottom.y, bottom.z - 0.49,
            bottom.x + 0.49, bottom.y + 0.7, bottom.z + 0.49);
    }

    private boolean acquire() {
        if (mc.player.isUsingItem() || cancelledDrawRestoreSlot >= 0) {
            return false;
        }
        if (AnchorAura.ownsInput() || CrystalAura.ownsInput() || AnchorMacro.hasInputAction()
            || AutoCrystal.hasInputAction() || AutoMace.isCommittedToTarget()) {
            return false;
        }
        requiresTarget = !trigger.getValue().equals("Keybind") || !placement.getValue().equals("Crosshair");
        Plan best = null;
        Player opponent = null;
        if (!requiresTarget) {
            best = choosePlan(null);
        } else {
            for (Player player : mc.level.players()) {
                if (player == mc.player || !player.isAlive() || player.isSpectator()
                    || player.distanceToSqr(mc.player) > 36) {
                    continue;
                }
                Plan candidate = choosePlan(player);
                if (candidate != null && (best == null || candidate.score > best.score)) {
                    best = candidate;
                    opponent = player;
                }
            }
        }
        if (best == null || weaponSlot() < 0 || slot(Items.TNT_MINECART) < 0
            || !isRail(best.rail) && railSlot() < 0 || crossbow() && slot(Items.FLINT_AND_STEEL) < 0) {
            return false;
        }
        plan = best;
        target = opponent;
        targetPosition = target == null ? null : target.position();
        targetPlacementOffset = target == null ? null : Vec3.atBottomCenterOf(plan.rail).subtract(targetPosition);
        bowDrawTicks = 0;
        shotValid = solveShot();
        if (!shotValid) {
            plan = null;
            target = null;
            return false;
        }
        sequencePlayer = mc.player;
        sequenceWorld = mc.level;
        originalSlot = mc.player.getInventory().getSelectedSlot();
        ownedSlot = originalSlot;
        startTick = mc.player.tickCount;
        bowSlot = crossbow() ? -1 : weaponSlot();
        crossbowSlot = crossbow() ? weaponSlot() : -1;
        drawStarted = false;
        phase = crossbow() ? Phase.RAIL : Phase.DRAW;
        return true;
    }

    private Plan choosePlan(Player player) {
        if (placement.getValue().equals("Crosshair")) {
            return crosshairPlan(player);
        }
        var candidates = new ArrayList<Plan>();
        BlockPos center = player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-3, -2, -3), center.offset(3, 1, 3))) {
            Plan candidate = evaluate(pos.immutable(), player);
            if (candidate != null) {
                candidates.add(candidate);
            }
        }
        candidates.sort(Comparator.comparingDouble(Plan::score).reversed());
        for (Plan candidate : candidates) {
            Plan usable = usableShotPlan(candidate);
            if (usable != null) {
                return usable;
            }
        }
        return null;
    }

    private boolean hasShotTrajectory(Plan candidate) {
        Plan previousPlan = plan;
        int previousDraw = bowDrawTicks;
        plan = candidate;
        bowDrawTicks = 0;
        boolean valid = solveShot();
        plan = previousPlan;
        bowDrawTicks = previousDraw;
        return valid;
    }

    private Plan usableShotPlan(Plan candidate) {
        if (candidate == null) {
            return null;
        }
        if (hasShotTrajectory(candidate)) {
            return candidate;
        }
        if (!crossbow()) {
            return null;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos fire = candidate.rail.relative(direction);
            if (fire.equals(candidate.fire) || !validFireCell(candidate.rail, fire)) {
                continue;
            }
            Plan alternative = new Plan(candidate.rail, fire, candidate.score);
            if (hasShotTrajectory(alternative)) {
                return alternative;
            }
        }
        return null;
    }

    private boolean refreshBowPlan() {
        if (bowCommitted || !requiresTarget) {
            return true;
        }
        Vec3 position = target.position();
        if (position.distanceToSqr(targetPosition) <= 0.5625 && clearPlacement(plan.rail)
            && reachable(placementAim(plan.rail, isRail(plan.rail)))) {
            return true;
        }

        Plan updated;
        if (placement.getValue().equals("Most Damage")) {
            updated = choosePlan(target);
        } else {
            BlockPos origin = BlockPos.containing(position.add(targetPlacementOffset));
            updated = nearbyCrosshairPlan(origin, target);
        }
        if (updated == null) {
            if (usingBow() && mc.player.getTicksUsingItem() > MAX_BOW_DRAW_TICKS) {
                finish();
                return false;
            }
            return evaluate(plan.rail, target) != null;
        }
        plan = updated;
        targetPosition = position;
        if (!drawStarted) {
            bowDrawTicks = 0;
        }
        return true;
    }

    private Plan crosshairPlan(Player player) {
        BlockPos origin;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            origin = isRail(hit.getBlockPos()) ? hit.getBlockPos()
                : hit.getBlockPos().relative(hit.getDirection());
            Plan direct = usableShotPlan(evaluate(origin, player));
            if (direct != null) {
                return direct;
            }
        } else if (mc.hitResult instanceof EntityHitResult hit
            && hit.getEntity() instanceof Player aimedPlayer && (player == null || aimedPlayer == player)) {
            origin = aimedPlayer.blockPosition();
        } else if (!crossbow() && player != null) {
            origin = player.blockPosition();
        } else {
            return null;
        }

        return nearbyCrosshairPlan(origin, player);
    }

    private Plan nearbyCrosshairPlan(BlockPos origin, Player player) {
        Plan direct = usableShotPlan(evaluate(origin, player));
        if (direct != null) {
            return direct;
        }

        var candidates = new ArrayList<Plan>();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-3, -2, -3), origin.offset(3, 1, 3))) {
            Plan candidate = evaluate(pos.immutable(), player);
            if (candidate != null) {
                candidates.add(candidate);
            }
        }
        candidates.sort(Comparator.comparingDouble(candidate ->
            Vec3.atBottomCenterOf(candidate.rail).distanceToSqr(Vec3.atBottomCenterOf(origin))));
        for (Plan candidate : candidates) {
            Plan usable = usableShotPlan(candidate);
            if (usable != null) {
                return usable;
            }
        }
        return null;
    }

    private Plan evaluate(BlockPos pos, Player player) {
        if (!clearPlacement(pos) || !reachable(Vec3.atBottomCenterOf(pos))) {
            return null;
        }
        BlockPos fire = crossbow() ? fireCell(pos) : null;
        if (crossbow() && fire == null) {
            return null;
        }
        if (player == null) {
            return requiresTarget ? null : new Plan(pos, fire, 0);
        }
        Vec3 blast = Vec3.atBottomCenterOf(pos).add(0, 0.35, 0);
        double distance = player.position().distanceTo(blast);
        if (distance > 5) {
            return null;
        }
        double exposure = 0;
        AABB box = player.getBoundingBox();
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 3; y++) {
                for (int z = 0; z < 3; z++) {
                    Vec3 point = new Vec3(box.minX + box.getXsize() * x / 2,
                        box.minY + box.getYsize() * y / 2, box.minZ + box.getZsize() * z / 2);
                    if (clearRay(blast, point)) {
                        exposure += 1.0 / 27;
                    }
                }
            }
        }
        double impact = (1 - distance / 8) * exposure;
        if (impact <= 0) {
            return null;
        }
        return new Plan(pos, fire, (impact * impact + impact) * 28 + (isRail(pos) ? 0.01 : 0));
    }

    private boolean clearPlacement(BlockPos pos) {
        if (!isRail(pos) && !mc.level.getBlockState(pos).canBeReplaced()) {
            return false;
        }
        if (!mc.level.getBlockState(pos.below()).isFaceSturdy(mc.level, pos.below(), Direction.UP)) {
            return false;
        }
        AABB space = cartBounds(pos);
        return mc.level.getEntities((net.minecraft.world.entity.Entity) null, space,
            entity -> !entity.isSpectator() && entity.isAlive()
                && (entity instanceof LivingEntity || entity instanceof AbstractMinecart)).isEmpty();
    }

    private BlockPos fireCell(BlockPos rail) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos pos = rail.relative(direction);
            if (validFireCell(rail, pos)) {
                return pos;
            }
        }
        return null;
    }

    private boolean validFireCell(BlockPos rail, BlockPos pos) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 end = Vec3.atBottomCenterOf(rail).add(0, 0.35, 0);
        return new AABB(pos).clip(eye, end).isPresent() && reachable(Vec3.atBottomCenterOf(pos))
            && (mc.level.getBlockState(pos).isAir() || mc.level.getBlockState(pos).is(Blocks.FIRE))
            && mc.level.getBlockState(pos.below()).isFaceSturdy(mc.level, pos.below(), Direction.UP)
            && mc.level.getEntities((net.minecraft.world.entity.Entity) null, new AABB(pos),
                entity -> entity instanceof Player).isEmpty();
    }

    private void commit() {
        prepare();
        if (!isEnabled() || !available() || readyPhase == null || readyPhase != phase) {
            return;
        }

        Phase action = readyPhase;
        int selectedSlot = readySlot;
        BlockHitResult hit = readyHit;
        clearReadyAction();

        if (mc.gameMode.isDestroying()) {
            mc.gameMode.stopDestroyBlock();
            lastActionTick = mc.player.tickCount;
            return;
        }
        if (!select(selectedSlot)) {
            return;
        }

        dispatchingAction = true;
        try {
            if (action == Phase.DRAW) {
                useItem();
                drawStarted = usingBow();
                bowCommitted |= drawStarted;
                if (drawStarted) {
                    NativeMouse.mirrorUseHold(mc, this);
                } else {
                    finish();
                }
                return;
            }
            if (action == Phase.RELOAD) {
                useItem();
                drawStarted = mc.player.isUsingItem();
                if (drawStarted) {
                    NativeMouse.mirrorUseHold(mc, this);
                } else {
                    finish();
                }
                return;
            }
            if (action == Phase.FINISH_RELOAD) {
                mc.gameMode.releaseUsingItem(mc.player);
                NativeMouse.cancelHold(this);
                lastActionTick = mc.player.tickCount;
                finish();
                return;
            }
            if (action == Phase.RELEASE) {
                mc.gameMode.releaseUsingItem(mc.player);
                NativeMouse.cancelHold(this);
                lastActionTick = mc.player.tickCount;
                shotTick = mc.player.tickCount;
                phase = Phase.RAIL;
                prepare();
                return;
            }
            if (action == Phase.SHOOT) {
                useItem();
                NativeMouse.mirrorUseClick(mc, this);
                shotTick = mc.player.tickCount;
                phase = Phase.WAIT;
                return;
            }

            var result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
            lastActionTick = mc.player.tickCount;
            if (!result.consumesAction()) {
                if (crossbow()) {
                    finish();
                }
                return;
            }
            mc.player.swing(InteractionHand.MAIN_HAND);
            NativeMouse.mirrorUseClick(mc, this);
            if (action == Phase.CART) {
                cartPlacedTick = mc.player.tickCount;
                phase = crossbow() ? Phase.SHOOT : Phase.CONFIRM_CART;
            }
        } finally {
            dispatchingAction = false;
        }
    }

    private BlockHitResult placementHit(BlockPos cell, boolean cart) {
        var rotation = RotationManager.serverRotation();
        return placementHit(cell, cart, rotation.yaw(), rotation.pitch());
    }

    private BlockHitResult placementHit(BlockPos cell, boolean cart, float yaw, float pitch) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 end = eye.add(Vec3.directionFromRotation(pitch, yaw).scale(mc.player.blockInteractionRange()));
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, end,
            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        BlockPos support = cart ? cell : cell.below();
        if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(support)
            || !cart && hit.getDirection() != Direction.UP) {
            return null;
        }
        return hit;
    }

    private boolean solveShot() {
        if (crossbow()) {
            return solveShotForDraw(0);
        }
        if ((phase == Phase.DRAW || phase == Phase.RELEASE) && usingBow()) {
            int nextDrawTicks = Math.max(bowDrawTicks, mc.player.getTicksUsingItem() + 1);
            return solveShotForDraw(Math.min(nextDrawTicks, MAX_BOW_DRAW_TICKS));
        }
        if (bowDrawTicks > 0) {
            boolean valid = solveShotForDraw(bowDrawTicks);
            if (valid || drawStarted) {
                return valid;
            }
            bowDrawTicks = 0;
        }

        float bestError = Float.MAX_VALUE;
        float bestYaw = 0;
        float bestPitch = 0;
        int bestFlight = 0;
        int bestDraw = 0;
        for (int draw = minimumBowDraw(); draw <= 7; draw++) {
            if (!solveShotForDraw(draw)) {
                continue;
            }
            float error = Math.abs(shotPitch - directBowPitch());
            if (error < bestError) {
                bestError = error;
                bestYaw = shotYaw;
                bestPitch = shotPitch;
                bestFlight = shotFlightTicks;
                bestDraw = draw;
            }
        }
        if (bestDraw == 0) {
            return false;
        }
        bowDrawTicks = bestDraw;
        shotYaw = bestYaw;
        shotPitch = bestPitch;
        shotFlightTicks = bestFlight;
        return true;
    }

    private boolean solveShotForDraw(int drawTicks) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 center = Vec3.atBottomCenterOf(plan.rail).add(0, 0.35, 0);
        Vec3 delta = center.subtract(eye);
        shotYaw = (float) Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90;
        AABB cart = crossbow()
            ? new AABB(center.x - 0.45, center.y - 0.3, center.z - 0.45,
                center.x + 0.45, center.y + 0.3, center.z + 0.45)
            : cartBounds(plan.rail).deflate(0.12);
        double speed = crossbow() ? 3.15 : net.minecraft.world.item.BowItem.getPowerForTime(drawTicks) * 3;
        int bestTime = Integer.MAX_VALUE;
        float bestPitchError = Float.MAX_VALUE;
        float minPitch = crossbow() ? -89 : 0;
        float maxPitch = crossbow() ? 70 : 89;
        for (float pitch = minPitch; pitch <= maxPitch; pitch += 0.5f) {
            if (!crossbow()) {
                float pitchError = Math.abs(pitch - directBowPitch());
                if (pitchError >= bestPitchError) {
                    continue;
                }
                float yaw = bowAimYaw(pitch, drawTicks);
                int flight = bowFlightTicks(yaw, pitch, drawTicks);
                if (flight > 0) {
                    bestTime = flight;
                    bestPitchError = pitchError;
                    shotFlightTicks = flight;
                    shotYaw = yaw;
                    shotPitch = pitch;
                }
                continue;
            }
            Vec3 position = eye.add(0, -0.1, 0);
            Vec3 velocity = Vec3.directionFromRotation(pitch, shotYaw).scale(speed)
                .add(mc.player.getDeltaMovement().x,
                    mc.player.onGround() ? 0 : mc.player.getDeltaMovement().y,
                    mc.player.getDeltaMovement().z);
            boolean throughFire = !crossbow();
            for (int tick = 1; tick <= 80; tick++) {
                Vec3 next = position.add(velocity);
                Vec3 intersection = cart.clip(position, next).orElse(null);
                Vec3 segmentEnd = intersection == null ? next : intersection;
                if (new AABB(plan.fire).clip(position, segmentEnd).isPresent()) {
                    throughFire = true;
                }
                if (intersection != null) {
                    float pitchError = Math.abs(pitch - directBowPitch());
                    boolean better = crossbow() ? tick < bestTime : pitchError < bestPitchError;
                    if (throughFire && clearRay(position, intersection)
                        && (crossbow() || tick >= 8) && better) {
                        bestTime = tick;
                        bestPitchError = pitchError;
                        shotFlightTicks = tick;
                        shotPitch = pitch;
                    }
                    break;
                }
                if (!clearRay(position, next)) {
                    break;
                }
                position = next;
                velocity = velocity.scale(0.99).add(0, -0.05, 0);
            }
        }
        return bestTime != Integer.MAX_VALUE;
    }

    private int minimumBowDraw() {
        Vec3 delta = Vec3.atBottomCenterOf(plan.rail).subtract(mc.player.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90;
        float yawError = Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - RotationUtil.getServerYaw()));
        float pitchError = Math.abs(directBowPitch() - RotationUtil.getServerPitch());
        return Math.clamp(rotationTicks(yawError, pitchError), MIN_BOW_DRAW_TICKS, 7);
    }

    private int rotationTicks(float yawError, float pitchError) {
        for (int ticks = 0; ticks < 12; ticks++) {
            if (yawError <= 1 && pitchError <= 1) {
                return ticks;
            }
            yawError -= Math.min(yawError, Math.min(90, Math.max(2, yawError * 0.8f)));
            pitchError -= Math.min(pitchError, Math.min(45, Math.max(2, pitchError * 0.8f)));
        }
        return 12;
    }

    private int minimumPlacementWindow(float yaw, float pitch) {
        boolean existingRail = isRail(plan.rail);
        int placements = existingRail ? 1 : 2;
        Rotation rotation = new Rotation(yaw, pitch);
        Rotation ground = Rotation.lookingAt(placementAim(plan.rail, existingRail), mc.player.getEyePosition());
        RotationSmoother smoother = RotationSmoother.eased(90, 45, 0.8f);
        for (int ticks = 0; ticks <= 12; ticks++) {
            if (placementHit(plan.rail, existingRail, rotation.yaw(), rotation.pitch()) != null) {
                return Math.max(3, ticks + placements + 1);
            }
            Rotation next = smoother.smooth(rotation, ground.nearestTo(rotation));
            rotation = RotationUtils.snapToSensitivity(next, rotation);
        }
        return 15;
    }

    private float directBowPitch() {
        Vec3 delta = cartBounds(plan.rail).getCenter().subtract(mc.player.getEyePosition());
        return (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z)));
    }

    private Vec3 bowVelocity(float yaw, float pitch, int drawTicks) {
        double speed = net.minecraft.world.item.BowItem.getPowerForTime(drawTicks) * 3;
        Vec3 movement = mc.player.getDeltaMovement();
        return Vec3.directionFromRotation(pitch, yaw).scale(speed)
            .add(movement.x, mc.player.onGround() ? 0 : movement.y, movement.z);
    }

    private float bowAimYaw(float pitch, int drawTicks) {
        Vec3 delta = cartBounds(plan.rail).getCenter().subtract(mc.player.getEyePosition());
        Vec3 movement = mc.player.getDeltaMovement();
        double horizontalSpeed = net.minecraft.world.item.BowItem.getPowerForTime(drawTicks) * 3
            * Math.cos(Math.toRadians(pitch));
        double flight = Math.clamp(Math.hypot(delta.x, delta.z) / horizontalSpeed, 1, 80);
        double aimX = delta.x;
        double aimZ = delta.z;
        for (int step = 0; step < 4; step++) {
            double dragSum = (1 - Math.pow(0.99, flight)) / 0.01;
            aimX = delta.x - movement.x * dragSum;
            aimZ = delta.z - movement.z * dragSum;
            double travel = Math.min(0.99, 0.01 * Math.hypot(aimX, aimZ) / horizontalSpeed);
            flight = Math.clamp(Math.log(1 - travel) / Math.log(0.99), 1, 80);
        }
        return (float) Math.toDegrees(Math.atan2(aimZ, aimX)) - 90;
    }

    private int bowFlightTicks(float yaw, float pitch, int drawTicks) {
        if (drawTicks < MIN_BOW_DRAW_TICKS || drawTicks > MAX_BOW_DRAW_TICKS) {
            return -1;
        }
        AABB cart = cartBounds(plan.rail);
        Vec3 position = mc.player.getEyePosition().add(0, -0.1, 0);
        Vec3 velocity = bowVelocity(yaw, pitch, drawTicks);
        int placementWindow = minimumPlacementWindow(yaw, pitch);
        for (int tick = 1; tick <= 80; tick++) {
            Vec3 next = position.add(velocity);
            AABB hitbox = cart.inflate(arrowHitMargin(tick));
            if (hitbox.clip(position, next).isPresent()) {
                if (tick >= placementWindow && bowPathClear(yaw, pitch, drawTicks, tick)) {
                    return tick;
                }
                return -1;
            }
            if (next.y < cart.minY && velocity.y < 0) {
                return -1;
            }
            position = next;
            velocity = velocity.scale(0.99).add(0, -0.05, 0);
        }
        return -1;
    }

    private boolean bowPathClear(float yaw, float pitch, int drawTicks, int flight) {
        AABB cart = cartBounds(plan.rail).inflate(arrowHitMargin(flight));
        Vec3 position = mc.player.getEyePosition().add(0, -0.1, 0);
        Vec3 velocity = bowVelocity(yaw, pitch, drawTicks);
        for (int tick = 1; tick <= flight; tick++) {
            Vec3 next = position.add(velocity);
            Vec3 end = tick == flight ? cart.clip(position, next).orElse(next) : next;
            if (!clearRay(position, end)) {
                return false;
            }
            double margin = arrowHitMargin(tick);
            for (var entity : mc.level.getEntities(mc.player, new AABB(position, end).inflate(margin),
                candidate -> candidate instanceof LivingEntity || candidate instanceof AbstractMinecart)) {
                if (entity.getBoundingBox().inflate(margin).clip(position, end).isPresent()) {
                    return false;
                }
            }
            position = next;
            velocity = velocity.scale(0.99).add(0, -0.05, 0);
        }
        return true;
    }

    private double arrowHitMargin(int age) {
        return Math.max(0.0f, Math.min(0.3f, (age - 2) / 20.0f));
    }

    private boolean bowShotReady() {
        if (!usingBow() || mc.player.getTicksUsingItem() < bowDrawTicks) {
            return false;
        }
        var rotation = RotationManager.serverRotation();
        if (rotation.pitch() < 0) {
            return false;
        }
        int drawTicks = mc.player.getTicksUsingItem();
        if (evaluate(plan.rail, target) != null) {
            int flight = bowFlightTicks(rotation.yaw(), rotation.pitch(), drawTicks);
            if (flight > 0) {
                shotFlightTicks = flight;
                return true;
            }
        }
        return findBowReleasePlan(rotation.yaw(), rotation.pitch(), drawTicks);
    }

    private boolean findBowReleasePlan(float yaw, float pitch, int drawTicks) {
        Plan previous = plan;
        Plan best = null;
        int bestFlight = 0;
        double bestScore = -Double.MAX_VALUE;
        var visited = new HashSet<BlockPos>();
        Vec3 position = mc.player.getEyePosition().add(0, -0.1, 0);
        Vec3 velocity = bowVelocity(yaw, pitch, drawTicks);
        for (int tick = 1; tick <= 80; tick++) {
            Vec3 next = position.add(velocity);
            AABB nearby = new AABB(position, next).inflate(0.49, 0.76, 0.49);
            for (BlockPos cell : BlockPos.betweenClosed(
                BlockPos.containing(nearby.minX, nearby.minY, nearby.minZ),
                BlockPos.containing(nearby.maxX, nearby.maxY, nearby.maxZ))) {
                BlockPos candidatePos = cell.immutable();
                if (!visited.add(candidatePos)) {
                    continue;
                }
                if (placement.getValue().equals("Crosshair")
                    && (Math.abs(cell.getX() - previous.rail.getX()) > 1
                        || Math.abs(cell.getZ() - previous.rail.getZ()) > 1
                        || Math.abs(cell.getY() - previous.rail.getY()) > 2)) {
                    continue;
                }
                Plan candidate = evaluate(candidatePos, target);
                if (candidate == null) {
                    continue;
                }
                double score = placement.getValue().equals("Most Damage") ? candidate.score
                    : -Vec3.atBottomCenterOf(candidatePos).distanceToSqr(Vec3.atBottomCenterOf(previous.rail));
                if (score <= bestScore) {
                    continue;
                }
                plan = candidate;
                int flight = bowFlightTicks(yaw, pitch, drawTicks);
                plan = previous;
                if (flight > 0) {
                    best = candidate;
                    bestFlight = flight;
                    bestScore = score;
                }
            }
            if (!clearRay(position, next)) {
                break;
            }
            position = next;
            velocity = velocity.scale(0.99).add(0, -0.05, 0);
        }
        if (best == null) {
            return false;
        }
        plan = best;
        shotFlightTicks = bestFlight;
        return true;
    }

    private void aim(Vec3 point) {
        float[] rotations = RotationUtil.getRotationsToPos(point);
        RotationUtil.setSilentRotation(rotations[0], rotations[1]);
    }

    private boolean shotAligned() {
        var rotation = RotationManager.serverRotation();
        return Math.abs(net.minecraft.util.Mth.wrapDegrees(rotation.yaw() - shotYaw)) < 1
            && Math.abs(rotation.pitch() - shotPitch) < 1;
    }

    private void useItem() {
        RotationUtil.applyToPlayer();
        try {
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
        } finally {
            RotationUtil.restorePlayer();
        }
        lastActionTick = mc.player.tickCount;
    }

    private boolean select(int slot) {
        if (slot < 0) {
            finish();
            return false;
        }
        ownedSlot = slot;
        mc.player.getInventory().setSelectedSlot(slot);
        return true;
    }

    private int weaponSlot() {
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = mc.player.getInventory().getItem(slot);
            if (crossbow()) {
                var charged = stack.get(DataComponents.CHARGED_PROJECTILES);
                if (stack.is(Items.CROSSBOW) && charged != null && !charged.isEmpty()
                    && !charged.contains(Items.FIREWORK_ROCKET)) {
                    return slot;
                }
            } else if (stack.is(Items.BOW) && !mc.player.getProjectile(stack).isEmpty()) {
                var flame = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.FLAME);
                if (EnchantmentHelper.getItemEnchantmentLevel(flame, stack) > 0) {
                    return slot;
                }
            }
        }
        return -1;
    }

    private int railSlot() {
        for (Item rail : new Item[] {Items.RAIL, Items.POWERED_RAIL, Items.DETECTOR_RAIL}) {
            int slot = slot(rail);
            if (slot >= 0) {
                return slot;
            }
        }
        return -1;
    }

    private int slot(Item item) {
        for (int slot = 0; slot < 9; slot++) {
            if (mc.player.getInventory().getItem(slot).is(item)) {
                return slot;
            }
        }
        return -1;
    }

    private boolean isRail(BlockPos pos) {
        return mc.level.getBlockState(pos).getBlock() instanceof BaseRailBlock;
    }

    private boolean reachable(Vec3 point) {
        double reach = mc.player.blockInteractionRange();
        return mc.player.getEyePosition().distanceToSqr(point) <= reach * reach
            && clearRay(mc.player.getEyePosition(), point.add(0, 0.01, 0));
    }

    private boolean clearRay(Vec3 start, Vec3 end) {
        return mc.level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS;
    }

    private void finish() {
        boolean single = trigger.getValue().equals("Keybind");
        int retry = mc.player == null ? 0 : mc.player.tickCount + 12;
        onDisable();
        nextAttemptTick = retry;
        if (single) {
            disable();
        }
    }
}
