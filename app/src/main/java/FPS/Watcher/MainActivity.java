package FPS.Watcher;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

import rikka.shizuku.Shizuku;

import java.io.*;

public class MainActivity extends Activity {
    private Ui ui;
    private SharedPreferences prefs;
    private TextView state, target, fps, avg, start, record, mode, dockStatus;
    private LinearLayout recent;
    private LineChartView chart;
    private final FpsSeries idle = new FpsSeries();
    private final Runnable observer = this::render, refreshHistory = this::recent;
    private boolean waitingForPermission, pendingRecord, listening;
    private final BroadcastReceiver activated =
            new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    render();
                }
            };
    private final Shizuku.OnBinderReceivedListener shizukuReady = this::render;
    private final Shizuku.OnBinderDeadListener shizukuStopped = this::render;
    private final Shizuku.OnRequestPermissionResultListener permission =
            (code, result) -> {
                if (result == PackageManager.PERMISSION_GRANTED) render();
                else toast("未获得 Shizuku 授权");
            };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = new Ui(this);
        prefs = getSharedPreferences("s", 0);
        LinearLayout page = ui.screen(this, true, 1060), header = ui.box(true);
        ImageView mark = ui.icon(R.drawable.pulse, Ui.WHITE, "帧率计", null);
        mark.setBackground(ui.bg(getColor(R.color.brand_blue), 14));
        ui.pad(mark, 8, 8);
        header.addView(mark, ui.dp(42), ui.dp(42));
        ui.flex(header, ui.text("帧率计", 25, ui.ink, true), WRAP_CONTENT, 12);
        header.addView(
                ui.icon(R.drawable.clock, ui.ink, "历史记录", v -> history()), ui.dp(44), ui.dp(44));
        header.addView(new Space(this), ui.dp(10), 1);
        header.addView(
                ui.icon(R.drawable.sliders, ui.ink, "设置", v -> settings()), ui.dp(44), ui.dp(44));
        ui.add(page, header, WRAP_CONTENT, 0);

        LinearLayout panel = ui.card(Ui.PANEL), row = ui.box(true);
        state = ui.text("", 13, Ui.MINT, true);
        row.addView(state);
        target = ui.text("", 13, Ui.SOFT, false);
        target.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        target.setSingleLine();
        target.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ui.flex(row, target, WRAP_CONTENT, 12);
        ui.add(panel, row, WRAP_CONTENT, 0);
        LinearLayout reading = ui.box(true);
        reading.setBaselineAligned(true);
        fps = ui.text("—", 52, Ui.WHITE, true);
        reading.addView(fps);
        reading.addView(ui.text("  FPS", 16, Ui.MINT, true));
        avg = ui.text("", 13, Ui.SOFT, false);
        avg.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        ui.flex(reading, avg, WRAP_CONTENT, 4);
        ui.add(panel, reading, WRAP_CONTENT, 8);
        chart = new LineChartView(this, false);
        ui.add(
                panel,
                chart,
                getResources().getConfiguration().screenWidthDp >= 540 ? 218 : 142,
                10);
        LinearLayout actions = ui.box(true);
        start =
                ui.button(
                        "开始监测",
                        Ui.PANEL,
                        Ui.MINT,
                        v -> {
                            if (FPSWatchService.active != null)
                                FPSWatchService.active.stopSession();
                            else launch(false);
                        });
        record =
                ui.button(
                        "开始录制",
                        Ui.WHITE,
                        0xff264059,
                        v -> {
                            if (FPSWatchService.active != null)
                                FPSWatchService.active.toggleRecord();
                            else launch(true);
                        });
        ui.flex(actions, start, 50, 0);
        ui.flex(actions, record, 50, 10);
        ui.add(panel, actions, WRAP_CONTENT, 20);
        LinearLayout[] columns = ui.columns(page, 1.45f);
        ui.add(columns[0], panel, WRAP_CONTENT, 20);
        page = columns[1];

        ui.add(page, ui.text("监测选项", 18, ui.ink, true), WRAP_CONTENT, 24);
        LinearLayout options = ui.card(ui.surface);
        ui.pad(options, 6, 6);
        mode = option(options, R.drawable.pulse, "监测目标", v -> chooseMode());
        dockStatus = option(options, R.drawable.float_box, "悬浮窗", v -> settings());
        ui.add(page, options, WRAP_CONTENT, 12);
        LinearLayout section = ui.box(true);
        ui.flex(section, ui.text("最近录制", 18, ui.ink, true), WRAP_CONTENT, 0);
        section.addView(ui.button("全部记录  ›", ui.accent, 0, v -> history()));
        ui.add(page, section, WRAP_CONTENT, 16);
        recent = ui.box(false);
        ui.add(page, recent, WRAP_CONTENT, 4);
        IntentFilter filter = new IntentFilter(MyProvider.ACTION_BINDER_RECEIVED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(activated, filter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(activated, filter);
    }

    private TextView option(LinearLayout box, int icon, String title, View.OnClickListener action) {
        LinearLayout row = ui.box(true);
        ui.action(row, ui.surface, 16, action);
        row.addView(ui.icon(icon, ui.accent, title, null), ui.dp(44), ui.dp(44));
        ui.flex(row, ui.text(title, 15, ui.ink, true), WRAP_CONTENT, 0);
        TextView detail = ui.text("", 13, ui.muted, false);
        row.addView(detail);
        row.addView(ui.icon(R.drawable.chevron, ui.muted, "", null), ui.dp(40), ui.dp(40));
        ui.add(box, row, 56, 0);
        return detail;
    }

    private void history() {
        startActivity(new Intent(this, ManageRecordActivity.class));
    }

    private void settings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    private void recent() {
        Records.list(
                this,
                false,
                2,
                rows -> {
                    if (isFinishing() || isDestroyed()) return;
                    recent.removeAllViews();
                    if (rows.isEmpty()) {
                        TextView hint = ui.text("还没有录制。点「开始录制」即可采集并保存帧率。", 14, ui.muted, false);
                        hint.setBackground(ui.bg(ui.surface, 18));
                        ui.pad(hint, 18, 22);
                        recent.addView(hint);
                    }
                    for (Records.Entry e : rows)
                        ui.add(recent, Records.row(this, ui, e), WRAP_CONTENT, 6);
                });
    }

    private void render() {
        FPSWatchService session = FPSWatchService.active;
        boolean running = session != null, ready = running || FPSWatchService.activated();
        boolean recording = running && session.recording();
        boolean follow = running ? session.following : prefs.getBoolean("is_keep", true);
        state.setText(recording ? "●  录制中" : running ? "●  监测中" : ready ? "●  已就绪" : "○  未激活");
        state.setTextColor(recording ? Ui.RED : ready ? Ui.MINT : Ui.SOFT);
        target.setText(running ? session.label : "实时帧率");
        fps.setText(running ? session.fps() : "—");
        FpsSeries data = running ? session.live : idle;
        avg.setText(data.size() == 0 ? "最近 30 秒" : "均值  " + Ui.decimal(data.average()));
        chart.show(data, running ? "等待应用绘制新帧" : ready ? "开始监测后显示实时曲线" : "激活后即可监测应用帧率");
        start.setText(running ? "停止监测" : ready ? "开始监测" : "激活帧率计");
        record.setText(recording ? "保存录制" : "开始录制");
        record.setTextColor(recording ? 0xffffa7af : Ui.WHITE);
        record.setEnabled(ready);
        record.setAlpha(ready ? 1f : .45f);
        mode.setText(follow ? "跟随前台" : running && session.waiting ? "等待目标应用" : "固定应用");
        dockStatus.setText(
                !prefs.getBoolean("enable_float_window", true)
                        ? "已关闭"
                        : !Settings.canDrawOverlays(this)
                                ? "需要授权"
                                : prefs.getBoolean("snap_edge", true) ? "自动贴边" : "自由拖动");
    }

    private void chooseMode() {
        FPSWatchService s = FPSWatchService.active;
        boolean follow = s != null ? s.following : prefs.getBoolean("is_keep", true);
        new AlertDialog.Builder(this)
                .setTitle("监测目标")
                .setSingleChoiceItems(
                        new String[] {"跟随前台应用", "固定目标应用"},
                        follow ? 0 : 1,
                        (dialog, which) -> {
                            prefs.edit().putBoolean("is_keep", which == 0).apply();
                            if (FPSWatchService.active != null
                                    && FPSWatchService.active.following != (which == 0))
                                FPSWatchService.active.toggleMode();
                            dialog.dismiss();
                            render();
                            if (which == 1) toast("开始监测后打开目标应用，或在应用内从快捷设置启动");
                        })
                .show();
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void launch(boolean withRecord) {
        if (!FPSWatchService.activated()) {
            activate();
            return;
        }
        boolean notification = prefs.getBoolean("enable_notification", true);
        if (notification
                && !getSystemService(NotificationManager.class).areNotificationsEnabled()) {
            if (Build.VERSION.SDK_INT >= 33 && !waitingForPermission) {
                pendingRecord = withRecord;
                waitingForPermission = true;
                requestPermissions(
                        new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, 1);
            } else
                startActivity(
                        new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            return;
        }
        if (!notification && !Settings.canDrawOverlays(this)) {
            settings();
            toast("请先允许悬浮窗");
            return;
        }
        Intent i = new Intent(this, FPSWatchService.class);
        if (withRecord) i.setAction(FPSWatchService.START_RECORD_ACTION);
        if (notification) startForegroundService(i);
        else startService(i);
        if (!prefs.getBoolean("is_keep", true)) toast("打开要固定监测的应用");
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == 1 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            waitingForPermission = false;
            launch(pendingRecord);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        Shizuku.addBinderReceivedListener(shizukuReady);
        Shizuku.addBinderDeadListener(shizukuStopped);
        FPSWatchService.observers.add(observer);
        Records.observers.add(refreshHistory);
        recent();
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    protected void onStop() {
        Shizuku.removeBinderReceivedListener(shizukuReady);
        Shizuku.removeBinderDeadListener(shizukuStopped);
        FPSWatchService.observers.remove(observer);
        Records.observers.remove(refreshHistory);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (listening) Shizuku.removeRequestPermissionResultListener(permission);
        unregisterReceiver(activated);
        super.onDestroy();
    }

    // The installed APK already contains the watcher dex; no writable dex copy is needed.
    private String command() {
        return "CLASSPATH='"
                + getPackageResourcePath()
                + "' nohup app_process / "
                + Watch.class.getName()
                + " >/dev/null 2>&1 </dev/null &";
    }

    private void activate() {
        new AlertDialog.Builder(this)
                .setTitle("激活帧率计")
                .setMessage("Shizuku 授权后仅在监测时启动采样服务，停止监测即释放。使用 ADB 时，请在电脑上执行复制的命令。")
                .setNeutralButton(
                        "复制 ADB 命令",
                        (d, w) -> {
                            getSystemService(ClipboardManager.class)
                                    .setPrimaryClip(
                                            ClipData.newPlainText(
                                                    "ADB", "adb shell \"" + command() + "\""));
                            toast("已复制 ADB 命令");
                        })
                .setNegativeButton("Root", (d, w) -> launchRoot())
                .setPositiveButton(
                        "Shizuku",
                        (d, w) -> {
                            try {
                                if (!listening) {
                                    Shizuku.addRequestPermissionResultListener(permission);
                                    listening = true;
                                }
                                if (Shizuku.checkSelfPermission()
                                        == PackageManager.PERMISSION_GRANTED) render();
                                else Shizuku.requestPermission(0);
                            } catch (RuntimeException e) {
                                toast(getString(R.string.shizuku_not_run));
                            }
                        })
                .show();
    }

    private void launchRoot() {
        try {
            java.lang.Process p = Runtime.getRuntime().exec("su");
            try (DataOutputStream out = new DataOutputStream(p.getOutputStream())) {
                out.writeBytes(command() + "\n");
            }
        } catch (IOException | RuntimeException e) {
            toast(getString(R.string.active_failed));
        }
    }
}
