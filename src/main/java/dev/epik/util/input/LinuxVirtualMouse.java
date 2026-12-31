// All Rights Reserved © Epik 2026
package dev.epik.util.input;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.PointerByReference;
import java.util.concurrent.TimeUnit;
import org.lwjgl.glfw.GLFW;

final class LinuxVirtualMouse implements NativeMouse.Backend {
    private static final int EV_SYN = 0;
    private static final int EV_KEY = 1;
    private static final int EV_REL = 2;
    private static final int BTN_LEFT = 0x110;
    private static final int BTN_RIGHT = 0x111;
    private static final int OPEN_MANAGED = -2;

    private final Evdev evdev = Native.load("libevdev.so.2", Evdev.class);
    private final Pointer mouse;
    private final long readyAt;

    LinuxVirtualMouse() {
        Pointer device = evdev.libevdev_new();
        if (device == null) {
            throw new IllegalStateException("Could not allocate the virtual mouse");
        }

        PointerByReference result = new PointerByReference();
        try {
            evdev.libevdev_set_name(device, "Lucid Virtual Mouse");
            check(evdev.libevdev_enable_event_code(device, EV_REL, 0, null));
            check(evdev.libevdev_enable_event_code(device, EV_REL, 1, null));
            check(evdev.libevdev_enable_event_code(device, EV_KEY, BTN_LEFT, null));
            check(evdev.libevdev_enable_event_code(device, EV_KEY, BTN_RIGHT, null));
            check(evdev.libevdev_uinput_create_from_device(device, OPEN_MANAGED, result));
            mouse = result.getValue();
            readyAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
        } finally {
            evdev.libevdev_free(device);
        }
    }

    @Override
    public boolean ready() {
        return System.nanoTime() - readyAt >= 0;
    }

    @Override
    public void button(int button, boolean down) {
        int code = button == GLFW.GLFW_MOUSE_BUTTON_LEFT ? BTN_LEFT : BTN_RIGHT;
        check(evdev.libevdev_uinput_write_event(mouse, EV_KEY, code, down ? 1 : 0));
        check(evdev.libevdev_uinput_write_event(mouse, EV_SYN, 0, 0));
    }

    @Override
    public boolean close() {
        evdev.libevdev_uinput_destroy(mouse);
        return true;
    }

    private static void check(int result) {
        if (result < 0) {
            throw new IllegalStateException("Virtual mouse operation failed with errno " + -result);
        }
    }

    public interface Evdev extends Library {
        Pointer libevdev_new();

        void libevdev_free(Pointer device);

        void libevdev_set_name(Pointer device, String name);

        int libevdev_enable_event_code(Pointer device, int type, int code, Pointer data);

        int libevdev_uinput_create_from_device(Pointer device, int fd, PointerByReference result);

        int libevdev_uinput_write_event(Pointer device, int type, int code, int value);

        void libevdev_uinput_destroy(Pointer device);
    }
}
