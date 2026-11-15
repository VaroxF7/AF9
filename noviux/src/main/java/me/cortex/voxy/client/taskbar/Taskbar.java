package me.cortex.voxy.client.taskbar;

import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.COM.COMInvoker;
import com.sun.jna.platform.win32.Guid;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.platform.win32.W32Errors;
import com.sun.jna.platform.win32.WTypes;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.ptr.PointerByReference;
import me.cortex.voxy.common.Logger;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFWNativeWin32;

/**
 * Windows taskbar progress (ITaskbarList3) for the import commands, port of Voxy's Taskbar for Forge 1.20.1 (GLFW window handle instead of SDL).
 * Everything must run on the game thread (COM apartment), callers use {@link #run}. Other platforms and any failure fall back to doing nothing.
 */
public abstract class Taskbar {
    public interface ITaskbar {
        void setProgress(long count, long outOf);

        void setIsNone();
        void setIsProgression();
        void setIsPaused();
        void setIsError();
    }

    private static final class NoopTaskbar implements ITaskbar {
        @Override public void setIsNone() {}
        @Override public void setProgress(long count, long outOf) {}
        @Override public void setIsPaused() {}
        @Override public void setIsProgression() {}
        @Override public void setIsError() {}
    }

    private static final class WindowsTaskbar extends COMInvoker implements ITaskbar {
        private final WinDef.HWND hwnd;

        WindowsTaskbar(long glfwWindow) {
            Ole32.INSTANCE.CoInitializeEx(Pointer.NULL, Ole32.COINIT_APARTMENTTHREADED);//S_FALSE (already initialised) is fine
            var res = new PointerByReference();
            if (W32Errors.FAILED(Ole32.INSTANCE.CoCreateInstance(new Guid.GUID("56FDF344-FD6D-11d0-958A-006097C9A090"), null, WTypes.CLSCTX_SERVER,
                    new Guid.GUID("EA1AFB91-9E28-4B86-90E9-9E9F8A5EEFAF"), res))) {
                throw new IllegalStateException("Failed to create ITaskbar3");
            }
            this.setPointer(res.getValue());
            this.hwnd = new WinDef.HWND(new Pointer(GLFWNativeWin32.glfwGetWin32Window(glfwWindow)));
            this.invokeNative(3); // HrInit
        }

        private void invokeNative(int ventry, Object... objects) {
            Object[] args = new Object[objects.length + 1];
            args[0] = this.getPointer();
            System.arraycopy(objects, 0, args, 1, objects.length);
            if (W32Errors.FAILED((WinNT.HRESULT) this._invokeNativeObject(ventry, args, WinNT.HRESULT.class))) {
                throw new IllegalStateException("Failed to invoke vtable: " + ventry);
            }
        }

        @Override public void setIsNone() { this.invokeNative(10, this.hwnd, 0); }// TBPF_NOPROGRESS
        @Override public void setProgress(long count, long outOf) { this.invokeNative(9, this.hwnd, count, outOf); }// SetProgressValue
        @Override public void setIsPaused() { this.invokeNative(10, this.hwnd, 8); }// TBPF_PAUSED
        @Override public void setIsProgression() { this.invokeNative(10, this.hwnd, 2); }// TBPF_NORMAL
        @Override public void setIsError() { this.invokeNative(10, this.hwnd, 4); }// TBPF_ERROR
    }

    private static ITaskbar instance;

    private static synchronized ITaskbar get() {
        if (instance == null) {
            ITaskbar created;
            if (System.getProperty("os.name", "").toLowerCase().contains("win")) {
                try {
                    created = new WindowsTaskbar(Minecraft.getInstance().getWindow().getWindow());
                } catch (Throwable t) {
                    Logger.error("Unable to create the windows taskbar interface", t);
                    created = new NoopTaskbar();
                }
            } else {
                created = new NoopTaskbar();
            }
            instance = created;
        }
        return instance;
    }

    /** runs the action on the game thread with the taskbar interface, errors are logged once and then ignored */
    public static void run(java.util.function.Consumer<ITaskbar> action) {
        Minecraft.getInstance().execute(() -> {
            try {
                action.accept(get());
            } catch (Throwable t) {
                if (!failed) {
                    failed = true;
                    Logger.error("Taskbar progress failed", t);
                }
            }
        });
    }

    private static boolean failed;
}
