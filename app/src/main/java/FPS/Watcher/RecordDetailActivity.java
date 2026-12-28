package FPS.Watcher;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.View;
import android.widget.*;

import java.io.*;

public class RecordDetailActivity extends Activity {
    private File file;
    private Ui ui;
    private LinearLayout page, header;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        page = ui.screen(this, true, 980);
        header = ui.header(this, page, "录制详情");
        file = (File) getIntent().getSerializableExtra("csvFile");
        if (file == null || !file.isFile() || !file.getName().endsWith(".csv")) {
            error();
            return;
        }
        TextView loading = ui.text("读取采样数据…", 15, ui.muted, false);
        ui.add(page, loading, WRAP_CONTENT, 24);
        FPSWatchService.IO.execute(
                () -> {
                    try {
                        FpsSeries data = FpsSeries.read(file);
                        Records.Entry entry = new Records.Entry(this, file);
                        runOnUiThread(
                                () -> {
                                    if (isDestroyed() || isFinishing()) return;
                                    page.removeView(loading);
                                    if (data.size() == 0) error();
                                    else display(data, entry);
                                });
                    } catch (IOException e) {
                        runOnUiThread(this::error);
                    }
                });
    }

    private void error() {
        Toast.makeText(this, R.string.cant_resolve_csv, Toast.LENGTH_SHORT).show();
        finish();
    }

    private void display(FpsSeries data, Records.Entry entry) {
        LinearLayout panel = ui.card(Ui.PANEL);
        ui.add(panel, ui.text(entry.name, 22, Ui.WHITE, true), WRAP_CONTENT, 0);
        ui.add(panel, ui.text(entry.date, 13, Ui.SOFT, false), WRAP_CONTENT, 5);
        ui.stats(panel, data);
        LineChartView chart = new LineChartView(this, true);
        chart.show(data, "");
        ui.add(
                panel,
                chart,
                getResources().getConfiguration().screenWidthDp >= 840 ? 244 : 230,
                20);
        LinearLayout summary = ui.box(true);
        ui.flex(summary, ui.text("帧率  /  FPS", 12, Ui.MINT, true), WRAP_CONTENT, 0);
        summary.addView(ui.text("┄  平均值", 12, 0xffffbe70, false));
        ui.add(panel, summary, WRAP_CONTENT, 16);
        ui.add(page, panel, WRAP_CONTENT, 20);
        ui.add(
                ui.wide ? panel : page,
                ui.text(
                        "采样时长  "
                                + FpsSeries.time(data.last().ms, true)
                                + "     ·     "
                                + data.size()
                                + " 个采样点",
                        14,
                        ui.wide ? Ui.SOFT : ui.muted,
                        false),
                WRAP_CONTENT,
                ui.wide ? 8 : 18);
        LinearLayout actions = ui.box(true);
        ui.flex(actions, ui.button("保存图片", Ui.WHITE, Ui.BLUE, v -> image(panel)), 50, 0);
        ui.flex(
                actions,
                ui.button(
                        "导出 CSV",
                        ui.accent,
                        ui.tint,
                        v -> {
                            Intent intent =
                                    new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                            .addCategory(Intent.CATEGORY_OPENABLE)
                                            .setType("text/csv")
                                            .putExtra(Intent.EXTRA_TITLE, file.getName());
                            startActivityForResult(intent, 66);
                        }),
                50,
                12);
        if (ui.wide) {
            header.addView(actions, ui.dp(288), WRAP_CONTENT);
        } else ui.add(page, actions, WRAP_CONTENT, 20);
    }

    private void message(int message) {
        runOnUiThread(
                () -> Toast.makeText(getApplicationContext(), message, Toast.LENGTH_SHORT).show());
    }

    private void image(View panel) {
        Bitmap bitmap =
                Bitmap.createBitmap(panel.getWidth(), panel.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        c.drawColor(Ui.PANEL);
        panel.draw(c);
        FPSWatchService.IO.execute(
                () -> {
                    ContentResolver resolver = getContentResolver();
                    Uri uri = null;
                    try {
                        ContentValues values = new ContentValues();
                        values.put(
                                MediaStore.Images.Media.DISPLAY_NAME,
                                "FPS-" + System.currentTimeMillis() + ".png");
                        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                        values.put(
                                MediaStore.Images.Media.RELATIVE_PATH,
                                Environment.DIRECTORY_PICTURES + "/FPSRecord");
                        values.put(MediaStore.Images.Media.IS_PENDING, 1);
                        uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                        if (uri == null) throw new IOException();
                        try (OutputStream out = resolver.openOutputStream(uri)) {
                            if (out == null
                                    || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
                                throw new IOException();
                        }
                        values.clear();
                        values.put(MediaStore.Images.Media.IS_PENDING, 0);
                        resolver.update(uri, values, null, null);
                        message(R.string.save_success);
                    } catch (IOException | SecurityException e) {
                        if (uri != null) resolver.delete(uri, null, null);
                        message(R.string.export_toast2);
                    } finally {
                        bitmap.recycle();
                    }
                });
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 66 || result != RESULT_OK || data == null || data.getData() == null) return;
        FPSWatchService.IO.execute(
                () -> {
                    try (InputStream in = new FileInputStream(file);
                            OutputStream out =
                                    getContentResolver().openOutputStream(data.getData())) {
                        if (out == null) throw new IOException();
                        byte[] buf = new byte[8192];
                        int len;
                        while ((len = in.read(buf)) != -1) out.write(buf, 0, len);
                        message(R.string.export_toast1);
                    } catch (IOException | SecurityException e) {
                        message(R.string.export_toast2);
                    }
                });
    }
}
