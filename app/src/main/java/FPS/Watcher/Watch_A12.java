package FPS.Watcher;

import static FPS.Watcher.MyProvider.EXTRA_BINDER;
import static FPS.Watcher.MyProvider.METHOD_SEND_BINDER;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.app.ContentProviderHolder;
import android.app.IActivityManager;
import android.app.IActivityTaskManager;
import android.app.ITaskStackListener;
import android.app.TaskStackListener;
import android.content.AttributionSource;
import android.content.ComponentName;
import android.content.Context;
import android.content.IContentProvider;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.system.Os;
import android.view.IWindowManager;
import android.view.SurfaceControlFpsListener;

import com.android.internal.statusbar.IStatusBarService;


public class Watch_A12 {
    public static final String SEND_BINDER_ACTION = "intent.FPSWatch.SendBinder";
    public static final String FPS_WATCHER = "FPS.Watcher";
    public static final String providerAuth = "FPS.Watcher.provider";
    public static int currentWatchingTaskId = 0;
    public static boolean isFpsCallBackRegistered = false;
    public static String currentWatchingPackageName = "";
    public static String currentWatchingClassName = "";
    public static boolean isKeepWatching = false;
    public static IFpsCallback iFpsCallback = null;
    //    static public Intent intent = null;
    public static IActivityTaskManager iActivityTaskManager = null;
    static public IActivityManager iActivityManager = null;
    static public IWindowManager iWindowManager = null;
    static public IStatusBarService iStatusBarManager = null;
    private static final IMyAidlInterface.Stub iMyAidlInterface = new IMyAidlInterface.Stub() {

        @Override
        public String registerFpsWatch(IFpsCallback taskFpsCallback, boolean keep) {
            iFpsCallback = taskFpsCallback;
            isKeepWatching = keep;

            if (isFpsCallBackRegistered) {
                unregisterFpsCallback();
            }

            try {
                ActivityTaskManager.RootTaskInfo rootTaskInfo = iActivityTaskManager.getFocusedRootTaskInfo();
                if (rootTaskInfo == null) return null;

                ComponentName topActivity = rootTaskInfo.topActivity;

                if (topActivity == null) return null;

                currentWatchingPackageName = topActivity.getPackageName();
                currentWatchingClassName = topActivity.getClassName();
                currentWatchingTaskId = rootTaskInfo.taskId;
                registerFpsCallback(currentWatchingTaskId);
                return currentWatchingPackageName;
            } catch (Throwable e) {
                e.printStackTrace();
                return null;
            }
        }

        @Override
        public void unregisterFpsWatch(IFpsCallback taskFpsCallback) {
            iFpsCallback = null;
            unregisterFpsCallback();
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

    public static SurfaceControlFpsListener fpsListener = new SurfaceControlFpsListener() {
        @Override
        public void onFpsReported(float fps) {
            if (iFpsCallback != null) {
                try {
                    iFpsCallback.onFpsReported(fps);
                } catch (Throwable e) {
                    e.printStackTrace();
                }
            }
        }
    }; // Android 12 , 12L , API 31 32

    public static ITaskStackListener taskStackListener = new TaskStackListener() {
        @Override
        public void onTaskRemovalStarted(ActivityManager.RunningTaskInfo taskInfo) {
            // 正常APP内退出会调用，划卡退出不会调用
            if (taskInfo.taskId == currentWatchingTaskId) {

                try {
                    fpsListener.unregister();
                    if (!isKeepWatching) iFpsCallback.onTargetTaskRemoved();
                } catch (Throwable e) {
                    e.printStackTrace();
                }
                currentWatchingTaskId = 0;
            }
        }

        @Override
        public void onTaskRemoved(int taskId) {
            // 正常APP内退出会调用，划卡退出也会调用

            if (taskId == currentWatchingTaskId) {
                try {
                    fpsListener.unregister();
                    if (!isKeepWatching) iFpsCallback.onTargetTaskRemoved();
                } catch (Throwable e) {
                    e.printStackTrace();
                }
                currentWatchingTaskId = 0;
            }
        }

        @Override
        public void onTaskMovedToFront(ActivityManager.RunningTaskInfo taskInfo) {
            // 用于恢复FPS监测

            ComponentName componentName = taskInfo.topActivity; // 或 taskInfo.baseActivity
            if (componentName == null) return;
            String packageName = componentName.getPackageName();

            boolean isServiceRunning = iFpsCallback != null && iFpsCallback.asBinder().isBinderAlive();

            if (isServiceRunning) {
                if (isKeepWatching && taskInfo.taskId != currentWatchingTaskId) {
                    unregisterFpsCallback();
                    registerFpsCallback(taskInfo.taskId);
                    try {
                        iFpsCallback.onTargetTaskChanged(packageName);
                    } catch (Throwable e) {
                        iFpsCallback = null;
                        e.printStackTrace();
                    }
                    return;
                }
                if (isFpsCallBackRegistered) return;

                if (packageName.equals(currentWatchingPackageName)) {
                    registerFpsCallback(taskInfo.taskId);
                }
            } else if (packageName.equals(FPS_WATCHER)) {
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
        Runtime.getRuntime().addShutdownHook(new Thread(Watch_A12::exitFPSWatch));
        Looper.loop();
        exitFPSWatch();
    }

    // The Shizuku process already has a looper and a direct Binder connection to the UI.
    static IMyAidlInterface openMonitor() throws RemoteException {
        iActivityTaskManager = IActivityTaskManager.Stub.asInterface(ServiceManager.getService("activity_task"));
        iWindowManager = IWindowManager.Stub.asInterface(ServiceManager.getService(Context.WINDOW_SERVICE));
        iStatusBarManager = IStatusBarService.Stub.asInterface(ServiceManager.getService(Context.STATUS_BAR_SERVICE));
        iActivityTaskManager.registerTaskStackListener(taskStackListener);
        return iMyAidlInterface;
    }

    private static void exitFPSWatch() {
        unregisterFpsCallback();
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
    public static void registerFpsCallback(int taskId) {
        if (isFpsCallBackRegistered) return;
        try {
            fpsListener.register(taskId);
            currentWatchingTaskId = taskId;
            isFpsCallBackRegistered = true;
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    public static void unregisterFpsCallback() {
        if (!isFpsCallBackRegistered) return;
        isFpsCallBackRegistered = false;
        currentWatchingTaskId = 0;
        try {
            fpsListener.unregister();
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }
}
