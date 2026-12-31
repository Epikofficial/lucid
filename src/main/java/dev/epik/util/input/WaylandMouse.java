// All Rights Reserved © Epik 2026
package dev.epik.util.input;

import com.sun.jna.Callback;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import org.lwjgl.glfw.GLFW;

final class WaylandMouse implements NativeMouse.Backend {
    private static final int POINTER_DEVICE = 2;
    private static final int HIDDEN_CURSOR = 1;
    private static final int ACTIVE_SESSION = 1;
    private static final int BTN_LEFT = 0x110;
    private static final int BTN_RIGHT = 0x111;

    private final Portal portal = Native.load("portal", Portal.class);
    private final Glib glib = Native.load("glib-2.0", Glib.class);
    private final Gio gio = Native.load("gio-2.0", Gio.class);
    private final GObject objects = Native.load("gobject-2.0", GObject.class);
    private final Pointer context = glib.g_main_context_new();
    private final Pointer cancellable = gio.g_cancellable_new();
    private final ReadyCallback created = this::sessionCreated;
    private final ReadyCallback started = this::sessionStarted;
    private Pointer connection;
    private Pointer session;
    private boolean ready;
    private boolean resolved;
    private boolean closed;

    WaylandMouse() {
        glib.g_main_context_push_thread_default(context);
        connection = portal.xdp_portal_new();
        if (connection == null) {
            glib.g_main_context_pop_thread_default(context);
            glib.g_main_context_unref(context);
            objects.g_object_unref(cancellable);
            throw new IllegalStateException("The Wayland desktop portal is unavailable");
        }

        portal.xdp_portal_create_remote_desktop_session(
            connection, POINTER_DEVICE, 0, 0, HIDDEN_CURSOR, cancellable, created, null
        );
        glib.g_main_context_pop_thread_default(context);
    }

    private void sessionCreated(Pointer source, Pointer result, Pointer userData) {
        session = portal.xdp_portal_create_remote_desktop_session_finish(source, result, null);
        if (closed || session == null) {
            resolved = true;
            return;
        }

        portal.xdp_session_start(session, null, cancellable, started, null);
    }

    private void sessionStarted(Pointer source, Pointer result, Pointer userData) {
        ready = portal.xdp_session_start_finish(source, result, null) != 0
            && (portal.xdp_session_get_devices(session) & POINTER_DEVICE) != 0;
        resolved = true;
    }

    @Override
    public boolean ready() {
        dispatchCallbacks();
        if (!resolved) {
            return false;
        }

        if (!ready || portal.xdp_session_get_session_state(session) != ACTIVE_SESSION) {
            throw new IllegalStateException("Wayland pointer access was denied or the session ended");
        }

        return true;
    }

    @Override
    public void button(int button, boolean down) {
        if (session != null && ready) {
            int code = button == GLFW.GLFW_MOUSE_BUTTON_LEFT ? BTN_LEFT : BTN_RIGHT;
            portal.xdp_session_pointer_button(session, code, down ? 1 : 0);
        }
    }

    @Override
    public boolean close() {
        if (!closed) {
            closed = true;
            gio.g_cancellable_cancel(cancellable);
        }

        dispatchCallbacks();
        if (!resolved) {
            return false;
        }

        if (session != null) {
            portal.xdp_session_close(session);
            objects.g_object_unref(session);
        }
        objects.g_object_unref(connection);
        objects.g_object_unref(cancellable);
        glib.g_main_context_unref(context);
        return true;
    }

    private void dispatchCallbacks() {
        glib.g_main_context_push_thread_default(context);
        try {
            while (glib.g_main_context_pending(context) != 0) {
                glib.g_main_context_iteration(context, 0);
            }
        } finally {
            glib.g_main_context_pop_thread_default(context);
        }
    }

    public interface ReadyCallback extends Callback {
        void invoke(Pointer source, Pointer result, Pointer userData);
    }

    public interface Portal extends Library {
        Pointer xdp_portal_new();

        void xdp_portal_create_remote_desktop_session(
            Pointer portal, int devices, int outputs, int flags, int cursor,
            Pointer cancellable, ReadyCallback callback, Pointer userData
        );

        Pointer xdp_portal_create_remote_desktop_session_finish(Pointer portal, Pointer result, Pointer error);

        void xdp_session_start(
            Pointer session, Pointer parent, Pointer cancellable, ReadyCallback callback, Pointer userData
        );

        int xdp_session_start_finish(Pointer session, Pointer result, Pointer error);

        int xdp_session_get_devices(Pointer session);

        int xdp_session_get_session_state(Pointer session);

        void xdp_session_pointer_button(Pointer session, int button, int state);

        void xdp_session_close(Pointer session);
    }

    public interface Glib extends Library {
        Pointer g_main_context_new();

        void g_main_context_push_thread_default(Pointer context);

        void g_main_context_pop_thread_default(Pointer context);

        int g_main_context_pending(Pointer context);

        int g_main_context_iteration(Pointer context, int mayBlock);

        void g_main_context_unref(Pointer context);
    }

    public interface Gio extends Library {
        Pointer g_cancellable_new();

        void g_cancellable_cancel(Pointer cancellable);
    }

    public interface GObject extends Library {
        void g_object_unref(Pointer object);
    }
}
