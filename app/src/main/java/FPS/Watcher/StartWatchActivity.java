package FPS.Watcher;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;

public class StartWatchActivity extends Activity {
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        boolean notification = getSharedPreferences("s", 0).getBoolean("enable_notification", true);
        boolean permitted =
                notification
                        ? getSystemService(NotificationManager.class).areNotificationsEnabled()
                        : Settings.canDrawOverlays(this);
        if (!permitted || !FPSWatchService.activated())
            startActivity(new Intent(this, MainActivity.class));
        else if (FPSWatchService.active == null) {
            Intent service = new Intent(this, FPSWatchService.class);
            if (notification) startForegroundService(service);
            else startService(service);
        }
        finish();
    }
}
