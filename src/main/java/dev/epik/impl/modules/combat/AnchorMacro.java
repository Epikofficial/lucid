// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.combat;

import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.util.input.NativeMouse;
import dev.epik.setting.BooleanSetting;
import dev.epik.setting.DragSetting;
import dev.epik.setting.NumberSetting;
import dev.epik.setting.Setting;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;


public final class AnchorMacro extends Module {
    private static AnchorMacro instance;
    private final DragSetting delay = addSetting(new DragSetting("Delay", 0, 20, 0, 100));
    private final NumberSetting switchSlot = addSetting(new NumberSetting("Switch Slot", 1, 1, 9, 1));
    private final BooleanSetting onlyOwn = addSetting(new BooleanSetting("Only Own Anchors", true));
    private final BooleanSetting extraChance = addSetting(new BooleanSetting("Extra Chance", false));
    private final NumberSetting extraGlowstoneChance = addSetting(
        new NumberSetting("Extra Glowstone Chance", 5, 0, 100, 1));
    private BlockPos anchor;
    private LocalPlayer player;
    private ClientLevel world;
    private int phase;
    private int pendingStartTick;
    private int attempts;
    private long nextAction;
    private int lastActionTick = Integer.MIN_VALUE;
    private LocalPlayer actionPlayer;
    private ClientLevel actionWorld;
    private volatile boolean inputActionSeen;
    private boolean suppressHeldUse;
    private boolean readyToAct;
    private boolean extraGlowstone;

    public AnchorMacro() {
        super("anchor_macro", "Anchor Macro", "Charges and detonates respawn anchors", Category.COMBAT);
        instance = this;
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            Minecraft client = Minecraft.getInstance();
            if (world.isClientSide() && player == client.player) {
                onUse(client, hand, hit);
            }

            return InteractionResult.PASS;
        });
    }

    @Override
    public boolean shouldShowSetting(Setting<?> setting) {
        return setting != extraGlowstoneChance || extraChance.getValue();
    }

    public static void onFrame() {
        if (instance != null && instance.isEnabled()) {
            instance.frame(Minecraft.getInstance());
        }
    }

    public static void beforeInput() {
        if (instance != null && instance.isEnabled()) {
            instance.commit(Minecraft.getInstance());
        }
    }

    public static void onOutgoingPacket(Packet<?> packet) {
        if (instance == null || !instance.isEnabled()) {
            return;
        }

        if (packet instanceof ServerboundMovePlayerPacket || packet instanceof ServerboundClientTickEndPacket) {
            instance.inputActionSeen = false;
        } else if (packet instanceof ServerboundUseItemOnPacket || packet instanceof ServerboundInteractPacket
            || packet instanceof ServerboundUseItemPacket || packet instanceof ServerboundPlayerActionPacket) {
            instance.inputActionSeen = true;
        }
    }

    public static boolean hasInputAction() {
        Minecraft client = Minecraft.getInstance();
        return instance != null && instance.isEnabled() && client.player != null
            && instance.actionPlayer == client.player && instance.actionWorld == client.level
            && instance.lastActionTick == client.player.tickCount;
    }

    public static boolean shouldSuppressItemUse() {
        Minecraft client = Minecraft.getInstance();
        return hasInputAction() || instance != null && instance.canRun(client)
            && instance.suppressHeldUse && client.options.keyUse.isDown();
    }

    private void onUse(Minecraft client, InteractionHand hand, BlockHitResult hit) {
        if (!canRun(client) || hand != InteractionHand.MAIN_HAND
            || !client.player.getItemInHand(hand).is(Items.RESPAWN_ANCHOR)) {
            return;
        }

        BlockPlaceContext placement = new BlockPlaceContext(client.player, hand, client.player.getItemInHand(hand), hit);
        if (!placement.canPlace()) {
            return;
        }

        BlockPos pos = placement.getClickedPos();
        if (client.level.getBlockState(pos).is(Blocks.RESPAWN_ANCHOR)) {
            return;
        }

        if (phase != 0 && (phase == 1 || pos.equals(anchor))) {
            return;
        }

        reset();
        anchor = pos.immutable();
        player = client.player;
        world = client.level;
        phase = 1;
        pendingStartTick = client.player.tickCount;
        suppressHeldUse = true;
    }

    private void frame(Minecraft client) {
        if (client.options == null || !client.options.keyUse.isDown()) {
            suppressHeldUse = false;
        }

        if (!canRun(client) || player != null && (player != client.player || world != client.level)) {
            reset();
            suppressHeldUse = false;
            return;
        }

        if (client.player.isUsingItem() && (client.player.getUseItem().getItem() instanceof ShieldItem
            || client.player.getUseItem().has(DataComponents.FOOD))) {
            reset();
            return;
        }

        if (phase == 0 && !onlyOwn.getValue() && client.hitResult instanceof BlockHitResult hit
            && client.level.getBlockState(hit.getBlockPos()).is(Blocks.RESPAWN_ANCHOR)) {
            anchor = hit.getBlockPos().immutable();
            player = client.player;
            world = client.level;
            phase = 2;
            schedule();
        }

        if (phase == 0) {
            return;
        }

        var state = world.getBlockState(anchor);
        if (phase == 1) {
            if (client.player.tickCount - pendingStartTick > 8) {
                reset();
                return;
            }

            if (!state.is(Blocks.RESPAWN_ANCHOR)) {
                return;
            }

            phase = 2;
            schedule();
            return;
        }

        if (!state.is(Blocks.RESPAWN_ANCHOR)) {
            reset();
            return;
        }

        if (!(client.hitResult instanceof BlockHitResult hit) || !hit.getBlockPos().equals(anchor)) {
            return;
        }

        if (client.options.keyUse.isDown()) {
            suppressHeldUse = true;
        }

        readyToAct = System.nanoTime() >= nextAction;
    }

    private void commit(Minecraft client) {
        if (!readyToAct || !canRun(client) || player != client.player || world != client.level
            || System.nanoTime() < nextAction || inputActionSeen
            || actionPlayer == client.player && actionWorld == client.level && lastActionTick == client.player.tickCount) {
            return;
        }

        readyToAct = false;
        if (client.player.isUsingItem() && (client.player.getUseItem().getItem() instanceof ShieldItem
            || client.player.getUseItem().has(DataComponents.FOOD))) {
            reset();
            return;
        }

        if (!(client.hitResult instanceof BlockHitResult hit) || !hit.getBlockPos().equals(anchor)) {
            return;
        }

        var state = world.getBlockState(anchor);
        if (!state.is(Blocks.RESPAWN_ANCHOR)) {
            reset();
            return;
        }

        int charges = state.getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES);
        if (phase == 2) {
            if (charges > 0) {
                phase = 3;
                schedule();
                return;
            }

            int slot = findGlowstone(client);
            if (slot < 0) {
                disable();
                return;
            }

            client.player.getInventory().setSelectedSlot(slot);
            if (!interact(client, hit)) {
                retry();
                return;
            }

            phase = 3;
            attempts = 0;
            extraGlowstone = extraChance.getValue()
                && ThreadLocalRandom.current().nextDouble(100) < extraGlowstoneChance.getValue();
            schedule();
            return;
        }

        if (charges == 0) {
            retry();
            return;
        }

        if (extraGlowstone) {
            extraGlowstone = false;
            int glowstone = findGlowstone(client);
            if (glowstone >= 0 && charges < 4) {
                client.player.getInventory().setSelectedSlot(glowstone);
                interact(client, hit);
                schedule();
                return;
            }
        }

        int slot = (int) switchSlot.getValue().doubleValue() - 1;
        if (client.player.getInventory().getItem(slot).is(Items.GLOWSTONE)) {
            disable();
            return;
        }

        client.player.getInventory().setSelectedSlot(slot);
        if (!interact(client, hit)) {
            retry();
            return;
        }

        reset();
    }

    private boolean canRun(Minecraft client) {
        return isEnabled() && client.player != null && client.level != null && client.gameMode != null
            && client.screen == null && client.isWindowActive() && !client.player.isDeadOrDying()
            && !client.player.isSpectator();
    }

    private int findGlowstone(Minecraft client) {
        for (int slot = 0; slot < 9; slot++) {
            if (client.player.getInventory().getItem(slot).is(Items.GLOWSTONE)) {
                return slot;
            }
        }

        return -1;
    }

    private boolean interact(Minecraft client, BlockHitResult hit) {
        lastActionTick = client.player.tickCount;
        actionPlayer = client.player;
        actionWorld = client.level;
        if (!client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hit).consumesAction()) {
            return false;
        }

        client.player.swing(InteractionHand.MAIN_HAND);
        NativeMouse.mirrorUseClick(client, this);
        return true;
    }

    private void retry() {
        if (++attempts > 5) {
            reset();
        } else {
            schedule();
        }
    }

    private void schedule() {
        readyToAct = false;
        nextAction = System.nanoTime() + (long) (delay.getRandomValue() * 1_000_000);
    }

    private void reset() {
        anchor = null;
        player = null;
        world = null;
        phase = 0;
        attempts = 0;
        pendingStartTick = 0;
        nextAction = 0;
        readyToAct = false;
        extraGlowstone = false;
    }

    @Override
    protected void onDisable() {
        reset();
        lastActionTick = Integer.MIN_VALUE;
        actionPlayer = null;
        actionWorld = null;
        inputActionSeen = false;
        suppressHeldUse = false;
    }
}
