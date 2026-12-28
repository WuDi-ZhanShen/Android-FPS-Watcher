# Android FPS Watcher · 帧率计

- 首页：选择激活方式后，可直接开始监测或录制。实时视图保留当前应用最近 30 秒的采样；查看曲线不会自动写入文件。
- 悬浮窗：拖动数字后自动吸附到最近的左右边缘。点按展开面板，拖动标题移位，点击外部收起。可在设置中关闭贴边并调整外观。
- 固定应用：可在目标应用内展开悬浮窗并锁定，或从快捷设置启动。在首页选择固定模式后，开启监测再切换到目标应用。
- 录制：保存录制不会结束监测；停止监测会保存未结束的录制。跨应用录制显示为“多个应用”。记录保存在应用专属目录 `FPSRecord`，卸载前请导出需要保留的文件。
- 详情：拖动图表读取时间和帧率，再点同一采样点取消选择。橙色虚线是样本算术均值。无新画面时系统可能暂停回调，曲线仅连接实际采样点。

## Project structure
Module app: Contains main logic. MainActivity launches Watch from the installed APK using ADB, Shizuku or root. Watch.class monitors both the foreground task and it's fps, and send them to FPSWatchService by aidl.


Module hiddenapi: Provide direct call to hidden api.


# Core API
IWindowManager.registerTaskFpsCallback(int taskId, ITaskFpsCallback callback); (Since Android 13+) -- Monitor a task's fps.


SurfaceControlFpsListener.register(int taskId); (Only Android 12, 12L) -- Monitor a task's fps.


IActivityTaskManager.registerTaskStackListener(ITaskStackListener listener); -- Watch for task focus, stack and lifecycle changes.


# Other API
IActivityManager.getContentProviderExternal(); -- Send IBinder from Watch.class to FPSWatchService by ContentProvider.


ActivityTaskManager.getTasks(1); -- Resolve the foreground leaf task on Android 13+, with getFocusedRootTaskInfo() as a fallback.


IStatusBarService.collapsePanels(); -- Collapse Notification Panel.
