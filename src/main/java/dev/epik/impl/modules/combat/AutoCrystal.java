// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.combat;

import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.util.input.NativeMouse;
import dev.epik.setting.BooleanSetting;
import dev.epik.setting.DragSetting;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;


public final class AutoCrystal extends Module {
    private static final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
    private static final double VANILLA_PLACE_REACH = 4.5;
    private static final int FINISH_TICKS = 20;
    private static AutoCrystal INSTANCE;
    private volatile boolean inputActionSeen;
    private volatile int lastExternalActionTick = Integer.MIN_VALUE;
    private boolean dispatchingAction;
    private HitResult readyHit;
    private ClientLevel readyLevel;
    private LocalPlayer readyPlayer;
    private BlockPos lastPlaced;
    private int finishStart = -1;
    private boolean finishActionSeen;

    private final DragSetting placeDelay = addSetting(new DragSetting("Delay", 0.0, 20.0, 0.0, 300.0));
    private final BooleanSetting mmcMode = addSetting(new BooleanSetting("MMC Mode", false));
    private final BooleanSetting silentSwap = addSetting(new BooleanSetting("Silent Swap", false));
    private final BooleanSetting inAir = addSetting(new BooleanSetting("In Air", false));
    private final BooleanSetting switchSetting = addSetting(new BooleanSetting("Switch", false));
    private final BooleanSetting damageTick = addSetting(new BooleanSetting("Damage Tick", false));
    private final BooleanSetting pauseOnKill = addSetting(new BooleanSetting("Pause On Kill", false));
    private final BooleanSetting alternate = addSetting(new BooleanSetting("Alternate", false));

    private int silentSwapRestoreSlot = -1;
    private int silentSwapDestinationSlot = -1;

    public static boolean isActive() {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.hasCrystalInput() && mc.screen == null
            && mc.isWindowActive();
    }

    private boolean hasCrystalInput() {
        if (mc.player == null || mc.level == null) {
            return false;
        }
        if (isHoldingItem(Items.END_CRYSTAL)) {
            return true;
        }

        if (mc.player.getMainHandItem().getItem() instanceof BlockItem
            || mc.player.getOffhandItem().getItem() instanceof BlockItem) {
            return false;
        }
        return silentSwap.getValue() && findItemInHotbar(Items.END_CRYSTAL) != -1;
    }

    public static boolean shouldSuppressItemUse() {
        if (INSTANCE != null && INSTANCE.finishActionSeen) {
            return true;
        }
        if (!isActive()) {
            return false;
        }
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            return mc.level.getBlockState(block.getBlockPos()).is(Blocks.OBSIDIAN)
                || mc.level.getBlockState(block.getBlockPos()).is(Blocks.BEDROCK);
        }
        if (hit instanceof EntityHitResult entityHit) {
            Entity entity = entityHit.getEntity();
            return entity instanceof EndCrystal || entity instanceof Slime || entity instanceof MagmaCube;
        }
        return false;
    }

    public static void onOutgoingPacket(Packet<?> packet) {
        AutoCrystal module = INSTANCE;
        if (module == null) {
            return;
        }
        if (packet instanceof ServerboundMovePlayerPacket
            || packet instanceof ServerboundClientTickEndPacket) {
            module.inputActionSeen = false;
            module.finishActionSeen = false;
        } else if (!module.dispatchingAction && (packet instanceof ServerboundInteractPacket || packet instanceof ServerboundUseItemOnPacket
            || packet instanceof ServerboundUseItemPacket
            || packet instanceof ServerboundPlayerActionPacket)) {
            module.inputActionSeen = true;
            if (mc.player != null) {
                module.lastExternalActionTick = mc.player.tickCount;
            }
        }
    }

    public AutoCrystal() {
        super(
            "auto_crystal", "Auto Crystal", "Places and breaks end crystals automatically", Category.COMBAT);
        INSTANCE = this;
    }

    public static void onFrame() {
        if (INSTANCE != null) {
            INSTANCE.frame();
        }
    }

    public static void beforeInput() {
        if (INSTANCE != null) {
            INSTANCE.commit();
        }
    }

    public static boolean hasInputAction() {
        return INSTANCE != null && (INSTANCE.finishActionSeen || INSTANCE.isEnabled() && INSTANCE.inputActionSeen);
    }

    @Override
    protected void onEnable() {
        finishStart = -1;
        if (lastPlaced == null) {
            crystalPendingClear();
            crystalTimingClear();
        }
        if (mc.player != null && mc.level != null) {
            crystalTimingSynchronize(mc.level, mc.player, mc.player.tickCount);
        }
        if (mc.player != null && switchSetting.getValue()) {
            int slot = findItemInHotbar(Items.END_CRYSTAL);
            if (slot != -1) {
                mc.player.getInventory().setSelectedSlot(slot);
            }
        }
    }

    @Override
    protected void onDisable() {
        readyHit = null;
        readyLevel = null;
        readyPlayer = null;
        if (lastPlaced == null) {
            crystalPendingClear();
            crystalTimingClear();
        }
    }

    private void frame() {
        readyHit = null;
        if (!isEnabled() || mc.player == null || mc.level == null || mc.gameMode == null) {
            if (lastPlaced == null || mc.level == null) {
                crystalPendingClear();
            }
            return;
        }
        synchronizeContext();
        crystalPendingRefresh(mc.level, id -> mc.level.getEntity(id));
        if (!hasCrystalInput()) {
            return;
        }
        if (mc.screen != null || !mc.isWindowActive()) {
            return;
        }

        if (inputActionSeen || lastExternalActionTick == mc.player.tickCount || !crystalTimingReady()) {
            return;
        }

        if (pauseOnKill.getValue() && isInvalidPlayerNearby()) {
            return;
        }
        if (!isHoldingItem(Items.END_CRYSTAL) && silentSwap.getValue()
            && findItemInHotbar(Items.END_CRYSTAL) == -1) {
            return;
        }
        if (mc.player.isUsingItem() || (!mc.player.onGround() && !inAir.getValue())) {
            return;
        }

        HitResult hitResult = resolveLiveCrystalHit(mc.hitResult);

        if (hitResult instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK
            && mc.player.getEyePosition().distanceToSqr(blockHit.getLocation())
                <= VANILLA_PLACE_REACH * VANILLA_PLACE_REACH
            && (mc.level.getBlockState(blockHit.getBlockPos()).is(Blocks.BEDROCK)
                || mc.level.getBlockState(blockHit.getBlockPos()).is(Blocks.OBSIDIAN))) {
            readyHit = blockHit;
        } else if (hitResult instanceof EntityHitResult entityHit
            && (entityHit.getEntity() instanceof EndCrystal
                || entityHit.getEntity() instanceof Slime
                || entityHit.getEntity() instanceof MagmaCube)
            && isLiveAttackTarget(entityHit.getEntity())) {
            readyHit = entityHit;
        }

        readyLevel = mc.level;
        readyPlayer = mc.player;
    }

    private void commit() {
        HitResult prepared = readyHit;
        readyHit = null;
        if (finish()) {
            return;
        }

        if (silentSwapRestoreSlot >= 0 && (!isEnabled() || !hasCrystalInput())) {
            restoreSilentSwap();
            return;
        }

        if (prepared == null || !isEnabled() || mc.player == null || mc.level == null || mc.gameMode == null
            || mc.player != readyPlayer || mc.level != readyLevel || mc.screen != null
            || !mc.isWindowActive() || inputActionSeen || lastExternalActionTick == mc.player.tickCount
            || !crystalTimingReady() || !hasCrystalInput() || mc.player.isUsingItem()
            || (!mc.player.onGround() && !inAir.getValue())
            || (pauseOnKill.getValue() && isInvalidPlayerNearby())) {
            return;
        }

        HitResult hitResult = resolveLiveCrystalHit(mc.hitResult);
        if (!sameTarget(prepared, hitResult)) {
            return;
        }

        placeCrystal(hitResult);

        if (hitResult instanceof EntityHitResult entityHit
            && (isHoldingItem(Items.END_CRYSTAL) || silentSwap.getValue())) {
            Player target = findNearestPlayer();
            boolean canBreak = !damageTick.getValue() || (target != null && target.hurtTime > 0);
            if (canBreak) {
                Entity entity = entityHit.getEntity();
                if (entity instanceof EndCrystal || entity instanceof Slime || entity instanceof MagmaCube) {
                    if (!isLiveAttackTarget(entity)) {
                        return;
                    }
                    if (!mmcMode.getValue() && crystalPendingAwaitingExplosion(mc.player.tickCount)) {
                        return;
                    }
                    if (entity instanceof EndCrystal
                        && !crystalPendingCanAttack(
                            entity.getId(), entity, mc.player.tickCount, mmcMode.getValue())) {
                        return;
                    }

                    dispatchingAction = true;
                    try {
                        mc.gameMode.attack(mc.player, entity);
                    } finally {
                        dispatchingAction = false;
                    }
                    mc.player.swing(InteractionHand.MAIN_HAND);
                    NativeMouse.mirrorAttackWhileHeld(mc, this);

                    commitAttack();
                    inputActionSeen = true;
                }
            }
        }
    }

    private boolean finish() {
        if (lastPlaced == null || mc.player == null || mc.level == null || mc.gameMode == null) {
            return false;
        }

        synchronizeContext();
        if (lastPlaced == null) {
            return false;
        }

        if (isEnabled() && hasCrystalInput() && !(pauseOnKill.getValue() && isInvalidPlayerNearby())) {
            finishStart = -1;
            return false;
        }

        int tick = mc.player.tickCount;
        if (finishStart < 0) {
            finishStart = tick;
        }

        if (tick - finishStart > FINISH_TICKS) {
            lastPlaced = null;
            finishStart = -1;
            return false;
        }

        crystalPendingRefresh(mc.level, id -> mc.level.getEntity(id));
        if (mc.screen != null || !mc.isWindowActive() || mc.player.isUsingItem() || inputActionSeen
            || lastExternalActionTick == tick || !crystalTimingReady() || crystalPendingAwaitingExplosion(tick)) {
            return false;
        }

        for (EndCrystal crystal : mc.level.getEntitiesOfClass(EndCrystal.class, new AABB(lastPlaced.above()))) {
            if (!crystal.blockPosition().below().equals(lastPlaced) || !isLiveAttackTarget(crystal)
                || !crystalPendingCanAttack(crystal.getId(), crystal, tick)) {
                continue;
            }

            if (!isActive()) {
                crystalPendingReserve(crystal.getId(), crystal, tick);
            }

            dispatchingAction = true;
            try {
                mc.gameMode.attack(mc.player, crystal);
            } finally {
                dispatchingAction = false;
            }
            mc.player.swing(InteractionHand.MAIN_HAND);
            NativeMouse.mirrorAttackWhileHeld(mc, this);
            lastPlaced = null;
            finishStart = -1;
            inputActionSeen = true;
            finishActionSeen = true;
            return true;
        }

        return false;
    }

    private void placeCrystal(HitResult hitResult) {
        if (hitResult instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK
            && mc.player.getEyePosition().distanceToSqr(blockHit.getLocation())
                <= VANILLA_PLACE_REACH * VANILLA_PLACE_REACH) {
            if (mc.level.getBlockState(blockHit.getBlockPos()).is(Blocks.BEDROCK)
                || mc.level.getBlockState(blockHit.getBlockPos()).is(Blocks.OBSIDIAN)) {
                BlockPos blockPos = blockHit.getBlockPos().above();
                if (mc.level.getBlockState(blockPos).isAir()
                    && mc.level.getBlockState(blockPos.above()).isAir() && !isCollidesEntity(blockPos)
                    && (isHoldingItem(Items.END_CRYSTAL) || silentSwap.getValue())) {
                    if (silentSwapRestoreSlot != -1 && !isHoldingItem(Items.END_CRYSTAL)) {
                        restoreSilentSwap();
                        if (silentSwapRestoreSlot != -1) {
                            return;
                        }
                    }

                    if (!isHoldingItem(Items.END_CRYSTAL) && silentSwap.getValue()) {
                        if (!canClickInventory()) {
                            return;
                        }
                        int crystalSlot = findItemInHotbar(Items.END_CRYSTAL);
                        if (crystalSlot != -1) {
                            mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId,
                                36 + crystalSlot, mc.player.getInventory().getSelectedSlot(), ClickType.SWAP,
                                mc.player);
                            silentSwapRestoreSlot = crystalSlot;
                            silentSwapDestinationSlot = mc.player.getInventory().getSelectedSlot();
                        }
                    }

                    dispatchingAction = true;
                    try {
                        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, blockHit);
                    } finally {
                        dispatchingAction = false;
                    }
                    mc.player.swing(InteractionHand.MAIN_HAND);
                    NativeMouse.mirrorUseClickWhileHeld(mc, this);
                    lastPlaced = blockHit.getBlockPos().immutable();
                    Pending pending = pendingOnBase(blockHit.getBlockPos());
                    if (pending != null) {
                        pending.replacementSent = true;
                    }
                    commitAction();
                    inputActionSeen = true;
                }
            }
        }
    }

    private boolean sameTarget(HitResult prepared, HitResult current) {
        if (prepared instanceof BlockHitResult first && current instanceof BlockHitResult second) {
            return first.getBlockPos().equals(second.getBlockPos());
        }

        if (prepared instanceof EntityHitResult first && current instanceof EntityHitResult second) {
            return first.getEntity() == second.getEntity();
        }

        return false;
    }

    public static boolean reserveCrystalAttack(Entity entity) {
        AutoCrystal instance = INSTANCE;
        if (!isActive() || !(entity instanceof EndCrystal)) {
            return true;
        }
        if (mc.player == null || mc.level == null || !instance.isLiveAttackTarget(entity)) {
            return false;
        }
        instance.synchronizeContext();
        instance.crystalPendingRefresh(mc.level, id -> mc.level.getEntity(id));
        if (instance.inputActionSeen || !instance.crystalTimingReady()
            || (!instance.mmcMode.getValue()
                && instance.crystalPendingAwaitingExplosion(mc.player.tickCount))) {
            return false;
        }
        boolean firstHit = instance.crystalPendingCanAttack(entity.getId(), entity, mc.player.tickCount);
        if (!instance.crystalPendingReserve(
                entity.getId(), entity, mc.player.tickCount, instance.mmcMode.getValue())) {
            return false;
        }
        if (firstHit && entity.blockPosition().below().equals(instance.lastPlaced)) {
            instance.lastPlaced = null;
        }
        instance.commitAttack();
        return true;
    }

    private void commitAttack() {
        if (alternate.getValue()) {
            crystalTimingNextActionNanos = 0;
        } else {
            commitAction();
        }
    }

    private void commitAction() {
        if (crystalTimingReady()) {
            crystalTimingCommit(placeDelay.getRandomValue());
        }
    }

    private void synchronizeContext() {
        if (!crystalTimingSynchronize(mc.level, mc.player, mc.player.tickCount)) {
            return;
        }
        inputActionSeen = false;
        lastExternalActionTick = Integer.MIN_VALUE;
        crystalPendingClear();
        lastPlaced = null;
        finishStart = -1;
        silentSwapRestoreSlot = silentSwapDestinationSlot = -1;
    }

    private HitResult resolveLiveCrystalHit(HitResult cached) {
        Vec3 eye = mc.player.getEyePosition();
        float yaw = mc.player.getYRot();
        float pitch = mc.player.getXRot();
        Vec3 direction = Vec3.directionFromRotation(pitch, yaw);
        if (cached instanceof EntityHitResult hit && hit.getEntity() instanceof EndCrystal crystal) {
            boolean live = !crystal.isRemoved() && mc.level.getEntity(crystal.getId()) == crystal;
            if (live && !canReplace(crystal)) {
                return hit;
            }
            BlockHitResult behind = mc.level.clip(new ClipContext(eye, eye.add(direction.scale(VANILLA_PLACE_REACH)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
            if (live && !behind.getBlockPos().equals(crystal.blockPosition().below())) {
                return hit;
            }
            cached = behind;
        }
        if (!(cached instanceof BlockHitResult block) || block.getType() != HitResult.Type.BLOCK) {
            return cached;
        }
        BlockPos base = block.getBlockPos();
        if (!mc.level.getBlockState(base).is(Blocks.OBSIDIAN)
            && !mc.level.getBlockState(base).is(Blocks.BEDROCK)) {
            return cached;
        }
        EntityHitResult closest = null;
        double best = Double.MAX_VALUE;
        for (Entity entity : mc.level.getEntities((Entity) null, new AABB(base.above()), entity -> true)) {
            if (!(entity instanceof EndCrystal crystal) || canReplace(crystal) || !isLiveAttackTarget(crystal)) {
                continue;
            }
            AABB box = crystal.getBoundingBox();
            Vec3 center = box.getCenter();
            if (center.x < base.getX() || center.x > base.getX() + 1 || center.z < base.getZ()
                || center.z > base.getZ() + 1 || Math.abs(box.minY - (base.getY() + 1)) > 0.1) {
                continue;
            }
            Vec3 hit = box.contains(eye) ? eye : box.clip(eye, eye.add(direction.scale(3.0))).orElse(null);
            if (hit != null && eye.distanceToSqr(hit) < best) {
                best = eye.distanceToSqr(hit);
                closest = new EntityHitResult(crystal, hit);
            }
        }
        return closest == null ? cached : closest;
    }

    private boolean isLiveAttackTarget(Entity entity) {
        if (mc.player == null || mc.level == null || entity == null || entity.isRemoved() || !entity.isAlive()
            || mc.level.getEntity(entity.getId()) != entity) {
            return false;
        }
        Vec3 eye = mc.player.getEyePosition();
        float yaw = mc.player.getYRot();
        float pitch = mc.player.getXRot();
        Vec3 direction = Vec3.directionFromRotation(pitch, yaw);
        AABB box = entity.getBoundingBox();
        Vec3 hit = box.contains(eye) ? eye : box.clip(eye, eye.add(direction.scale(3.0))).orElse(null);
        if (hit == null) {
            return false;
        }
        BlockHitResult block = mc.level.clip(
            new ClipContext(eye, hit, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return block.getType() == HitResult.Type.MISS
            || eye.distanceToSqr(block.getLocation()) + 0.000001 >= eye.distanceToSqr(hit);
    }

    private boolean canClickInventory() {
        Input input = mc.player.getLastSentInput();
        return !mc.player.isSprinting() && !mc.player.isShiftKeyDown() && !input.forward() && !input.backward()
            && !input.left() && !input.right() && !input.jump() && !input.shift();
    }

    private void restoreSilentSwap() {
        if (silentSwapRestoreSlot < 0 || mc.player == null || mc.gameMode == null || mc.screen != null
            || !canClickInventory()) {
            return;
        }
        mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, 36 + silentSwapRestoreSlot,
            silentSwapDestinationSlot, ClickType.SWAP, mc.player);
        silentSwapRestoreSlot = silentSwapDestinationSlot = -1;
    }

    private boolean isCollidesEntity(BlockPos pos) {
        if (mc.level == null) {
            return true;
        }
        Pending pending = pendingOnBase(pos.below());
        return !mc.level.getEntities((Entity) null, new AABB(pos),
            entity -> pending == null || entity != pending.entity).isEmpty();
    }

    private boolean canReplace(EndCrystal crystal) {
        Pending pending = crystalPendingPending.get(crystal.getId());
        return pending != null && pending.entity == crystal && !pending.replacementSent;
    }

    private Pending pendingOnBase(BlockPos base) {
        for (Pending pending : crystalPendingPending.values()) {
            if (pending.entity instanceof EndCrystal crystal && canReplace(crystal)
                && crystal.blockPosition().below().equals(base)) {
                return pending;
            }
        }
        return null;
    }

    private int findItemInHotbar(net.minecraft.world.item.Item item) {
        if (mc.player == null) {
            return -1;
        }
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getItem(i).getItem() == item) {
                return i;
            }
        }
        return -1;
    }

    private boolean isHoldingItem(net.minecraft.world.item.Item item) {
        return mc.player.getMainHandItem().getItem() == item;
    }

    private Player findNearestPlayer() {
        if (mc.level == null) {
            return null;
        }
        return mc.level.players()
            .stream()
            .filter(p -> p != mc.player && p.isAlive())
            .min(Comparator.comparingDouble(p -> mc.player.distanceTo(p)))
            .orElse(null);
    }

    private boolean isInvalidPlayerNearby() {
        if (mc.level == null) {
            return false;
        }
        return mc.level.players().stream().anyMatch(
            p -> p != mc.player && !p.isAlive() && mc.player.distanceTo(p) < 10);
    }

    private static final class Pending {
        final Object entity;
        final int tick;
        boolean replacementSent;

        Pending(Object entity, int tick) {
            this.entity = entity;
            this.tick = tick;
        }
    }
    private final Map<Integer, Pending> crystalPendingPending = new HashMap<>();
    private Object crystalPendingWorld;

    void crystalPendingRefresh(Object liveWorld, IntFunction<Object> lookup) {
        if (crystalPendingWorld != liveWorld) {
            crystalPendingClear();
            crystalPendingWorld = liveWorld;
        }
        crystalPendingPending.entrySet().removeIf(e -> lookup.apply(e.getKey()) != e.getValue().entity
            || crystalTimingObservedTick - e.getValue().tick >= 10);
    }

    boolean crystalPendingCanAttack(int id, Object entity, int tick) {
        return crystalPendingCanAttack(id, entity, tick, false);
    }

    boolean crystalPendingCanAttack(int id, Object entity, int tick, boolean allowRepeat) {
        Pending previous = crystalPendingPending.get(id);
        return entity != null && (crystalPendingPending.size() < 256 || allowRepeat && previous != null)
            && (allowRepeat || previous == null || previous.entity != entity);
    }

    boolean crystalPendingReserve(int id, Object entity, int tick) {
        return crystalPendingReserve(id, entity, tick, false);
    }

    boolean crystalPendingReserve(int id, Object entity, int tick, boolean allowRepeat) {
        if (!crystalPendingCanAttack(id, entity, tick, allowRepeat)) {
            return false;
        }

        Pending previous = crystalPendingPending.get(id);
        if (previous == null || previous.entity != entity) {
            crystalPendingPending.put(id, new Pending(entity, tick));
        }
        return true;
    }

    void crystalPendingForget(int id) {
        crystalPendingPending.remove(id);
    }

    boolean crystalPendingAwaitingExplosion(int tick) {
        return crystalPendingPending.values().stream().anyMatch(p -> tick - p.tick < 2);
    }

    void crystalPendingClear() {
        crystalPendingPending.clear();
        crystalPendingWorld = null;
    }

    private Object crystalTimingWorld, crystalTimingPlayer;
    private int crystalTimingObservedTick = Integer.MIN_VALUE;
    private long crystalTimingNextActionNanos;

    boolean crystalTimingSynchronize(Object crystalTimingWorld, Object crystalTimingPlayer, int tick) {
        boolean changed = this.crystalTimingWorld != crystalTimingWorld
            || this.crystalTimingPlayer != crystalTimingPlayer || tick < crystalTimingObservedTick;
        if (changed) {
            crystalTimingNextActionNanos = 0;
        }
        this.crystalTimingWorld = crystalTimingWorld;
        this.crystalTimingPlayer = crystalTimingPlayer;
        crystalTimingObservedTick = tick;
        return changed;
    }

    boolean crystalTimingReady() {
        return crystalTimingNextActionNanos == 0 || System.nanoTime() - crystalTimingNextActionNanos >= 0;
    }

    void crystalTimingCommit(double delay) {
        double millis = Double.isFinite(delay) ? Math.max(0, Math.min(300, delay)) : 300;
        crystalTimingNextActionNanos = System.nanoTime() + (long) (millis * 1_000_000);
    }

    void crystalTimingClear() {
        crystalTimingWorld = crystalTimingPlayer = null;
        crystalTimingObservedTick = Integer.MIN_VALUE;
        crystalTimingNextActionNanos = 0;
    }
}
