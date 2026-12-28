package FPS.Watcher;

import android.app.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

import java.util.*;

public class ManageRecordActivity extends Activity {
    private final List<Records.Entry> items = new ArrayList<>();
    private final Runnable observer = this::load;
    private BaseAdapter adapter;
    private boolean alphabetical;
    private TextView sort, empty;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui ui = new Ui(this);
        LinearLayout page = ui.screen(this, false), header = ui.header(this, page, "历史记录");
        alphabetical = getSharedPreferences("s", 0).getBoolean("sort_type", false);
        sort =
                ui.button(
                        "",
                        ui.accent,
                        ui.tint,
                        v -> {
                            alphabetical = !alphabetical;
                            getSharedPreferences("s", 0)
                                    .edit()
                                    .putBoolean("sort_type", alphabetical)
                                    .apply();
                            load();
                        });
        header.addView(sort);
        empty = ui.text("正在读取记录…", 15, ui.muted, false);
        empty.setGravity(Gravity.CENTER);
        ui.add(page, empty, 120, 16);
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(ui.dp(10));
        list.setSelector(android.R.color.transparent);
        list.setEmptyView(empty);
        adapter =
                new BaseAdapter() {
                    @Override
                    public int getCount() {
                        return items.size();
                    }

                    @Override
                    public Records.Entry getItem(int i) {
                        return items.get(i);
                    }

                    @Override
                    public long getItemId(int i) {
                        return i;
                    }

                    @Override
                    public View getView(int i, View convert, ViewGroup parent) {
                        Records.Entry item = getItem(i);
                        View row = Records.row(ManageRecordActivity.this, ui, item);
                        row.setOnLongClickListener(
                                v -> {
                                    confirm(item);
                                    return true;
                                });
                        return row;
                    }
                };
        list.setAdapter(adapter);
        ui.add(page, list, ViewGroup.LayoutParams.MATCH_PARENT, 20);
    }

    private void confirm(Records.Entry entry) {
        new AlertDialog.Builder(this)
                .setTitle("删除这条录制？")
                .setMessage(entry.name + "\n" + entry.date)
                .setNegativeButton("取消", null)
                .setPositiveButton(
                        "删除",
                        (d, w) -> {
                            if (entry.file.delete()) Records.updated();
                            else Toast.makeText(this, "删除失败", Toast.LENGTH_SHORT).show();
                        })
                .show();
    }

    private void load() {
        sort.setText(alphabetical ? "按名称" : "最新优先");
        Records.list(
                this,
                alphabetical,
                0,
                rows -> {
                    if (isFinishing() || isDestroyed()) return;
                    items.clear();
                    items.addAll(rows);
                    adapter.notifyDataSetChanged();
                    empty.setText("尚无录制，返回首页即可开始录制");
                });
    }

    @Override
    protected void onStart() {
        super.onStart();
        Records.observers.add(observer);
        load();
    }

    @Override
    protected void onStop() {
        Records.observers.remove(observer);
        super.onStop();
    }
}
