// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.combat;

import dev.epik.client.LucidClient;
import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.impl.modules.mace.AutoMace;
import dev.epik.mixin.CrystalEntityInvoker;
import dev.epik.setting.BooleanSetting;
import dev.epik.setting.DragSetting;
import dev.epik.setting.NumberSetting;
import dev.epik.util.combat.AnchorDamage;
import dev.epik.util.combat.AnchorTargets;
import dev.epik.util.input.NativeMouse;
import dev.epik.util.rotation.Rotation;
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
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntFunction;

public final class CrystalAura extends Module {
    private static CrystalAura instance;
    private final DragSetting delay = addSetting(new DragSetting("Delay", 10, 30, 0, 200));
    private final NumberSetting maxSelfDamage =
            addSetting(new NumberSetting("Self Damage Limit", 6, 0, 40, 0.5));
    private final BooleanSetting placeObsidian =
            addSetting(new BooleanSetting("Place Obsidian", true));
    private final BooleanSetting damageTick = addSetting(new BooleanSetting("Damage Tick", false));
    private final Map<Integer, HiddenCrystal> hiddenCrystals = new HashMap<>();
    private LocalPlayer owner;
    private ClientLevel world;
    private int originalSlot = -1;
    private int selectedSlot = -1;
    private BlockPos pendingSpawn;
    private int pendingSpawnTick;
    private float roundTripTicks = 2;
    private BlockPos pendingBase;
    private int pendingBaseTick;
    private int pendingBaseSequence = -1;
    private int acknowledgedSequence = -1;
    private boolean issuingBase;
    private ClientLevel predictionWorld;
    private BlockPos failedBase;
    private int failedBaseTick;
    private int lastActionTick = Integer.MIN_VALUE;
    private LocalPlayer actionPlayer;
    private ClientLevel actionWorld;
    private Player manualTarget;
    private LocalPlayer manualPlayer;
    private ClientLevel manualWorld;
    private int manualStarted;
    private boolean manualDispatch;
    private Plan cached;
    private int cachedTick = Integer.MIN_VALUE;
    private ClientLevel cachedWorld;
    private LocalPlayer cachedPlayer;

    private record Plan(
            BlockPos base,
            BlockHitResult hit,
            EndCrystal crystal,
            Vec3 aim,
            int slot,
            boolean placingBase,
            float damage) {}

    private record HiddenCrystal(EndCrystal crystal, ClientLevel world, long expires) {}

    public CrystalAura() {
        super(
                "crystal_aura",
                "Crystal Aura",
                "Places and breaks crystals near players",
                Category.COMBAT);
        instance = this;
    }

    public static boolean ownsInput() {
        Minecraft client = Minecraft.getInstance();
        return instance != null
                && instance.isEnabled()
                && client.player != null
                && (instance.owner == client.player && instance.world == client.level
                        || instance.actionPlayer == client.player
                                && instance.actionWorld == client.level
                                && instance.lastActionTick == client.player.tickCount
                        || instance.manualTarget != null
                                && instance.manualPlayer == client.player
                                && instance.manualWorld == client.level);
    }

    public static float potential(Minecraft client) {
        if (instance == null || !instance.active(client)) {
            return 0;
        }
        instance.synchronize(client);
        Plan plan = instance.plan(client);
        return plan == null ? 0 : plan.damage();
    }

    public static void beforeInput() {
        if (instance != null && instance.isEnabled()) {
            instance.tick(Minecraft.getInstance());
        }
    }

    public static void forgetAttackedCrystal(int id) {
        if (instance != null) {
            instance.hiddenCrystals.remove(id);
        }
    }

    public static void observeOutgoing(Packet<?> packet) {
        if (instance != null
                && instance.issuingBase
                && packet instanceof ServerboundUseItemOnPacket interaction) {
            instance.pendingBaseSequence = interaction.getSequence();
        }
    }

    public static void acknowledgePlacement(int sequence) {
        if (instance != null && instance.predictionWorld == Minecraft.getInstance().level) {
            instance.acknowledgedSequence = Math.max(instance.acknowledgedSequence, sequence);
        }
    }

    public static void refreshCrystals(Minecraft client) {
        if (instance != null) {
            instance.restoreCrystals(client, false);
        }
    }

    public static boolean queueManualAttack(Minecraft client) {
        if (instance == null
                || !instance.isEnabled()
                || instance.manualDispatch
                || client.player == null
                || client.level == null
                || client.gameMode == null
                || client.screen != null
                || !client.isWindowActive()
                || client.player.isHandsBusy()
                || AnchorAura.ownsInput()
                || AutoMace.ownsCombatInput()) {
            return false;
        }
        if (instance.manualTarget != null) {
            return true;
        }

        HitResult hit = instance.tracePlayer(client, RotationUtils.playerRotation());
        if (!(hit instanceof EntityHitResult entityHit)
                || !(entityHit.getEntity() instanceof Player target)
                || target == client.player
                || !target.isAlive()
                || target.isSpectator()) {
            return false;
        }

        instance.restore(client);
        instance.manualTarget = target;
        instance.manualPlayer = client.player;
        instance.manualWorld = client.level;
        instance.manualStarted = client.player.tickCount;
        return true;
    }

    public static boolean dispatchingManualAttack() {
        return instance != null && instance.manualDispatch;
    }

    public static void beforeManualAttack(Minecraft client, Runnable attack) {
        if (instance != null && instance.manualTarget != null) {
            instance.performManualAttack(client, attack);
        }
    }

    private void performManualAttack(Minecraft client, Runnable attack) {
        if (!isEnabled()
                || client.player != manualPlayer
                || client.level != manualWorld
                || client.player == null
                || client.level == null
                || client.gameMode == null
                || client.screen != null
                || !client.isWindowActive()
                || !client.player.isAlive()
                || client.player.isHandsBusy()
                || !manualTarget.isAlive()
                || manualTarget.isRemoved()
                || client.level.getEntity(manualTarget.getId()) != manualTarget
                || client.player.tickCount - manualStarted > 6) {
            clearManualAttack();
            return;
        }

        AutoTotem totem = LucidClient.MODULE_MANAGER.getModule(AutoTotem.class);
        if (client.player.isUsingItem()
                || client.gameMode.isDestroying()
                || AnchorMacro.hasInputAction()
                || AutoCrystal.hasInputAction()
                || AutoMace.ownsCombatInput()
                || totem != null && totem.needsInput(client)) {
            return;
        }

        Rotation rotation = RotationUtils.to(manualTarget.getBoundingBox().getCenter());
        var target =
                RotationTarget.to(rotation)
                        .smoother(RotationSmoother.instant())
                        .priority(RotationPriority.CRITICAL)
                        .ticksUntilReset(2)
                        .build();
        if (!RotationManager.requestAndResolve(this, target)) {
            return;
        }
        HitResult hit = tracePlayer(client, RotationManager.serverRotation());
        Rotation actual = RotationManager.packetRotation().orElse(null);
        if (!(hit instanceof EntityHitResult entityHit)
                || entityHit.getEntity() != manualTarget
                || actual == null
                || !(tracePlayer(client, actual) instanceof EntityHitResult plannedHit)
                || plannedHit.getEntity() != manualTarget
                || !RotationManager.holdForAction(this, target, actual)) {
            return;
        }

        HitResult previous = client.hitResult;
        Entity previousEntity = client.crosshairPickEntity;
        manualDispatch = true;
        client.hitResult = hit;
        client.crosshairPickEntity = manualTarget;
        try {
            attack.run();
        } finally {
            client.hitResult = previous;
            client.crosshairPickEntity = previousEntity;
            manualDispatch = false;
            lastActionTick = client.player.tickCount;
            actionPlayer = client.player;
            actionWorld = client.level;
            clearManualAttack();
        }
    }

    private HitResult tracePlayer(Minecraft client, Rotation rotation) {
        double reach =
                Math.min(
                        client.player.entityInteractionRange(),
                        client.player.entityAttackRange().effectiveMaxRange(client.player));
        return RotationRaycast.trace(
                rotation,
                client.player.blockInteractionRange(),
                reach,
                ClipContext.Fluid.NONE,
                entity -> entity.isPickable() && !entity.isSpectator());
    }

    private void clearManualAttack() {
        manualTarget = null;
        manualPlayer = null;
        manualWorld = null;
        RotationManager.clear(this);
    }

    private void tick(Minecraft client) {
        if (!active(client)) {
            restore(client);
            return;
        }
        if (owner != null
                && (owner != client.player
                        || world != client.level
                        || client.player.getInventory().getSelectedSlot() != selectedSlot)) {
            restore(client);
            return;
        }
        synchronize(client);
        crystalPendingRefresh(client.level, id -> client.level.getEntity(id));
        Plan plan = plan(client);
        if (plan == null) {
            restore(client);
            return;
        }
        if (owner == null) {
            owner = client.player;
            world = client.level;
            originalSlot = selectedSlot = client.player.getInventory().getSelectedSlot();
        }
        var current = RotationManager.serverRotation();
        HitResult currentHit = trace(client, plan, current);
        boolean aligned = matches(plan, currentHit);
        var rotation = aligned ? current : RotationUtils.to(plan.aim());
        var target =
                RotationTarget.to(rotation)
                        .smoother(RotationSmoother.instant())
                        .priority(RotationPriority.HIGH)
                        .ticksUntilReset(2)
                        .build();
        if (!RotationManager.requestAndResolve(this, target)) {
            return;
        }
        if (plan.slot() >= 0 && selectedSlot != plan.slot()) {
            selectedSlot = plan.slot();
            client.player.getInventory().setSelectedSlot(selectedSlot);
        }
        if (!crystalTimingReady(client.player.tickCount) || !aligned) {
            return;
        }
        var actual = RotationManager.packetRotation().orElse(null);
        if (actual == null) {
            return;
        }
        HitResult plannedHit = actual.equals(current) ? currentHit : trace(client, plan, actual);
        if (!matches(plan, plannedHit) || !RotationManager.holdForAction(this, target, actual)) {
            return;
        }
        if (plan.crystal() != null) {
            if (!crystalPendingReserve(
                    plan.crystal().getId(), plan.crystal(), client.player.tickCount, true)) {
                return;
            }
            client.gameMode.attack(client.player, plan.crystal());
            client.player.swing(InteractionHand.MAIN_HAND);
            NativeMouse.mirrorAttack(client, this);
            hideCrystal(client, plan.crystal());
        } else {
            InteractionHand hand =
                    !plan.placingBase() && plan.slot() < 0
                            ? InteractionHand.OFF_HAND
                            : InteractionHand.MAIN_HAND;
            if (hand == InteractionHand.OFF_HAND
                    && !client.player.getOffhandItem().is(Items.END_CRYSTAL)) {
                return;
            }
            issuingBase = plan.placingBase();
            if (issuingBase) {
                pendingBaseSequence = -1;
                predictionWorld = client.level;
            }
            boolean accepted;
            try {
                accepted =
                        client.gameMode
                                .useItemOn(client.player, hand, (BlockHitResult) currentHit)
                                .consumesAction();
            } finally {
                issuingBase = false;
            }
            if (!accepted) {
                if (plan.placingBase() && pendingBaseSequence >= 0) {
                    pendingBase = plan.base();
                    pendingBaseTick = client.player.tickCount;
                }
                crystalTimingCommit(client.player.tickCount, delay.getRandomValue());
                lastActionTick = client.player.tickCount;
                actionPlayer = client.player;
                actionWorld = client.level;
                cachedTick = Integer.MIN_VALUE;
                restore(client);
                return;
            }
            client.player.swing(hand);
            NativeMouse.mirrorUseClick(client, this);
            if (plan.placingBase()) {
                pendingBase = plan.base();
                pendingBaseTick = client.player.tickCount;
            } else {
                pendingBase = null;
                pendingSpawn = plan.base().above();
                pendingSpawnTick = client.player.tickCount;
            }
        }
        crystalTimingCommit(client.player.tickCount, delay.getRandomValue());
        lastActionTick = client.player.tickCount;
        actionPlayer = client.player;
        actionWorld = client.level;
        cachedTick = Integer.MIN_VALUE;
        restore(client);
    }

    private void synchronize(Minecraft client) {
        if (crystalTimingSynchronize(client.level, client.player, client.player.tickCount)) {
            pendingSpawn = null;
            pendingBase = null;
            failedBase = null;
            pendingBaseSequence = -1;
            acknowledgedSequence = -1;
            predictionWorld = client.level;
            crystalPendingClear();
            cached = null;
            cachedTick = Integer.MIN_VALUE;
        }
    }

    private Plan plan(Minecraft client) {
        if (cachedTick == client.player.tickCount
                && cachedWorld == client.level
                && cachedPlayer == client.player) {
            return cached;
        }
        cachedTick = client.player.tickCount;
        cachedWorld = client.level;
        cachedPlayer = client.player;
        cached = findPlan(client);
        return cached;
    }

    private Plan findPlan(Minecraft client) {
        Player enemy = AnchorTargets.nearest(client, false);
        if (enemy == null) {
            return null;
        }
        if (pendingSpawn != null
                && !client.level
                        .getEntities(
                                (Entity) null,
                                new AABB(pendingSpawn),
                                entity ->
                                        entity instanceof EndCrystal
                                                && entity.isAlive()
                                                && entity.blockPosition().equals(pendingSpawn))
                        .isEmpty()) {
            int elapsed = Math.max(1, client.player.tickCount - pendingSpawnTick);
            roundTripTicks = roundTripTicks * 0.7f + elapsed * 0.3f;
            pendingSpawn = null;
        }
        if (!hiddenCrystals.isEmpty()) {
            return null;
        }
        var enemyDamage = new AnchorDamage.Profile(client, enemy);
        var selfDamage = new AnchorDamage.Profile(client, client.player);
        int predictionTicks = Math.min(12, Math.round(roundTripTicks * 2) + 2);
        Vec3 motion = predictedMotion(client, enemy, predictionTicks);
        Vec3 breakMotion =
                predictedMotion(client, enemy, Math.min(12, Math.round(roundTripTicks) + 2));
        Plan best = null;
        boolean waitingForCrystal = false;
        double reach = client.player.entityInteractionRange();
        for (Entity entity :
                client.level.getEntities(
                        client.player,
                        client.player.getBoundingBox().inflate(reach),
                        e -> e instanceof EndCrystal && e.isAlive())) {
            var crystal = (EndCrystal) entity;
            Vec3 position = new Vec3(crystal.getX(), crystal.getY(), crystal.getZ());
            float damage = enemyDamage.crystalDamage(position, breakMotion);
            float self = selfDamage.crystalDamage(position);
            if (damage <= 0
                    || self > maxSelfDamage.getValue()
                    || self >= client.player.getHealth()
                    || crystal.getBoundingBox().distanceToSqr(client.player.getEyePosition())
                            > reach * reach) {
                continue;
            }
            EntityHitResult entityHit = crystalAim(client, crystal);
            if (entityHit == null) {
                continue;
            }
            if (damageTick.getValue() && enemy.hurtTime > 0) {
                waitingForCrystal = true;
                continue;
            }
            if (best == null || damage > best.damage()) {
                best = new Plan(null, null, crystal, entityHit.getLocation(), -1, false, damage);
            }
        }
        if (best != null) {
            return best;
        }
        if (waitingForCrystal) {
            return null;
        }
        if (pendingSpawn != null) {
            int elapsed = client.player.tickCount - pendingSpawnTick;
            var entry = client.player.connection.getPlayerInfo(client.player.getUUID());
            int ping = entry == null ? 100 : Math.max(0, entry.getLatency());
            int timeout = 10 + (int) Math.ceil(ping / 25.0);
            if (elapsed < timeout) {
                return null;
            }
            pendingSpawn = null;
        }
        boolean offhandCrystal = client.player.getOffhandItem().is(Items.END_CRYSTAL);
        int crystalSlot = offhandCrystal ? -1 : hotbar(client, Items.END_CRYSTAL);
        if (crystalSlot < 0 && !offhandCrystal) {
            pendingBase = null;
            return null;
        }

        if (pendingBase != null) {
            if (pendingBaseSequence < 0 || acknowledgedSequence < pendingBaseSequence) {
                if (client.player.tickCount - pendingBaseTick < 60) {
                    return null;
                }
                failedBase = pendingBase;
                failedBaseTick = client.player.tickCount;
                pendingBase = null;
                pendingBaseSequence = -1;
                return null;
            }
            if (client.level.getBlockState(pendingBase).is(Blocks.OBSIDIAN)) {
                Plan next =
                        placementPlan(
                                client,
                                enemy,
                                enemyDamage,
                                selfDamage,
                                motion,
                                pendingBase,
                                true,
                                crystalSlot,
                                reach);
                if (next != null) {
                    return next;
                }
                pendingBase = null;
            } else if (client.player.tickCount - pendingBaseTick < 6) {
                return null;
            } else {
                failedBase = pendingBase;
                failedBaseTick = client.player.tickCount;
                pendingBase = null;
            }
            pendingBaseSequence = -1;
        }

        Plan existing =
                findPlacement(
                        client, enemy, enemyDamage, selfDamage, motion, crystalSlot, reach, true);
        if (existing != null) {
            return existing;
        }

        int obsidianSlot = placeObsidian.getValue() ? hotbar(client, Items.OBSIDIAN) : -1;
        if (obsidianSlot < 0) {
            return null;
        }
        return findPlacement(
                client, enemy, enemyDamage, selfDamage, motion, obsidianSlot, reach, false);
    }

    private Plan findPlacement(
            Minecraft client,
            Player enemy,
            AnchorDamage.Profile enemyDamage,
            AnchorDamage.Profile selfDamage,
            Vec3 motion,
            int slot,
            double reach,
            boolean existing) {
        int radius = (int) Math.ceil(client.player.blockInteractionRange());
        BlockPos origin = client.player.blockPosition();
        var candidates = new ArrayList<Plan>();
        float bestDamage = 0;
        for (BlockPos mutable :
                BlockPos.betweenClosed(
                        origin.offset(-radius, -radius, -radius),
                        origin.offset(radius, radius, radius))) {
            BlockPos base = mutable.immutable();
            var state = client.level.getBlockState(base);
            boolean isBase = state.is(Blocks.OBSIDIAN) || state.is(Blocks.BEDROCK);
            if (existing
                    && (!isBase
                            || base.equals(failedBase)
                                    && client.player.tickCount - failedBaseTick < 20)) {
                continue;
            }
            if (!existing
                    && (isBase
                            || !state.canBeReplaced()
                            || base.getY() < enemy.blockPosition().getY() - 3
                            || base.getY() > enemy.blockPosition().getY()
                            || base.equals(failedBase)
                                    && client.player.tickCount - failedBaseTick < 20)) {
                continue;
            }

            Plan candidate =
                    placementPlan(
                            client,
                            enemy,
                            enemyDamage,
                            selfDamage,
                            motion,
                            base,
                            existing,
                            slot,
                            reach);
            if (candidate == null) {
                continue;
            }
            candidates.add(candidate);
            bestDamage = Math.max(bestDamage, candidate.damage());
        }
        float minimum = bestDamage * 0.75f;
        Vec3 targetCenter = enemy.getBoundingBox().getCenter().add(motion);
        Plan chosen = null;
        double closest = Double.POSITIVE_INFINITY;
        for (Plan candidate : candidates) {
            if (candidate.damage() < minimum) {
                continue;
            }
            double distance = Vec3.atCenterOf(candidate.base().above()).distanceToSqr(targetCenter);
            if (distance < closest) {
                chosen = candidate;
                closest = distance;
            }
        }
        return chosen;
    }

    private Plan placementPlan(
            Minecraft client,
            Player enemy,
            AnchorDamage.Profile enemyDamage,
            AnchorDamage.Profile selfDamage,
            Vec3 motion,
            BlockPos base,
            boolean existing,
            int slot,
            double reach) {
        Vec3 eyes = client.player.getEyePosition();
        double blockReach = client.player.blockInteractionRange();
        if (new AABB(base).distanceToSqr(eyes) > blockReach * blockReach) {
            return null;
        }
        BlockPos above = base.above();
        AABB crystalSpace = new AABB(above).expandTowards(0, 1, 0);
        if (!client.level.getBlockState(above).isAir()
                || !existing
                        && crystalSpace.intersects(enemy.getBoundingBox().expandTowards(motion))) {
            return null;
        }
        Vec3 center = Vec3.atBottomCenterOf(above);
        AABB crystalBox =
                new AABB(
                        center.x - 1,
                        center.y,
                        center.z - 1,
                        center.x + 1,
                        center.y + 2,
                        center.z + 1);
        if (center.distanceToSqr(enemy.getX(), enemy.getY(), enemy.getZ()) > 144
                || crystalBox.distanceToSqr(eyes) > reach * reach) {
            return null;
        }
        if (!existing
                && (!AnchorTargets.clearOfPlayers(client, base)
                        || !client.level.noCollision(null, new AABB(base)))) {
            return null;
        }
        if (!client.level.getEntities(null, crystalSpace).isEmpty()) {
            return null;
        }
        BlockHitResult hit =
                existing ? crystalBaseFace(client, base) : obsidianPlacementFace(client, base);
        if (hit == null) {
            return null;
        }
        BlockPos shield = existing ? null : base;
        var shape =
                existing
                        ? null
                        : Blocks.OBSIDIAN.defaultBlockState().getCollisionShape(client.level, base);
        float damage = enemyDamage.crystalDamage(center, motion, shield, shape);
        float self = selfDamage.crystalDamage(center, Vec3.ZERO, shield, shape);
        if (damage <= 0 || self > maxSelfDamage.getValue() || self >= client.player.getHealth()) {
            return null;
        }
        return new Plan(base, hit, null, hit.getLocation(), slot, !existing, damage);
    }

    private Vec3 predictedMotion(Minecraft client, Player enemy, int ticks) {
        Vec3 motion = new Vec3(enemy.getX() - enemy.xo, 0, enemy.getZ() - enemy.zo);
        if (motion.lengthSqr() > 1) {
            motion = motion.normalize();
        }
        motion = motion.scale(ticks);
        for (int i = 0; i < 4 && motion.lengthSqr() > 0.0001; i++) {
            if (client.level.noCollision(enemy, enemy.getBoundingBox().move(motion))) {
                return motion;
            }
            motion = motion.scale(0.5);
        }
        return Vec3.ZERO;
    }

    private EntityHitResult crystalAim(Minecraft client, EndCrystal crystal) {
        var current = traceCrystal(client, RotationManager.serverRotation());
        if (current instanceof EntityHitResult hit && hit.getEntity() == crystal) {
            return hit;
        }
        AABB box = crystal.getBoundingBox().deflate(0.05);
        var centerHit = traceCrystal(client, RotationUtils.to(box.getCenter()));
        if (centerHit instanceof EntityHitResult hit && hit.getEntity() == crystal) {
            return hit;
        }
        EntityHitResult best = null;
        float angle = Float.POSITIVE_INFINITY;
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 3; y++) {
                for (int z = 0; z < 3; z++) {
                    Vec3 point =
                            new Vec3(
                                    box.minX + box.getXsize() * (x + 0.5) / 3,
                                    box.minY + box.getYsize() * (y + 0.5) / 3,
                                    box.minZ + box.getZsize() * (z + 0.5) / 3);
                    var rotation = RotationUtils.to(point);
                    float difference = RotationManager.serverRotation().distanceTo(rotation);
                    if (difference >= angle) {
                        continue;
                    }
                    var hit = traceCrystal(client, rotation);
                    if (hit instanceof EntityHitResult entityHit
                            && entityHit.getEntity() == crystal) {
                        best = entityHit;
                        angle = difference;
                    }
                }
            }
        }
        return best;
    }

    private BlockHitResult crystalBaseFace(Minecraft client, BlockPos base) {
        BlockHitResult direct = AnchorTargets.visibleBlockFace(client, base);
        if (direct != null) {
            return direct;
        }
        for (Direction direction : Direction.values()) {
            for (int u = 0; u < 3; u++) {
                for (int v = 0; v < 3; v++) {
                    double first = (u + 0.5) / 3;
                    double second = (v + 0.5) / 3;
                    Vec3 point =
                            switch (direction.getAxis()) {
                                case X ->
                                        new Vec3(
                                                base.getX() + (direction.getStepX() > 0 ? 1 : 0),
                                                base.getY() + first,
                                                base.getZ() + second);
                                case Y ->
                                        new Vec3(
                                                base.getX() + first,
                                                base.getY() + (direction.getStepY() > 0 ? 1 : 0),
                                                base.getZ() + second);
                                case Z ->
                                        new Vec3(
                                                base.getX() + first,
                                                base.getY() + second,
                                                base.getZ() + (direction.getStepZ() > 0 ? 1 : 0));
                            };
                    BlockHitResult hit = traceBlock(client, RotationUtils.to(point));
                    if (hit != null
                            && hit.getType() == HitResult.Type.BLOCK
                            && hit.getBlockPos().equals(base)) {
                        return hit;
                    }
                }
            }
        }
        return null;
    }

    private BlockHitResult obsidianPlacementFace(Minecraft client, BlockPos position) {
        BlockHitResult direct = AnchorTargets.placementFace(client, position);
        if (direct != null) {
            return direct;
        }
        for (Direction direction : Direction.values()) {
            BlockPos support = position.relative(direction);
            var state = client.level.getBlockState(support);
            if (state.canBeReplaced()
                    || AnchorTargets.isUsable(state)
                    || state.getShape(client.level, support).isEmpty()) {
                continue;
            }
            for (int u = 0; u < 3; u++) {
                for (int v = 0; v < 3; v++) {
                    double first = (u + 0.5) / 3;
                    double second = (v + 0.5) / 3;
                    Vec3 point =
                            switch (direction.getAxis()) {
                                case X ->
                                        new Vec3(
                                                position.getX()
                                                        + (direction.getStepX() > 0 ? 1 : 0),
                                                position.getY() + first,
                                                position.getZ() + second);
                                case Y ->
                                        new Vec3(
                                                position.getX() + first,
                                                position.getY()
                                                        + (direction.getStepY() > 0 ? 1 : 0),
                                                position.getZ() + second);
                                case Z ->
                                        new Vec3(
                                                position.getX() + first,
                                                position.getY() + second,
                                                position.getZ()
                                                        + (direction.getStepZ() > 0 ? 1 : 0));
                            };
                    BlockHitResult hit = traceBlock(client, RotationUtils.to(point));
                    if (hit != null
                            && hit.getType() == HitResult.Type.BLOCK
                            && hit.getBlockPos().equals(support)
                            && hit.getBlockPos().relative(hit.getDirection()).equals(position)) {
                        return hit;
                    }
                }
            }
        }
        return null;
    }

    private HitResult trace(Minecraft client, Plan plan, Rotation rotation) {
        return plan.crystal() == null
                ? traceBlock(client, rotation)
                : traceCrystal(client, rotation);
    }

    private BlockHitResult traceBlock(Minecraft client, Rotation rotation) {
        return RotationRaycast.blocks(
                rotation, client.player.blockInteractionRange(), ClipContext.Fluid.NONE);
    }

    private HitResult traceCrystal(Minecraft client, Rotation rotation) {
        return RotationRaycast.trace(
                rotation,
                client.player.blockInteractionRange(),
                client.player.entityInteractionRange(),
                ClipContext.Fluid.NONE,
                entity -> entity.isAlive() && entity.isPickable());
    }

    private boolean matches(Plan plan, HitResult hit) {
        if (plan.crystal() != null) {
            return hit instanceof EntityHitResult entityHit
                    && entityHit.getEntity() == plan.crystal();
        }
        return hit instanceof BlockHitResult blockHit
                && blockHit.getType() == HitResult.Type.BLOCK
                && blockHit.getBlockPos().equals(plan.hit().getBlockPos())
                && (!plan.placingBase() || blockHit.getDirection() == plan.hit().getDirection());
    }

    private int hotbar(Minecraft client, net.minecraft.world.item.Item item) {
        for (int i = 0; i < 9; i++) {
            if (client.player.getInventory().getItem(i).is(item)) {
                return i;
            }
        }
        return -1;
    }

    private boolean active(Minecraft client) {
        if (!isEnabled()
                || client.player == null
                || client.level == null
                || client.gameMode == null
                || client.screen != null
                || !client.isWindowActive()
                || !client.player.isAlive()
                || client.player.isSpectator()
                || client.player.isUsingItem()
                || client.gameMode.isDestroying()
                || client.player.containerMenu != client.player.inventoryMenu
                || AnchorMacro.hasInputAction()
                || AutoCrystal.isActive()
                || AutoCrystal.hasInputAction()
                || AutoMace.ownsCombatInput()) {
            return false;
        }
        AutoTotem totem = LucidClient.MODULE_MANAGER.getModule(AutoTotem.class);
        return totem == null || !totem.needsInput(client);
    }

    private void hideCrystal(Minecraft client, EndCrystal crystal) {
        long timeout = Math.max(150, (long) (roundTripTicks * 100) + 100) * 1_000_000L;
        hiddenCrystals.put(
                crystal.getId(),
                new HiddenCrystal(crystal, client.level, System.nanoTime() + timeout));
        client.level.removeEntity(crystal.getId(), Entity.RemovalReason.DISCARDED);
    }

    private void restoreCrystals(Minecraft client, boolean all) {
        long now = System.nanoTime();
        var entries = hiddenCrystals.values().iterator();
        while (entries.hasNext()) {
            HiddenCrystal hidden = entries.next();
            if (!all && client.level == hidden.world() && now < hidden.expires()) {
                continue;
            }
            entries.remove();
            if (client.level == hidden.world()
                    && client.level.getEntity(hidden.crystal().getId()) == null) {
                ((CrystalEntityInvoker) hidden.crystal()).lucid$unsetRemoved();
                client.level.addEntity(hidden.crystal());
            }
        }
    }

    private void restore(Minecraft client) {
        if (owner != null
                && owner == client.player
                && world == client.level
                && originalSlot >= 0
                && client.player.getInventory().getSelectedSlot() == selectedSlot) {
            client.player.getInventory().setSelectedSlot(originalSlot);
        }
        owner = null;
        world = null;
        originalSlot = selectedSlot = -1;
        RotationManager.clear(this);
    }

    @Override
    protected void onDisable() {
        clearManualAttack();
        restoreCrystals(Minecraft.getInstance(), true);
        restore(Minecraft.getInstance());
        cached = null;
        cachedTick = Integer.MIN_VALUE;
        pendingSpawn = null;
        roundTripTicks = 2;
        pendingBase = null;
        pendingBaseSequence = -1;
        acknowledgedSequence = -1;
        predictionWorld = null;
        issuingBase = false;
        failedBase = null;
        lastActionTick = Integer.MIN_VALUE;
        actionPlayer = null;
        actionWorld = null;
        crystalPendingClear();
        crystalTimingClear();
    }

    private record Pending(Object entity, int tick) {}

    private final Map<Integer, Pending> crystalPendingPending = new HashMap<>();
    private Object crystalPendingWorld;
    private int crystalPendingLastAttackTick = -1;

    void crystalPendingRefresh(Object liveWorld, IntFunction<Object> lookup) {
        if (crystalPendingWorld != liveWorld) {
            crystalPendingClear();
            crystalPendingWorld = liveWorld;
        }
        crystalPendingPending
                .entrySet()
                .removeIf(e -> lookup.apply(e.getKey()) != e.getValue().entity);
    }

    boolean crystalPendingCanAttack(int id, Object entity, int tick) {
        return crystalPendingCanAttack(id, entity, tick, false);
    }

    boolean crystalPendingCanAttack(int id, Object entity, int tick, boolean allowRepeat) {
        Pending previous = crystalPendingPending.get(id);
        return entity != null
                && crystalPendingLastAttackTick != tick
                && (crystalPendingPending.size() < 256 || allowRepeat && previous != null)
                && (allowRepeat || previous == null || previous.entity != entity);
    }

    boolean crystalPendingReserve(int id, Object entity, int tick) {
        return crystalPendingReserve(id, entity, tick, false);
    }

    boolean crystalPendingReserve(int id, Object entity, int tick, boolean allowRepeat) {
        if (!crystalPendingCanAttack(id, entity, tick, allowRepeat)) {
            return false;
        }

        crystalPendingPending.put(id, new Pending(entity, tick));
        crystalPendingLastAttackTick = tick;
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
        crystalPendingLastAttackTick = -1;
    }

    private Object crystalTimingWorld, crystalTimingPlayer;
    private int crystalTimingObservedTick = Integer.MIN_VALUE;
    private int crystalTimingLastActionTick = Integer.MIN_VALUE;
    private long crystalTimingNextActionNanos;

    boolean crystalTimingSynchronize(
            Object crystalTimingWorld, Object crystalTimingPlayer, int tick) {
        boolean changed =
                this.crystalTimingWorld != crystalTimingWorld
                        || this.crystalTimingPlayer != crystalTimingPlayer
                        || tick < crystalTimingObservedTick;
        if (changed) {
            crystalTimingLastActionTick = Integer.MIN_VALUE;
            crystalTimingNextActionNanos = 0;
        }
        this.crystalTimingWorld = crystalTimingWorld;
        this.crystalTimingPlayer = crystalTimingPlayer;
        crystalTimingObservedTick = tick;
        return changed;
    }

    boolean crystalTimingReady(int tick) {
        return tick != crystalTimingLastActionTick
                && (crystalTimingNextActionNanos == 0
                        || System.nanoTime() - crystalTimingNextActionNanos >= 0);
    }

    void crystalTimingCommit(int tick, double delay) {

        double millis = Double.isFinite(delay) ? Math.max(0, Math.min(300, delay)) : 300;
        crystalTimingLastActionTick = tick;
        crystalTimingNextActionNanos = System.nanoTime() + (long) (millis * 1_000_000);
    }

    void crystalTimingClear() {
        crystalTimingWorld = crystalTimingPlayer = null;
        crystalTimingObservedTick = Integer.MIN_VALUE;
        crystalTimingLastActionTick = Integer.MIN_VALUE;
        crystalTimingNextActionNanos = 0;
    }
}
