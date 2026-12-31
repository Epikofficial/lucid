// All Rights Reserved © Epik 2026
package dev.epik.util.input;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.BaseTSD;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;
import org.lwjgl.glfw.GLFW;

final class WindowsMouse implements NativeMouse.Backend {
    private static final int LEFT_DOWN = 0x0002;
    private static final int LEFT_UP = 0x0004;
    private static final int RIGHT_DOWN = 0x0008;
    private static final int RIGHT_UP = 0x0010;

    private final User32 user32 = User32.INSTANCE;

    @Override
    public void button(int button, boolean down) {
        int flags = switch (button) {
            case GLFW.GLFW_MOUSE_BUTTON_LEFT -> down ? LEFT_DOWN : LEFT_UP;
            case GLFW.GLFW_MOUSE_BUTTON_RIGHT -> down ? RIGHT_DOWN : RIGHT_UP;
            default -> throw new IllegalArgumentException("Unsupported mouse button " + button);
        };

        WinUser.INPUT input = new WinUser.INPUT();
        input.type = new WinDef.DWORD(WinUser.INPUT.INPUT_MOUSE);
        input.input.setType("mi");
        input.input.mi.dx = new WinDef.LONG(0);
        input.input.mi.dy = new WinDef.LONG(0);
        input.input.mi.mouseData = new WinDef.DWORD(0);
        input.input.mi.dwFlags = new WinDef.DWORD(flags);
        input.input.mi.time = new WinDef.DWORD(0);
        input.input.mi.dwExtraInfo = new BaseTSD.ULONG_PTR(0);

        if (user32.SendInput(new WinDef.DWORD(1), new WinUser.INPUT[] {input}, input.size()).intValue() != 1) {
            throw new IllegalStateException("Windows SendInput failed with error " + Native.getLastError());
        }
    }
}
