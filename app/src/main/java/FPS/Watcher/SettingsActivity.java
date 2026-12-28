package FPS.Watcher;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.*;

public class SettingsActivity extends Activity {
    private SharedPreferences prefs;
    private Ui ui;
    private TextView preview, permission;
    private Switch floating, notification;
    private boolean syncing;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("s", 0);
        ui = new Ui(this);
        LinearLayout page = ui.screen(this, true, 1000);
        LinearLayout header = ui.header(this, page, "监测设置");
        header.addView(
                ui.icon(R.drawable.info_ring, ui.ink, "帮助", v -> help()), ui.dp(44), ui.dp(44));
        LinearLayout[] columns = ui.columns(page, 1f);
        LinearLayout display = ui.card(ui.surface);
        ui.pad(display, 16, 6);
        floating = toggle(display, "显示帧率悬浮窗", "enable_float_window", true);
        permission = ui.button("允许在其他应用上层显示", ui.accent, ui.tint, v -> requestOverlay());
        ui.add(display, permission, 44, 0);
        toggle(display, "拖动后自动贴边", "snap_edge", true);
        notification = toggle(display, "在通知栏显示帧率", "enable_notification", true);
        toggle(display, "切换应用时提示名称与图标", "notify_fore_change", false);
        ui.add(columns[0], display, WRAP_CONTENT, 20);
        if (ui.wide) {
            TextView tip =
                    ui.text("轻点悬浮窗展开曲线，拖动数字或面板标题移位。关闭自动贴边后，可将悬浮窗放在屏幕任意位置。", 14, ui.muted, false);
            tip.setLineSpacing(ui.dp(4), 1);
            ui.pad(tip, 8, 2);
            ui.add(columns[0], tip, WRAP_CONTENT, 18);
        }
        page = columns[1];
        LinearLayout title = ui.box(true);
        ui.flex(title, ui.text("悬浮窗外观", 18, ui.ink, true), WRAP_CONTENT, 0);
        title.addView(
                ui.button(
                        "恢复默认",
                        ui.accent,
                        0,
                        v -> {
                            prefs.edit()
                                    .remove("size")
                                    .remove("tran")
                                    .remove("text_size")
                                    .remove("corner")
                                    .remove("aspect_change")
                                    .apply();
                            recreate();
                        }));
        ui.add(page, title, WRAP_CONTENT, 12);
        LinearLayout style = ui.card(ui.surface);
        FrameLayout sample = new FrameLayout(this);
        sample.setBackground(ui.bg(ui.faint, 16));
        preview = ui.text("60", 17, Ui.MINT, true);
        preview.setGravity(Gravity.CENTER);
        sample.addView(preview);
        ui.add(style, sample, ui.wide ? 100 : 112, 0);
        toggle(style, "使用 3 : 2 宽高比", "aspect_change", true);
        slider(style, "宽度", "size", 32, 100, 50, " dp");
        slider(style, "字号", "text_size", 10, 28, 17, " sp");
        slider(style, "不透明度", "tran", 25, 100, 94, "%");
        slider(style, "圆角", "corner", 0, 32, 12, " dp");
        ui.add(page, style, WRAP_CONTENT, 4);
        preview();
    }

    private void requestOverlay() {
        startActivity(
                new Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
    }

    private Switch toggle(LinearLayout card, String name, String key, boolean def) {
        Switch control = new Switch(this);
        control.setText(name);
        control.setTextColor(ui.ink);
        control.setTextSize(15);
        control.setSwitchPadding(ui.dp(12));
        control.setChecked(prefs.getBoolean(key, def));
        control.setOnCheckedChangeListener(
                (btn, on) -> {
                    if (syncing) return;
                    if (!on
                            && ((btn == floating && !notification.isChecked())
                                    || (btn == notification
                                            && (!floating.isChecked()
                                                    || !Settings.canDrawOverlays(this))))) {
                        syncing = true;
                        btn.setChecked(true);
                        syncing = false;
                        Toast.makeText(this, "至少保留一个可用的显示方式", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    prefs.edit().putBoolean(key, on).apply();
                    if (btn == floating && on && !Settings.canDrawOverlays(this)) requestOverlay();
                    if (btn == notification
                            && on
                            && !getSystemService(NotificationManager.class)
                                    .areNotificationsEnabled())
                        startActivity(
                                new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                    preview();
                });
        ui.add(card, control, 54, 0);
        return control;
    }

    private void slider(
            LinearLayout card, String title, String key, int min, int max, int def, String unit) {
        LinearLayout row = ui.box(true);
        ui.flex(row, ui.text(title, 14, ui.ink, true), WRAP_CONTENT, 0);
        SeekBar seek = new SeekBar(this);
        seek.setMin(min);
        seek.setMax(max);
        seek.setProgress(prefs.getInt(key, def));
        TextView value = ui.text(seek.getProgress() + unit, 14, ui.accent, true);
        row.addView(value);
        seek.setContentDescription(title);
        seek.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar s, int i, boolean user) {
                        if (!user) return;
                        prefs.edit().putInt(key, i).apply();
                        value.setText(i + unit);
                        preview();
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar s) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar s) {}
                });
        ui.add(card, row, WRAP_CONTENT, 8);
        ui.add(card, seek, 42, 0);
    }

    private void preview() {
        permission.setVisibility(
                floating.isChecked() && !Settings.canDrawOverlays(this)
                        ? android.view.View.VISIBLE
                        : android.view.View.GONE);
        int width = ui.dp(Math.max(32, prefs.getInt("size", 50)));
        preview.setLayoutParams(
                new FrameLayout.LayoutParams(
                        width,
                        prefs.getBoolean("aspect_change", true) ? width * 2 / 3 : width,
                        Gravity.CENTER));
        preview.setBackground(ui.bg(Ui.PANEL, prefs.getInt("corner", 12)));
        preview.setAlpha(Math.max(.25f, prefs.getInt("tran", 94) * .01f));
        preview.setAutoSizeTextTypeUniformWithConfiguration(
                9,
                Math.max(10, prefs.getInt("text_size", 17)),
                1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
    }

    @Override
    protected void onResume() {
        super.onResume();
        preview();
        if (FPSWatchService.active != null) FPSWatchService.active.configureOutputs();
    }

    private void help() {
        new AlertDialog.Builder(this)
                .setTitle("使用帮助")
                .setMessage(
                        "轻点悬浮窗查看实时曲线，拖动数字或面板标题可移动位置。点外部即可收起。\n\n"
                            + "在目标应用内点「锁定应用」，切到后台也能继续监测。退出目标任务时自动停止。\n\n"
                            + "点「开始录制」单独录制，点「保存录制」后仍可继续监测。停止监测也会保存录制。\n\n"
                            + "静止画面可能没有新的系统帧率回调。橙色虚线表示采样均值。")
                .setPositiveButton("知道了", null)
                .show();
    }
}
