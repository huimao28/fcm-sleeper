# FCM 休眠管理器 0.6.0

一个完全本地运行的 Android 工具：从 GMS `GcmService` 的 `dumpsys` 输出发现注册过 FCM 的第三方应用，在用户明确选择后，应用离开前台达到指定延时（1/5/10/30 分钟）时通过 Shizuku 执行 **`am kill PACKAGE`**。

## 原理与安全边界

- Shizuku 公开 Binder API 只执行代码内固定参数命令；包名经严格正则验证。
- 只使用 `dumpsys activity service com.google.android.gms/.gcm.GcmService`、`am kill`、`dumpsys package`，不使用隐藏私有 API，绝不执行 `force-stop`。
- `am kill` 后检查 package dump 的 `stopped=false`，避免破坏 FCM 可达性语义。
- dump 原文、应用列表与事件日志均只留在设备，不进行网络传输；应用本身不声明 INTERNET 权限。
- 硬排除自身、GMS 和系统应用。媒体播放、通话、VPN 等场景无法可靠推断，UI 明确警告且默认不选，必须由用户判断并手动选择。

## 权限

1. 安装并启动 Shizuku，在应用内点“授权 Shizuku”。
2. 在系统“使用情况访问”中允许本应用；前台服务每 2 秒读取最近的 `ACTIVITY_RESUMED` 事件。
3. Android 13+ 可授予通知权限以显示低重要度常驻通知（前台服务仍会按系统规则显示）。

`PACKAGE_USAGE_STATS` 是特殊访问权限，不会出现普通运行时弹窗。前台服务类型为 `specialUse`，实际分发到 Play 前需按当时政策完成声明与审核。

## 局限

- 扫描融合两类证据：`cmd package query-services` 判断清单中的 FCM 消息服务能力，GMS `GcmService` dump 判断当前可观察到的注册；列表分别显示“支持 FCM”和“GMS 已注册”，避免把能力误报成注册。
- GMS 不同版本、OEM 或区域可能改变/隐藏 dump 格式；能力扫描仍可工作，但注册状态可能缺失。所有包、APK/DEX 读取均在 `Dispatchers.IO` 或 Shizuku UserService 中，不阻塞主线程。
- `am kill` 仅请求终止缓存/后台进程，不等同于冻结；应用可因系统事件、任务或 FCM 再启动。
- UsageStats 事件可能延迟，且策略仅在常驻前台服务存活时执行；系统/OEM 仍可能终止服务。
- 首版事件日志最多保存 100 条。Shizuku 重启或授权撤销后需重新处理。

## 0.6.0 信息架构

底栏为“首页｜监控｜策略组｜设置”。首页是进程级 single-flight 缓存的应用目录，进程启动后只扫描一次，切换 Tab 不重扫；下拉刷新会显式 invalidate/reload，Debug 日志标签 `AppCatalogCache` 会输出扫描计数。首页应用进入独立推送详情，静态检查 FCM 与 Huawei、MiPush、OPPO、vivo、Honor、Meizu 清单组件，结果仅使用“检测到组件/未检测到”，不宣称在线。

监控页只查询启用策略后的有效包集合，进入立即刷新、前台每 15 秒刷新、离开停止；显示前台、后台等待休眠、进程运行、无进程/已休眠、stopped 异常及 Shizuku 不可用。紧凑结果在 Shizuku UserService 内解析，不跨 Binder 传递大 dump。监控应用进入原有休眠管理详情。

## 架构

- `data/`：FCM parser、Shizuku 固定命令网关、PackageManager repository、日志
- `policy/`：包名规则及可单测延时状态机
- `service/`：UsageStats 轮询、延时与 `am kill`
- `ui/`：Material 3 Expressive 风格大圆角状态卡、动态色、edge-to-edge、手机/平板自适应 View UI

## 中国 App 推断与上游归属

“仅中国 App”只作用于当前已发现的 FCM 应用，结果在 UI 明示为“推断”。实现参考 FlClash（GPL-3.0）公开源码 commit `deba70d80d2af509171f9c6465de9d14719f0399`：先应用跳过表，再检查包名、Android 组件类名及 APK `classes*.dex` 是否命中其公开前缀表。不会凭中文名称、locale、MCC 460 或非 Play 安装单独判定。具体上游路径、归属和本地实现差异见 `NOTICE`；本项目按 GPL-3.0 分发，完整条款见 `LICENSE`。

## 构建

当前 ARM64 AAPT2 2.19 只能可靠解析 Platform 34，因此 `compileSdk/targetSdk=34`、`minSdk=26`；AAPT2 工具链兼容后应尽快升级 target/compile SDK 35 或更新版本。

```sh
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
./gradlew testDebugUnitTest assembleDebug
```

AAPT2 固定为 `/opt/android-sdk/build-tools/35.0.0/aapt2`。Debug APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。
