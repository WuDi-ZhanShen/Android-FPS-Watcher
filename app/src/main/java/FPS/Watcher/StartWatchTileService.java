package FPS.Watcher;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class StartWatchTileService extends TileService {
    private final Runnable update = this::refresh;

    private void refresh() {
        Tile tile = getQsTile();
        if (tile == null) return;
        FPSWatchService service = FPSWatchService.active;
        String subtitle = service != null ? (service.recording() ? "录制中" : "监测中") : "开始监测";
        int state = service == null ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE;
        if (tile.getState() == state
                && subtitle.contentEquals(tile.getSubtitle() == null ? "" : tile.getSubtitle()))
            return;
        tile.setState(state);
        tile.setSubtitle(subtitle);
        tile.updateTile();
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        FPSWatchService.observers.add(update);
        refresh();
    }

    @Override
    public void onStopListening() {
        FPSWatchService.observers.remove(update);
        super.onStopListening();
    }

    @Override
    public void onDestroy() {
        FPSWatchService.observers.remove(update);
        super.onDestroy();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (FPSWatchService.active != null) {
            FPSWatchService.active.stopSession();
            return;
        }
        boolean notification = getSharedPreferences("s", 0).getBoolean("enable_notification", true);
        boolean permitted =
                notification
                        ? getSystemService(NotificationManager.class).areNotificationsEnabled()
                        : Settings.canDrawOverlays(this);
        if (permitted && FPSWatchService.activated()) {
            Intent service = new Intent(this, FPSWatchService.class);
            if (notification) startForegroundService(service);
            else startService(service);
            return;
        }
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                    PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE));
        } else startActivityAndCollapse(open);
    }
}
