# Android FPS Watcher · 帧率计

- 首页：选择激活方式后，可直接开始监测或录制。实时视图保留当前应用最近 30 秒的采样；查看曲线不会自动写入文件。
- 悬浮窗：拖动数字后自动吸附到最近的左右边缘。点按展开面板，拖动标题移位，点击外部收起。可在设置中关闭贴边并调整外观。
- 固定应用：可在目标应用内展开悬浮窗并锁定，或从快捷设置启动。在首页选择固定模式后，开启监测再切换到目标应用。
- 录制：保存录制不会结束监测；停止监测会保存未结束的录制。跨应用录制显示为“多个应用”。记录保存在应用专属目录 `FPSRecord`，卸载前请导出需要保留的文件。
- 详情：拖动图表读取时间和帧率，再点同一采样点取消选择。橙色虚线是样本算术均值。无新画面时系统可能暂停回调，曲线仅连接实际采样点。

## 正式版构建

运行 `gradlew :app:assembleRelease`。正式签名使用本机用户级 Gradle 属性或同名环境变量：`FPS_RELEASE_STORE_FILE`（密钥库绝对路径）、`FPS_RELEASE_STORE_PASSWORD`、`FPS_RELEASE_KEY_ALIAS`、`FPS_RELEASE_KEY_PASSWORD`。未配置密钥库时仅生成未签名 APK。不要把密钥库或口令提交到仓库。

## Project structure
- Shizuku：授权后即可开始监测，空闲时不启动采样进程。开始监测时绑定非守护模式的 `ShizukuFpsService`，停止后解绑并退出；下次监测自动按需启动。Shizuku 停止或连接中断会结束本次监测，并尝试保存已有录制。
- ADB / Root：继续使用独立的 `Watch` 进程。如果已有可用的独立进程，优先复用，避免重复启动。旧版通过 Shizuku 启动的常驻进程可在重启设备后清除。
- 两种方式共用 Android 12 / 13+ 的系统帧率回调和前台任务跟踪逻辑，通过 AIDL 把数据发给 `FPSWatchService`，由应用负责悬浮窗、通知和录制。


Module hiddenapi: Provide direct call to hidden api.


# Core API
IWindowManager.registerTaskFpsCallback(int taskId, ITaskFpsCallback callback); (Since Android 13+) -- Monitor a task's fps.


SurfaceControlFpsListener.register(int taskId); (Only Android 12, 12L) -- Monitor a task's fps.


IActivityTaskManager.registerTaskStackListener(ITaskStackListener listener); -- Watch for task focus, stack and lifecycle changes.


# Other API
IActivityManager.getContentProviderExternal(); -- Send IBinder from Watch.class to FPSWatchService by ContentProvider.


ActivityTaskManager.getTasks(1); -- Resolve the foreground leaf task on Android 13+, with getFocusedRootTaskInfo() as a fallback.


IStatusBarService.collapsePanels(); -- Collapse Notification Panel.
