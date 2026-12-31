// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.combat;

import dev.epik.Lucid;
import dev.epik.client.LucidClient;
import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.impl.modules.cart.AutoCart;
import dev.epik.setting.BooleanSetting;
import dev.epik.setting.DragSetting;
import dev.epik.setting.KeybindSetting;
import dev.epik.setting.ModeSetting;
import dev.epik.setting.NumberSetting;
import dev.epik.setting.Setting;
import dev.epik.util.combat.AnchorShieldGeometry;
import dev.epik.util.combat.ClientPredictionState;
import dev.epik.util.combat.PlacementConfirmation;
import dev.epik.util.input.NativeMouse;
import dev.epik.util.rotation.Rotation;
import dev.epik.util.rotation.RotationManager;
import dev.epik.util.rotation.RotationMode;
import dev.epik.util.rotation.RotationMovementCorrection;
import dev.epik.util.rotation.RotationPriority;
import dev.epik.util.rotation.RotationRaycast;
import dev.epik.util.rotation.RotationSmoother;
import dev.epik.util.rotation.RotationTarget;
import dev.epik.util.rotation.RotationUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.lwjgl.glfw.GLFW;

public final class SafeAnchor extends Module {
    private static final Direction[] SUPPORT_DIRECTIONS = {
        Direction.DOWN,
        Direction.NORTH,
        Direction.SOUTH,
        Direction.EAST,
        Direction.WEST,
        Direction.UP
    };
    private static final double FACE_INSET = 0.36;
    private static final float[] FACE_SAMPLES = {0.5f, 0.2f, 0.8f};
    private static final int SHIELD_FALLBACK_CHECKS = 3;
    private static final int CONFIRMATION_TICKS = 3;
    private static final int PENDING_TICKS = 20;
    private static final int SEQUENCE_TICKS = 100;
    private static final int MAX_ATTEMPTS = 8;
    private static final int MAX_DETONATION_ATTEMPTS = 3;
    private static final int MANUAL_ARM_TICKS = 10;
    private static final float RESET_THRESHOLD = 2.0f;

    private final ModeSetting mode = addSetting(new ModeSetting("Mode", "Blatant", "Blatant", "Legit"));
    private final DragSetting shieldDelay = addSetting(new DragSetting("Delay", 30, 30, 0, 300, 1));
    private final LegitAnchorShield legitShield = new LegitAnchorShield(shieldDelay);
    private final BooleanSetting automatic = addSetting(new BooleanSetting("Automatic", true));
    private final KeybindSetting triggerBind = addSetting(new KeybindSetting("Trigger bind", 0));
    private final BooleanSetting hold = addSetting(new BooleanSetting("Hold", false));
    private final DragSetting switchDelay =
            addSetting(new DragSetting("Switch delay", 0, 0, 0, 300, 5));
    private final NumberSetting totemSlot = addSetting(new NumberSetting("Totem slot", 1, 1, 9, 1));
    private final NumberSetting range = addSetting(new NumberSetting("Range", 4.5, 3.0, 6.0, 0.1));
    private final NumberSetting rotationSpeed =
            addSetting(new NumberSetting("Rotation speed", 360, 30, 360, 10));
    private final BooleanSetting autoSwitchBack =
            addSetting(new BooleanSetting("Auto switch back", true));
    private final BooleanSetting diagonalShield =
            addSetting(new BooleanSetting("Diagonal shield", true));

    private enum Step {
        FIND,
        PLACE_ANCHOR,
        CHARGE_ANCHOR,
        PLACE_SHIELD,
        SWITCH_SLOT,
        DETONATE,
        DONE
    }

    private enum Action {
        NONE,
        PLACE_ANCHOR,
        CHARGE_ANCHOR,
        PLACE_SHIELD,
        DETONATE
    }

    private Step step = Step.FIND;
    private Action pendingAction = Action.NONE;
    private Action confirmingAction = Action.NONE;
    private final PlacementConfirmation confirmation = new PlacementConfirmation();
    private BlockPos lastShieldPlaced;
    private BlockPos anchorPos;
    private BlockPos shieldPos;
    private BlockHitResult selectedAnchorHit;
    private BlockHitResult pendingHit;
    private Vec3 aimPoint;

    private int originalSlot = -1;
    private int ownedSlot = -1;
    private LocalPlayer ownerPlayer;
    private ClientLevel ownerWorld;
    private ClientLevel trackedWorld;
    private int pendingTicks;
    private int confirmationTicks;
    private int attempts;
    private int lastActionTick = -1;
    private int queuedActivations;
    private int sequenceTicks;
    private long waitUntilMs;

    private boolean sequenceActive;
    private boolean rotationInitialized;
    private boolean anchorChargeSent;
    private boolean shieldPlacementSent;
    private boolean shieldSkipped;
    private int shieldBlockedTicks;
    private int lastShieldBlockedTick = -1;
    private boolean detonationSent;
    private int detonationAttempts;
    private BlockPos manualPlacementCandidate;
    private int manualArmTicks;
    private boolean triggerDown;
    private boolean holdSuppressed;
    private boolean useDown;
    private static SafeAnchor instance;
    private int trackedTrigger;
    private int triggerClicks;
    private boolean triggerHeld;

    public SafeAnchor() {
        super(
                "safe_anchor",
                "Safe Anchor",
                "Places, charges, protects and detonates a respawn anchor",
                Category.COMBAT);
        instance = this;
    }

    @Override
    public boolean shouldShowSetting(Setting<?> setting) {
        return setting == mode || (blatantMode() ? setting != shieldDelay : setting == shieldDelay);
    }

    private boolean blatantMode() {
        return mode.getValue().equals("Blatant");
    }

    public static boolean legitEnabled() {
        return instance != null && instance.isEnabled() && !instance.blatantMode();
    }

    public static void trackLegitAnchor(Minecraft client, BlockPos position) {
        if (legitEnabled()) {
            instance.legitShield.track(client, position);
        }
    }

    public static void observeLegitAim(Minecraft client) {
        if (legitEnabled()) {
            instance.legitShield.observeAim(client);
        }
    }

    public static void onRightMouseRelease() {
        if (legitEnabled()) {
            instance.legitShield.endHold();
        }
    }

    public static boolean placeLegitShield(Minecraft client) {
        return legitEnabled() && instance.legitShield.placeIfReady(client, instance);
    }

    public static boolean suppressLegitUse(Minecraft client) {
        return legitEnabled() && instance.legitShield.suppressVanillaUse(client);
    }

    public static boolean legitActionThisTick(Minecraft client) {
        return legitEnabled() && instance.legitShield.actionThisTick(client);
    }

    public static void onTriggerInput(int code, int action) {
        if (instance != null && instance.isEnabled() && instance.blatantMode()) {
            instance.handleTriggerInput(Minecraft.getInstance(), code, action);
        }
    }

    public static void onInputUnavailable() {
        if (instance == null || !instance.isEnabled()) {
            return;
        }

        instance.legitShield.clear();
        instance.triggerHeld = false;
        instance.triggerClicks = 0;
        if (instance.sequenceActive) {
            instance.abortSequence();
        }
    }

    private void handleTriggerInput(Minecraft client, int code, int action) {
        refreshTrigger();
        if (trackedTrigger == 0 || code != trackedTrigger) {
            return;
        }

        if (action == GLFW.GLFW_RELEASE) {
            triggerHeld = false;
        } else if (action == GLFW.GLFW_PRESS && !triggerHeld && acceptsTrigger(client)) {
            triggerHeld = true;
            triggerClicks = Math.min(triggerClicks + 1, 32);
        }
    }

    private void refreshTrigger() {
        int configured = triggerBind.getValue();
        if (trackedTrigger != configured) {
            trackedTrigger = configured;
            triggerHeld = false;
            triggerClicks = 0;
        }
    }

    public static void tick(Minecraft client) {
        if (instance == null || !instance.isEnabled()) {
            return;
        }

        if (instance.blatantMode()) {
            instance.legitShield.clear();
            instance.prepareTick(client);
        } else if (instance.sequenceActive) {
            instance.abortSequence();
        }
    }

    public static void postRotationTick(Minecraft client) {
        if (instance != null && instance.isEnabled() && instance.blatantMode()) {
            instance.commitTick(client);
        }
    }

    public static boolean anyAnchorOwnsInput() {
        return instance != null && instance.ownsUseInput();
    }

    private boolean ownsUseInput() {
        Minecraft client = Minecraft.getInstance();
        return isEnabled()
                && blatantMode()
                && sequenceActive
                && ownerPlayer == client.player
                && ownerWorld == client.level
                && client.player != null
                && client.player.getInventory().getSelectedSlot() == ownedSlot;
    }

    private boolean secondaryUse(Minecraft minecraft) {
        return minecraft.player.isSecondaryUseActive() || minecraft.options.keyShift.isDown();
    }

    @Override
    protected void onEnable() {
        Minecraft minecraft = Minecraft.getInstance();
        queuedActivations = 0;
        sequenceActive = false;
        manualPlacementCandidate = null;
        manualArmTicks = 0;
        triggerDown = false;
        useDown = false;
        trackedTrigger = triggerBind.getValue();
        triggerClicks = 0;
        triggerHeld = isTriggerPhysicallyDown(minecraft);
        holdSuppressed = triggerHeld;
        trackedWorld = minecraft.level;
        lastShieldPlaced = null;
    }

    @Override
    protected void onDisable() {
        legitShield.clear();
        queuedActivations = 0;
        finishSequence();
        trackedWorld = null;
        lastShieldPlaced = null;
        triggerDown = false;
        triggerHeld = false;
        triggerClicks = 0;
        holdSuppressed = false;
        useDown = false;
    }

    private void prepareTick(Minecraft minecraft) {
        AutoTotem totem = LucidClient.MODULE_MANAGER.getModule(AutoTotem.class);
        if (totem != null && totem.needsInput(minecraft)) {
            if (sequenceActive) {
                abortSequence();
            }
            triggerClicks = 0;
            holdSuppressed = triggerHeld;
            return;
        }

        handleInput(minecraft);

        if (!canRun(minecraft)) {
            holdSuppressed = triggerDown;
            if (sequenceActive || rotationInitialized || originalSlot >= 0) {
                abortSequence();
            }
            return;
        }
        if (trackedWorld != minecraft.level) {
            holdSuppressed = triggerDown;
            abortSequence();
            trackedWorld = minecraft.level;
            lastShieldPlaced = null;
        }
        if (sequenceActive
                && (ownerPlayer != minecraft.player
                        || ownerWorld != minecraft.level
                        || minecraft.player.getInventory().getSelectedSlot() != ownedSlot)) {
            holdSuppressed = triggerDown;
            abortSequence();
            return;
        }
        if (sequenceActive && !confirmation.pending() && ++sequenceTicks > SEQUENCE_TICKS) {
            holdSuppressed = triggerDown;
            abortSequence();
            return;
        }

        if (!sequenceActive) {
            if (rotationInitialized || originalSlot >= 0) {
                finishSequence();
            }
            if (automatic.getValue()) {
                startQueuedSequence(minecraft);
            } else {
                BlockPos manual = detectManualAnchor(minecraft);
                if (manual != null) {
                    startSequence(minecraft, manual);
                }
            }
        }
        if (!sequenceActive) {
            return;
        }

        if (confirmation.pending()) {
            var result =
                    confirmation.poll(
                            ((ClientPredictionState) minecraft.level).lucid$acknowledgedSequence(),
                            expectedActionState(minecraft, confirmingAction),
                            PENDING_TICKS * 3);
            if (result == PlacementConfirmation.Result.WAITING) {
                return;
            }
            if (result != PlacementConfirmation.Result.CONFIRMED) {
                Lucid.LOGGER.warn(
                        "{} stopped: {} {} at anchor {}, shield {}",
                        getName(),
                        confirmingAction,
                        result,
                        anchorPos,
                        shieldPos);
                holdSuppressed = triggerDown;
                abortSequence();
                return;
            }
            confirmingAction = Action.NONE;
        }
        if (step == Step.DONE
                || (detonationSent && !isBlock(minecraft, anchorPos, Blocks.RESPAWN_ANCHOR))) {
            completeSequence(minecraft);
            if (!sequenceActive) {
                return;
            }
        }

        if (secondaryUse(minecraft)) {
            return;
        }

        if (minecraft.player.isUsingItem()) {
            minecraft.gameMode.releaseUsingItem(minecraft.player);
            lastActionTick = minecraft.player.tickCount;
            return;
        }
        if (minecraft.gameMode.isDestroying()) {
            minecraft.gameMode.stopDestroyBlock();
            lastActionTick = minecraft.player.tickCount;
            return;
        }

        if ((step == Step.PLACE_SHIELD || step == Step.SWITCH_SLOT || step == Step.DETONATE)
                && !detonationSent
                && !isAnchorCharged(minecraft)) {
            holdSuppressed = triggerDown;
            abortSequence();
            return;
        }
        if (pendingAction != Action.NONE) {
            if (++pendingTicks > PENDING_TICKS) {
                abortSequence();
                return;
            }
            refreshPendingHit(minecraft);
        } else if (System.currentTimeMillis() >= waitUntilMs) {
            prepareNextAction(minecraft);
        }
        if (!sequenceActive || aimPoint == null) {
            return;
        }

        aimAt(minecraft, aimPoint);
    }

    private void commitTick(Minecraft minecraft) {
        if (!sequenceActive || confirmation.pending() || pendingAction == Action.NONE) {
            return;
        }
        if (!canRun(minecraft)
                || ownerPlayer != minecraft.player
                || ownerWorld != minecraft.level
                || minecraft.player.getInventory().getSelectedSlot() != ownedSlot) {
            holdSuppressed = triggerDown;
            abortSequence();
            return;
        }

        executePending(minecraft);
    }

    private void executePending(Minecraft minecraft) {
        if (pendingAction == Action.NONE || pendingHit == null) {
            return;
        }
        if (lastActionTick == minecraft.player.tickCount) {
            return;
        }
        if (secondaryUse(minecraft)) {
            return;
        }
        if (minecraft.player.isUsingItem() || minecraft.gameMode.isDestroying()) {
            return;
        }

        if (pendingAction == Action.DETONATE && reconsiderShieldFallback(minecraft)) {
            return;
        }
        if (pendingAction == Action.PLACE_SHIELD && shieldBlockedByPlayer(minecraft, shieldPos)) {
            deferShieldPlacement(minecraft);
            return;
        }
        Rotation rotation = RotationManager.packetRotation().orElse(null);

        BlockHitResult alignedHit =
                rotation == null ? null : alignedPendingHit(minecraft, rotation);
        if (alignedHit == null) {
            return;
        }
        pendingHit = alignedHit;
        if (!isPendingStillValid(minecraft)) {
            clearPending();
            if (++attempts >= MAX_ATTEMPTS) {
                abortSequence();
            }
            return;
        }

        lastActionTick = minecraft.player.tickCount;
        Action action = pendingAction;
        BlockHitResult hit = pendingHit;
        ClientPredictionState prediction = (ClientPredictionState) minecraft.level;
        int beforeSequence = prediction.lucid$currentSequence();
        try {
            minecraft.gameMode.useItemOn(minecraft.player, InteractionHand.MAIN_HAND, hit);
        } catch (RuntimeException failure) {
            abortSequence();
            return;
        }
        clearPending();

        int sentSequence = prediction.lucid$currentSequence();
        if (sentSequence <= beforeSequence) {
            if (++attempts >= MAX_ATTEMPTS) {
                abortSequence();
            }
            return;
        }

        attempts = 0;
        confirmationTicks = 0;
        confirmingAction = action;

        confirmation.afterPrediction(sentSequence, expectedActionState(minecraft, action));
        NativeMouse.mirrorUseClick(minecraft, this);
        switch (action) {
            case PLACE_ANCHOR -> {
                step = Step.CHARGE_ANCHOR;
            }
            case CHARGE_ANCHOR -> {
                anchorChargeSent = true;
                step = Step.CHARGE_ANCHOR;
            }
            case PLACE_SHIELD -> {
                lastShieldPlaced = shieldPos;
                shieldPlacementSent = true;
                step = Step.PLACE_SHIELD;
            }
            case DETONATE -> {
                detonationSent = true;
                detonationAttempts++;
                step = Step.DETONATE;
            }
            case NONE -> {}
        }
        waitUntilMs =
                System.currentTimeMillis()
                        + (long) Math.ceil(Math.max(0.0, switchDelay.getRandomValue()));
    }

    private boolean expectedActionState(Minecraft minecraft, Action action) {
        return switch (action) {
            case PLACE_ANCHOR -> isBlock(minecraft, anchorPos, Blocks.RESPAWN_ANCHOR);
            case CHARGE_ANCHOR -> isAnchorCharged(minecraft);
            case PLACE_SHIELD -> isBlock(minecraft, shieldPos, Blocks.GLOWSTONE);
            case DETONATE -> !isBlock(minecraft, anchorPos, Blocks.RESPAWN_ANCHOR);
            case NONE -> false;
        };
    }

    private void handleInput(Minecraft minecraft) {
        refreshTrigger();
        if (!acceptsTrigger(minecraft)) {
            triggerHeld = false;
            triggerClicks = 0;
        }

        boolean down = triggerHeld;
        if (!down) {
            holdSuppressed = false;
        }
        if (automatic.getValue() && hold.getValue()) {

            triggerClicks = 0;
            if (!down) {
                queuedActivations = 0;
                if (triggerDown && sequenceActive) {
                    abortSequence();
                }
            } else if (!holdSuppressed) {
                requestActivation(minecraft);
            }
        } else {
            while (triggerClicks > 0) {
                triggerClicks--;
                requestActivation(minecraft);
            }
        }
        triggerDown = down;

        boolean use = minecraft.options.keyUse.isDown();
        if (use && !useDown && !automatic.getValue()) {
            armManualPlacement(minecraft);
        }
        useDown = use;
    }

    private void requestActivation(Minecraft minecraft) {
        if (!canRun(minecraft) || !automatic.getValue()) {
            return;
        }
        if (sequenceActive) {
            if (queuedActivations < 1) {
                queuedActivations++;
            }
            return;
        }
        startSequence(minecraft, null);
    }

    private void startQueuedSequence(Minecraft minecraft) {
        if (sequenceActive || queuedActivations <= 0) {
            return;
        }
        queuedActivations--;
        startSequence(minecraft, null);
    }

    private void startSequence(Minecraft minecraft, BlockPos manualAnchor) {
        if (!canRun(minecraft)) {
            return;
        }
        sequenceActive = true;
        step = manualAnchor == null ? Step.FIND : Step.CHARGE_ANCHOR;
        pendingAction = Action.NONE;
        confirmation.clear();
        confirmingAction = Action.NONE;
        anchorPos = manualAnchor;
        shieldPos = null;
        selectedAnchorHit = null;
        pendingHit = null;
        aimPoint = null;
        ownerPlayer = minecraft.player;
        ownerWorld = minecraft.level;
        originalSlot = ownedSlot = minecraft.player.getInventory().getSelectedSlot();
        pendingTicks = 0;
        confirmationTicks = 0;
        shieldPlacementSent = false;
        waitUntilMs = 0L;
        attempts = 0;
        lastActionTick = -1;
        sequenceTicks = 0;
        rotationInitialized = false;
        anchorChargeSent = false;
        shieldSkipped = false;
        shieldBlockedTicks = 0;
        lastShieldBlockedTick = -1;
        detonationSent = false;
        detonationAttempts = 0;
        manualPlacementCandidate = null;
        manualArmTicks = 0;

        if (manualAnchor != null) {
            shieldPos = preferredShieldPosition(minecraft);
        }
    }

    private void finishSequence() {
        sequenceActive = false;
        confirmation.clear();
        confirmingAction = Action.NONE;
        restoreSlot(Minecraft.getInstance());
        clearPending();
        anchorPos = null;
        shieldPos = null;
        selectedAnchorHit = null;
        aimPoint = null;
        step = Step.FIND;
        waitUntilMs = 0L;
        attempts = 0;
        lastActionTick = -1;
        sequenceTicks = 0;
        pendingTicks = 0;
        confirmationTicks = 0;
        anchorChargeSent = false;
        shieldPlacementSent = false;
        shieldSkipped = false;
        shieldBlockedTicks = 0;
        lastShieldBlockedTick = -1;
        detonationSent = false;
        detonationAttempts = 0;
        manualPlacementCandidate = null;
        manualArmTicks = 0;
        releaseRotation();
        ownerPlayer = null;
        ownerWorld = null;
    }

    private void abortSequence() {
        queuedActivations = 0;
        finishSequence();
    }

    private void completeSequence(Minecraft minecraft) {
        finishSequence();

        if (automatic.getValue()) {
            startQueuedSequence(minecraft);
        }
        if (!sequenceActive) {
            return;
        }

        if (!selectCrosshairTarget(minecraft)) {
            abortSequence();
            return;
        }
        if (step == Step.FIND) {
            step = Step.PLACE_ANCHOR;
        }
    }

    private void prepareNextAction(Minecraft minecraft) {
        for (int transitions = 0;
                transitions < Step.values().length
                        && sequenceActive
                        && !confirmation.pending()
                        && pendingAction == Action.NONE
                        && System.currentTimeMillis() >= waitUntilMs;
                transitions++) {
            Step previous = step;
            switch (step) {
                case FIND -> {
                    if (!selectCrosshairTarget(minecraft)) {
                        abortSequence();
                        return;
                    }
                    if (step == Step.FIND) {
                        step = Step.PLACE_ANCHOR;
                    }
                }
                case PLACE_ANCHOR -> prepareAnchorPlacement(minecraft);
                case CHARGE_ANCHOR -> prepareCharge(minecraft);
                case PLACE_SHIELD -> prepareShield(minecraft);
                case SWITCH_SLOT -> {
                    if (!switchToDetonationSlot(minecraft)) {
                        abortSequence();
                        return;
                    }
                    step = Step.DETONATE;
                }
                case DETONATE -> prepareDetonation(minecraft);
                case DONE -> completeSequence(minecraft);
            }
            if (step == previous) {
                return;
            }
        }
    }

    private boolean selectCrosshairTarget(Minecraft minecraft) {

        HitResult target =
                RotationRaycast.trace(
                        RotationUtils.playerRotation(),
                        placementRange(minecraft),
                        minecraft.player.entityInteractionRange(),
                        ClipContext.Fluid.NONE,
                        entity -> !entity.isSpectator() && entity.isPickable());
        return selectCrosshairTarget(minecraft, target);
    }

    private boolean selectCrosshairTarget(Minecraft minecraft, HitResult target) {
        if (!(target instanceof BlockHitResult crosshair)
                || crosshair.getType() != HitResult.Type.BLOCK) {
            return false;
        }

        BlockPos hitPos = crosshair.getBlockPos().immutable();
        crosshair = crosshair.withPosition(hitPos);
        boolean existingAnchor = isBlock(minecraft, hitPos, Blocks.RESPAWN_ANCHOR);
        if (!existingAnchor
                && hitPos.equals(lastShieldPlaced)
                && isBlock(minecraft, hitPos, Blocks.GLOWSTONE)) {
            return false;
        }
        if ((!existingAnchor && findHotbarSlot(minecraft, Items.RESPAWN_ANCHOR) == -1)
                || findHotbarSlot(minecraft, Items.GLOWSTONE) == -1) {
            return false;
        }

        BlockPos candidate =
                existingAnchor || isPlacementCell(minecraft, hitPos)
                        ? hitPos
                        : hitPos.relative(crosshair.getDirection());

        if (!existingAnchor
                && (!isPlacementCell(minecraft, candidate)
                        || isStackedAnchorCell(minecraft, candidate))) {
            return false;
        }
        if (candidate.equals(minecraft.player.blockPosition())
                || candidate.equals(minecraft.player.blockPosition().below())) {
            return false;
        }

        double maxRange = placementRange(minecraft);
        if (new AABB(candidate).distanceToSqr(minecraft.player.getEyePosition())
                > maxRange * maxRange) {
            return false;
        }
        if (!existingAnchor && isAnyPlayerInside(minecraft, candidate)) {
            return false;
        }

        BlockHitResult anchorHit =
                existingAnchor ? crosshair : findPlacementHit(minecraft, candidate);
        if (anchorHit == null) {
            return false;
        }

        anchorPos = candidate;
        selectedAnchorHit = anchorHit;
        shieldPos = preferredShieldPosition(minecraft);
        shieldSkipped = false;
        if (existingAnchor) {
            step = isAnchorCharged(minecraft) ? Step.PLACE_SHIELD : Step.CHARGE_ANCHOR;
        }
        return true;
    }

    private void armManualPlacement(Minecraft minecraft) {
        if (!(minecraft.hitResult instanceof BlockHitResult hit)
                || !isHolding(minecraft, Items.RESPAWN_ANCHOR)) {
            return;
        }
        BlockPos pos = hit.getBlockPos();
        if (isBlock(minecraft, pos, Blocks.RESPAWN_ANCHOR)) {
            return;
        }
        manualPlacementCandidate =
                isPlacementCell(minecraft, pos) ? pos : pos.relative(hit.getDirection());
        manualArmTicks = MANUAL_ARM_TICKS;
    }

    private BlockPos detectManualAnchor(Minecraft minecraft) {
        if (manualPlacementCandidate == null) {
            return null;
        }
        if (--manualArmTicks < 0) {
            manualPlacementCandidate = null;
            return null;
        }

        BlockPos candidate = manualPlacementCandidate;
        BlockState state = minecraft.level.getBlockState(candidate);
        boolean placed =
                state.getBlock() == Blocks.RESPAWN_ANCHOR
                        && state.hasProperty(BlockStateProperties.RESPAWN_ANCHOR_CHARGES)
                        && state.getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES) == 0;
        if (!placed) {
            return null;
        }

        manualPlacementCandidate = null;
        manualArmTicks = 0;
        return candidate;
    }

    private void prepareAnchorPlacement(Minecraft minecraft) {
        if (anchorPos == null) {
            abortSequence();
            return;
        }
        if (isBlock(minecraft, anchorPos, Blocks.RESPAWN_ANCHOR)) {
            step = isAnchorCharged(minecraft) ? Step.PLACE_SHIELD : Step.CHARGE_ANCHOR;
            return;
        }
        if (!isPlacementCell(minecraft, anchorPos) || isStackedAnchorCell(minecraft, anchorPos)) {
            abortSequence();
            return;
        }
        if (!switchTo(minecraft, Items.RESPAWN_ANCHOR)) {
            abortSequence();
            return;
        }
        BlockHitResult hit =
                minecraft.level.getBlockState(anchorPos).isAir()
                                && selectedAnchorHit != null
                                && isPlacementHitForCell(minecraft, selectedAnchorHit, anchorPos)
                        ? selectedAnchorHit
                        : findPlacementHit(minecraft, anchorPos);
        if (hit != null) {
            queue(Action.PLACE_ANCHOR, hit);
        }
    }

    private void prepareCharge(Minecraft minecraft) {
        if (anchorPos == null) {
            abortSequence();
            return;
        }
        if (!isBlock(minecraft, anchorPos, Blocks.RESPAWN_ANCHOR)) {
            holdSuppressed = triggerDown;
            abortSequence();
            return;
        }
        if (isAnchorCharged(minecraft)) {
            step = Step.PLACE_SHIELD;
            return;
        }
        if (anchorChargeSent) {
            holdSuppressed = triggerDown;
            abortSequence();
            return;
        }
        anchorChargeSent = false;
        if (!switchTo(minecraft, Items.GLOWSTONE)) {
            abortSequence();
            return;
        }
        BlockHitResult hit = anchorInteractionHit(minecraft);
        if (hit != null) {
            queue(Action.CHARGE_ANCHOR, hit);
        }
    }

    private void prepareShield(Minecraft minecraft) {
        if (!isAnchorCharged(minecraft)) {
            step = Step.CHARGE_ANCHOR;
            return;
        }
        if (isBlock(minecraft, shieldPos, Blocks.GLOWSTONE)) {
            shieldSkipped = false;
            shieldBlockedTicks = 0;
            step = Step.SWITCH_SLOT;
            return;
        }
        if (shieldPlacementSent) {
            holdSuppressed = triggerDown;
            abortSequence();
            return;
        }
        shieldPlacementSent = false;
        selectReachableShieldPosition(minecraft);
        if (shieldBlockedByPlayer(minecraft, shieldPos)
                || !isPlacementCell(minecraft, shieldPos)
                || !switchTo(minecraft, Items.GLOWSTONE)) {
            deferShieldPlacement(minecraft);
            return;
        }
        BlockHitResult hit = findPlacementHit(minecraft, shieldPos);
        if (hit == null) {
            deferShieldPlacement(minecraft);
            return;
        }
        shieldBlockedTicks = 0;
        lastShieldBlockedTick = -1;
        queue(Action.PLACE_SHIELD, hit);
    }

    private void prepareDetonation(Minecraft minecraft) {
        if (anchorPos == null) {
            abortSequence();
            return;
        }
        if (!isBlock(minecraft, anchorPos, Blocks.RESPAWN_ANCHOR)) {

            step = detonationSent ? Step.DONE : Step.CHARGE_ANCHOR;
            return;
        }
        if (!isAnchorCharged(minecraft)) {
            detonationSent = false;
            step = Step.CHARGE_ANCHOR;
            return;
        }
        if (detonationSent) {
            if (++confirmationTicks <= CONFIRMATION_TICKS) {
                return;
            }
            if (detonationAttempts >= MAX_DETONATION_ATTEMPTS) {
                abortSequence();
                return;
            }
            detonationSent = false;
            confirmationTicks = 0;
        }
        if (reconsiderShieldFallback(minecraft)) {
            return;
        }
        if (!shieldSkipped && !isBlock(minecraft, shieldPos, Blocks.GLOWSTONE)) {
            shieldPlacementSent = false;
            step = Step.PLACE_SHIELD;
            return;
        }
        if (hasDangerousDroppedItemNear(minecraft, anchorPos)) {
            step = Step.DONE;
            return;
        }
        BlockHitResult hit = anchorInteractionHit(minecraft);
        if (hit != null) {
            queue(Action.DETONATE, hit);
        }
    }

    private void queue(Action action, BlockHitResult hit) {
        pendingTicks = 0;
        pendingAction = action;
        pendingHit = hit;
        aimPoint = hit.getLocation();
    }

    private void deferShieldPlacement(Minecraft minecraft) {
        clearPending();
        if (lastShieldBlockedTick != minecraft.player.tickCount) {
            lastShieldBlockedTick = minecraft.player.tickCount;
            shieldBlockedTicks++;
        }
        if (shieldBlockedTicks >= SHIELD_FALLBACK_CHECKS) {

            shieldSkipped = true;
            step = Step.SWITCH_SLOT;
        }
    }

    private boolean reconsiderShieldFallback(Minecraft minecraft) {
        if (!shieldSkipped || detonationSent) {
            return false;
        }
        selectReachableShieldPosition(minecraft);
        if (isBlock(minecraft, shieldPos, Blocks.GLOWSTONE)) {
            shieldSkipped = false;
            shieldBlockedTicks = 0;
            return false;
        }
        if (shieldBlockedByPlayer(minecraft, shieldPos)
                || !isPlacementCell(minecraft, shieldPos)
                || findHotbarSlot(minecraft, Items.GLOWSTONE) == -1
                || findPlacementHit(minecraft, shieldPos) == null) {
            return false;
        }
        shieldSkipped = false;
        shieldBlockedTicks = 0;
        lastShieldBlockedTick = -1;
        shieldPlacementSent = false;
        confirmationTicks = 0;
        clearPending();
        step = Step.PLACE_SHIELD;
        return true;
    }

    private boolean isPendingStillValid(Minecraft minecraft) {
        if (pendingHit == null) {
            return false;
        }
        return switch (pendingAction) {
            case PLACE_ANCHOR ->
                    anchorPos != null
                            && isPlacementCell(minecraft, anchorPos)
                            && !isStackedAnchorCell(minecraft, anchorPos)
                            && isHolding(minecraft, Items.RESPAWN_ANCHOR)
                            && isPlacementHitForCell(minecraft, pendingHit, anchorPos);
            case CHARGE_ANCHOR ->
                    anchorPos != null
                            && isBlock(minecraft, anchorPos, Blocks.RESPAWN_ANCHOR)
                            && !secondaryUse(minecraft)
                            && !isAnchorCharged(minecraft)
                            && isHolding(minecraft, Items.GLOWSTONE)
                            && pendingHit.getBlockPos().equals(anchorPos);
            case PLACE_SHIELD ->
                    shieldPos != null
                            && anchorPos != null
                            && shieldPos.getY() == anchorPos.getY()
                            && !shieldSkipped
                            && isAnchorCharged(minecraft)
                            && isPlacementCell(minecraft, shieldPos)
                            && isHolding(minecraft, Items.GLOWSTONE)
                            && !pendingHit.getBlockPos().equals(anchorPos)
                            && isPlacementHitForCell(minecraft, pendingHit, shieldPos);
            case DETONATE ->
                    anchorPos != null
                            && isBlock(minecraft, anchorPos, Blocks.RESPAWN_ANCHOR)
                            && !secondaryUse(minecraft)
                            && isAnchorCharged(minecraft)
                            && !isHolding(minecraft, Items.GLOWSTONE)
                            && (shieldSkipped || isBlock(minecraft, shieldPos, Blocks.GLOWSTONE))
                            && pendingHit.getBlockPos().equals(anchorPos);
            case NONE -> false;
        };
    }

    private boolean isPlacementHitForCell(Minecraft minecraft, BlockHitResult hit, BlockPos cell) {
        if (hit == null || cell == null) {
            return false;
        }
        BlockPlaceContext context =
                new BlockPlaceContext(
                        minecraft.player,
                        InteractionHand.MAIN_HAND,
                        minecraft.player.getMainHandItem(),
                        hit);
        return context.canPlace() && context.getClickedPos().equals(cell);
    }

    private boolean isStackedAnchorCell(Minecraft minecraft, BlockPos cell) {
        Block blockBelow = minecraft.level.getBlockState(cell.below()).getBlock();
        return blockBelow == Blocks.GLOWSTONE || blockBelow == Blocks.RESPAWN_ANCHOR;
    }

    private void refreshPendingHit(Minecraft minecraft) {
        BlockHitResult refreshed =
                switch (pendingAction) {
                    case PLACE_ANCHOR -> findPlacementHit(minecraft, anchorPos);
                    case CHARGE_ANCHOR, DETONATE -> anchorInteractionHit(minecraft);
                    case PLACE_SHIELD -> findPlacementHit(minecraft, shieldPos);
                    case NONE -> null;
                };
        if (refreshed == null) {
            clearPending();
            if (++attempts >= MAX_ATTEMPTS) {
                abortSequence();
            }
            return;
        }
        pendingHit = refreshed;
        aimPoint = refreshed.getLocation();
    }

    private BlockHitResult alignedPendingHit(Minecraft minecraft, Rotation rotation) {
        if (pendingHit == null || aimPoint == null) {
            return null;
        }

        BlockHitResult ray =
                RotationRaycast.blocks(rotation, placementRange(minecraft), ClipContext.Fluid.NONE);
        return ray != null
                        && ray.getType() == HitResult.Type.BLOCK
                        && ray.getBlockPos().equals(pendingHit.getBlockPos())
                        && ray.getDirection() == pendingHit.getDirection()
                ? ray
                : null;
    }

    private java.util.List<BlockPos> shieldCandidates(Minecraft minecraft) {
        if (anchorPos == null) {
            return java.util.List.of();
        }
        return AnchorShieldGeometry.candidates(
                        minecraft.player.getX() - (anchorPos.getX() + .5),
                        minecraft.player.getZ() - (anchorPos.getZ() + .5),
                        diagonalShield.getValue())
                .stream()
                .map(offset -> anchorPos.offset(offset.x(), 0, offset.z()))
                .toList();
    }

    private BlockPos preferredShieldPosition(Minecraft minecraft) {
        var candidates = shieldCandidates(minecraft);
        return candidates.isEmpty() ? null : candidates.getFirst();
    }

    private void selectReachableShieldPosition(Minecraft minecraft) {
        if (isBlock(minecraft, shieldPos, Blocks.GLOWSTONE)) {
            return;
        }
        var candidates = shieldCandidates(minecraft);
        for (BlockPos candidate : candidates) {
            if (isBlock(minecraft, candidate, Blocks.GLOWSTONE)
                    || (!shieldBlockedByPlayer(minecraft, candidate)
                            && isPlacementCell(minecraft, candidate)
                            && findPlacementHit(minecraft, candidate) != null)) {
                shieldPos = candidate;
                return;
            }
        }
        shieldPos = candidates.isEmpty() ? null : candidates.getFirst();
    }

    private void aimAt(Minecraft minecraft, Vec3 point) {
        float speed = rotationSpeed.getValue().floatValue();
        RotationManager.request(
                this,
                RotationTarget.to(RotationUtils.to(point))
                        .mode(RotationMode.SILENT)
                        .priority(RotationPriority.SAFE_ANCHOR)
                        .smoother(RotationSmoother.linear(speed, speed))
                        .movementCorrection(RotationMovementCorrection.STRICT)
                        .ticksUntilReset(1)
                        .resetThreshold(RESET_THRESHOLD)
                        .sensitivityFix(true)
                        .build());
        rotationInitialized = true;
    }

    private void releaseRotation() {
        if (rotationInitialized) {
            RotationManager.clear(this);
        }
        rotationInitialized = false;
    }

    private BlockHitResult findPlacementHit(Minecraft minecraft, BlockPos cell) {
        if (cell == null) {
            return null;
        }
        BlockHitResult replacement = findReplacementHit(minecraft, cell);
        if (replacement != null) {
            return replacement;
        }

        Vec3 eye = minecraft.player.getEyePosition();
        double maxRange = placementRange(minecraft);
        BlockHitResult best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Direction direction : SUPPORT_DIRECTIONS) {
            BlockPos support = cell.relative(direction);
            BlockState state = minecraft.level.getBlockState(support);
            if (state.isAir()
                    || state.canBeReplaced()
                    || !state.getFluidState().isEmpty()
                    || state.getShape(minecraft.level, support).isEmpty()
                    || state.getBlock() == Blocks.RESPAWN_ANCHOR) {
                continue;
            }

            Direction face = direction.getOpposite();
            Vec3 point = reachableFacePoint(minecraft, support, face);
            if (point == null) {
                continue;
            }

            double distance = eye.distanceToSqr(point);
            if (distance <= maxRange * maxRange && distance < bestDistance) {
                bestDistance = distance;
                best = new BlockHitResult(point, face, support, false);
            }
        }
        return best;
    }

    private BlockHitResult findReplacementHit(Minecraft minecraft, BlockPos cell) {
        BlockState state = minecraft.level.getBlockState(cell);
        if (state.isAir() || !isPlacementCell(minecraft, cell)) {
            return null;
        }

        Vec3 eye = minecraft.player.getEyePosition();
        BlockHitResult best = null;
        double bestScore = Double.MAX_VALUE;
        for (AABB component : state.getShape(minecraft.level, cell).toAabbs()) {
            AABB bounds = component.move(cell);
            for (Direction face : SUPPORT_DIRECTIONS) {
                Vec3 point = pointOnFace(minecraft, bounds, face);
                if (!isFaceReachable(minecraft, cell, point, face)) {
                    continue;
                }

                double width = bounds.getXsize();
                double height = bounds.getYsize();
                double depth = bounds.getZsize();
                double area =
                        switch (face) {
                            case UP, DOWN -> width * depth;
                            case NORTH, SOUTH -> width * height;
                            case EAST, WEST -> depth * height;
                        };
                double score = eye.distanceToSqr(point) / Math.max(0.02, area);
                if (score < bestScore) {
                    bestScore = score;
                    best = new BlockHitResult(point, face, cell, false);
                }
            }
        }
        return best;
    }

    private BlockHitResult anchorInteractionHit(Minecraft minecraft) {
        if (anchorPos == null) {
            return null;
        }
        Direction preferred = directionTowardPlayer(minecraft, anchorPos);
        Direction[] faces = {
            preferred,
            Direction.NORTH,
            Direction.SOUTH,
            Direction.EAST,
            Direction.WEST,
            Direction.UP,
            Direction.DOWN
        };
        for (Direction face : faces) {
            Vec3 point = reachableFacePoint(minecraft, anchorPos, face);
            if (point != null) {
                return new BlockHitResult(point, face, anchorPos, false);
            }
        }
        return null;
    }

    private boolean isFaceReachable(
            Minecraft minecraft, BlockPos support, Vec3 hit, Direction face) {
        Vec3 eye = minecraft.player.getEyePosition();
        double maxRange = placementRange(minecraft);
        if (eye.distanceToSqr(hit) > maxRange * maxRange) {
            return false;
        }

        Vec3 inside =
                hit.add(
                        -face.getStepX() * 0.002,
                        -face.getStepY() * 0.002,
                        -face.getStepZ() * 0.002);
        BlockHitResult ray =
                minecraft.level.clip(
                        new ClipContext(
                                eye,
                                inside,
                                ClipContext.Block.OUTLINE,
                                ClipContext.Fluid.NONE,
                                minecraft.player));
        if (ray.getType() != HitResult.Type.BLOCK
                || !ray.getBlockPos().equals(support)
                || ray.getDirection() != face) {
            return false;
        }

        Rotation from = RotationManager.currentRotation();
        if (from == null) {
            from = RotationManager.serverRotation();
        }
        Rotation snapped = RotationUtils.snapToSensitivity(RotationUtils.to(hit), from);
        BlockHitResult aligned = RotationRaycast.blocks(snapped, maxRange, ClipContext.Fluid.NONE);
        return aligned != null
                && aligned.getType() == HitResult.Type.BLOCK
                && aligned.getBlockPos().equals(support)
                && aligned.getDirection() == face;
    }

    private Vec3 reachableFacePoint(Minecraft minecraft, BlockPos pos, Direction face) {
        Vec3 preferred = pointOnFace(minecraft, pos, face);
        if (isFaceReachable(minecraft, pos, preferred, face)) {
            return preferred;
        }

        for (AABB component :
                minecraft.level.getBlockState(pos).getShape(minecraft.level, pos).toAabbs()) {
            AABB bounds = component.move(pos);
            for (double a : FACE_SAMPLES) {
                for (double b : FACE_SAMPLES) {
                    double x = bounds.minX + (bounds.maxX - bounds.minX) * a;
                    double y = bounds.minY + (bounds.maxY - bounds.minY) * b;
                    double z = bounds.minZ + (bounds.maxZ - bounds.minZ) * a;
                    Vec3 point =
                            switch (face) {
                                case UP ->
                                        new Vec3(
                                                x,
                                                bounds.maxY,
                                                bounds.minZ + (bounds.maxZ - bounds.minZ) * b);
                                case DOWN ->
                                        new Vec3(
                                                x,
                                                bounds.minY,
                                                bounds.minZ + (bounds.maxZ - bounds.minZ) * b);
                                case NORTH -> new Vec3(x, y, bounds.minZ);
                                case SOUTH -> new Vec3(x, y, bounds.maxZ);
                                case WEST -> new Vec3(bounds.minX, y, z);
                                case EAST -> new Vec3(bounds.maxX, y, z);
                            };
                    if (isFaceReachable(minecraft, pos, point, face)) {
                        return point;
                    }
                }
            }
        }
        return null;
    }

    private Vec3 pointOnFace(Minecraft minecraft, BlockPos block, Direction face) {
        VoxelShape shape = minecraft.level.getBlockState(block).getShape(minecraft.level, block);
        AABB bounds = shape.isEmpty() ? new AABB(block) : shape.bounds().move(block);
        return pointOnFace(minecraft, bounds, face);
    }

    private Vec3 pointOnFace(Minecraft minecraft, AABB bounds, Direction face) {
        Vec3 aim = minecraft.player.getEyePosition();
        double dx = (bounds.maxX - bounds.minX) * FACE_INSET;
        double dy = (bounds.maxY - bounds.minY) * FACE_INSET;
        double dz = (bounds.maxZ - bounds.minZ) * FACE_INSET;
        double x = Mth.clamp(aim.x, bounds.minX + dx, bounds.maxX - dx);
        double y = Mth.clamp(aim.y, bounds.minY + dy, bounds.maxY - dy);
        double z = Mth.clamp(aim.z, bounds.minZ + dz, bounds.maxZ - dz);
        return switch (face) {
            case UP -> new Vec3(x, bounds.maxY, z);
            case DOWN -> new Vec3(x, bounds.minY, z);
            case NORTH -> new Vec3(x, y, bounds.minZ);
            case SOUTH -> new Vec3(x, y, bounds.maxZ);
            case WEST -> new Vec3(bounds.minX, y, z);
            case EAST -> new Vec3(bounds.maxX, y, z);
        };
    }

    private Direction directionTowardPlayer(Minecraft minecraft, BlockPos block) {
        double dx = minecraft.player.getX() - (block.getX() + 0.5);
        double dz = minecraft.player.getZ() - (block.getZ() + 0.5);
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    private boolean isExplicitlyReplaceable(Minecraft minecraft, BlockPos pos) {
        if (pos == null) {
            return false;
        }
        Block block = minecraft.level.getBlockState(pos).getBlock();
        return block == Blocks.FIRE
                || block == Blocks.SOUL_FIRE
                || minecraft.level.getBlockState(pos).canBeReplaced();
    }

    private boolean isPlacementCell(Minecraft minecraft, BlockPos pos) {
        if (pos == null) {
            return false;
        }
        BlockState state = minecraft.level.getBlockState(pos);
        return state.isAir()
                || (isExplicitlyReplaceable(minecraft, pos)
                        && state.getFluidState().isEmpty()
                        && state.getCollisionShape(minecraft.level, pos).isEmpty());
    }

    private boolean isBlock(Minecraft minecraft, BlockPos pos, Block block) {
        return pos != null && minecraft.level.getBlockState(pos).getBlock() == block;
    }

    private boolean isAnchorCharged(Minecraft minecraft) {
        if (anchorPos == null) {
            return false;
        }
        BlockState state = minecraft.level.getBlockState(anchorPos);
        return state.getBlock() == Blocks.RESPAWN_ANCHOR
                && state.hasProperty(BlockStateProperties.RESPAWN_ANCHOR_CHARGES)
                && state.getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES) > 0;
    }

    private boolean isHolding(Minecraft minecraft, Item item) {
        return minecraft.player.getMainHandItem().getItem() == item;
    }

    private int findHotbarSlot(Minecraft minecraft, Item item) {
        for (int slot = 0; slot < 9; slot++) {
            if (minecraft.player.getInventory().getItem(slot).getItem() == item) {
                return slot;
            }
        }
        return -1;
    }

    private boolean switchTo(Minecraft minecraft, Item item) {
        int slot = findHotbarSlot(minecraft, item);
        if (slot == -1) {
            return false;
        }
        selectOwnedSlot(minecraft, slot);
        return true;
    }

    private boolean switchToDetonationSlot(Minecraft minecraft) {
        int requested = totemSlot.getValue().intValue() - 1;
        if (isValidDetonationSlot(minecraft, requested)) {
            selectOwnedSlot(minecraft, requested);
            return true;
        }
        for (int slot = 0; slot < 9; slot++) {
            if (isValidDetonationSlot(minecraft, slot)) {
                selectOwnedSlot(minecraft, slot);
                return true;
            }
        }
        return false;
    }

    private boolean isValidDetonationSlot(Minecraft minecraft, int slot) {
        return slot >= 0
                && slot < 9
                && minecraft.player.getInventory().getItem(slot).getItem() != Items.GLOWSTONE;
    }

    private boolean isAnyPlayerInside(Minecraft minecraft, BlockPos pos) {
        AABB cell = new AABB(pos);
        for (AbstractClientPlayer player : minecraft.level.players()) {
            if (player.isAlive() && player.getBoundingBox().intersects(cell)) {
                return true;
            }
        }
        return false;
    }

    private boolean shieldBlockedByPlayer(Minecraft minecraft, BlockPos pos) {
        if (pos == null) {
            return false;
        }
        AABB cell = new AABB(pos);
        for (AbstractClientPlayer player : minecraft.level.players()) {
            if (player.isAlive()
                    && !player.isSpectator()
                    && player.getBoundingBox().intersects(cell)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasDangerousDroppedItemNear(Minecraft minecraft, BlockPos pos) {
        for (Entity entity :
                minecraft.level.getEntities(
                        minecraft.player,
                        new AABB(pos).inflate(10.0),
                        candidate -> candidate instanceof ItemEntity)) {
            ItemStack stack = ((ItemEntity) entity).getItem();
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.getItem() == Items.TNT) {
                return true;
            }
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
            if (id.contains("helmet")
                    || id.contains("chestplate")
                    || id.contains("leggings")
                    || id.contains("boots")
                    || id.contains("sword")) {
                return true;
            }
        }
        return false;
    }

    private void selectOwnedSlot(Minecraft minecraft, int slot) {
        minecraft.player.getInventory().setSelectedSlot(slot);
        ownedSlot = slot;
    }

    private void restoreSlot(Minecraft minecraft) {
        if (autoSwitchBack.getValue()
                && minecraft != null
                && originalSlot >= 0
                && ownerPlayer == minecraft.player
                && ownerWorld == minecraft.level
                && minecraft.player.getInventory().getSelectedSlot() == ownedSlot) {
            minecraft.player.getInventory().setSelectedSlot(originalSlot);
        }
        originalSlot = ownedSlot = -1;
    }

    private void clearPending() {
        pendingAction = Action.NONE;
        pendingHit = null;
    }

    private double placementRange(Minecraft minecraft) {
        double reach = minecraft.player == null ? 0 : minecraft.player.blockInteractionRange();
        return Double.isFinite(reach) && reach > 0 ? Math.min(range.getValue(), reach) : 0;
    }

    private boolean canRun(Minecraft minecraft) {
        return !minecraft.isPaused()
                && !AutoCart.ownsInput()
                && minecraft.player != null
                && minecraft.level != null
                && minecraft.gameMode != null
                && minecraft.getConnection() != null
                && !minecraft.player.isDeadOrDying()
                && !minecraft.player.isSpectator()
                && minecraft.screen == null
                && minecraft.isWindowActive();
    }

    private boolean acceptsTrigger(Minecraft client) {
        return client.player != null
                && client.level != null
                && client.screen == null
                && client.isWindowActive()
                && !client.isPaused();
    }

    private boolean isTriggerPhysicallyDown(Minecraft client) {
        if (client.getWindow() == null || trackedTrigger == 0) {
            return false;
        }

        if (trackedTrigger < -1) {
            int button = -trackedTrigger - 2;
            return button <= GLFW.GLFW_MOUSE_BUTTON_LAST
                    && NativeMouse.physicalButtonDown(client, button);
        }

        return trackedTrigger > 0
                && trackedTrigger <= GLFW.GLFW_KEY_LAST
                && GLFW.glfwGetKey(client.getWindow().handle(), trackedTrigger) == GLFW.GLFW_PRESS;
    }
}
