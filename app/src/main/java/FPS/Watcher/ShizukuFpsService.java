package FPS.Watcher;

import android.os.Build;
import android.os.Parcel;
import android.os.RemoteException;

import rikka.shizuku.ShizukuApiConstants;

/** Instantiated by Shizuku in its own non-daemon UserService process, never in the app. */
public final class ShizukuFpsService extends IMyAidlInterface.Stub {
    private final IMyAidlInterface monitor;

    public ShizukuFpsService() throws RemoteException {
        monitor = Build.VERSION.SDK_INT >= 33 ? Watch_A13.openMonitor() : Watch_A12.openMonitor();
    }

    @Override
    public String registerFpsWatch(IFpsCallback callback, boolean follow) throws RemoteException {
        return monitor.registerFpsWatch(callback, follow);
    }

    @Override
    public void unregisterFpsWatch(IFpsCallback callback) throws RemoteException {
        monitor.unregisterFpsWatch(callback);
    }

    @Override
    public void collapseNotificationPanels() throws RemoteException {
        monitor.collapseNotificationPanels();
    }

    @Override
    public void exit() throws RemoteException {
        try {
            monitor.exit();
        } finally {
            System.exit(0);
        }
    }

    @Override
    public boolean onTransact(int code, Parcel data, Parcel reply, int flags)
            throws RemoteException {
        // Shizuku sends its own destroy transaction, distinct from the existing Watch AIDL exit.
        if (code == ShizukuApiConstants.USER_SERVICE_TRANSACTION_destroy) {
            exit();
            return true;
        }
        return super.onTransact(code, data, reply, flags);
    }
}
