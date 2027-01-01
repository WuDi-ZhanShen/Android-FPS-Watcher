package FPS.Watcher;

import static FPS.Watcher.MyProvider.EXTRA_BINDER;
import static FPS.Watcher.MyProvider.METHOD_SEND_BINDER;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.app.ContentProviderHolder;
import android.app.IActivityManager;
import android.app.IActivityTaskManager;
import android.app.ITaskStackListener;
import android.app.TaskInfo;
import android.app.TaskStackListener;
import android.content.AttributionSource;
import android.content.ComponentName;
import android.content.Context;
import android.content.IContentProvider;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.system.Os;
import android.view.IWindowManager;
import android.window.ITaskFpsCallback;

import com.android.internal.statusbar.IStatusBarService;

import java.util.List;


public class Watch_A13 {
    public static final String SEND_BINDER_ACTION = "intent.FPSWatch.SendBinder";
    public static final String FPS_WATCHER = "FPS.Watcher";
    public static final String providerAuth = "FPS.Watcher.provider";
    private static Handler handler;
    private static final Runnable REFRESH = Watch_A13::refreshTarget;
    private static final int MAX_RETRIES = 3;
    private static int retriesLeft;
    private static int currentWatchingTaskId = -1;
    private static String currentWatchingPackageName;
    private static boolean followForeground;
    private static IFpsCallback client;
    private static ITaskFpsCallback fpsListener;
    public static IActivityTaskManager iActivityTaskManager = null;
    static public IActivityManager iActivityManager = null;
    static public IWindowManager iWindowManager = null;
    static public IStatusBarService iStatusBarManager = null;
    private static final IMyAidlInterface.Stub iMyAidlInterface = new IMyAidlInterface.Stub() {

        @Override
        public String registerFpsWatch(IFpsCallback taskFpsCallback, boolean keep) {
            return startWatching(taskFpsCallback, keep);
        }

        @Override
        public void unregisterFpsWatch(IFpsCallback taskFpsCallback) {
            stopWatching();
        }

        @Override
        public void collapseNotificationPanels() {
            try {
                iStatusBarManager.collapsePanels();
            } catch (Throwable e) {
                e.printStackTrace();
            }
        }

        @Override
        public void exit() {
            exitFPSWatch();
        }
    };

    // Binder calls can race with task events. Guard registration state with the class
    // lock and deliver notifications on the main looper, outside that lock.
    private static synchronized String startWatching(IFpsCallback callback, boolean follow) {
        stopWatching();
        client = callback;
        followForeground = follow;
        if (!updateTarget()) scheduleRefresh();
        return currentWatchingPackageName;
    }

    private static synchronized void stopWatching() {
        handler.removeCallbacks(REFRESH);
        client = null;
        unregisterFpsCallback();
    }

    private static TaskInfo foregroundTask() throws RemoteException {
        // A focused root may be a container (home, split screen). FPS belongs
        // to the foreground leaf task, not necessarily to the root task ID.
        try {
            List<ActivityManager.RunningTaskInfo> tasks = ActivityTaskManager.getInstance().getTasks(1);
            if (!tasks.isEmpty() && tasks.get(0).topActivity != null) return tasks.get(0);
        } catch (LinkageError | RuntimeException unavailable) {
            // Some framework builds only expose the original root-task query.
        }
        return iActivityTaskManager.getFocusedRootTaskInfo();
    }

    private static boolean updateTarget() {
        try {
            TaskInfo info = foregroundTask();
            if (info == null || info.topActivity == null || info.taskId < 0) return false;
            if (info.taskId != currentWatchingTaskId) {
                unregisterFpsCallback();
                ITaskFpsCallback listener = new ITaskFpsCallback.Stub() {
                    @Override
                    public void onFpsReported(float fps) {
                        handler.post(() -> reportFps(this, fps));
                    }
                };
                iWindowManager.registerTaskFpsCallback(info.taskId, listener);
                fpsListener = listener;
                currentWatchingTaskId = info.taskId;
            }
            currentWatchingPackageName = info.topActivity.getPackageName();
            return true;
        } catch (RemoteException | RuntimeException e) {
            e.printStackTrace();
            return false;
        }
    }

    private static void reportFps(ITaskFpsCallback source, float fps) {
        IFpsCallback callback;
        synchronized (Watch_A13.class) {
            if (source != fpsListener || client == null) return; // Late sample from the previous task.
            callback = client;
        }
        try {
            callback.onFpsReported(fps);
        } catch (RemoteException e) {
            disconnect(callback);
        } catch (RuntimeException e) {
            e.printStackTrace();
        }
    }

    private static synchronized void disconnect(IFpsCallback callback) {
        if (callback == client) stopWatching();
    }

    private static synchronized void scheduleRefresh() {
        if (client == null || (!followForeground && fpsListener != null)) return;
        // Focus, stack and move events often arrive in a burst, before getTasks settles.
        retriesLeft = MAX_RETRIES;
        if (!handler.hasCallbacks(REFRESH)) handler.postDelayed(REFRESH, 80);
    }

    private static void refreshTarget() {
        IFpsCallback callback;
        String packageName;
        synchronized (Watch_A13.class) {
            if (client == null || (!followForeground && fpsListener != null)) return;
            if (!client.asBinder().isBinderAlive()) {
                stopWatching();
                return;
            }
            String previous = currentWatchingPackageName;
            if (!updateTarget()) {
                // No top activity during a transition: retry briefly, not forever when idle.
                if (retriesLeft > 0) {
                    retriesLeft--;
                    handler.postDelayed(REFRESH, 250);
                }
                return;
            }
            packageName = currentWatchingPackageName;
            if (packageName.equals(previous)) return;
            callback = client;
        }
        try {
            callback.onTargetTaskChanged(packageName);
        } catch (RemoteException e) {
            disconnect(callback);
        } catch (RuntimeException e) {
            e.printStackTrace();
        }
    }

    private static void taskRemoved(int taskId) {
        IFpsCallback callback;
        synchronized (Watch_A13.class) {
            if (client == null || taskId != currentWatchingTaskId) return;
            if (followForeground) {
                unregisterFpsCallback();
                scheduleRefresh();
                return;
            }
            callback = client;
            stopWatching();
        }
        try {
            callback.onTargetTaskRemoved();
        } catch (RemoteException | RuntimeException e) {
            e.printStackTrace();
        }
    }

    public static ITaskStackListener taskStackListener = new TaskStackListener() {
        @Override
        public void onTaskRemovalStarted(ActivityManager.RunningTaskInfo taskInfo) {
            handler.post(() -> taskRemoved(taskInfo.taskId));
        }

        @Override
        public void onTaskRemoved(int taskId) {
            handler.post(() -> taskRemoved(taskId));
        }

        @Override
        public void onTaskFocusChanged(int taskId, boolean focused) {
            if (focused) scheduleRefresh();
        }

        @Override
        public void onTaskStackChanged() {
            scheduleRefresh();
        }

        @Override
        public void onTaskMovedToFront(ActivityManager.RunningTaskInfo taskInfo) {
            synchronized (Watch_A13.class) {
                if (client != null && client.asBinder().isBinderAlive()) {
                    scheduleRefresh();
                    return;
                }
                if (client != null) stopWatching();
            }
            ComponentName top = taskInfo.topActivity;
            if (top != null && FPS_WATCHER.equals(top.getPackageName())) {
                sendBinderToAppByContentProvider();
            }
        }
    };

    public static void main(String[] arguments) {


        if (Looper.getMainLooper() == null) {
            Looper.prepareMainLooper();
        }

        iActivityManager = IActivityManager.Stub.asInterface(ServiceManager.getService(Context.ACTIVITY_SERVICE));
        try {
            openMonitor();
        } catch (RemoteException e) {
            throw new IllegalStateException("Cannot listen for foreground tasks", e);
        }
        sendBinderToAppByContentProvider();
        Runtime.getRuntime().addShutdownHook(new Thread(Watch_A13::exitFPSWatch));
        Looper.loop();
        exitFPSWatch();
    }

    // The Shizuku process already has a looper and a direct Binder connection to the UI.
    static IMyAidlInterface openMonitor() throws RemoteException {
        handler = new Handler(Looper.getMainLooper());
        iActivityTaskManager = IActivityTaskManager.Stub.asInterface(ServiceManager.getService("activity_task"));
        iWindowManager = IWindowManager.Stub.asInterface(ServiceManager.getService(Context.WINDOW_SERVICE));
        iStatusBarManager = IStatusBarService.Stub.asInterface(ServiceManager.getService(Context.STATUS_BAR_SERVICE));
        iActivityTaskManager.registerTaskStackListener(taskStackListener);
        return iMyAidlInterface;
    }

    private static void exitFPSWatch() {
        stopWatching();
        try {
            iActivityTaskManager.unregisterTaskStackListener(taskStackListener);
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }


    private static void sendBinderToAppByContentProvider() {
        if (iActivityManager == null) return; // Only the standalone ADB/Root daemon reconnects this way.

        IBinder token = new Binder();

        try {
//            ContentProviderHolder holder = iActivityManager.getContentProviderExternal(providerAuth, Os.getuid(), token, providerAuth);
            ContentProviderHolder holder = iActivityManager.getContentProviderExternal(providerAuth, 0, null, providerAuth);


            // 反射调用
//            ContentProviderHolder holder = (ContentProviderHolder) iActivityManager.getClass().getMethod(
//                    "getContentProviderExternal",
//                    String.class, int.class, IBinder.class, String.class).invoke(
//                    iActivityManager,
//                    providerName,   // 第1个参数 String
//                    Os.getuid(),    // 第2个参数 int
//                    token,          // 第3个参数 IBinder
//                    providerName    // 第4个参数 String
//            );


            if (holder == null) {
                return;
            }
            IContentProvider provider = holder.provider;
            if (provider == null) {
                return;
            }
            if (!provider.asBinder().pingBinder()) {
                return;
            }

            Bundle extra = new Bundle();
            extra.putParcelable(EXTRA_BINDER, new BinderContainer(iMyAidlInterface));
            Bundle reply = holder.provider.call((new AttributionSource.Builder(Os.getuid())).setAttributionTag(null).setPackageName(FPS_WATCHER).build(), providerAuth, METHOD_SEND_BINDER, null, extra);

            iActivityManager.removeContentProviderExternalAsUser(providerAuth, token, Os.getuid());

        } catch (Throwable e) {
            e.printStackTrace();
        }
    }
//    private static void sendBinderToAppByStickyBroadcast() {
//
//        try {
//
//            //把binder填到一个可以用Intent来传递的容器中
//            BinderContainer binderContainer = new BinderContainer(iMyAidlInterface);
//            // 创建 Intent 对象，并将binder作为附加参数
//            intent = new Intent(SEND_BINDER_ACTION);
//            intent.putExtra("binder", binderContainer);
//
//            // 调用 broadcastIntent 方法，发送粘性广播
//            iActivityManager.broadcastIntent(null, intent, null, null, -1, null, null, null, 0, null, false, true, -1);
//
//
//            // 安卓15无法立即收到粘性广播，因而补发一条普通广播

    ////            ActivityThread activityThread = new ActivityThread();
//            Constructor<?> activityThreadConstructor = ActivityThread.class.getDeclaredConstructor();
//            activityThreadConstructor.setAccessible(true);
//            ActivityThread activityThread = (ActivityThread) activityThreadConstructor.newInstance();
//
//
//            // ActivityThread.sCurrentActivityThread = activityThread;
//            Field sCurrentActivityThreadField = ActivityThread.class.getDeclaredField("sCurrentActivityThread");
//            sCurrentActivityThreadField.setAccessible(true);
//            sCurrentActivityThreadField.set(null, activityThread);
//
//            // activityThread.mSystemThread = true;
//            Field mSystemThreadField = ActivityThread.class.getDeclaredField("mSystemThread");
//            mSystemThreadField.setAccessible(true);
//            mSystemThreadField.setBoolean(activityThread, true);
//
//            activityThread.getSystemContext().sendBroadcast(intent);
//
//        } catch (Throwable e) {
//            e.printStackTrace();
//        }
//    }
//    private static void removeStickyBroadcast() {
//        if (intent == null || iActivityManager == null) return;
//
//        try {
//            iActivityManager.unbroadcastIntent(null, intent, -1);
//            intent = null;
//            iActivityManager = null;
//        } catch (Throwable e) {
//            e.printStackTrace();
//        }
//    }
    private static void unregisterFpsCallback() {
        ITaskFpsCallback listener = fpsListener;
        fpsListener = null;
        currentWatchingTaskId = -1;
        currentWatchingPackageName = null;
        if (listener == null) return;
        try {
            iWindowManager.unregisterTaskFpsCallback(listener);
        } catch (RemoteException | RuntimeException e) {
            e.printStackTrace();
        }
    }
}
