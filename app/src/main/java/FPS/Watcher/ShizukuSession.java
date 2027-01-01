package FPS.Watcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.util.Log;

import rikka.shizuku.Shizuku;

import java.util.function.Consumer;

/** A single monitoring session owns the binding, not the dashboard or the whole app process. */
final class ShizukuSession implements ServiceConnection, AutoCloseable {
    private final Shizuku.UserServiceArgs args;
    private final Consumer<IBinder> connected;
    private final Runnable disconnected;
    private boolean closed;

    static boolean authorized() {
        try {
            return Shizuku.pingBinder()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    ShizukuSession(Context context, Consumer<IBinder> connected, Runnable disconnected) {
        this.connected = connected;
        this.disconnected = disconnected;
        args =
                new Shizuku.UserServiceArgs(new ComponentName(context, ShizukuFpsService.class))
                        .processNameSuffix("fps_sampler")
                        .daemon(false);
    }

    void bind() {
        Shizuku.bindUserService(args, this);
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder binder) {
        if (!closed) connected.accept(binder);
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        if (!closed) disconnected.run();
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        try {
            Shizuku.unbindUserService(args, this, true);
        } catch (RuntimeException e) {
            Log.w("FPS.Watcher", "Shizuku is no longer available", e);
        } finally {
            // API 13.1.0: remove=true destroys the remote service; false clears the local
            // connection cache, including when a session ends before onServiceConnected.
            Shizuku.unbindUserService(args, this, false);
        }
    }
}
