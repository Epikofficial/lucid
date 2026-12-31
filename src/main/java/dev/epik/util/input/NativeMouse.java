// All Rights Reserved © Epik 2026
package dev.epik.util.input;

import dev.epik.Lucid;
import dev.epik.client.LucidClient;
import dev.epik.impl.Module;
import dev.epik.impl.modules.misc.MouseSimulation;
import dev.epik.mixin.MousePressInvoker;
import java.awt.Robot;
import java.awt.event.InputEvent;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public final class NativeMouse {
    private static final long EVENT_TIMEOUT = TimeUnit.MILLISECONDS.toNanos(350);
    private static final ScheduledExecutorService INPUT_THREAD = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "Lucid native mouse");
        thread.setDaemon(true);
        return thread;
    });

    private static Backend backend;
    private static volatile boolean available;
    private static volatile boolean separatePointer;
    private static volatile long attackVisualUntil;
    private static volatile long useVisualUntil;
    private static volatile int generation;
    private static final ArrayDeque<Request> mirrored = new ArrayDeque<>();
    private static final ArrayDeque<Request> expectedEvents = new ArrayDeque<>();
    private static Request sending;
    private static boolean notifyingPress;
    private static final boolean[] nativeDown = new boolean[GLFW.GLFW_MOUSE_BUTTON_LAST + 1];
    private static Module holdOwner;
    private static LocalPlayer holdingPlayer;
    private static ClientLevel holdingLevel;
    private static long cleanupReleaseUntil;
    private static final boolean[] realButtons = new boolean[GLFW.GLFW_MOUSE_BUTTON_LAST + 1];

    private NativeMouse() {
    }

    public static boolean enabled() {
        MouseSimulation setting = LucidClient.MODULE_MANAGER.getModule(MouseSimulation.class);
        return setting != null && setting.isEnabled();
    }

    public static void open() {
        int opening = ++generation;
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        boolean linux = os.contains("linux");
        INPUT_THREAD.execute(() -> {
            try {
                String session = System.getenv("XDG_SESSION_TYPE");
                boolean wayland = session == null
                    ? System.getenv("WAYLAND_DISPLAY") != null
                    : "wayland".equalsIgnoreCase(session);

                if (linux) {
                    try {
                        backend = new LinuxVirtualMouse();
                        separatePointer = true;
                        awaitBackend(backend, opening);
                        return;
                    } catch (RuntimeException | LinkageError failure) {
                        Lucid.LOGGER.warn("Held RMB simulation needs libevdev and access to /dev/uinput", failure);
                    }
                }

                if (linux && wayland) {
                    backend = new WaylandMouse();
                    separatePointer = true;
                } else if (os.contains("windows")) {
                    backend = new WindowsMouse();
                    separatePointer = false;
                } else if (linux) {
                    Robot robot = new Robot();
                    separatePointer = false;
                    backend = (button, down) -> {
                        int mask = button == GLFW.GLFW_MOUSE_BUTTON_LEFT
                            ? InputEvent.BUTTON1_DOWN_MASK : InputEvent.BUTTON3_DOWN_MASK;
                        if (down) {
                            robot.mousePress(mask);
                        } else {
                            robot.mouseRelease(mask);
                        }
                    };
                } else {
                    throw new IllegalStateException("Mouse Simulation (currently) only supports Windows, and Linux on X11 and Wayland.");
                }

                awaitBackend(backend, opening);
            } catch (Exception | LinkageError failure) {
                reportFailure(opening, failure);
            }
        });
    }

    private static void awaitBackend(Backend opening, int attempt) {
        if (attempt != generation) {
            return;
        }

        try {
            if (opening.ready()) {
                available = true;
                return;
            }

            INPUT_THREAD.schedule(() -> awaitBackend(opening, attempt), 20, TimeUnit.MILLISECONDS);
        } catch (RuntimeException | LinkageError failure) {
            reportFailure(attempt, failure);
        }
    }

    private static void reportFailure(int attempt, Throwable failure) {
        Lucid.LOGGER.warn("Mouse Simulation native input failed on {}", System.getProperty("os.name"), failure);
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> {
            if (attempt != generation) {
                return;
            }

            String detail = failure.getMessage();
            if (detail == null || detail.isBlank()) {
                detail = failure.getClass().getSimpleName();
            }

            client.gui.getChat().addMessage(Component.literal(
                "Mouse Simulation could not start or send input. " + detail + " See latest.log for details."
            ));

            MouseSimulation setting = LucidClient.MODULE_MANAGER.getModule(MouseSimulation.class);
            if (setting != null && setting.isEnabled()) {
                setting.disable();
            }
        });
    }

    public static void close() {
        cancelInput();
        available = false;
        ++generation;
        INPUT_THREAD.execute(() -> {
            Backend closing = backend;
            backend = null;
            if (closing != null) {
                try {
                    releaseNativeButtons(closing);
                } finally {
                    closeBackend(closing);
                }
            }
        });
    }

    public static void shutdown() {
        close();
        try {
            INPUT_THREAD.submit(() -> {}).get(250, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException failure) {
            Lucid.LOGGER.warn("haha (i hate my life)", failure);
        } finally {
            INPUT_THREAD.shutdownNow();
        }
    }

    private static void closeBackend(Backend closing) {
        if (!closing.close()) {
            INPUT_THREAD.schedule(() -> closeBackend(closing), 20, TimeUnit.MILLISECONDS);
        }
    }

    public static void mirrorAttack(Minecraft client, Module owner) {
        mirror(client, owner, GLFW.GLFW_MOUSE_BUTTON_LEFT, false, false);
    }

    public static void mirrorAttackWhileHeld(Minecraft client, Module owner) {
        mirror(client, owner, GLFW.GLFW_MOUSE_BUTTON_LEFT, false, true);
    }

    public static void mirrorUseClick(Minecraft client, Module owner) {
        mirror(client, owner, GLFW.GLFW_MOUSE_BUTTON_RIGHT, false, false);
    }

    public static void mirrorUseClickWhileHeld(Minecraft client, Module owner) {
        mirror(client, owner, GLFW.GLFW_MOUSE_BUTTON_RIGHT, false, true);
    }

    public static void mirrorUseHold(Minecraft client, Module owner) {
        mirror(client, owner, GLFW.GLFW_MOUSE_BUTTON_RIGHT, true, false);
    }

    private static void mirror(Minecraft client, Module owner, int button, boolean hold, boolean allowHeld) {
        if (!enabled() || !available || !isPlaying(client) || (realButtons[button] && !allowHeld)) {
            return;
        }

        Request request = new Request(owner, client.player, client.level, button, hold, allowHeld);
        if (allowHeld && separatePointer && realButtons[button] && button == GLFW.GLFW_MOUSE_BUTTON_RIGHT
            && owner.getKeyBind() == -button - 2) {
            request.notified = true;
            notifyMousePress(client, button);
        }

        mirrored.addLast(request);
        dispatchMirrored(client);
    }

    private static void notifyMousePress(Minecraft client, int button) {
        notifyingPress = true;
        try {
            ((MousePressInvoker) client.mouseHandler).lucid$notifyMouseButton(
                client.getWindow().handle(), new MouseButtonInfo(button, 0), GLFW.GLFW_PRESS
            );
        } finally {
            notifyingPress = false;
        }
    }

    public static boolean notifyingPress() {
        return notifyingPress;
    }

    public static boolean consumeReportedPress(Minecraft client, long window, int button) {
        if (window != client.getWindow().handle() || button != GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            return false;
        }

        pruneExpectedEvents();
        for (Request expected : expectedEvents) {
            if (expected.button == button && expected.received < expected.submitted
                && expected.actions[expected.received]) {
                if (!expected.notified) {
                    return false;
                }

                expected.received++;
                return true;
            }
        }

        return false;
    }

    private static void dispatchMirrored(Minecraft client) {
        pruneExpectedEvents();
        if (!enabled() || !available || !isPlaying(client)) {
            mirrored.clear();
            if (sending != null) {
                sending.cancelled = true;
            }
            return;
        }

        if (sending != null && !sending.finished) {
            if (client.player != sending.player || client.level != sending.level || !sending.owner.isEnabled()) {
                sending.cancelled = true;
            }
            return;
        }

        sending = null;

        while (!mirrored.isEmpty()) {
            Request request = mirrored.removeFirst();
            if (!request.owner.isEnabled() || request.player != client.player || request.level != client.level
                || System.nanoTime() - request.created >= EVENT_TIMEOUT
                || (realButtons[request.button] && !request.allowHeld)
                || (request.button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && holdOwner != null)) {
                continue;
            }

            if (request.hold) {
                holdOwner = request.owner;
                holdingPlayer = request.player;
                holdingLevel = request.level;
            }

            request.restoreHeld = realButtons[request.button] && !separatePointer;
            if (request.restoreHeld) {
                request.actions = new boolean[] {false, true};
            }

            sending = request;
            expectedEvents.addLast(request);
            int attempt = generation;
            INPUT_THREAD.execute(() -> send(request, attempt));
            return;
        }
    }

    private static void send(Request request, int attempt) {
        try {
            if (attempt != generation || request.cancelled || backend == null || !backend.ready()) {
                return;
            }

            for (int index = 0; index < request.actions.length; index++) {
                if (index != 0) {
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(12));
                }

                boolean down = request.actions[index];
                if (down && (attempt != generation || request.cancelled)) {
                    return;
                }

                request.lastSent = System.nanoTime();
                request.submitted = index + 1;
                if (request.restoreHeld) {
                    backend.button(request.button, down);
                } else {
                    setNativeButton(backend, request.button, down);
                }

                if (down && attempt == generation) {
                    long visibleUntil = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(50);
                    if (request.button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                        attackVisualUntil = visibleUntil;
                    } else {
                        useVisualUntil = visibleUntil;
                    }
                }
            }
        } catch (RuntimeException | LinkageError failure) {
            reportFailure(attempt, failure);
        } finally {
            request.finished = true;
        }
    }

    private static void setNativeButton(Backend destination, int button, boolean down) {
        if (down) {
            nativeDown[button] = true;
        }
        destination.button(button, down);
        if (!down) {
            nativeDown[button] = false;
        }
    }

    private static void releaseNativeButtons(Backend destination) {
        for (int button = 0; button < nativeDown.length; button++) {
            if (nativeDown[button]) {
                try {
                    setNativeButton(destination, button, false);
                } catch (RuntimeException | LinkageError failure) {
                    Lucid.LOGGER.warn("Could not release simulated mouse button {}", button, failure);
                }
            }
        }
    }

    public static void tick(Minecraft client) {
        if (holdOwner != null && (!enabled() || !holdOwner.isEnabled() || !isPlaying(client)
            || client.player != holdingPlayer || client.level != holdingLevel)) {
            cancelHold(holdOwner);
        }
        dispatchMirrored(client);
    }

    private static void pruneExpectedEvents() {
        long now = System.nanoTime();
        expectedEvents.removeIf(request -> request.finished
            && (request.received >= request.submitted || now - request.lastSent >= EVENT_TIMEOUT));
    }

    public static boolean showSimulatedPress(Minecraft client, boolean attack) {
        return enabled() && isPlaying(client)
            && (attack ? attackVisualUntil : useVisualUntil) - System.nanoTime() > 0;
    }

    public static void onFocusLost() {
        Arrays.fill(realButtons, false);
        cancelInput();
    }

    public static void cancelInput() {
        mirrored.clear();
        attackVisualUntil = 0;
        useVisualUntil = 0;
        if (sending != null) {
            sending.cancelled = true;
        }
        cancelHold(holdOwner);
    }

    public static void cancelHold(Module owner) {
        if (owner == null) {
            return;
        }

        mirrored.removeIf(request -> request.owner == owner && request.hold);
        if (holdOwner != owner) {
            return;
        }

        if (sending != null && sending.owner == owner && sending.hold) {
            sending.cancelled = true;
        }

        clearHold();
        cleanupReleaseUntil = System.nanoTime() + EVENT_TIMEOUT;
        int attempt = generation;
        INPUT_THREAD.execute(() -> {
            int button = GLFW.GLFW_MOUSE_BUTTON_RIGHT;
            if (backend != null && nativeDown[button]) {
                try {
                    setNativeButton(backend, button, false);
                } catch (RuntimeException | LinkageError failure) {
                    reportFailure(attempt, failure);
                }
            }
        });
    }

    private static void clearHold() {
        holdOwner = null;
        holdingPlayer = null;
        holdingLevel = null;
    }

    public static boolean onButton(Minecraft client, long window, int button, boolean down) {
        if (window != client.getWindow().handle() || button < 0 || button >= realButtons.length) {
            return false;
        }

        pruneExpectedEvents();
        for (Request expected : expectedEvents) {
            if (expected.button == button && expected.received < expected.submitted
                && expected.actions[expected.received] == down) {
                expected.received++;
                return true;
            }
        }

        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && !down && !realButtons[button]
            && System.nanoTime() < cleanupReleaseUntil) {
            cleanupReleaseUntil = 0;
            return true;
        }

        if (sending != null && sending.button == button && (down || sending.restoreHeld)) {
            sending.cancelled = true;
            if (sending.hold) {
                cancelHold(sending.owner);
            }
        }

        realButtons[button] = down;
        return false;
    }

    public static boolean physicalButtonDown(Minecraft client, int button) {
        if (enabled() || !expectedEvents.isEmpty() || System.nanoTime() < cleanupReleaseUntil) {
            return realButtons[button];
        }

        return GLFW.glfwGetMouseButton(client.getWindow().handle(), button) == GLFW.GLFW_PRESS;
    }

    private static boolean isPlaying(Minecraft client) {
        return client.player != null && client.level != null && client.screen == null
            && client.getOverlay() == null && client.isWindowActive() && client.mouseHandler.isMouseGrabbed();
    }

    interface Backend {
        void button(int button, boolean down);

        default boolean ready() {
            return true;
        }

        default boolean close() {
            return true;
        }
    }

    private static final class Request {
        final Module owner;
        final LocalPlayer player;
        final ClientLevel level;
        final int button;
        final boolean hold;
        final boolean allowHeld;
        boolean restoreHeld;
        boolean notified;
        boolean[] actions;
        final long created = System.nanoTime();
        int received;
        long lastSent;
        volatile boolean cancelled;
        volatile int submitted;
        volatile boolean finished;

        Request(Module owner, LocalPlayer player, ClientLevel level, int button, boolean hold, boolean allowHeld) {
            this.owner = owner;
            this.player = player;
            this.level = level;
            this.button = button;
            this.hold = hold;
            this.allowHeld = allowHeld;
            this.actions = hold ? new boolean[] {true} : new boolean[] {true, false};
        }
    }
}
