package FPS.Watcher;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.graphics.drawable.Icon;
import android.os.*;
import android.provider.Settings;
import android.view.WindowManager;
import android.widget.Toast;

import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/** All mutable session state belongs to the main looper, including Binder deliveries. */
public class FPSWatchService extends Service {
    public static final String EXIT_ACTION = "intent.FPSWatch.Exit";
    public static final String START_RECORD_ACTION = "intent.FPSWatch.StartRecord";
    static final String TOGGLE_RECORD = "FPS.Watcher.toggleRecord";
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    static FPSWatchService active;
    static final Set<Runnable> observers = new HashSet<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private FloatingMonitor overlay;
    private NotificationManager notifications;
    private Notification.Builder notification;
    private final Bitmap badge = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
    private final Canvas canvas = new Canvas(badge);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private long started, recordStart;
    private String recordTarget;
    private FpsSeries record;
    private IBinder remote;
    private ShizukuSession shizuku;
    private final Runnable connectionTimeout = this::connectionFailed;
    private boolean closing;
    private int writes;
    String target, label = "等待前台应用";
    FpsSeries live = new FpsSeries();
    // Keep the readout across target changes, never the previous app's chart samples.
    private String lastFps = "—";
    boolean following, waiting;
    private String launcher;

    static boolean activated() {
        return standaloneBinder() != null || ShizukuSession.authorized();
    }

    private static IBinder standaloneBinder() {
        IBinder binder = MyProvider.binder;
        return binder != null && binder.pingBinder() ? binder : null;
    }

    boolean recording() {
        return record != null;
    }

    String fps() {
        return lastFps;
    }

    private static void notifyUi() {
        for (Runnable listener : new ArrayList<>(observers)) listener.run();
    }

    private void render() {
        if (overlay != null) overlay.render();
        if (notification != null) notifications.notify(1, buildNotification());
        notifyUi();
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private final IBinder.DeathRecipient died = () -> main.post(this::connectionFailed);

    private void connectionFailed() {
        if (closing || active != this) return;
        toast(shizuku == null ? "监测连接不可用，请重新激活" : "采样服务不可用，请检查 Shizuku 运行状态和授权");
        stopSession();
    }

    private final IFpsCallback callback =
            new IFpsCallback.Stub() {
                @Override
                public void onFpsReported(float value) {
                    long now = SystemClock.elapsedRealtime();
                    main.post(
                            () -> {
                                if (active != FPSWatchService.this
                                        || now < started
                                        || !Float.isFinite(value)
                                        || value < 0) return;
                                if (waiting) return;
                                live.addLive(now - started, value);
                                lastFps = String.valueOf(Math.round(live.last().fps));
                                if (recording() && now >= recordStart)
                                    record.add(now - recordStart, value);
                                render();
                            });
                }

                @Override
                public void onTargetTaskChanged(String name) {
                    main.post(
                            () -> {
                                if (active == FPSWatchService.this) setTarget(name);
                            });
                }

                @Override
                public void onTargetTaskRemoved() {
                    main.post(
                            () -> {
                                if (active == FPSWatchService.this) stopSession();
                            });
                }
            };

    private void setTarget(String name) {
        if (name == null) return;
        if (!following && (name.equals(getPackageName()) || name.equals(launcher))) {
            // Launching a fixed watch from the dashboard must not pin the dashboard itself.
            if (!waiting) {
                waiting = true;
                target = null;
                label = "请打开目标应用";
                live = new FpsSeries();
                main.post(this::registerTarget);
                render();
            }
            return;
        }
        if (waiting) {
            waiting = false;
            main.post(this::registerTarget);
        }
        if (name.equals(target)) return;
        // A recording may have started before the asynchronous Shizuku bind completed.
        if (target == null && recording() && record.size() == 0) {
            recordStart = SystemClock.elapsedRealtime();
            recordTarget = name;
        }
        target = name;
        label = Records.label(this, name);
        live = new FpsSeries();
        if (recording() && !name.equals(recordTarget)) recordTarget = Records.MULTIPLE;
        if (prefs.getBoolean("notify_fore_change", false)) {
            toast("正在监测：" + label);
            if (overlay != null) overlay.showIcon(name);
        }
        render();
    }

    private void attach(IBinder binder) {
        if (closing || remote != null) return;
        if (binder == null) {
            connectionFailed();
            return;
        }
        main.removeCallbacks(connectionTimeout);
        try {
            binder.linkToDeath(died, 0);
            remote = binder;
            label = "等待前台应用";
            registerTarget();
        } catch (RemoteException e) {
            connectionFailed();
        }
    }

    private void connect() {
        if (closing) return;
        IBinder standalone = standaloneBinder();
        if (standalone != null) {
            attach(standalone);
        } else if (ShizukuSession.authorized()) {
            label = "正在连接 Shizuku";
            shizuku = new ShizukuSession(this, this::attach, this::connectionFailed);
            main.postDelayed(connectionTimeout, 10000);
            try {
                shizuku.bind();
            } catch (RuntimeException e) {
                connectionFailed();
            }
        } else {
            // An ADB/Root watcher may still be delivering its binder via MyProvider.
            main.postDelayed(connectionTimeout, 2000);
        }
    }

    private void registerTarget() {
        // If a mode change occurs during binding, attach() will use the latest flags.
        if (closing || remote == null) return;
        IMyAidlInterface monitor = IMyAidlInterface.Stub.asInterface(remote);
        try {
            setTarget(monitor.registerFpsWatch(callback, following || waiting));
            try {
                monitor.collapseNotificationPanels();
            } catch (RemoteException | SecurityException ignored) {
                /* Monitoring is already connected. */
            }
        } catch (RemoteException | SecurityException e) {
            connectionFailed();
        }
    }

    void toggleMode() {
        following = !following;
        waiting = false;
        registerTarget();
        render();
    }

    private final BroadcastReceiver receiver =
            new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    if (closing) return;
                    if (EXIT_ACTION.equals(i.getAction())) stopSession();
                    else if (TOGGLE_RECORD.equals(i.getAction())) toggleRecord();
                    else if (START_RECORD_ACTION.equals(i.getAction()) && !recording())
                        toggleRecord();
                    else if (MyProvider.ACTION_BINDER_RECEIVED.equals(i.getAction())
                            && remote == null
                            && shizuku == null) attach(standaloneBinder());
                }
            };
    private final SharedPreferences.OnSharedPreferenceChangeListener changed =
            (p, key) -> {
                if (closing || key == null || key.startsWith("position_")) return;
                if (key.equals("enable_float_window") || key.equals("enable_notification"))
                    configureOutputs();
                else if (overlay != null) overlay.preferencesChanged();
            };

    @Override
    public void onCreate() {
        super.onCreate();
        active = this;
        started = SystemClock.elapsedRealtime();
        prefs = getSharedPreferences("s", MODE_PRIVATE);
        following = prefs.getBoolean("is_keep", true);
        ComponentName home =
                new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .resolveActivity(getPackageManager());
        launcher = home == null ? null : home.getPackageName();
        notifications = getSystemService(NotificationManager.class);
        IntentFilter filter = new IntentFilter(MyProvider.ACTION_BINDER_RECEIVED);
        filter.addAction(EXIT_ACTION);
        filter.addAction(START_RECORD_ACTION);
        filter.addAction(TOGGLE_RECORD);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(receiver, filter);
        prefs.registerOnSharedPreferenceChangeListener(changed);
        configureOutputs();
        connect();
        notifyUi();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        if (closing) return START_NOT_STICKY;
        if (intent != null && START_RECORD_ACTION.equals(intent.getAction()) && !recording())
            toggleRecord();
        return START_NOT_STICKY;
    }

    void configureOutputs() {
        boolean show =
                prefs.getBoolean("enable_float_window", true) && Settings.canDrawOverlays(this);
        if (show && overlay == null) {
            try {
                overlay = new FloatingMonitor(this, prefs);
            } catch (WindowManager.BadTokenException | SecurityException e) {
                toast("无法显示悬浮窗，请检查权限");
            }
        }
        if (!show && overlay != null) {
            overlay.dispose();
            overlay = null;
        }
        if (prefs.getBoolean("enable_notification", true) && notification == null) {
            notifications.createNotificationChannel(
                    new NotificationChannel(
                            "watch",
                            getString(R.string.noti_channel_name),
                            NotificationManager.IMPORTANCE_LOW));
            notification =
                    new Notification.Builder(this, "watch")
                            .setOnlyAlertOnce(true)
                            .setShowWhen(false)
                            .setOngoing(true)
                            .setColor(Ui.BLUE)
                            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                            .setContentIntent(
                                    PendingIntent.getActivity(
                                            this,
                                            0,
                                            new Intent(this, MainActivity.class),
                                            PendingIntent.FLAG_IMMUTABLE));
            if (Build.VERSION.SDK_INT >= 34)
                startForeground(
                        1, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(1, buildNotification());
        } else if (!prefs.getBoolean("enable_notification", true) && notification != null) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            notification = null;
        }
        if (notification == null && overlay == null) {
            toast("请先允许悬浮窗或开启帧率通知");
            stopSession();
        }
    }

    private Notification.Action action(String name, String id, int icon) {
        PendingIntent pi =
                PendingIntent.getBroadcast(
                        this,
                        0,
                        new Intent(id).setPackage(getPackageName()),
                        PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), name, pi)
                .build();
    }

    private Notification buildNotification() {
        String value = fps();
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
        paint.setTextSize(value.length() > 2 ? 34 : 50);
        paint.setColor(Color.WHITE);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(value, 32, 32 - (paint.ascent() + paint.descent()) / 2, paint);
        return notification
                .setSmallIcon(Icon.createWithBitmap(badge))
                .setContentTitle((recording() ? "正在录制: " : "正在监测: ") + label)
                .setContentText("当前帧率: " + value + " FPS   ·   " + (following ? "跟随前台" : "固定应用"))
                .setActions(
                        action(recording() ? "保存录制" : "开始录制", TOGGLE_RECORD, R.drawable.chart_line),
                        action("停止监测", EXIT_ACTION, R.drawable.exit))
                .build();
    }

    static File getFPSRecordFolder(Context context) {
        File base = context.getExternalFilesDir(null);
        return new File(base == null ? context.getFilesDir() : base, "FPSRecord");
    }

    void toggleRecord() {
        if (closing) return;
        if (recording()) save();
        else {
            record = new FpsSeries();
            recordStart = SystemClock.elapsedRealtime();
            recordTarget = target == null ? Records.MULTIPLE : target;
            toast("已开始录制帧率");
        }
        render();
    }

    private void save() {
        FpsSeries snapshot = record;
        record = null;
        if (snapshot.size() == 0) {
            toast("还没有采样数据，未生成文件");
            return;
        }
        File dir = getFPSRecordFolder(this);
        String stamp =
                new SimpleDateFormat("yyyy-MM-dd HH.mm.ss.SSS", Locale.ROOT).format(new Date());
        File dest = new File(dir, stamp + "_" + recordTarget + ".csv");
        writes++;
        IO.execute(
                () -> {
                    File tmp = new File(dir, dest.getName() + ".tmp");
                    try {
                        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("无法创建目录");
                        snapshot.write(tmp);
                        if (!tmp.renameTo(dest)) throw new IOException("无法写入文件");
                        main.post(
                                () -> {
                                    toast("录制已保存到历史记录");
                                    Records.updated();
                                });
                    } catch (IOException | SecurityException e) {
                        main.post(() -> toast("保存失败：" + e.getMessage()));
                    } finally {
                        main.post(
                                () -> {
                                    if (--writes == 0 && closing) stopSelf();
                                });
                    }
                });
    }

    void stopSession() {
        if (closing) return;
        closing = true;
        active = null;
        if (recording()) save();
        detach();
        notifyUi();
        if (writes == 0) stopSelf();
    }

    private void detach() {
        main.removeCallbacks(connectionTimeout);
        if (overlay != null) {
            overlay.dispose();
            overlay = null;
        }
        if (remote != null) {
            try {
                remote.unlinkToDeath(died, 0);
                IMyAidlInterface.Stub.asInterface(remote).unregisterFpsWatch(callback);
            } catch (RemoteException | NoSuchElementException ignored) {
            }
            remote = null;
        }
        if (shizuku != null) {
            shizuku.close();
            shizuku = null;
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        if (overlay != null) overlay.resized();
    }

    @Override
    public void onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(changed);
        unregisterReceiver(receiver);
        if (active == this) {
            active = null;
            closing = true;
            if (recording()) save();
            notifyUi();
        }
        detach();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
