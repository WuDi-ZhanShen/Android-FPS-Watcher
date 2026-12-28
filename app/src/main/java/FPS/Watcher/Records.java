package FPS.Watcher;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.widget.*;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Consumer;

final class Records {
    static final String MULTIPLE = "multiple-apps";
    static final Set<Runnable> observers = new HashSet<>();

    static void updated() {
        for (Runnable r : new ArrayList<>(observers)) r.run();
    }

    static String label(Context context, String pkg) {
        if (MULTIPLE.equals(pkg)) return "多个应用";
        PackageManager pm = context.getPackageManager();
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    static final class Entry {
        final File file;
        final String name, date, pkg;

        Entry(Context context, File file) {
            this.file = file;
            String base = file.getName().substring(0, file.getName().length() - 4);
            pkg = base.substring(base.indexOf('_') + 1);
            name = label(context, pkg);
            date =
                    new SimpleDateFormat("yyyy/MM/dd  HH:mm:ss", Locale.ROOT)
                            .format(new Date(file.lastModified()));
        }
    }

    static void list(Context c, boolean alphabetical, int limit, Consumer<List<Entry>> callback) {
        Context app = c.getApplicationContext();
        FPSWatchService.IO.execute(
                () -> {
                    File[] files =
                            FPSWatchService.getFPSRecordFolder(app)
                                    .listFiles(f -> f.isFile() && f.getName().endsWith(".csv"));
                    List<Entry> result = new ArrayList<>();
                    if (files != null) {
                        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
                        for (File file : files) {
                            result.add(new Entry(app, file));
                            if (result.size() == limit) break;
                        }
                        if (alphabetical) result.sort(Comparator.comparing(e -> e.name));
                    }
                    new Handler(Looper.getMainLooper()).post(() -> callback.accept(result));
                });
    }

    static LinearLayout row(Activity a, Ui ui, Entry entry) {
        LinearLayout row = ui.box(true);
        ui.action(
                row,
                ui.surface,
                18,
                v ->
                        a.startActivity(
                                new Intent(a, RecordDetailActivity.class)
                                        .putExtra("csvFile", entry.file)));
        ui.pad(row, 14, 14);
        ImageView icon = ui.icon(R.drawable.chart_small, ui.accent, "", null);
        icon.setBackground(ui.bg(ui.tint, 13));
        try {
            Drawable app = a.getPackageManager().getApplicationIcon(entry.pkg);
            icon.clearColorFilter();
            icon.setImageDrawable(app);
            ui.pad(icon, 4, 4);
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        row.addView(icon, ui.dp(44), ui.dp(44));
        LinearLayout col = ui.box(false);
        TextView label = ui.text(entry.name, 16, ui.ink, true);
        label.setSingleLine();
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(label);
        ui.add(col, ui.text(entry.date, 13, ui.muted, false), WRAP_CONTENT, 5);
        ui.flex(row, col, WRAP_CONTENT, 12);
        row.addView(ui.icon(R.drawable.chevron, ui.muted, "查看详情", null), ui.dp(40), ui.dp(40));
        return row;
    }
}
