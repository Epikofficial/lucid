// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.mace;

import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.util.input.NativeMouse;
import dev.epik.setting.BooleanSetting;
import dev.epik.util.RotationUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;


public final class AutoMace extends Module {
    private static final Minecraft mc = Minecraft.getInstance();

    private final BooleanSetting stunSlam = addSetting(new BooleanSetting("Stun Slam", true));
    private final BooleanSetting silentAim = addSetting(new BooleanSetting("Silent Aim", false));
    public static volatile boolean autoMaceCameraOverrideActive;
    public static volatile boolean autoMaceSnapActive;
    public static volatile float autoMaceLockedYaw;
    public static volatile float autoMaceLockedPitch;

    public static volatile float autoMaceCameraLockedYaw;
    public static volatile float autoMaceCameraLockedPitch;

    private boolean snapActive;
    private float lockedYaw;
    private float lockedPitch;

    private float continuousYaw;

    private volatile Entity target;
    private boolean activeFall;
    private LocalPlayer sequencePlayer;
    private ClientLevel sequenceWorld;
    private Entity sequenceTarget;
    private long chainTimerStart;
    private int lastAttackTick = -1;

    private boolean targetRotationReady;

    private int postLandingTicks;
    private int postHitGraceTicks;
    private int autoMaceActionTick = -1;

    private int lastMaintenanceTick = -1;
    private int lastAimPacketTick = -1;
    private float lastAimPacketYaw;
    private float lastAimPacketPitch;
    private Vec3 lastAimPacketEye;
    private LocalPlayer aimPacketPlayer;
    private ClientLevel aimPacketWorld;
    private float attackRotationYaw;
    private float attackRotationPitch;
    private boolean attackRotationArmed;
    private Vec3 approachEye;
    private long maceRotationRevision = -1;
    private LocalPlayer rotationPlayer;
    private ClientLevel rotationWorld;

    private static final float YAW_STEP_PER_SECOND = 2400f;
    private static final float PITCH_STEP_PER_SECOND = 1800f;

    private static final float MAX_YAW_STEP_PER_TICK = 90f;
    private static final float MAX_PITCH_STEP_PER_TICK = 45f;

    private static final double AIM_PREP_MARGIN = 1.0D;

    private long lastRotationUpdateNanos;

    private int inventoryScanTick = -1;
    private Integer cachedMaceSlot;
    private int cachedAxeSlot = -1;

    private boolean prevSilentAim;

    private static volatile AutoMace AUTO_MACE_INSTANCE;

    public AutoMace() {
        super("auto_mace", "Auto Mace", "Hits with your mace at the right time while falling", Category.MACE);
        AUTO_MACE_INSTANCE = this;
    }

    @Override
    protected void onEnable() {
        super.onEnable();
        AUTO_MACE_INSTANCE = this;
        reset();
    }

    @Override
    protected void onDisable() {
        super.onDisable();
        autoMaceSnapActive = false;
        autoMaceCameraOverrideActive = false;

        releaseMaceRotation();
        cancelSequence();

        AUTO_MACE_INSTANCE = null;
        reset();
    }

    private void reset() {
        releaseMaceRotation();
        target = null;
        activeFall = false;
        maceSequenceReset();
        sequencePlayer = null;
        sequenceWorld = null;
        sequenceTarget = null;
        lastAttackTick = -1;
        targetRotationReady = false;
        snapActive = false;
        lockedYaw = 0f;
        lockedPitch = 0f;
        continuousYaw = 0f;
        autoMaceSnapActive = false;
        autoMaceLockedYaw = 0f;
        autoMaceLockedPitch = 0f;
        autoMaceCameraLockedYaw = 0f;
        autoMaceCameraLockedPitch = 0f;
        autoMaceCameraOverrideActive = false;
        prevSilentAim = silentAim.getValue();
        postLandingTicks = 0;
        postHitGraceTicks = 0;
        autoMaceActionTick = -1;
        lastMaintenanceTick = -1;
        lastAimPacketTick = -1;
        lastAimPacketYaw = 0.0f;
        lastAimPacketPitch = 0.0f;
        lastAimPacketEye = null;
        aimPacketPlayer = null;
        aimPacketWorld = null;
        attackRotationYaw = 0.0f;
        attackRotationPitch = 0.0f;
        attackRotationArmed = false;
        approachEye = null;
        lastRotationUpdateNanos = 0L;
        inventoryScanTick = -1;
        cachedMaceSlot = null;
        cachedAxeSlot = -1;
    }

    private void onTick() {
        if (!isEnabled()) {
            return;
        }
        syncAimMode();
        if (mc.player == null || mc.level == null) {
            reset();
            return;
        }

        refreshApproachEye();
        refreshUncommittedTarget();
        maintainSequence();
        if (!canRunCombat()) {
            stopTargetingOutsideReach();
            return;
        }

        if (target != null && !isInAimWindow(target)) {
            stopTargetingOutsideReach();
            return;
        }

        if (!mc.player.onGround()) {
            if (target == null) {
                acquireTarget();
            } else if (!isTargetValid()) {
                target = null;
                targetRotationReady = false;
                acquireTarget();
            }
        } else if (target == null || !isTargetValid()) {
            target = null;
            targetRotationReady = false;
            acquireTarget();
        }

        if (lastMaintenanceTick != mc.player.tickCount) {
            lastMaintenanceTick = mc.player.tickCount;
            if (postLandingTicks > 0) {
                postLandingTicks--;
            }

            if (postHitGraceTicks > 0) {
                postHitGraceTicks--;
            }
        }
        if (mc.player.onGround() && !maceSequenceCanFollowup(false, isSequenceShieldUp())) {
            activeFall = false;
            releaseMaceRotation();

            targetRotationReady = target != null && isTargetValid();
            if (!targetRotationReady) {
                target = null;
            }
            chainTimerStart = System.currentTimeMillis();
        }
    }

    public static void onHandleInputEarly() {
        AutoMace instance = AUTO_MACE_INSTANCE;
        if (instance == null || !instance.isEnabled()) {
            return;
        }
        instance.onTick();
        if (instance.canRunCombat()) {
            instance.prepareInputPhase();
        }
        instance.handleInputEarly();
    }

    public static void onFrame() {
        AutoMace instance = AUTO_MACE_INSTANCE;
        if (instance == null || !instance.isEnabled()) {
            return;
        }
        instance.onTick();
        if (instance.canRunCombat()) {
            instance.prepareInputPhase();
        }
    }

    public static void onMovementPacket() {
        AutoMace instance = AUTO_MACE_INSTANCE;
        if (instance != null && instance.isEnabled()) {
            instance.onMovement();
        }
    }

    private void prepareInputPhase() {
        syncAimMode();
        if (mc.player == null) {
            return;
        }
        refreshApproachEye();
        refreshUncommittedTarget();
        maintainSequence();

        if (!maceSequenceOwnsHotbar()
            && (target == null || !isTargetValid()
                || (silentAim.getValue() && !hasVisibleAimPoint(target)))) {
            target = null;
            acquireTarget();
        }
        updateAimForInput();

        if (snapActive) {
            prepareMaceRotation();
        }
    }

    private void prepareMaceRotation() {
        if (!silentAim.getValue()) {
            return;
        }

        RotationUtil.setSilentRotation(
            lockedYaw, lockedPitch, MAX_YAW_STEP_PER_TICK, MAX_PITCH_STEP_PER_TICK);

        RotationUtil.requestMovementConsistency();
        maceRotationRevision = RotationUtil.getRotationRevision();
        rotationPlayer = mc.player;
        rotationWorld = mc.level;
    }

    private void handleInputEarly() {
        if (mc.player != null && autoMaceActionTick == mc.player.tickCount) {
            return;
        }
        if (!canRunCombat()) {
            stopTargetingOutsideReach();
            return;
        }
        if (mc.gameMode.isDestroying() && canPrepareDive()) {
            mc.gameMode.stopDestroyBlock();
            markAutoMaceAction();
            return;
        }
        maintainSequence();
        if (!maceSequenceCanAim(mc.player.tickCount)) {
            releaseMaceRotation();
            return;
        }
        if (target == null || !isTargetValid()) {
            if (maceSequenceOwnsHotbar()) {
                stopTargetingOutsideReach();
                return;
            }
            if (!acquireTarget()) {
                return;
            }
            updateAimForInput();
            if (!isTargetValid()) {
                return;
            }
        }
        Integer maceSlot = findOptimalMaceSlot();
        if (maceSlot == null || !hasRequiredShieldWeapon()) {
            cancelSequence();
            releaseMaceRotation();
            return;
        }
        boolean eligible = isDiveEligible();
        boolean rayReady = eligible && isAttackRotationReady(target);
        EntityHitResult hit = rayReady ? createMaceHitResult(target) : null;
        boolean shieldUp = isSequenceShieldUp();
        MaceDecision decision = maceSequenceStep(new MaceFrame(mc.player.tickCount, target.getId(),
            canPrepareDive(), shieldUp, stunSlam.getValue(), mc.player.getInventory().getSelectedSlot(),
            maceSlot, findAxeInHotbar(), mc.player.isUsingItem(), hit != null,
            !mc.player.onGround() && hasServerSmashFallDistance(), !mc.player.onGround()));
        if (maceSequenceOwnsHotbar() && sequencePlayer == null) {
            sequencePlayer = mc.player;
            sequenceWorld = mc.level;
            sequenceTarget = target;
        }
        if (decision.releaseItem()) {
            mc.gameMode.releaseUsingItem(mc.player);
            markAutoMaceAction();
            return;
        }
        selectHotbarSlot(decision.slot());
        if (decision.attack() == MaceAttack.NONE) {
            clearSequenceOwnerIfIdle();
            return;
        }

        ItemStack held = mc.player.getMainHandItem();
        boolean correctWeapon = switch (decision.attack()) {
            case AXE -> held.getItem() instanceof AxeItem;
            case MACE -> held.getItem() == Items.MACE;
            default -> false;
        };
        if (!correctWeapon || hit == null || !isActionTargetValid()) {
            maceSequenceRejectAttack(mc.player.tickCount);
            cancelSequence();
            return;
        }
        markAutoMaceAction();
        int sent = 0;
        try {
            if (isTargetValid() && target == sequenceTarget) {
                mc.gameMode.attack(mc.player, target);
                sent = 1;
                mc.player.swing(InteractionHand.MAIN_HAND);
                NativeMouse.mirrorAttack(mc, this);
            }
        } catch (RuntimeException failed) {
            if (sent == 0) {
                maceSequenceRejectAttack(mc.player.tickCount);
            }
            cancelSequence();
        } finally {
            if (sent == 0) {
                maceSequenceRejectAttack(mc.player.tickCount);
            }
        }
        if (sent > 0) {
            lastAttackTick = mc.player.tickCount;

            activeFall = true;
            postHitGraceTicks = 6;
        }
    }

    private boolean canRunCombat() {
        return isEnabled() && mc.player != null && mc.level != null && mc.gameMode != null
            && !dev.epik.impl.modules.cart.AutoCart.ownsInput()
            && mc.getConnection() != null && !mc.player.isDeadOrDying() && !mc.player.isSpectator()
            && !dev.epik.impl.modules.combat.AnchorMacro.hasInputAction()
            && !dev.epik.impl.modules.combat.AutoCrystal.hasInputAction() && mc.screen == null
            && mc.isWindowActive() && !mc.isPaused();
    }

    private boolean isDiveEligible() {
        return isActionTargetValid()
            && ((!mc.player.onGround() && hasServerSmashFallDistance())
                || (!mc.player.onGround() && stunSlam.getValue() && isSequenceShieldUp()
                    && findAxeInHotbar() >= 0 && isDescendingAimPreparation())
                || maceSequenceCanFollowup(!mc.player.onGround(), isSequenceShieldUp()));
    }

    private boolean canPrepareDive() {
        return canRunCombat() && !mc.player.isFallFlying() && !mc.player.isPassenger() && isTargetValid()
            && ((!mc.player.onGround()
                    && (hasServerSmashFallDistance()
                        || (mc.player.getDeltaMovement().y < 0 && mc.player.fallDistance > .5)))
                || maceSequenceCanFollowup(!mc.player.onGround(), isSequenceShieldUp()));
    }

    private boolean isActionTargetValid() {
        return canRunCombat() && !mc.player.isFallFlying() && !mc.player.isPassenger() && isTargetValid()
            && isInMaceReach(target) && hasCurrentLineOfSight(target);
    }

    private void maintainSequence() {
        if (sequencePlayer != null && (sequencePlayer != mc.player || sequenceWorld != mc.level)) {
            releaseMaceRotation();
            maceSequenceReset();
            sequencePlayer = null;
            sequenceWorld = null;
            sequenceTarget = null;
            target = null;
            return;
        }
        if (mc.player == null) {
            return;
        }
        boolean wasOwned = maceSequenceOwnsHotbar();
        int restore = maceSequenceMaintain(mc.player.tickCount,
            canPrepareDive() && (sequenceTarget == null || sequenceTarget == target),
            target == null ? -1 : target.getId(), mc.player.getInventory().getSelectedSlot());
        selectHotbarSlot(restore);
        clearSequenceOwnerIfIdle();
        if (wasOwned && !maceSequenceOwnsHotbar()) {
            releaseMaceRotation();
        }
    }

    private void cancelSequence() {
        releaseMaceRotation();
        if (mc.player != null && sequencePlayer == mc.player && sequenceWorld == mc.level) {
            selectHotbarSlot(
                maceSequenceCancel(mc.player.tickCount, mc.player.getInventory().getSelectedSlot()));
        } else {
            maceSequenceReset();
        }
        clearSequenceOwnerIfIdle();
    }

    private void clearSequenceOwnerIfIdle() {
        if (!maceSequenceOwnsHotbar()) {
            sequencePlayer = null;
            sequenceWorld = null;
            sequenceTarget = null;
        }
    }

    private void updateAimForInput() {
        if (mc.player == null) {
            return;
        }
        if (!silentAim.getValue()) {
            releaseMaceRotation();
            return;
        }
        if (target != null && !isTargetValid()) {
            stopTargetingOutsideReach();
            return;
        }

        float visualYaw = RotationUtil.getVisualYaw();

        boolean followup = maceSequenceCanFollowup(!mc.player.onGround(), isSequenceShieldUp());
        boolean shouldSnap = canRunCombat() && isTargetValid() && !mc.player.isFallFlying()
            && !mc.player.isPassenger() && maceSequenceCanAim(mc.player.tickCount)
            && findOptimalMaceSlot() != null && hasRequiredShieldWeapon()

            && (followup || isDescendingAimPreparation());
        if (!shouldSnap) {
            releaseMaceRotation();
            return;
        }

        boolean first = !snapActive;
        if (first) {
            continuousYaw = RotationUtil.isRotationActive() ? RotationUtil.getServerYaw() : visualYaw;
        }
        snapActive = true;
        targetRotationReady = true;
        float[] rots = getApproachRotations(target);
        applyRateLimitedRotation(rots[0], rots[1], first);
        autoMaceLockedYaw = lockedYaw;
        autoMaceLockedPitch = lockedPitch;
        autoMaceCameraLockedYaw = rots[0];
        autoMaceCameraLockedPitch = rots[1];

        autoMaceCameraOverrideActive = false;
    }

    private void syncAimMode() {
        if (prevSilentAim == silentAim.getValue()) {
            return;
        }
        prevSilentAim = silentAim.getValue();
        stopTargetingOutsideReach();
        lastMaintenanceTick = -1;
    }

    private boolean hasRequiredShieldWeapon() {
        return maceSequenceIsFollowup() || hasWeaponForTarget(target);
    }

    private boolean isDescendingAimPreparation() {
        if (mc.player == null || mc.player.onGround()) {
            return false;
        }
        double velocityY = mc.player.getDeltaMovement().y;
        return Double.isFinite(velocityY) && velocityY < -0.02D && Double.isFinite(mc.player.fallDistance)
            && mc.player.fallDistance > 0.35F;
    }

    private boolean hasWeaponForTarget(Entity candidate) {
        return candidate != null;
    }

    private void refreshUncommittedTarget() {
        if (!silentAim.getValue() || !canRunCombat() || target == null
            || (maceSequenceOwnsHotbar() && !maceSequenceIsPreparing())) {
            return;
        }
        if (isTargetValid() && hasVisibleAimPoint(target) && hasWeaponForTarget(target)) {
            return;
        }
        if (maceSequenceIsPreparing()) {
            int restore = maceSequenceAbandonPreparation(
                mc.player.tickCount, mc.player.getInventory().getSelectedSlot());
            if (maceSequenceOwnsHotbar()) {
                return;
            }
            selectHotbarSlot(restore);
            clearSequenceOwnerIfIdle();
        }
        target = null;
        targetRotationReady = false;
        releaseMaceRotation();
    }

    private void releaseMaceRotation() {
        snapActive = false;
        autoMaceSnapActive = false;
        attackRotationArmed = false;
        lastRotationUpdateNanos = 0L;
        autoMaceCameraOverrideActive = false;
        if (maceRotationRevision == RotationUtil.getRotationRevision()) {
            if (rotationPlayer == mc.player && rotationWorld == mc.level && mc.player != null) {
                RotationUtil.startSmoothReturn();
            } else {
                RotationUtil.resetRotation();
                autoMaceCameraOverrideActive = false;
            }
        }
        maceRotationRevision = -1;
        rotationPlayer = null;
        rotationWorld = null;
    }

    public void onMovement() {
        if (!canRunCombat() || mc.player.isFallFlying() || mc.player.isPassenger()
            || (target != null && !isTargetValid())) {
            stopTargetingOutsideReach();
        } else if (mc.player.onGround() && !maceSequenceCanFollowup(false, isSequenceShieldUp())) {
            releaseMaceRotation();
            if (postLandingTicks == 0 && target != null) {
                postLandingTicks = 5;
            }
        }
    }

    public static void recordMovementPacket(
        LocalPlayer player, double x, double y, double z, float yaw, float pitch) {
        AutoMace a = AUTO_MACE_INSTANCE;
        if (a == null || !a.isEnabled() || player != mc.player) {
            return;
        }
        a.lastAimPacketTick = player.tickCount;
        a.lastAimPacketYaw = yaw;
        a.lastAimPacketPitch = pitch;
        a.lastAimPacketEye = new Vec3(x, y + player.getEyeHeight(player.getPose()), z);
        a.aimPacketPlayer = player;
        a.aimPacketWorld = mc.level;
    }

    private void markAutoMaceAction() {
        if (mc.player != null) {
            autoMaceActionTick = mc.player.tickCount;
        }
    }

    private boolean isShieldRaised(Player player) {
        return player.isAlive() && !player.isRemoved() && player.isUsingItem()
            && player.getActiveItem().getItem() == Items.SHIELD;
    }

    private boolean isSequenceShieldUp() {
        return target instanceof Player p && isShieldRaised(p);
    }

    public static boolean isModuleActive() {
        AutoMace instance = AUTO_MACE_INSTANCE;
        return instance != null && instance.isEnabled();
    }

    public static boolean shouldSuppressItemUse() {
        AutoMace instance = AUTO_MACE_INSTANCE;
        if (instance == null || !instance.isEnabled() || mc.player == null) {
            return false;
        }
        return instance.autoMaceActionTick == mc.player.tickCount
            || (instance.maceSequenceOwnsHotbar() && instance.canRunCombat());
    }

    public static boolean isCommittedToTarget() {
        AutoMace instance = AUTO_MACE_INSTANCE;
        return instance != null && instance.isEnabled() && instance.target != null
            && (instance.activeFall || instance.maceSequenceOwnsHotbar());
    }

    public static boolean ownsCombatInput() {
        AutoMace instance = AUTO_MACE_INSTANCE;
        return instance != null && instance.isEnabled() && mc.player != null
            && (instance.maceSequenceOwnsHotbar() || instance.autoMaceActionTick == mc.player.tickCount);
    }

    private boolean hasServerSmashFallDistance() {
        if (mc.player == null) {
            return false;
        }
        double motionY = mc.player.getDeltaMovement().y;

        return Double.isFinite(motionY) && motionY <= 0 && Double.isFinite(mc.player.fallDistance)
            && lastAimPacketTick >= mc.player.tickCount - 1 && MaceItem.canSmashAttack(mc.player);
    }

    private void selectHotbarSlot(int slot) {
        if (mc.player == null || slot < 0 || slot > 8) {
            return;
        }

        mc.player.getInventory().setSelectedSlot(slot);
    }

    private boolean acquireTarget() {
        if (acquireCrosshairTarget()) {
            return true;
        }

        if (silentAim.getValue() && mc.player != null && acquireSilentAimTarget()) {
            targetRotationReady = true;
            return true;
        }
        return false;
    }

    private void applyRateLimitedRotation(float targetYaw, float targetPitch, boolean firstTick) {
        long now = System.nanoTime();
        float elapsed = lastRotationUpdateNanos == 0
            ? 0.05f
            : Math.min((now - lastRotationUpdateNanos) / 1_000_000_000f, 0.1f);
        lastRotationUpdateNanos = now;

        if (firstTick) {
            lockedPitch = RotationUtil.isRotationActive() ? RotationUtil.getServerPitch() : mc.player.getXRot();
        }

        float unwrappedTarget = continuousYaw + Mth.wrapDegrees(targetYaw - continuousYaw);
        float rawYawDelta = Mth.wrapDegrees(unwrappedTarget - continuousYaw);
        float absYaw = Math.abs(rawYawDelta);

        float yawStep = Math.min(YAW_STEP_PER_SECOND * elapsed, MAX_YAW_STEP_PER_TICK);

        if (absYaw < yawStep + 0.001f) {
            lockedYaw = continuousYaw + rawYawDelta;
        } else {
            lockedYaw = continuousYaw + Math.copySign(yawStep, rawYawDelta);
        }

        float rawPitchDelta = Mth.clamp(targetPitch, -89.9f, 89.9f) - lockedPitch;
        float absPitch = Math.abs(rawPitchDelta);
        float pitchStep = Math.min(PITCH_STEP_PER_SECOND * elapsed, MAX_PITCH_STEP_PER_TICK);

        if (absPitch < pitchStep + 0.001f) {
            lockedPitch = lockedPitch + rawPitchDelta;
        } else {
            lockedPitch = lockedPitch + Math.copySign(pitchStep, rawPitchDelta);
        }
        lockedPitch = Mth.clamp(lockedPitch, -89.9f, 89.9f);

        continuousYaw = lockedYaw;
    }

    private boolean isAttackRotationReady(Entity entity) {
        attackRotationArmed = false;
        int age = mc.player.tickCount - lastAimPacketTick;
        if (aimPacketPlayer != mc.player || aimPacketWorld != mc.level || lastAimPacketEye == null || age < 0
            || age > 1) {
            return false;
        }
        float yaw = lastAimPacketYaw, pitch = lastAimPacketPitch;
        if (!isGrimReachableAtRotation(entity, lastAimPacketEye, yaw, pitch)) {
            return false;
        }
        attackRotationYaw = yaw;
        attackRotationPitch = pitch;
        attackRotationArmed = true;
        return true;
    }

    private boolean isGrimReachableAtRotation(Entity entity, float yaw, float pitch) {
        return isGrimReachableAtRotation(entity, mc.player.getEyePosition(), yaw, pitch);
    }

    private boolean isGrimReachableAtRotation(Entity entity, Vec3 eye, float yaw, float pitch) {
        double reach = getAttackRange();
        if (reach <= 0.0 || entity == null || eye == null || mc.level == null) {
            return false;
        }
        AABB box = entity.getBoundingBox();
        Vec3 hit = box.contains(eye)
            ? eye
            : box.clip(eye, eye.add(getLookVector(yaw, pitch).scale(reach + 3.0D))).orElse(null);
        if (hit == null || eye.distanceToSqr(hit) > reach * reach + 0.000001) {
            return false;
        }

        var block = mc.level.clip(
            new ClipContext(eye, hit, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (block.getType() != HitResult.Type.MISS
            && eye.distanceToSqr(block.getLocation()) + 0.000001 < eye.distanceToSqr(hit)) {
            return false;
        }

        AABB corridor = new AABB(eye, hit).inflate(0.05D);
        double targetDistance = eye.distanceToSqr(hit);
        for (Entity other : mc.level.getEntities(mc.player, corridor,
                 candidate
                 -> candidate != entity && candidate instanceof LivingEntity living && living.isAlive())) {
            Vec3 obstruction = other.getBoundingBox().clip(eye, hit).orElse(null);
            if (obstruction != null && eye.distanceToSqr(obstruction) + 0.000001 < targetDistance) {
                return false;
            }
        }
        return true;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})

    private boolean acquireSilentAimTarget() {
        if (!silentAim.getValue() || mc.level == null) {
            return false;
        }

        Player closest = null;
        double closestDist = Double.MAX_VALUE;

        for (Player p : mc.level.players()) {
            if (p == mc.player) {
                continue;
            }
            if (p.isRemoved() || !p.isAlive() || p.isSpectator()) {
                continue;
            }
            if (mc.level.getEntity(p.getId()) != p || !hasWeaponForTarget(p)) {
                continue;
            }

            if (!isInAimWindow(p) || !hasVisibleAimPoint(p)) {
                continue;
            }

            double dist = p.getBoundingBox().distanceToSqr(mc.player.getEyePosition());
            if (dist < closestDist) {
                closestDist = dist;
                closest = p;
            }
        }

        if (closest != null) {
            target = closest;
            return true;
        }
        return false;
    }

    private boolean acquireCrosshairTarget() {
        if (!(mc.hitResult instanceof EntityHitResult hitResult)) {
            return false;
        }
        if (!(hitResult.getEntity() instanceof Player t)) {
            return false;
        }
        if (t == mc.player) {
            return false;
        }
        if (mc.level == null || mc.level.getEntity(t.getId()) != t) {
            return false;
        }

        if (t.isRemoved() || !t.isAlive() || t.isSpectator() || !isInAimWindow(t) || !hasWeaponForTarget(t)) {
            return false;
        }
        if (silentAim.getValue() && !hasVisibleAimPoint(t)) {
            return false;
        }
        if (!silentAim.getValue() && !isCrosshairTarget(t)) {
            return false;
        }

        target = t;
        targetRotationReady = true;
        return true;
    }

    private boolean acquireVisualAimTarget() {
        if (mc.player == null || mc.level == null || !isDescendingAimPreparation()) {
            return false;
        }

        Player closest = null;
        double closestDistance = Double.MAX_VALUE;
        for (Player player : mc.level.players()) {
            if (player == mc.player || player.isRemoved() || !player.isAlive() || player.isSpectator()
                || !isVisualAimCandidate(player)) {
                continue;
            }

            double distance = player.getBoundingBox().distanceToSqr(mc.player.getEyePosition());
            if (distance < closestDistance) {
                closest = player;
                closestDistance = distance;
            }
        }

        target = closest;
        return closest != null;
    }

    private boolean isVisualAimCandidate(Entity entity) {
        if (entity == null || mc.player == null || mc.level == null || !isInAimWindow(entity)) {
            return false;
        }

        Vec3 eye = mc.player.getEyePosition();
        double range = getAttackRange() + AIM_PREP_MARGIN;
        Vec3 end = eye.add(getLookVector(mc.player.getYRot(), mc.player.getXRot()).scale(range));
        Vec3 hit = entity.getBoundingBox().clip(eye, end).orElse(null);
        if (hit == null) {
            return false;
        }

        HitResult block = mc.level.clip(
            new ClipContext(eye, hit, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return block.getType() == HitResult.Type.MISS
            || eye.distanceToSqr(block.getLocation()) >= eye.distanceToSqr(hit);
    }

    private boolean isTargetValid() {
        if (target == null) {
            return false;
        }
        if (target.isRemoved() || !target.isAlive()) {
            return false;
        }
        if (mc.level == null || mc.level.getEntity(target.getId()) != target) {
            return false;
        }
        if (target instanceof Player p && p.isSpectator()) {
            return false;
        }

        return isInAimWindow(target) && (silentAim.getValue() || isVisualAimCandidate(target));
    }

    private boolean isCrosshairTarget(Entity entity) {
        return mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == entity
            && isInMaceReach(entity)

            && isGrimReachableAtRotation(entity, mc.player.getEyePosition(), RotationUtil.getVisualYaw(),
                RotationUtil.getVisualPitch());
    }

    private boolean isInAimWindow(Entity entity) {
        if (isInMaceReach(entity)) {
            return true;
        }
        double approachRange = Math.max(0.0, getAttackRange() + AIM_PREP_MARGIN);
        return entity != null && approachEye != null && mc.player != null && isDescendingAimPreparation()
            && entity.getBoundingBox().distanceToSqr(approachEye) <= approachRange * approachRange;
    }

    private void refreshApproachEye() {
        approachEye = mc.player == null ? null : mc.player.getEyePosition();
        if (mc.player == null || mc.level == null || mc.player.onGround() || mc.player.isFallFlying()
            || mc.player.isPassenger() || mc.player.isInWater() || mc.player.isInLava()) {
            return;
        }
        Vec3 movement = mc.player.getDeltaMovement();
        if (movement.y >= -.1 || !Double.isFinite(movement.lengthSqr())) {
            return;
        }
        AABB bounds = mc.player.getBoundingBox();

        Vec3 clipped = Entity.collideBoundingBox(mc.player, movement, bounds, mc.level,
            mc.level.getEntityCollisions(mc.player, bounds.expandTowards(movement)));
        approachEye = approachEye.add(clipped);
    }

    private float[] getApproachRotations(Entity entity) {
        Vec3 eye = approachEye == null ? mc.player.getEyePosition() : approachEye;
        Vec3 point = getVisibleAimPoint(entity.getBoundingBox(), eye);
        if (point == null) {
            point = getAimPoint(entity.getBoundingBox(), eye);
        }
        Vec3 delta = point.subtract(eye);
        return new float[] {Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90f),
            Mth.clamp(
                (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z))), -89.9f, 89.9f)};
    }

    private boolean isInMaceReach(Entity entity) {
        double reach = getAttackRange();
        return mc.player != null && entity instanceof LivingEntity && reach > 0
            && entity.getBoundingBox().distanceToSqr(mc.player.getEyePosition()) <= reach * reach;
    }

    private double getAttackRange() {
        double reach = mc.player == null ? 0.0 : mc.player.entityAttackRange().effectiveMaxRange(mc.player);
        if (!Double.isFinite(reach) || reach <= 0.0) {
            return 0.0;
        }
        if (mc.player.getMainHandItem().getItem() == Items.MACE) {
            return reach;
        }
        return Math.min(reach, 3.0D);
    }

    private void stopTargetingOutsideReach() {
        cancelSequence();
        target = null;
        activeFall = false;
        targetRotationReady = false;
        releaseMaceRotation();
    }

    private EntityHitResult createMaceHitResult(Entity entity) {
        boolean hasChosenAim = attackRotationArmed;
        boolean hasPreviousAim = lastAimPacketTick == mc.player.tickCount - 1;
        float yaw = hasChosenAim              ? attackRotationYaw
            : hasPreviousAim                  ? lastAimPacketYaw
            : RotationUtil.isRotationActive() ? RotationUtil.getServerYaw()
                                              : mc.player.getYRot();
        float pitch = hasChosenAim            ? attackRotationPitch
            : hasPreviousAim                  ? lastAimPacketPitch
            : RotationUtil.isRotationActive() ? RotationUtil.getServerPitch()
                                              : mc.player.getXRot();
        Vec3 eye = hasChosenAim && lastAimPacketEye != null ? lastAimPacketEye : mc.player.getEyePosition();
        Vec3 look = getLookVector(yaw, pitch);
        AABB box = entity.getBoundingBox();
        Vec3 hitPos = box.contains(eye)
            ? eye
            : box.clip(eye, eye.add(look.scale(getAttackRange() + 3.0D))).orElse(null);
        return hitPos == null ? null : new EntityHitResult(entity, hitPos);
    }

    private Vec3 getAimPoint(Entity entity) {
        return getAimPoint(entity.getBoundingBox(), mc.player.getEyePosition());
    }

    private Vec3 getAimPoint(AABB box, Vec3 eye) {
        Vec3 center = box.getCenter();
        return new Vec3(center.x, box.minY + (box.maxY - box.minY) * 0.58D, center.z);
    }
    private boolean hasVisibleAimPoint(Entity entity) {
        if (entity == null || mc.player == null || mc.level == null) {
            return false;
        }

        Vec3 eye = approachEye == null ? mc.player.getEyePosition() : approachEye;
        Vec3 point = getAimPoint(entity.getBoundingBox(), eye);
        Vec3 surface = entity.getBoundingBox().clip(eye, point).orElse(null);
        double range = getAttackRange() + AIM_PREP_MARGIN;
        if (surface == null || eye.distanceToSqr(surface) > range * range) {
            return false;
        }

        HitResult block = mc.level.clip(
            new ClipContext(eye, surface, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return block.getType() == HitResult.Type.MISS
            || eye.distanceToSqr(block.getLocation()) >= eye.distanceToSqr(surface);
    }

    private boolean hasCurrentLineOfSight(Entity entity) {
        return entity != null && mc.player != null && mc.level != null
            && getVisibleAimPoint(entity.getBoundingBox(), mc.player.getEyePosition()) != null;
    }

    private Vec3 getVisibleAimPoint(AABB box, Vec3 eye) {
        Vec3 preferred = getAimPoint(box, eye);
        if (clearAimRay(box, eye, preferred)) {
            return preferred;
        }

        Vec3 center = box.getCenter();
        for (double height : new double[] {.72D, .86D, .44D, .95D, .25D}) {
            Vec3 point = new Vec3(center.x, box.minY + (box.maxY - box.minY) * height, center.z);
            if (clearAimRay(box, eye, point)) {
                return point;
            }
        }
        return null;
    }
    private boolean clearAimRay(AABB box, Vec3 eye, Vec3 point) {
        if (box.contains(eye)) {
            return true;
        }
        Vec3 surface = box.clip(eye, point).orElse(null);
        if (surface == null) {
            return false;
        }
        double reach = getAttackRange();
        if (eye.distanceToSqr(surface) > reach * reach + 1e-6) {
            return false;
        }
        var block = mc.level.clip(
            new ClipContext(eye, surface, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return block.getType() == HitResult.Type.MISS
            || eye.distanceToSqr(block.getLocation()) + 1e-6 >= eye.distanceToSqr(surface);
    }

    private Vec3 getLookVector(float yaw, float pitch) {
        float pitchRad = pitch * ((float) Math.PI / 180.0f);
        float yawRad = -yaw * ((float) Math.PI / 180.0f);
        float cosPitch = Mth.cos(pitchRad);
        float sinPitch = Mth.sin(pitchRad);
        float cosYaw = Mth.cos(yawRad);
        float sinYaw = Mth.sin(yawRad);
        return new Vec3(sinYaw * cosPitch, -sinPitch, cosYaw * cosPitch);
    }

    private int findAxeInHotbar() {
        refreshHotbarScan();
        return cachedAxeSlot;
    }

    private void refreshHotbarScan() {
        if (mc.player == null) {
            return;
        }
        int tick = mc.player.tickCount;
        if (inventoryScanTick == tick) {
            return;
        }

        inventoryScanTick = tick;
        cachedAxeSlot = -1;
        cachedMaceSlot = null;
        double bestScore = -1;
        for (int i = 0; i < 9; ++i) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (cachedAxeSlot < 0 && stack.getItem() instanceof AxeItem) {
                cachedAxeSlot = i;
            }
            if (stack.getItem() != Items.MACE) {
                continue;
            }

            int density = getEnchantmentLevel(Enchantments.DENSITY, stack);
            int breach = getEnchantmentLevel(Enchantments.BREACH, stack);
            int windBurst = getEnchantmentLevel(Enchantments.WIND_BURST, stack);
            double score = (windBurst * 100.0 + density) + breach * 0.1;
            if (score > bestScore) {
                bestScore = score;
                cachedMaceSlot = i;
            }
        }
    }

    private Integer findOptimalMaceSlot() {
        refreshHotbarScan();
        return cachedMaceSlot;
    }

    private int getEnchantmentLevel(ResourceKey<Enchantment> enchantmentKey, ItemStack stack) {
        if (mc.level == null) {
            return 0;
        }
        Holder<Enchantment> entry =
            mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantmentKey);
        return EnchantmentHelper.getItemEnchantmentLevel(entry, stack);
    }

    private enum MaceAttack { NONE, AXE, MACE }
    private enum MacePhase { IDLE, READY, AXE_FOLLOWUP, RECOVERY }

    private record MaceFrame(int tick, int targetId, boolean eligible, boolean shield, boolean stun,
        int selectedSlot, int maceSlot, int axeSlot, boolean usingItem, boolean rayReady, boolean smashReady,
        boolean airborne) {}
    private record MaceDecision(int slot, MaceAttack attack, boolean releaseItem) {
        static final MaceDecision NONE = new MaceDecision(-1, MaceAttack.NONE, false);
        static MaceDecision restore(int slot) {
            return new MaceDecision(slot, MaceAttack.NONE, false);
        }
    }

    private static final int maceSequenceRESPONSE_TICKS = 5;
    private static final int maceSequenceMAX_ATTEMPT_TICKS = 18;
    private MacePhase maceSequencePhase = MacePhase.IDLE;
    private int maceSequenceOriginalSlot = -1;
    private int maceSequenceOwnedSlot = -1;
    private int maceSequenceTargetId = -1;
    private int maceSequenceDeadline;
    private int maceSequenceLastActionTick = -1;
    private int maceSequenceLastAttackTick = -1;
    private int maceSequenceNextAttemptTick = -1;
    private boolean maceSequenceManualOverride;
    private MacePhase maceSequencePreparedFrom = MacePhase.IDLE;
    private int maceSequencePreviousAttackTick = -1;

    boolean maceSequenceOwnsHotbar() {
        return maceSequencePhase != MacePhase.IDLE;
    }
    boolean maceSequenceIsPreparing() {
        return maceSequencePhase == MacePhase.READY;
    }
    boolean maceSequenceIsFollowup() {
        return maceSequencePhase == MacePhase.AXE_FOLLOWUP;
    }
    boolean maceSequenceCanAim(int tick) {
        return !maceSequenceManualOverride && maceSequencePhase != MacePhase.RECOVERY
            && tick >= maceSequenceNextAttemptTick;
    }

    boolean maceSequenceCanFollowup(boolean airborne, boolean shield) {
        return maceSequencePhase == MacePhase.AXE_FOLLOWUP;
    }

    int maceSequenceAbandonPreparation(int tick, int selectedSlot) {
        if (maceSequencePhase != MacePhase.READY || selectedSlot != maceSequenceOwnedSlot
            || maceSequenceManualOverride || tick <= maceSequenceLastActionTick) {
            return -1;
        }
        int restore = maceSequenceOriginalSlot;
        maceSequencePhase = MacePhase.IDLE;
        maceSequenceOriginalSlot = maceSequenceOwnedSlot = maceSequenceTargetId = -1;
        maceSequencePreparedFrom = MacePhase.IDLE;

        return restore;
    }

    int maceSequenceMaintain(int tick, boolean eligible, int liveTargetId, int selectedSlot) {
        if (tick == maceSequenceLastAttackTick && selectedSlot == maceSequenceOwnedSlot) {
            return -1;
        }
        if (!eligible) {
            maceSequenceManualOverride = false;
            return maceSequenceCancel(tick, selectedSlot);
        }
        if (!maceSequenceOwnsHotbar()) {
            return -1;
        }
        if (selectedSlot != maceSequenceOwnedSlot) {
            maceSequenceManualOverride = true;
            return maceSequenceCancel(tick, selectedSlot);
        }
        if (liveTargetId != maceSequenceTargetId || tick >= maceSequenceDeadline
            || tick < maceSequenceLastActionTick
            || (maceSequencePhase == MacePhase.RECOVERY && tick > maceSequenceLastAttackTick)) {
            return maceSequenceCancel(tick, selectedSlot);
        }
        return -1;
    }

    MaceDecision maceSequenceStep(MaceFrame f) {
        boolean wasOwned = maceSequenceOwnsHotbar();
        boolean eligible = f.eligible && (f.airborne || maceSequenceCanFollowup(false, f.shield));
        int restore = maceSequenceMaintain(f.tick, eligible, f.targetId, f.selectedSlot);
        if (wasOwned && !maceSequenceOwnsHotbar()) {
            return MaceDecision.restore(restore);
        }
        if (!eligible || maceSequenceManualOverride || f.tick < maceSequenceNextAttemptTick
            || f.tick == maceSequenceLastActionTick) {
            return MaceDecision.NONE;
        }

        if (!maceSequenceOwnsHotbar()) {
            if (!maceSequenceHotbar(f.maceSlot) || !maceSequenceHotbar(f.selectedSlot)) {
                return MaceDecision.NONE;
            }
            maceSequenceOriginalSlot = maceSequenceOwnedSlot = f.selectedSlot;
            maceSequenceTargetId = f.targetId;
            maceSequenceDeadline = f.tick + maceSequenceMAX_ATTEMPT_TICKS;
            maceSequencePhase = MacePhase.READY;
        }
        if (!maceSequenceHotbar(f.maceSlot)) {
            return MaceDecision.restore(maceSequenceCancel(f.tick, f.selectedSlot));
        }
        if (maceSequencePhase == MacePhase.RECOVERY) {
            return MaceDecision.NONE;
        }

        if (f.usingItem) {
            maceSequenceLastActionTick = f.tick;
            return new MaceDecision(-1, MaceAttack.NONE, true);
        }

        boolean earlyStun =
            f.shield && f.stun && maceSequenceHotbar(f.axeSlot) && maceSequencePhase == MacePhase.READY;
        if (!f.smashReady && !earlyStun) {
            return MaceDecision.NONE;
        }
        if (!f.rayReady) {
            return MaceDecision.NONE;
        }

        MaceAttack attack;
        int slot = f.maceSlot;
        if (maceSequencePhase == MacePhase.AXE_FOLLOWUP) {
            if (f.tick <= maceSequenceLastAttackTick) {
                return MaceDecision.NONE;
            }
            attack = MaceAttack.MACE;
        } else if (f.shield && f.stun && maceSequenceHotbar(f.axeSlot)) {
            attack = MaceAttack.AXE;
            slot = f.axeSlot;
        } else {
            attack = MaceAttack.MACE;
        }

        maceSequencePreparedFrom = maceSequencePhase;
        maceSequencePreviousAttackTick = maceSequenceLastAttackTick;
        maceSequenceOwnedSlot = slot;
        maceSequenceLastActionTick = maceSequenceLastAttackTick = f.tick;
        maceSequencePhase = switch (attack) {
            case AXE -> MacePhase.AXE_FOLLOWUP;
            default -> MacePhase.RECOVERY;
        };
        return new MaceDecision(slot, attack, false);
    }

    void maceSequenceRejectAttack(int tick) {
        if (maceSequenceLastAttackTick != tick || maceSequenceLastActionTick != tick
            || !maceSequenceOwnsHotbar()) {
            return;
        }
        maceSequencePhase = maceSequencePreparedFrom;
        maceSequenceLastAttackTick = maceSequencePreviousAttackTick;
    }

    int maceSequenceCancel(int tick, int selectedSlot) {
        if (!maceSequenceOwnsHotbar()) {
            return -1;
        }
        int restore = selectedSlot == maceSequenceOwnedSlot ? maceSequenceOriginalSlot : -1;
        maceSequencePhase = MacePhase.IDLE;
        maceSequenceOriginalSlot = maceSequenceOwnedSlot = maceSequenceTargetId = -1;

        maceSequenceNextAttemptTick =
            Math.max(tick + 1, maceSequenceLastAttackTick + maceSequenceRESPONSE_TICKS);
        return restore;
    }

    void maceSequenceReset() {
        maceSequencePhase = MacePhase.IDLE;
        maceSequenceOriginalSlot = maceSequenceOwnedSlot = maceSequenceTargetId = -1;
        maceSequenceLastActionTick = maceSequenceLastAttackTick = maceSequenceNextAttemptTick = -1;
        maceSequenceDeadline = 0;
        maceSequenceManualOverride = false;
        maceSequencePreparedFrom = MacePhase.IDLE;
        maceSequencePreviousAttackTick = -1;
    }

    private static boolean maceSequenceHotbar(int slot) {
        return slot >= 0 && slot < 9;
    }
}
