# 开屏跳过助手（SplashSkipper）

一个**本地、离线、无联网权限**的 Android 原生小工具：在你勾选的应用进入前台后的有限启动窗口内，通过 `AccessibilityService` 读取界面节点，识别应用自己提供的开屏广告“跳过”按钮，并最多点击一次。

- 应用名称：开屏跳过助手
- 包名：`com.example.splashskipper`
- 最低系统：Android 10（minSdk 29）；compileSdk / targetSdk 35
- 语言与 UI：Kotlin + Jetpack Compose + Material 3
- 架构：单 Gradle `app` 模块，内部按 `ui / service / engine / rules / data / diagnostics` 分包
- 无服务器、无账号、无广告 SDK、无统计 SDK；**Manifest 不申请 INTERNET 权限**
- 不 Root、不 Hook、不修改/重打包其他应用；不实现 VPN、DNS 过滤、OCR、截图识别、云端规则或大模型识屏；不处理信息流、激励视频、网页广告和摇一摇广告
- **不保证所有 App、所有版本均可跳过**

> 本工具只尝试点击应用官方提供的“跳过”控件，不拦截网络广告，不伪造广告曝光或点击，不绕过倒计时、登录、付费或任何验证。无法确认时安全失败，不点击。

## 下载 APK（v0.2.0）

- 发布页：[GitHub Releases — Haomak1r/SplashSkipper](https://github.com/Haomak1r/SplashSkipper/releases/latest)
- 源码仓库：[https://github.com/Haomak1r/SplashSkipper](https://github.com/Haomak1r/SplashSkipper)
- 下载：`SplashSkipper-v0.2.0.apk` —— **Release 优化构建**（R8 混淆/压缩 + 资源压缩 + 基线 Profile，约 2.9 MB，滑动与启动明显更流畅；使用本机调试证书签名，可直接侧载安装/覆盖升级 v0.1.0；正式分发前请自行配置正式签名）
- 测试用 Debug 包（约 28 MB，包含仅 Debug 可见的“模拟开屏广告”测试页与测试规则）不随 v0.2.0 Release 上传，需要时在本地执行 `./gradlew :app:assembleDebug` 生成 `app/build/outputs/apk/debug/app-debug.apk`。
- 安装：`adb install -r SplashSkipper-v0.2.0.apk`，或传到手机用文件管理器安装
- 首次使用请先在应用内阅读披露并手动开启无障碍服务（Android 13+ 侧载需先“允许受限设置”），并**先用“仅识别（预览）”验证**再开启自动点击。

> 说明：GitHub Release 中的 APK 由 `app/build/outputs/apk/release/app-release.apk` 重命名得到，内容一致；SHA-256 校验值随 Release 一起提供。

### v0.2.0 更新内容

- **界面现代化**：全新 Material 3 视觉（新配色、柔和顶部渐变、统一 20dp 圆角、扁平无阴影卡片、新排版，支持深色模式与 edge-to-edge 安全区）；重做欢迎页、披露页、开启服务页、首页、应用管理、处理记录（按日期分组 + 可折叠结果说明）、设置页（可折叠使用帮助）。
- **流畅度优化**：应用图标改为异步加载 + LRU 缓存，不再在滚动时主线程解码 Bitmap，也不再预先为所有已安装应用加载图标；列表卡片去掉阴影；`LazyColumn` 使用稳定 key/contentType；切换底部标签保留各页滚动位置；缓存时间格式化器；Release 启用 R8 + 资源压缩 + 基线 Profile（APK 约 28 MB → 2.9 MB），大幅改善启动和滑动流畅度。

---

## 1. 项目结构

```
SplashSkipper/
├── settings.gradle.kts / build.gradle.kts / gradle.properties
├── gradlew / gradlew.bat / gradle/wrapper/
└── app/
    ├── build.gradle.kts
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml               # 无任何敏感权限；<queries> MAIN/LAUNCHER；无障碍服务声明
        │   ├── assets/rules.json                 # 静态规则包（schemaVersion=1）
        │   ├── res/xml/accessibility_service_config.xml
        │   ├── res/xml/data_extraction_rules.xml # 禁止云备份与设备间迁移
        │   ├── res/values*/                       # 字符串、主题、颜色
        │   └── java/com/example/splashskipper/
        │       ├── SplashSkipperApplication.kt
        │       ├── MainActivity.kt
        │       ├── di/AppContainer.kt             # 手动依赖注入（UI 与服务同进程共用）
        │       ├── data/
        │       │   ├── AppSettings.kt             # DataStore：同意、总开关、白名单、每应用预览/自动、规则版本
        │       │   ├── RecordsRepository.kt       # DataStore：最多 200 条最小记录、今日/累计触发计数
        │       │   └── AppListRepository.kt       # MAIN/LAUNCHER intent 查询可启动应用（不申请 QUERY_ALL_PACKAGES）
        │       ├── engine/                        # 纯 Kotlin，无 Android 依赖，JVM 可测
        │       │   ├── Models.kt                  # IntRect / ScreenInfo / UiNode / UiSnapshot
        │       │   ├── TextNormalizer.kt          # NFKC、去零宽、小写、空白折叠、截断
        │       │   ├── SessionTracker.kt          # 启动会话状态机（可控时间源）
        │       │   ├── CompiledRules.kt           # EffectiveRules / CompiledRules（RE2/J 编译）
        │       │   ├── RuleEngine.kt              # 硬门槛优先 + 信号评分 + 出口解析
        │       │   └── ActionPolicy.kt            # 预览/自动策略 + 点击动作链规划
        │       ├── rules/
        │       │   ├── RulePack.kt                # @Serializable DTO、严格 JSON 校验、保守回退规则
        │       │   └── RuleRepository.kt          # 读取 assets/rules.json，失败回退内置保守规则
        │       ├── service/
        │       │   ├── SkipAccessibilityService.kt
        │       │   ├── SkipCoordinator.kt         # 单线程引擎 actor：会话/扫描/记录/点击后复核
        │       │   ├── NodeExtractor.kt           # 800 节点 / 25 层 / 50ms 预算，有界 BFS
        │       │   ├── ClickExecutor.kt           # ACTION_CLICK 自身 → 父节点 → dispatchGesture
        │       │   ├── AccessibilityStatus.kt     # 系统是否已启用本服务；服务三态计算
        │       │   ├── ScreenMetrics.kt
        │       │   └── ServiceRuntime.kt          # 仅持有服务的 WeakReference，供 UI 请求 disableSelf
        │       ├── diagnostics/Diagnostics.kt     # 仅输出短代码的 debug 日志
        │       └── ui/
        │           ├── SplashSkipperRoot.kt       # 导航：欢迎/披露/开启服务/主界面
        │           ├── AppViewModel.kt
        │           ├── DisclosureText.kt          # 独立披露全文
        │           ├── SystemSettingsNavigator.kt
        │           ├── AppViewModel.kt / components/Common.kt
        │           ├── screens/OnboardingScreens.kt
        │           ├── screens/HomeScreen.kt
        │           ├── screens/AppsScreen.kt
        │           ├── screens/RecordsScreen.kt
        │           └── screens/SettingsScreen.kt
        ├── debug/
        │   ├── AndroidManifest.xml                # 注册 Debug 专用模拟开屏页面
        │   └── java/.../debug/FixtureActivity.kt  # 模拟开屏广告（仅用于真机验证，不代表任何真实 App）
        └── test/java/com/example/splashskipper/
            ├── engine/TestFixtures.kt
            ├── engine/RuleEngineTest.kt
            ├── engine/SessionTrackerTest.kt
            ├── engine/ActionPolicyTest.kt
            └── rules/RulePackValidatorTest.kt
```

---

## 2. 环境要求

本工程使用相互兼容的稳定版本（已在仓库中确认存在）：

| 组件 | 版本 |
|---|---|
| JDK | 17 或 21（**需要完整 JDK，含 `jlink`**；精简版 JetBrains Runtime 缺少 `jlink.exe` 会导致 Android 编译失败） |
| Gradle | 8.9（wrapper 已固定） |
| Android Gradle Plugin | 8.7.3 |
| Kotlin / Compose 编译器插件 / Serialization 插件 | 2.0.21 |
| Compose BOM | 2024.12.01（Material3 1.3.1） |
| compileSdk / targetSdk / minSdk | 35 / 35 / 29 |
| Android SDK | Platform `android-35`、Build-Tools `35.0.0`（AGP 另会自动安装 34.0.0）、Platform-Tools |
| 其他依赖 | navigation-compose 2.8.5、lifecycle 2.8.7、activity-compose 1.9.3、core-ktx 1.13.1、DataStore 1.1.1、kotlinx-coroutines 1.9.0、kotlinx-serialization-json 1.7.3、RE2/J 1.8、JUnit 4.13.2 |

环境变量示例：

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=/path/to/Android/Sdk
```

Windows 注意：
- 本仓库所在工作区路径含中文。AGP 需要 `gradle.properties` 中的 `android.overridePathCheck=true`（已添加）。
- 实测在含非 ASCII 字符的 Windows 路径下，`compileDebugKotlin`、`assembleDebug` 可以运行，但 **Gradle 的 JVM 测试 Worker 会出现 `ClassNotFoundException`**（Gradle 测试类路径编码问题，与测试代码无关）。在纯 ASCII 路径下测试可通过。遇到该问题时，请把 `SplashSkipper` 复制到纯 ASCII 路径（如 `C:\work\SplashSkipper`）后运行测试。

---

## 3. 构建与测试命令

在 `SplashSkipper/` 目录下（Unix 使用 `./gradlew`，Windows 使用 `gradlew.bat`）：

```bash
# JVM 单元测试（RuleEngine / SessionTracker / 规则校验 / 预览与点击策略）
./gradlew :app:testDebugUnitTest

# Lint
./gradlew :app:lintDebug

# 构建 Debug APK
./gradlew :app:assembleDebug

# 构建 Release 优化 APK（R8 + 资源压缩，使用本机 debug 证书签名）
./gradlew :app:assembleRelease

# 一次执行全部
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
```

产物路径：

- Release 优化 APK：`app/build/outputs/apk/release/app-release.apk`
- Debug APK：`app/build/outputs/apk/debug/app-debug.apk`
- Lint 报告：`app/build/reports/lint-results-debug.html` / `.txt`
- 测试报告：`app/build/reports/tests/testDebugUnitTest/index.html`

Debug 构建会自动为“开屏跳过助手”自身注入与示例 `com.example.fixture` 相同的测试专属规则（仅在 `BuildConfig.DEBUG` 下生效），用于测试内置模拟开屏页；Release 不注入。

---

## 4. 安装 APK

1. 使用 Android Studio 或命令行构建；或直接安装（推荐 Release 优化包）：
   ```bash
   adb install -r app/build/outputs/apk/release/app-release.apk
   # 或测试用 Debug 包（含模拟开屏页）
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
2. 也可把 APK 传到手机，用文件管理器/浏览器点击安装（需要允许“安装未知应用”）。
3. 首次启动后按应用内流程完成：欢迎页 → 阅读独立披露并勾选 → 点击“同意并去开启” → 在系统无障碍设置中手动开启服务 → 返回后选择应用。

> 注意：Release 构建已启用 R8/资源压缩，但为便于侧载测试，`signingConfig` 仍使用本机 debug 证书（与之前 Debug 包同一证书，可直接覆盖升级）；正式分发前请在 `app/build.gradle.kts` 中配置自己的正式签名 keystore。

---

## 5. 无障碍开启步骤

1. 打开本应用，完成欢迎页和独立的“无障碍服务用途说明”页面（需主动勾选并点击“同意并去开启”）。
2. 系统会自动跳到“无障碍”设置；在“已下载的应用 / 已安装的服务”中找到 **开屏跳过助手**。
3. 点击进入并打开开关，按系统提示确认。
4. 返回本应用，首页“服务状态”应显示 **正在运行**。
5. 若显示 **未授权**：尚未同意披露或尚未在系统设置中开启无障碍服务。
6. 若显示 **已授权但未运行**：系统列表中已开启但服务尚未连接/被系统停止，请尝试在系统设置中关闭再重新开启无障碍服务，或重启手机后重试。

本应用不会自动开启或绕过系统无障碍设置。

---

## 6. Android 13+ 受限设置（侧载 APK）

Android 13 及以上，通过浏览器/文件管理器等侧载安装的 APK 默认不能开启无障碍服务，开关可能灰显、自动弹回或提示“受限设置 / 为了安全，此设置目前不可用”。应用内“开启无障碍服务”页和“设置”页提供了文字引导：

1. 先在系统无障碍列表里尝试打开“开屏跳过助手”，看到受限提示后点“知道了 / 确定”（必须先触发一次）。
2. 系统设置 → 应用 → 查看全部应用 → 找到“开屏跳过助手”。
3. 点击右上角 ⋮（部分机型在页面底部或“更多”中）→ 选择 **允许受限设置**，并按提示验证锁屏密码（部分国产系统显示为“信任该应用”）。
4. 返回本应用，再次前往无障碍设置开启服务。

Android 15/16 的增强确认模式流程类似。若设备开启了“高级保护模式”（Advanced Protection Mode），非无障碍工具类的无障碍服务可能被系统直接禁止或撤销，此时本应用无法工作；本应用不会尝试绕过这些限制。

---

## 7. 国产 ROM 保活与限制说明

- 本应用**不申请**自启动、后台保活、电池白名单、前台服务、悬浮窗或通知权限，也不会与系统对抗。
- MIUI/HyperOS、ColorOS、OriginOS、EMUI/MagicOS、HarmonyOS（兼容 Android 应用版本）等可能在省电、隐私保护、重启或清理后台时关闭无障碍服务，或对“侧载 + 无障碍”弹出安全提示。
- 如果首页显示“已授权但未运行”，请：
  1. 在系统无障碍设置中关闭再重新开启本服务；
  2. 在系统应用信息中允许本应用后台运行（不同品牌路径不同，按系统提示操作）；
  3. 重新打开本应用确认状态。
- 已知限制：如果无障碍服务被系统停用后仍处于“系统列表已开启”状态但未重新绑定，界面会如实显示“已授权但未运行”，不会假装正在工作。
- HarmonyOS NEXT 不运行 Android APK，不在支持范围内。

---

## 8. 推荐验证流程：先用“仅识别（预览）”

1. 在“应用管理”中搜索并勾选要处理的应用；**新勾选的应用默认是“仅识别（预览）”**，只识别、不点击。
2. 保持预览模式，像平常一样打开该应用一次（有开屏广告时）。
3. 回到本应用，打开“记录”页：
   - 出现 **仅匹配（未点击）**：说明规则识别到了候选，记录中包含规则 ID、候选类型、时间和包名；
   - 出现 **未匹配**：说明启动窗口内未识别到符合条件的跳过按钮（可能是没有广告、按钮不在安全区域、节点不可读、被安全中止等）；
   - 出现 **安全中止**：页面包含密码输入/敏感授权界面、根窗口包名不匹配、节点树异常/超预算、只能点击全屏广告容器等，已主动放弃。
4. 确认多次预览结果正确后，再在应用管理中把该应用从“仅识别（预览）”切换为 **自动点击**（会弹出确认对话框；若尚无预览匹配记录会给出更强警告）。
5. 预览结果仅在应用内“记录”页查看，不需要也不会申请通知权限。

补充：
- 单独的“跳过”“关闭”“×”等弱文案默认**不会**触发任何点击；只有规则包中为该 App 明确启用 `allowWeakText` 的专属规则才可能匹配，并且仍会以“弱信号 + 较低分值 + 较低阈值”评估（还必须位于安全区域、尺寸受限、上下文无危险词）。
- 即使已切到自动点击，弱规则候选第一次被识别时也只会记录“仅匹配（原因 `WEAK_RULE_NEEDS_PREVIEW`）”并标记该应用已有弱规则预览验证记录；之后再次识别到才会执行自动点击。强规则的预览匹配不会解锁弱规则，这确保弱规则至少经过一次预览验证。

---

## 9. 行为与安全设计摘要

- **启动窗口**（可校准初始值）：`launchWindowMs=7000`、`scanThrottleMs=150`、`maxScans=45`、`cooldownMs>=5000`；每次会话最多执行一次点击动作，动作失败不重试。
- **打开哪些事件**：`typeWindowStateChanged` 与 `typeWindowContentChanged`，`canRetrieveWindowContent`、`canPerformGestures`、`flagReportViewIds`、`flagIncludeNotImportantViews`。
- **不配置**：截屏能力（`canTakeScreenshot`）、设备管理员、悬浮窗、使用情况访问；Manifest 不申请 `INTERNET`、`QUERY_ALL_PACKAGES`、`SYSTEM_ALERT_WINDOW`、`PACKAGE_USAGE_STATS`、通知或存储权限。APK 中唯一自动添加的权限是 AndroidX 的 `com.example.splashskipper.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`（应用私有、签名级，用于 `RECEIVER_NOT_EXPORTED` 动态接收器）。
- **事件范围**：白名单变化时通过 `setServiceInfo` 更新 `AccessibilityServiceInfo.packageNames`；白名单为空或总开关/同意关闭时设为不存在的哨兵包名。由于系统只投递白名单应用的事件，事件入口仍会再次校验白名单、总开关、同意状态与 `rootInActiveWindow` 包名。
- **保守的前台重布防（已知限制）**：因为收不到未勾选应用（桌面、其他未勾选 App）的窗口事件，同一应用会话结束后的内部 Activity 切换不会重新布防会话。只有以下情况会重新布防：
  1. 切换到另一个已勾选应用后再切回；
  2. 熄屏（`ACTION_SCREEN_OFF`）后再次进入；
  3. 服务/引擎重新启用后从非勾选前台进入。
  因此“去桌面/未勾选应用后再回来”的重复启动可能**漏跳**——这是有意选择“宁可漏跳，不误点”的结果。
- **会话触发**：仅在白名单 App 的 `windowStateChanged` 且 `rootInActiveWindow` 包名等于目标包名时创建会话；同一 App 内部 Activity 切换不重启、不延长窗口；系统弹窗（无启动入口的系统包）、通知栏、输入法、锁屏不会触发点击；分屏/小窗因窗口非全屏会安全中止。
- **节点提取**（`NodeExtractor`）：最大 800 节点、最大深度 25、单次 50ms 预算、每节点最多 64 个子节点；任何超限/异常返回失败，整次会话安全中止，不崩溃、不点击。提取与规则计算在独立 `HandlerThread` 上执行，主线程只做轻量事件转发和点击派发。
- **硬门槛**（先于评分，不能被高分覆盖）：
  - 候选包名必须等于目标包名；可见且可用；
  - 中心点位于安全区域（归一化 `left=0.5, top=0.0, right=1.0, bottom=0.3`，可通过规则调整）；
  - 尺寸限制：最小 24dp×20dp，最大宽 50% 屏宽、高 25% 屏高、面积 15% 屏幕面积；全屏/大面积容器一律拒绝；
  - 候选及其有限上下文（自身 + 后代 2 层，最多 16 个；父节点出口时再检查父节点自身与子树）出现危险词/排除词即拒绝：下载、安装、打开、登录、注册、支付、购买、同意、允许、授权、领取、立即体验、退出、关闭应用等；
  - 密码输入或明显敏感授权页面（如密码框、验证码、支付密码、同意并授权、实名认证等）→ 整次会话安全中止；
  - **不会因为页面其他位置存在“立即下载”等广告 CTA 而中止会话**：危险词只作用于候选上下文，不扫描整页。
- **信号与评分**（可校准初始值）：强文本 +70；强 contentDescription +65；viewId +70；弱文本 +35；弱描述 +30；自身可点击 +15；合规父节点可点击 +5。全局 `minScore=65`，`allowWeakText=false`；`com.example.fixture` 专属规则 `allowWeakText=true, minScore=40`。同分多候选不点击（`AMBIGUOUS_TARGETS`）。
- **默认强规则**（文本/描述，经 NFKC、去零宽、小写、空白折叠后整串匹配，RE2/J 线性时间引擎）：
  - `跳过广告`、`跳过开屏广告`、`跳过启动广告`；
  - `跳过 3`、`跳过 3s`、`跳过 3 秒`、`跳过（3）`、`跳过广告 3s`（数字 1–30）；
  - `3s 跳过`、`3 秒跳过`、`3s 跳过广告`；
  - `Skip Ad`、`Skip Ad 3s`。
  - **不匹配**单独的“跳过”“关闭”“×”、`立即跳过`、`跳过引导`、`跳过 3 步` 等。
- **点击出口顺序**（`RuleEngine` + `ClickExecutor` + `ClickAttemptPlanner`）：
  1. 候选自身可点击 → `ACTION_CLICK`；
  2. 否则向上最多 3 层寻找合规可点击父节点（面积 ≤20% 屏幕、中心在安全区域、bounds 包含候选中心、上下文无危险词）→ 父节点 `ACTION_CLICK`；
  3. 若没有任何可点击祖先且候选区域已确认在屏幕内与安全区域 → 仅在连续两次扫描位置稳定后，对候选中心 `dispatchGesture`；
  4. 若存在可点击祖先但不合规（过大/在安全区域外/含危险词）→ 放弃且不做手势；若该可点击祖先覆盖全屏广告区域 → 整次会话安全中止（`ONLY_FULLSCREEN_CLICKABLE`）。
  - 动作链最多 2 次尝试（首选 + 最多一次安全降级），每种方式最多一次，绝不循环连点；手势异步回调未完成前不会再次派发；`ClickExecutor` 在手势派发前再次检查屏幕边界与安全区域。
- **结果记录**：
  - `仅匹配`（预览，或弱规则待预览验证）
  - `点击已派发`（系统接受动作，不代表广告已消失）
  - `点击后按钮消失`（点击派发 600ms 后做一次只读复核，不再发现同一候选时更新记录）
  - `未匹配`（窗口超时/最大扫描次数/离开前台/熄屏/同分冲突）
  - `安全中止`（根包名不匹配/敏感页面/节点树超限或异常/只能点全屏可点击区域/无法确认点击区域）
  - `点击失败`（ACTION_CLICK 返回 false 且无可用降级，或手势被系统拒绝）
- **空闲停止扫描**：没有会话时不创建任何定时器/轮询/Alarm；仅被动接收窗口事件并做 O(1) 判断。`onInterrupt`、`onUnbind`、`onDestroy` 以及关闭总开关时会移除全部待处理任务并结束会话。
- **不长期持有节点/窗口/Activity**：`SkipCoordinator` 不保存 `AccessibilityNodeInfo`、窗口或 Activity；节点引用只在单次扫描与点击期间存在，预览/拒绝/点击结束后立即清空；`ServiceRuntime` 仅持有服务的 `WeakReference`。

---

## 10. 静态规则文件（`app/src/main/assets/rules.json`）

- 使用 `kotlinx.serialization` 严格解析（未知字段、缺失必填字段、类型错误均失败），随后做语义校验：
  - `schemaVersion` 必须为 1；`version` 符合 `[A-Za-z0-9._-]{1,32}`；
  - `launchWindowMs` 1000–15000；`scanThrottleMs` 50–2000；`maxScans` 1–300；`cooldownMs` 5000–60000；`minScore` 0–500；
  - `safeRegion` 各值 0–1，`left < right`、`top < bottom`；
  - 模式列表最多 64 条、单条 ≤128 字符、禁控制字符、必须能被 **RE2/J** 编译、禁止 `.*`/`.+` 无界通配；
  - 负向/排除词为字面量，最多 64 条、单条 ≤32 字符；
  - `apps` 最多 100 个，`packageName` 必须是合法包名且不重复，覆盖字段范围同样校验。
- 任何不合法规则（JSON 损坏、数值越界、非法正则等）都会使 `RuleRepository` 安全回退到内置保守规则 `fallback-1`（禁用弱规则、无 viewId、无 App 覆盖），不会崩溃。
- 规则仅包含数据：模式、字面量、归一化区域与数值/布尔；**不支持脚本、URL、Shell、反射表达式或任意代码**，也没有远程更新/签名规则包（留到后续版本）。
- 规则优先级：全局安全门槛（不可关闭）→ App 专属覆盖（`com.example.fixture` 仅为示例，不是任何真实第三方 App 的已验证规则；Debug 构建把该覆盖复制给本应用自身以测试内置模拟页）→ 通用规则。App 覆盖是追加/收紧，不会移除全局危险词。

---

## 11. 隐私与本地数据

只保存在本机应用私有 DataStore 中：

- 是否同意无障碍披露、披露版本、同意时间；
- 总开关、已勾选应用白名单、每个应用“仅识别（预览）/自动点击”设置、是否已有预览匹配记录；
- 规则版本号；
- 最近最多 **200 条**处理记录：时间、包名、结果状态、规则 ID、候选类型、原因代码；
- 今日触发次数、累计触发次数（“触发”= 仅匹配/点击已派发/点击后按钮消失/点击失败，不等于广告一定消失）。

**不保存**：完整界面文字、contentDescription 原文、截图、完整节点树、密码/输入内容、设备标识符、浏览历史。节点文字仅在内存中归一化并用于单次扫描，扫描结束即丢弃；Debug 日志只输出短代码，不输出节点内容。

`allowBackup=false`、`fullBackupContent=false`，并提供 `data_extraction_rules.xml` 排除云备份与设备间迁移。应用不申请 `INTERNET` 权限，不存在任何上传路径。

用户可在“设置”中：
- **撤回同意并关闭服务**：撤销同意、关闭总开关、调用 `disableSelf()` 请求关闭无障碍服务（不会自动删除记录）；
- **关闭无障碍服务**：调用系统 `disableSelf()`，重新使用需用户在系统设置中手动开启；
- **清除本地记录**：删除全部记录并把今日/累计触发次数归零；
- 在系统中直接关闭无障碍服务或卸载应用也会停止全部处理。

---

## 12. 已知能力边界（请务必阅读）

1. **不保证所有 App、所有版本均可跳过**。只处理能通过无障碍节点读到“跳过”按钮的原生开屏广告：
   - 支持：跳过按钮为独立节点/可点击小容器，文案为强规则形式，或有经过验证的 App 专属规则（含 viewId、弱文案等）。
   - 不支持：Canvas/SurfaceView/自绘/纯图片/游戏引擎开屏；不暴露节点的 WebView；没有跳过按钮；必须看完倒计时才出现或超过 7 秒窗口；需要长按/滑动/摇一摇；信息流、插屏、激励视频、网页广告；开屏之后的弹窗广告。
2. **已知漏跳场景**：
   - 从桌面或未勾选应用返回同一应用时，因只接收白名单包事件，无法可靠感知离开，采用保守策略不重新布防（详见第 9 节）；
   - 跳过按钮不在默认安全区域（右上 `x≥0.5, y≤0.3`）、尺寸过小/过大、或被状态栏等更高层窗口遮挡时不会点击；
   - 目标 App 改版或广告 SDK 更换控件结构后可能失效；
   - 会话启动后超过 800 节点 / 25 层 / 50ms 的界面按“节点树异常”安全中止；
   - 勾选的应用在冷启动时如果 `rootInActiveWindow` 尚未切换为目标包名，该次窗口事件会被忽略（后续窗口事件仍可重新触发，但可能错过早期时机）。
3. **不会绕过**：倒计时、登录/注册/实名、付费、DRM、系统权限弹窗、锁屏、输入法、通知栏均不处理；遇到密码或敏感授权页面直接中止会话。
4. **Debug 模拟页**（`FixtureActivity`）只是本应用 Debug 构建内的测试界面，**不是**任何真实第三方 App 已适配的证明；Release 不含该页面与 Debug 测试规则。
5. **平台限制**：Android 13+ 侧载受限设置、Android 15/16 增强确认模式、Android 17 高级保护模式（可能禁用非无障碍工具类无障碍服务）以及其他厂商策略都无法绕过；部分 ROM 或系统版本可能使本服务无法开启或随时被停止。
6. 不包含远程规则更新、签名规则包、OCR、截屏识屏、云端大模型；这些属于后续版本评估内容。

---

## 13. 测试覆盖概览（JVM 单元测试）

`app/src/test` 共 52 个测试（47 + 新增 5 个策略测试），全部为纯 JVM，不依赖模拟器：

- `RuleEngineTest`（17）
  - 强文本变体（跳过广告 / 跳过 3 / 跳过 3s / 跳过 3 秒 / 3s 跳过 / 3 秒 跳过 / 括号 / 英文等）命中；
  - 不过度匹配（立即跳过、跳过引导、跳过 3 步、跳过 0s/31s 等）；
  - 单独“跳过”“关闭”“×”默认不点击；`com.example.fixture` 专属规则允许弱文案且标记 `isWeak`；
  - 不可见/禁用/错误包名不点击；全屏、过大、过小、安全区域外不点击；
  - 危险词作用于候选自身/子节点/父节点子树；页面其他位置“立即下载/立即体验”不影响真正的“跳过广告”按钮；
  - 密码框、敏感授权文案、根包名不匹配、空树 → 安全中止；
  - 同分多候选不点击，唯一高分才点击；
  - 父节点出口需合规；全屏可点击祖先 → 会话中止；非全屏但过大的可点击祖先不做手势；
  - 无任何可点击祖先时手势兜底；越界候选 → `UNCONFIRMED_CLICK_AREA`；禁用兜底则不点；
  - contentDescription、viewId、弱文案+viewId 信号与分值。
- `SessionTrackerTest`（20）
  - 初始参数校验（7000/150/45/5000）；
  - 白名单与根包名校验；内部 Activity 切换不重启/不延长窗口；会话结束后内部切换不重布防；
  - 切换另一白名单 App 后返回可重新布防；
  - 冷却至少 5000ms；扫描节流 150ms；超时后拒绝处理；最大扫描次数；每会话仅一次点击尝试；
  - 白名单移除/清空立即结束并拒绝后续事件；关闭总开关结束会话；熄屏结束会话并允许之后重布防；`onInterrupt`/服务停止清理；
  - 前台基线 prime；contentChanged 仅对活动会话同包生效；过期后失效；
  - 900 次事件风暴与时间回退无崩溃、不重复开会话、扫描总数不超上限；
  - 旧会话 ID 的迟到扫描/点击标记/结束调用被拒绝。
- `ActionPolicyTest`（5）
  - 预览模式对强/弱候选都只记录不点击；未选择应用不处理；自动模式强候选可直接点击；弱候选必须先有预览匹配；
  - 点击动作链顺序（自身/父节点 → 手势）、最多 2 次、互不重复、手势需要允许且稳定。
- `RulePackValidatorTest`（10）
  - 随包 `rules.json` 可解析、通过校验、可编译，且只含 `com.example.fixture` 示例覆盖；
  - 回退规则合法且保守（无弱规则、无 viewId、无 App 覆盖、冷却 ≥5000）；
  - 非法 JSON、空内容、超大 JSON、未知字段（如 `script`）安全失败；
  - schemaVersion、版本格式、数值范围、安全区域、正则合法性/长度/无界通配/数量、词表长度/数量、App 覆盖包名/重复/数值/区域/正则校验；
  - 覆盖规则合并后保留全局危险词与排除词。

---

## 14. 后续建议（下一阶段）

- 在真机上按第 8 节流程验证 Debug 模拟页，再用 1–2 个真实 App 仅开启预览模式采集观察结果（该版本不包含自动样本导出工具，需人工查看记录）。
- 发布/分发前重新评估 Google Play 与国内应用商店对 `AccessibilityService` 的政策、披露与声明要求，并注意 Android 15/16/17 的受限设置与高级保护模式变化。
- 后续可评估：远程签名规则包（先离线导入）、OCR 兜底（需增加披露与隐私评审）、更精细的前台切换感知（在不增加敏感权限前提下）。
