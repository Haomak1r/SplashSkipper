# 清屏

> **原名 SplashSkipper（开屏跳过助手），v0.4.0 起更名为「清屏」**；包名保持 `com.example.splashskipper` 不变，可直接覆盖升级；仓库名保持不变。**v0.4.1 起首次打开进入 6 步设置向导，一次完成全部选项，之后打开直达首页。**

**清屏**是一款**本地、离线、无联网权限**的 Android 原生工具：在你勾选的应用进入前台后的有限启动窗口内，通过 `AccessibilityService` 读取界面节点，识别应用自己提供的开屏广告“跳过”按钮并最多点击一次，减少开屏误触导致的跳转；同时提供按应用统计、可选的开机自启/保活与实验性误触回弹。

- 产品名称：**清屏**（开屏广告自动跳过，少一点打扰）
- 包名：`com.example.splashskipper`
- 最低系统：Android 10（minSdk 29）；compileSdk / targetSdk 35；版本 `0.4.2`（versionCode 7）
- 首次设置：v0.4.1 起首次打开进入 6 步向导（欢迎 → 用途说明与同意 → 开启无障碍服务 → 选择应用与默认模式 → 保活与通知 → 完成），完成后所有设置持久化，之后打开直达首页；可随时在「设置 → 关于清屏 → 重新运行设置向导」重新进入
- 语言与 UI：Kotlin + Jetpack Compose + Material 3，看板娘「小清」（AI 生成插画，doubao-seedream-5.0-pro）
- 架构：单 Gradle `app` 模块，内部按 `ui / service / engine / rules / data / diagnostics` 分包
- 无服务器、无账号、无广告 SDK、无统计 SDK；**Manifest 不申请 INTERNET 权限**
- 不 Root、不 Hook、不修改/重打包其他应用；不实现 VPN、DNS 过滤、OCR、截图识别、云端规则或大模型识屏；不处理信息流、激励视频、网页广告和摇一摇广告
- **不保证所有 App、所有版本均可跳过**

> 本工具只尝试点击应用官方提供的“跳过”控件，不拦截网络广告，不伪造广告曝光或点击，不绕过倒计时、登录、付费或任何验证。无法确认时安全失败，不点击。

## 首次设置向导（v0.4.1 起）

首次安装（本地持久化的 `setupCompleted = false`）启动时进入 `setup` 路由，用 6 步向导一次布置好全部选项；顶部显示「第 N / 6 步」与 6 段进度点，底部「上一步 / 下一步」（大字体或窄屏时按钮自动改为纵向排列，不截断文字）。完成后所有选择即时持久化到本机 DataStore，后续打开直达首页，不再重复弹引导或重新同意。

| 步骤 | 内容与行为 |
|---|---|
| 1. 欢迎 | `img_hero` 看板娘主视觉背景；标题「清屏」+“只需这一次设置，之后打开即用”；按钮「开始设置」 |
| 2. 用途说明与同意 | 复用现有无条件披露全文（7 节）与必须勾选的同意复选框；**勾选并点击下一步、`acceptConsent` suspend 持久化成功后才会进入下一步**；写明“默认会把所有应用设为「仅识别」，确认无误后可一键切换为自动点击”以及同意版本更新说明；写入失败留在本步提示“保存失败，请重试” |
| 3. 开启无障碍服务 | 复用服务四态（正在运行 / 未开启 / 已授权但未运行 / 正在确认服务状态…）状态检测、“去开启无障碍服务”、Android 13+ 侧载「允许受限设置」三步引导与“打开本应用的应用信息页”；检测到服务已连接后自动把「下一步」高亮为主按钮；未开启时仍可稍后开启（下一步可用），完成页会列出提示 |
| 4. 选择应用与默认模式 | 两个大按钮：「全部应用加入（推荐）」（对当前所有可启动应用执行原子 `selectAllForPreview`，全部加入并设为仅识别）与「我来选择」（向导内嵌应用列表逐项勾选，不离开向导）；显示当前已选数量；`SegmentedToggle`「仅识别（安全，先验证）」/「自动点击」：切到自动点击时弹出确认文案“开启后，打开应用出现跳过按钮时会自动点一下，每次打开最多点一次；只写「跳过」两字的按钮仍需先预览确认一次”，确认后通过一次原子 `setAllSelectedAutoClick(true)` 写入所有已选应用，切回仅识别同样一次原子写入 `false`；未选择应用时提示先选应用且不弹确认 |
| 5. 保活与通知（可跳过） | 一张自检卡，三项各自带状态与按钮，完成一项立即保存并刷新：①「常驻通知与保活」开关（默认开；打开且 Android 13+ 未授予通知权限时请求 `POST_NOTIFICATIONS`，拒绝时显示说明但不阻塞）；②「电池优化」→「设置为不限制」（既有 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 流程，返回后刷新状态）；③「自启动管理」→「去设置」（既有 ROM 跳转逻辑，失败回退应用信息页）并提示“部分手机需在系统里允许自启动/后台运行”。另有默认折叠的「更多选项」：跳过提示 Toast（默认开）、误触保护（实验，默认关）、快捷设置磁贴说明 |
| 6. 完成 | 使用透明全身立绘 `img_mascot`（同时消除该资源的未引用 lint 提示）+「一切就绪」；汇总已选应用数、默认模式、无障碍服务状态、保活与通知状态；若有未完成项（如无障碍未开启、未选择应用、常驻通知关闭）用中性色卡片列出并给「去开启」按钮；点击「开始使用」调用 suspend 写入 `setupCompleted = true` 并清空返回栈进入首页，写入失败留在本页显示“保存失败，请重试” |

### 默认值

| 项目 | 首次向导默认值 / 说明 |
|---|---|
| 无障碍用途同意 | 未同意；第 2 步必须主动勾选并持久化（`DISCLOSURE_VERSION = 3`）才能继续 |
| 应用选择 | 初始未选择；可由「全部应用加入（推荐）」一次加入当前全部可启动应用，或「我来选择」逐项勾选 |
| 应用默认模式 | 仅识别（安全，先验证），只记录不点击；自动点击需在确认弹窗中明确确认 |
| 常驻通知与保活 | 默认开启；Android 13+ 开启时可选请求通知权限，拒绝后保活服务仍运行、常驻通知不可见 |
| 电池优化 / 自启动管理 | 由用户在系统页面手动确认/允许，向导不会静默修改系统设置；可跳过 |
| 跳过提示 Toast | 默认开启（位于「更多选项」折叠内） |
| 误触保护 | 实验性，默认关闭（位于「更多选项」折叠内） |
| 快捷设置磁贴 | 仅提供添加入口说明，不默认添加、不保活 |

### 导航、重新运行与升级兼容

- **数据与启动路由**：`AppSettings` 新增持久化字段 `setupCompleted: Boolean = false`（DataStore key `setup_completed`）。启动时 `setupCompleted == false` → `setup` 向导；否则直接进入主界面 `home`。旧欢迎 / 披露 / 开启服务页面及其逻辑全部保留，继续供“查看披露全文”等入口复用。
- **不再因披露版本升级重复弹披露**：保留 `DISCLOSURE_VERSION` 机制，但只有当 `consentVersion < DISCLOSURE_VERSION` **且** `setupCompleted == false`（从未完成向导）时才要求重新同意；已完成向导的用户视为继续同意，后台静默把 `consentVersion` 更新到当前版本（在 DataStore `edit {}` 内持久化）。涉及数据收集或使用方式的重大变更仍会通过应用更新说明告知；该说明同时展示在披露页与向导同意步骤中，用户仍可随时在设置中查看披露或撤回同意。
- **老版本升级兼容**：从 v0.4.0 及更早版本覆盖升级时，若 DataStore 尚无 `setup_completed` 键，且已有 `consentAccepted == true`，首次启动 v0.4.1 会自动写入 `setupCompleted = true`（并静默刷新落后的 `consentVersion`），**不显示向导**，直接进入首页并保留原白名单、应用模式、预览标记、记录与统计；尚未同意过的用户（包括曾点过“暂不开启，先看看”的用户）会进入向导完成一次设置。
- **重新运行设置向导**：在「设置 → 关于清屏」卡片点击「重新运行设置向导」，应用只会把 `setupCompleted` 置回 `false` 并进入 `setup` 向导；**不会清空白名单、自定义文案、预览标记、记录或统计**，向导内以现有设置作为默认值（已同意则复选框初始勾选且无需重复写入；已选应用数量与模式实时反映当前配置；可直接点「开始使用」重新写回 `setupCompleted = true`）。若未完成向导就退出，下次启动仍会进入向导直至完成。
- **权限不变**：向导不新增任何权限，仍为 `RECEIVE_BOOT_COMPLETED`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`、`POST_NOTIFICATIONS`（可选）、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 与 AndroidX 自动添加的应用私有签名级 `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`，仍无 `INTERNET`；无障碍、电池优化与通知权限都必须由用户在系统界面主动开启或确认，向导不会绕过系统限制。

## 权限与系统限制说明（请先阅读）

### 为什么需要无障碍服务，以及清屏申请了哪些权限

Android 不允许普通第三方应用直接“监听/屏蔽触摸”或“替用户操作其他应用”，清屏只使用系统公开的 **无障碍服务（AccessibilityService）** 读取界面节点并点击应用自己的“跳过”按钮。它不联网、不截屏、不读取非白名单应用内容。

| 权限 / 能力 | 是否运行时申请 | 用途说明 |
|---|---|---|
| 无障碍服务（`android.permission.BIND_ACCESSIBILITY_SERVICE`） | 否（必须由你在系统设置中手动开启） | 仅对白名单应用在启动窗口内读取界面控件的文字、内容描述、控件 ID、可见/可用/可点击与位置；执行节点点击 `ACTION_CLICK`、手势 `dispatchGesture`；开启「误触保护」时额外执行一次 `GLOBAL_ACTION_BACK` 并读取当前前台应用包名（仅包名，不读内容） |
| `RECEIVE_BOOT_COMPLETED` | 否（安装时授予，普通权限） | 开机完成后恢复可选的常驻保活服务；或在你允许通知时发送“清屏未运行，点此重新开启”提醒。无障碍服务本身由系统在开机后自动重新连接 |
| `FOREGROUND_SERVICE` | 否（普通权限） | 运行可选的「常驻通知与保活」前台服务（用于提高进程优先级，可在设置中关闭） |
| `FOREGROUND_SERVICE_SPECIAL_USE` + `foregroundServiceType="specialUse"` | 否（普通权限，Android 14+ 前台服务类型） | 声明保活服务属于特殊用途（在开机后/任务移除后保持无障碍服务所在进程存活），只显示低优先级通知「清屏运行中 · 今日已拦截 N 次」 |
| `POST_NOTIFICATIONS` | **是（Android 13+ 可选运行时权限）** | 显示可选的常驻保活通知与“清屏未运行”提醒。**拒绝后保活服务仍运行，只是通知不可见**；不用于广告或统计 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 否（仅用于弹出系统对话框） | 设置页「开机自启与保活」中点击“设置为不限制”时打开系统“忽略电池优化”确认对话框；不会静默修改系统设置，失败回退应用信息页 |
| `com.example.splashskipper.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | 否（AndroidX 自动添加的应用私有签名级权限） | 用于 `RECEIVER_NOT_EXPORTED` 动态接收器，仅应用内部使用 |

**明确不申请**：`INTERNET`（没有任何上传/下载路径）、`QUERY_ALL_PACKAGES`（仅通过 `<queries>` 查询 MAIN/LAUNCHER 与 MAIN/HOME）、`SYSTEM_ALERT_WINDOW`（悬浮窗）、`PACKAGE_USAGE_STATS`（使用情况）、存储/通讯录/短信/相机/麦克风/定位权限；不申请自启动或电池白名单“特殊权限”（只提供系统对话框或跳转系统设置页）。

### Android 的限制

- **不能拦截网络广告**：清屏没有 `INTERNET` 权限，不实现 VPN/代理/DNS 过滤，不会拦截或修改任何网络请求；
- **不能屏蔽触摸、不能拦截其他应用的界面**：Android 不允许普通应用全局拦截触摸事件或“抢在广告前面”接管界面；清屏只能读取无障碍节点并在官方“跳过”按钮上点一下；
- **不能读取 WebView / 自绘 SurfaceView / 游戏引擎 / 纯图片开屏**：没有可读节点就无法识别；
- **Android 13+ 侧载受限设置**：需先在系统应用信息页“允许受限设置”才能开启无障碍服务；Android 15/16 增强确认模式流程类似；开启“高级保护模式”的设备可能直接禁止或撤销非无障碍工具类服务；
- **国产 ROM 后台限制**：MIUI/HyperOS、ColorOS、OriginOS、EMUI/MagicOS 等可能延迟重连、清理后台或关闭无障碍服务；自启动管理无法可靠检测，需要你在系统设置中手动允许并锁定最近任务；
- **不能绕过倒计时、登录/注册/实名、付费、DRM、系统权限弹窗、锁屏、输入法或通知栏**；遇到密码或敏感授权页面会直接中止会话；
- 无障碍服务、通知权限与电池优化对话框均需要用户主动授权或确认，清屏不会尝试绕过任何系统限制。

### 可以实现 / 受系统限制 / 无法实现

| 能力 | 结论 | 说明 |
|---|---|---|
| 开屏广告自动跳过 | **可以实现** | 针对节点可读、由应用官方“跳过”按钮构成的启动开屏（右上/右下安全区域、尺寸受限、上下文无危险词）；默认先「仅识别」 |
| 按 APP 统计拦截次数 | **可以实现** | 完全本地统计：今日/累计拦截、按应用今日/累计次数、误触回弹次数、最近 7 天柱状图；最多 200 条明细记录，统计计数独立累计、淘汰记录不减 |
| 开机自启 | **受系统限制** | 无障碍服务由系统在开机后自动重新连接（Android 机制，不需要应用“自启”）；`BootReceiver` 在开机后恢复可选常驻通知，若无障碍未开启且已授予通知权限则提醒“清屏未运行，点此重新开启”；国产 ROM 的“自启动管理”可能拦截，需手动允许 |
| 清理后台后存活 | **受系统限制** | 可选的 `specialUse` 前台服务 + 低优先级常驻通知提高进程优先级，`onTaskRemoved` 尝试恢复；需配合“不限制电池优化”、自启动管理与最近任务锁定；系统仍可能随时终止，无法保证 100% 存活 |
| 误触跳转拦截（回弹） | **受系统限制（实验性，默认关闭）** | 仅在开屏启动窗口内、检测到跳到浏览器/应用商店/常见购物或短视频等落地页时自动按一次返回键（每会话最多一次，计入 2 次动作上限）；不是全面防误触，正常跳转也可能被退回，仅能覆盖常见包名列表 |
| 信息流 / 激励视频 / 网页广告 / 摇一摇广告 | **无法实现** | 只处理勾选应用启动窗口内的官方“跳过”按钮 |
| 网络广告拦截 | **无法实现** | 无 VPN/代理/INTERNET，不拦截任何网络请求 |
| WebView / 自绘 / 游戏引擎 / 纯图片开屏 | **无法实现** | 无障碍节点不可读或没有跳过按钮 |
| 绕过倒计时 / 登录 / 付费 / 权限弹窗 | **无法实现** | 安全边界不绕过，无法确认时放弃 |

## 下载 APK（GitHub Release：v0.4.2）

- 发布页：[GitHub Releases — Haomak1r/SplashSkipper](https://github.com/Haomak1r/SplashSkipper/releases/latest)
- 源码仓库：[https://github.com/Haomak1r/SplashSkipper](https://github.com/Haomak1r/SplashSkipper)
- 下载：`SplashSkipper-v0.4.2.apk`（4,098,042 字节，约 3.9 MB）—— **Release 优化构建**（R8 混淆/压缩 + 资源压缩 + 基线 Profile；使用本机 Android Debug 证书签名，与 v0.1.0/v0.2.0/v0.3.0/v0.3.1/v0.4.0/v0.4.1 为同一证书，可直接侧载安装/覆盖升级；仅用于侧载测试，正式分发前请自行配置正式签名）
- SHA-256：`8cce179c201de80da5919b49c033ae28c3f5316b8549daa2a4855872bfa8c1e9`（Release 同时提供 `SplashSkipper-v0.4.2.apk.sha256`，内容格式为 `<SHA-256>  SplashSkipper-v0.4.2.apk`）
- 测试用 Debug 包（约 28 MB，包含仅 Debug 可见的“模拟开屏广告”测试页与测试规则）不随 v0.4.2 Release 上传，需要时在本地执行 `./gradlew :app:assembleDebug` 生成 `app/build/outputs/apk/debug/app-debug.apk`。
- 安装：`adb install -r SplashSkipper-v0.4.2.apk`，或传到手机用文件管理器安装（覆盖升级包名不变，数据保留）
- 首次使用：全新安装会在首次打开进入 6 步设置向导，按步骤阅读披露并手动开启无障碍服务（Android 13+ 侧载需先“允许受限设置”）、选择应用与模式、按需配置保活；默认所有应用为「仅识别」，**请先用“仅识别（预览）”验证**再开启自动点击。从 v0.4.1 及更早版本覆盖升级且已同意披露的老用户不会看到向导，直接进入首页。
- 旧版本 v0.1.0（Debug APK）、v0.2.0、v0.3.0、v0.3.1、v0.4.0、v0.4.1 仍可在 GitHub Releases 页面查看与下载（v0.4.0 起产品更名为「清屏」）。

> 说明：GitHub Release 中的 APK 由 `app/build/outputs/apk/release/app-release.apk` 重命名得到，内容完全一致（字节数与 SHA-256 已核对）；SHA-256 校验值同时随 Release 的 `.sha256` 资产提供。

### v0.4.2 更新内容

本版本针对真机反馈“B 站 / 5E 等大型应用开屏仍显示读取界面超时 / 界面结构无法读取”重做节点读取策略：**按安全区域裁剪读取 + 放宽预算并改为软限制 + 冷启动容忍**；**不新增任何权限**（权限列表与 v0.4.1 完全一致，仍无 `INTERNET`），不改变“只点官方跳过按钮、危险词否决、安全区域、尺寸限制、敏感页面中止、每会话最多 2 个动作、失败不循环重试”的安全边界：

- **按关注区域裁剪读取（A）**：`NodeExtractor.extract(root, screen, safeRegions)` 接收当前会话 `EffectiveRules.safeRegions`（由协调器在扫描与点击复核时传入）；根节点始终读取；对每个已读取节点的子节点，仅当其屏幕边界与任一安全区域向外扩 8% 屏宽/屏高得到的关注区域相交，或它是敏感控件（`isPassword` / `EditText` 类 / `editable`）时才读取并继续向下，否则整棵子树跳过且不再调用其 `getChild`；祖先链天然包含在读取范围内。快照只包含实际读取的节点，`RuleEngine` 的危险词上下文、安全区域与尺寸等判断完全不变。
- **预算放宽并改为软限制（A）**：`NodeExtractor` 预算从 800 节点 / 25 层 / 50ms / 每节点 64 子节点调整为 **3000 节点 / 40 层 / 300ms / 每节点 200 子节点**；**超限不再失败**：只要根节点已读取，即返回 `ExtractionResult.Success(snapshot, nodeRefs, truncated = true)` 并正常进入评测；只有框架异常或根无效才返回 `Failure`。协调器把 `truncated` 写入 debug 日志短码 `EXTRACTION_TRUNCATED`，**不因此写记录、不标记“可能不支持”**；记录页原因码中文映射补充 `EXTRACTION_TRUNCATED → 界面结构过大，已只读取按钮可能出现的位置`（仅用于 debug / 长按原始详情说明，不单独落库）。
- **冷启动与重试容忍（B）**：`PendingArm` 冷启动复查窗口 600ms → **1500ms**（仍每 100ms 复查）；会话内 root 不可用重试窗口 600ms → **1200ms**（每 150ms 重扫）；提取失败退避保持 `150 → 300 → 600 → 600ms`；**只有连续 2 个会话都因提取异常结束**才标记“可能不支持”（`ExtractionFailureTracker` + `ServiceRuntime` 进程内去重计数，成功提取会重置该包的连续失败计数）并只写一条 `SAFE_ABORT` 记录，单次偶发失败静默结束且不记录、不标记。
- **文档与测试（C）**：README 第 9 节更新节点提取/冷启动策略、第 12 节更新能力边界并新增「不使用无障碍服务的可行性与替代方案」小节；自动化测试扩充至 **270 项**（43 个测试类，新增 `NodeExtractorTest` 8 项，`SkipCoordinatorTest` 2 项，`CoordinatorPoliciesTest` 1 项，`ServiceRuntimeTest` 1 项，并更新 `RecordLabelsTest` 等）；连续 2 次全量无缓存运行通过；lint 0 errors，8 条 warning（依赖版本提示 6 条、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 政策提示 1 条、历史颜色 `ic_launcher_ring` 未引用 1 条）与 1 条 information（`AutoboxingStateCreation`）。

### v0.4.1 更新内容

本版本新增**首次设置向导**，把原先分散在欢迎页、披露页、开启服务页、应用页与设置页的首次配置合并为一次性的 6 步流程；修复一处全量无缓存测试的偶发超时；**不申请任何新权限**（权限列表与 v0.4.0 完全一致，仍无 `INTERNET`），不改变“只点官方跳过按钮、危险词否决、安全区域、尺寸限制、敏感页面中止、每会话最多 2 个动作且最多一次成功点击、失败不循环重试”的安全边界：

- **首次设置向导（A）**：新增 `setup` 路由与 `SetupWizardScreen.kt` / `SetupWizardLogic.kt`；`setupCompleted == false` 时作为起始页，完成后（持久化 `setup_completed = true`）后续启动直达首页。6 步为：欢迎（`img_hero` + 标题「清屏」+“只需这一次设置，之后打开即用”）→ 用途说明与同意（复用 7 节披露全文、必须勾选并经 `acceptConsent` suspend 持久化后才进下一步，包含默认仅识别的说明）→ 开启无障碍服务（复用四态检测、受限设置引导、应用信息页，连接后高亮下一步，未开启可稍后）→ 选择应用与默认模式（「全部应用加入（推荐）」一次 `selectAllForPreview` /「我来选择」内嵌勾选列表；`SegmentedToggle` 仅识别/自动点击，切自动点击弹确认文案，确认后一次原子 `setAllSelectedAutoClick(true)`，显示已选数量）→ 保活与通知（可跳过；常驻通知默认开 + Android 13+ 开启时请求通知权限、拒绝显示说明不阻塞；电池优化「设置为不限制」；自启动管理「去设置」+ 提示；折叠「更多选项」含跳过提示默认开、误触保护实验默认关、磁贴说明）→ 完成（`img_mascot` +「一切就绪」+ 汇总已选应用数/模式/服务状态/保活状态，未完成项用中性色列出并给「去开启」，点击「开始使用」写入 `setupCompleted = true` 并清栈进首页）。顶部显示「第 N / 6 步」与 6 段进度点，底部「上一步 / 下一步」在窄屏或大字体下自动纵向排列不截断；`img_mascot` 被完成页直接引用，消除了此前的未引用资源警告。
- **同意版本与升级兼容（A）**：`AppSettings` 新增持久化 `setupCompleted`；不再因披露版本升级重复弹披露——仅当 `consentVersion < DISCLOSURE_VERSION` 且从未完成向导时才要求重新同意，已完成向导的用户视为继续同意并在后台静默更新 `consentVersion`（重大变更仍通过更新说明告知，披露页与向导同意步骤已补充说明）。老用户升级（DataStore 无 `setup_completed` 且 `consent_accepted == true`）首次启动 v0.4.1 自动写入 `setupCompleted = true` 并静默刷新同意版本，直接进首页、不显示向导且保留原白名单与配置；旧欢迎/披露/服务页面逻辑保留。设置页「关于清屏」新增「重新运行设置向导」按钮：只把 `setupCompleted` 置回 `false` 并进入向导，保留现有设置作为默认值、不清空白名单。
- **稳定性修复（B）**：`SkipCoordinatorTest.nearMissDiagnosticIsSkippedWhenRealCandidateIsHandledLater` 及同类等待异步点击/超时/误触回弹结果的断言改为确定性等待：新增引擎 Handler 屏障 `awaitEngineIdle`（通过 `onPackageStateChanged` 的 `applied` 计数器确认上一条扫描/点击结果消息已处理并已登记延迟重扫后才推进 Robolectric 暂停时钟），以及 `awaitClickRequests`（在真实超时上限内小步推进暂停时钟并重发内容变化事件，释放节流重扫），不再依赖可能竞态的真实 `Thread.sleep`；生产代码的协调策略未改变。
- **测试与文档（C）**：自动化测试扩充至 **258 项**（42 个测试类，新增 `SetupWizardLogicTest` 6 项、`SetupWizardUiTest` 12 项与 `SettingsRepositoryTest` 5 项以及扩充的同意/升级兼容断言）；连续 3 次全量无缓存运行全部通过；lint 0 errors，8 条 warning（依赖版本提示 6 条、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 政策提示 1 条、历史颜色 `ic_launcher_ring` 未引用 1 条）与 1 条 information（`AutoboxingStateCreation`）；README 新增「首次设置向导」小节与 v0.4.1 下载信息。

### v0.4.0 更新内容

本版本完成品牌升级「清屏」、看板娘 UI、按应用统计页、开机自启/保活与实验性误触回弹；**仍不申请 INTERNET**，仅新增下文列出的 5 个可选/普通权限，不改变“只点官方跳过按钮、危险词否决、安全区域、尺寸限制、敏感页面中止、每会话最多 2 个动作且最多一次成功点击、失败不循环重试”的安全边界：

- **品牌与看板娘 UI（A）**：应用名/标题/披露/无障碍描述/磁贴/通知渠道统一为「清屏」；自适应图标改为小清位图前景 + Android 13+ 白色剪影单色层 + 原蓝→青渐变背景；欢迎页使用竖版主视觉 `img_hero` 整页背景与淡蓝渐变遮罩（标题「清屏」+“开屏广告自动跳过，少一点打扰”+“本地运行 · 无需联网 · 只点官方「跳过」按钮”）；首页顶部新增横幅卡（`img_hero_banner`，140dp、圆角 24dp）叠加“今日已跳过 N”大数字与服务状态短句，下一步引导卡右侧增加小清立绘 2.6s 上下浮动动画（遵循系统减弱动画/动画时长为 0）；设置页新增「关于清屏」卡片（小清 + 版本号 + “看板娘：小清（AI 生成插画，doubao-seedream-5.0-pro）”）；记录页/统计页空态使用小清立绘。
- **按 APP 统计与「统计」页（B）**：`RecordsRepository` 新增独立持久化的 `perAppStats`（每包今日/累计拦截与误触回弹次数；今日计数随本地日期翻转清零；与 200 条记录列表独立，淘汰记录不减计数；`clearAll` 一并清零）。底部导航变为 首页 / 应用 / **统计** / 记录 / 设置；统计页包含 `img_hero_banner` 横幅叠加「今日拦截」「累计拦截」「识别次数（含预览）」、从记录页移入的「最近 7 天」柱状图、按累计降序的「按应用」列表（图标+应用名+今日 N 次 / 累计 M 次+误触回弹 K 次小字+相对最大值的细进度条；已卸载应用灰显并标注“已卸载”）以及小清空态。记录页移除 7 天图避免重复，其余筛选与列表不变；CSV 导出保持原有六列不变。
- **开机自启与后台保活（C）**：说明 Android 本身会由系统在开机后重新绑定无障碍服务；在此基础上新增可选的 `KeepAliveService`（`specialUse` 前台服务 + 低优先级常驻通知“清屏运行中 · 今日已拦截 N 次”，带“暂停”动作，`START_STICKY` + `onTaskRemoved` 重建，通知文本更新节流 ≥1s，仅在同意 + 总开关开启 + 常驻通知开关开启且无障碍已连接时运行）、`BootReceiver`（`BOOT_COMPLETED` 后恢复保活；无障碍未开启且已授予通知权限时发“清屏未运行，点此重新开启”提醒）与纯函数 `KeepAlivePolicy` / `BootReceiverPolicy`；设置页新增「开机自启与保活」自检清单（无障碍状态与「去开启」、常驻通知开关默认开、Android 13+ 通知权限可选请求与拒绝说明、电池优化状态与「设置为不限制」系统对话框、ROM 自启动管理「去设置」并回退应用信息页、开机自启说明）。
- **误触跳转回弹（D，实验性，默认关闭）**：新增 `accidentalJumpGuardEnabled` 与设置页「误触保护」开关；开屏启动窗口内若扫描发现前台根窗口切换到常见浏览器/应用商店/购物/短视频等落地页包名（排除目标应用、本应用、默认桌面、`com.android.systemui` 与输入法），自动调用一次 `GLOBAL_ACTION_BACK` 并结束会话，写入新结果 `JUMP_REVERTED`（“已退出误触跳转”，记录源应用包名并新增短字段 `targetPackage` 保存落地页包名），计入源应用 `todayReverted/totalReverted` 统计；每会话最多一次且计入每会话 2 次动作上限。记录页新增独立筛选 chip「误触回弹」（“已跳过”不含它），长按详情显示目标包名；披露文案补充“开启误触保护时仅读取当前前台应用包名（不读取内容）”，`DISCLOSURE_VERSION` 提升到 3（旧同意需重新确认，保留白名单与记录）。
- **测试与文档（E）**：自动化测试扩充至 **235 项**（新增品牌 UI、统计页/按应用统计/淘汰与日期翻转、保活策略/Manifest/通知/设置页自检、误触策略/协调器 BACK 集成与统计等测试；lint 0 errors，9 条 warning 为依赖版本提示、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 的 Play 政策提示、未使用的 `img_mascot` 资源与历史颜色）；README 新增权限与系统限制说明、三栏能力对照表与统计口径说明。

### v0.3.1 更新内容

本版本针对真机反馈“哔哩哔哩（B 站）与 5E 对战平台的开屏广告无法跳过”做了四项修复，不申请任何新权限（仍无 INTERNET），不改变“只点应用官方跳过按钮、危险词否决、尺寸限制、敏感页面中止、每会话最多 2 个动作且最多一次成功点击、失败不循环重试”的边界：

- **安全区域扩展为多个区域（默认右上 + 右下）**：规则模型新增 `safeRegions`（1–8 个归一化矩形，仍为声明式 JSON + RE2/J，`schemaVersion` 仍为 1；兼容旧字段 `safeRegion`）。默认允许两个区域：右上 `x≥0.5, y≤0.3` 与右下 `x≥0.5, 0.60≤y≤0.97`，覆盖穿山甲/优量汇/快手等 SDK 与 B 站开屏常见的右下角跳过按钮；硬门槛、父节点出口与手势派发前复查全部改为“在任一区域内”。**手势降级额外限制**：候选中心 `y > 0.95`（底部系统手势区）或距屏幕左右边缘 `< 2%` 时不派发 `dispatchGesture`，只允许节点点击出口（`ACTION_CLICK`）。
- **识别诊断（不保存屏幕文字）**：`RuleEngine` 会记录被硬门槛拒绝的“疑似跳过按钮”信息（哪条门槛、候选类型、九宫格位置如“右下/左上/中部”）。会话以超时/达到扫描上限/离开前台/熄屏结束且没有任何结果记录时，至多写入一条 `NO_MATCH` 诊断记录（`NEAR_MISS_OUTSIDE_REGION`“发现疑似跳过按钮，但不在允许点击的区域（位置：{九宫格}）”、`NEAR_MISS_TOO_LARGE`、`NEAR_MISS_TOO_SMALL`、`NEAR_MISS_DANGEROUS_CONTEXT`、`WEAK_TEXT_SEEN`“发现只写「跳过」的按钮…”）；若后续扫描真正识别/点击则不再写诊断；没有近距未命中的普通超时仍然静默。记录页与“上次结果”显示中文原因，`WEAK_TEXT_SEEN` 记录行提供“去设置”按钮直达该应用的「更多选项」弹层。
- **应用级“弱文案识别”开关**：每个应用的「更多选项」弹层新增“识别只写「跳过」的按钮”开关（默认关闭）。开启后该应用允许把弱文案（跳过/关闭/×）作为候选，并仅下调该应用的评分阈值以可达（其余安全门槛不变）；弱规则仍须先用「仅识别」完成一次预览确认，之后才会自动点击；开启时重置该应用的预览确认标记。开关持久化在本地并随设置备份导出/导入（备份格式向后兼容旧文件）。
- **补充真实开屏文案格式（保守）**：强规则（文本与描述同步）新增 `跳过•5s` / `跳过 | 5` / `跳过·10` / `跳过｜5秒` 等“跳过 + •/·/|/｜ + 1–30 倒计时”格式，以及 `跳过>` / `跳过›` / `跳过广告 →` 等“跳过/跳过广告 + 箭头”格式；“跳过广告，立即进入”因语义不确定（可能是广告 CTA）未加入；单独的“跳过/关闭/×/Skip/立即跳过/跳过引导”仍不匹配。
- **自动化测试扩充至 208 项**（新增多区域与手势边缘限制、近距未命中诊断与协调器集成、诊断原因码映射、弱文案开关与规则合并、备份兼容、记录页“去设置”、更多选项开关 UI 等测试；lint 0 errors）。

### v0.3.0 更新内容

本版本为“正确性修复 + 体验优化 + 功能扩展”（含数据洞察、自定义识别文案、记录筛选、备份与 CSV 导出、批量操作、快捷设置磁贴等），不改变安全边界（Manifest 仍不申请任何敏感权限，仅新增 MAIN/HOME 的 `<queries>` 声明用于解析默认桌面；快捷设置磁贴只声明由系统持有的 `BIND_QUICK_SETTINGS_TILE` 绑定权限）：

- **记录时间戳改用墙上时钟**：修复记录时间显示为 1970 年的问题；会话定时仍使用 `uptimeMillis`。**旧数据变更说明**：旧版本写入的错误时间戳（单调时钟值，早于 2020-01-01）无法还原，应用在解析本地记录时会自动丢弃这些记录，仅保留有效时间戳记录。
- **冷启动瞬态失败有界重试**：root 尚未就绪时改为 600ms 内重试（窗口事件每 100ms 复查、会话扫描每 150ms 重扫），不再立即“安全中止”；节点提取失败按 150→300→600→600ms 重试，仍失败时按包去重只记录一次并在应用行内提示“可能不支持：界面结构无法读取”。
- **记录降噪**：正常无广告启动、超时、切走、熄屏不再写入“未匹配”；“未匹配”只在达到扫描上限或发现多个相似按钮时出现；每个会话最多一条结果记录。
- **点击复核更准确**：只有真正读到目标应用界面并确认候选消失才升级为“点击后按钮消失”；root 为空或已切走时保持“点击已派发”。手势结果改为等待系统回调（800ms 超时按已派发/结果未知处理），新增“手势被系统取消”。
- **跨会话竞态隔离**：旧会话的迟到结果不会取消新会话的扫描与超时消息。
- **扫描退避**：无候选时按 150/150/300/600/1000ms 退避，静态无广告页面 7 秒内约扫描 10 次（原为 45 次）；同包 content-changed 重置退避。
- **冷却只针对真实点击**：仅点击尝试后冷却 ≥5 秒，其他结束只做约 0.8 秒重入防抖；超时后约 1 秒内重新进入即可重新布防。
- **手势降级可达且安全**：节点点击返回 false 后 150ms 重扫，确认同一候选位置稳定才用新坐标派发一次手势；每会话动作总数仍不超过 2 次；不稳定/消失/超时/离开均写入 `CLICK_FAILED(GESTURE_NOT_CONFIRMED)`。
- **从桌面返回可重新识别**：新增默认桌面离开信号（仅接收桌面的窗口切换事件，不读取桌面内容）；披露文案同步更新并将 `DISCLOSURE_VERSION` 提升到 2，旧版本同意需重新确认（保留白名单与记录）。
- **界面与交互优化**：首页改为“下一步”单按钮引导；统计改为“今日已跳过/累计已跳过/已选择应用”（识别次数作为次要小字）；应用列表已选置顶、已卸载分组、弱规则上传预览匹配后行内提供“开启自动点击”、支持搜索清除与全部空态；记录页逐条懒加载并支持长按查看/复制原始代码；设置页文案去技术化并把技术内容收进可折叠“技术细节”；披露页区分“同意”与“查看”两种模式并修复清栈后返回键重新露出披露页的问题；读屏语义（整行开关/复选、状态卡自动播报）、服务状态“正在确认服务状态…”中性过渡态、应用列表刷新状态模型、保存失败 Snackbar、撤回同意结构化结果与按钮底部文案适配（大字体/窄屏/横屏）一并完善。
- **点击结果看门狗与引擎线程执行（第 2 轮加固）**：`ACTION_CLICK` 等跨进程调用与 `dispatchGesture` 整体移到引擎线程执行，手势回调与 800ms 超时也绑定引擎 Handler，主线程不再执行点击/手势 Binder 调用；新增可配置的 3 秒点击结果看门狗（`CLICK_RESULT_WATCHDOG_MS`），若回调未到达或执行器抛异常，会复位点击在途状态、结束会话并写入一条 `CLICK_FAILED(CLICK_RESULT_UNKNOWN)`（界面显示“未收到点击结果，已超时放弃”），确保引擎不会永久停摆；新增 token 机制区分迟到/重复结果，不会重复写记录或干扰新会话调度。
- **数据层并发与持久化加固**：`SettingsRepository` 的读取-修改-写入在 DataStore `edit {}` 原子事务内完成并由仓库互斥按调用顺序串行，引擎线程的 `enqueueMarkPreviewMatched` 不会覆盖 UI 同时修改的 `autoClick/selected`；新增测试固定“今日/累计已跳过”与识别计数在进程重启后保留、200 条记录淘汰最旧记录时累计数不减少、记录写入失败同一失败连续段只提示一次且成功写入后复位。
- **服务生命周期加固**：`onServiceConnected` 幂等释放旧的协调器/广播接收器并复位 `filterApplyFailed`，首次设置快照到达后应用真实事件过滤；重新开启服务且过滤设置成功后，“事件过滤设置失败”提示会自动消失。
- **应用图标升级**：自适应图标背景改为品牌蓝→青的纯矢量渐变，前景为“倒计时圆环 + 双快进跳过符号”并全部落在 66/108 安全区内；新增 Android 13+ `monochrome` 主题图标层与 `ic_launcher_round.xml`，`roundIcon` 指向独立圆形图标资源；无任何新依赖与位图。
- **跳过反馈 Toast（第 3 轮功能扩展 A）**：新增设置项 `skipToastEnabled`（默认开启；设置页“反馈”分组“跳过时显示提示”可关闭）。仅在复核确认“点击后按钮消失”时提示“已跳过「应用名」的开屏广告”；预览匹配提示“已识别到「应用名」的跳过按钮（仅识别，未点击）”，弱规则首次识别提示“已识别到「应用名」的跳过按钮，确认记录后可开启自动点击”；点击已派发、未匹配、安全中止、点击失败等结果保持静默。纯文本策略 `SkipToastPolicy` 在引擎线程生成文本，应用名只对白名单应用通过 PackageManager 解析（失败回退包名），再由主线程 Handler 调用系统 `Toast` 显示；不读取、不展示任何屏幕文字。
- **首页数字动效（B）**：`今日已跳过` / `累计已跳过` 数字变化使用 `AnimatedContent`（250ms 淡入淡出 + 纵向滑动），统计卡片配合 `animateContentSize` 平滑过渡；遵循系统“动画时长缩放 / 移除动画”设置，关闭动画时直接切换；未引入新依赖。
- **应用列表“上次结果”（C）**：每行在应用名下方显示由本地记录推导的最近一次结果摘要，如“上次：已跳过 · 今天 08:12”“上次：安全中止 · 12月20日”“上次：点击已派发 · 昨天 21:40”，无记录显示“尚未记录”；未匹配显示具体原因（如“上次：启动窗口内未发现跳过按钮 · 昨天 21:40”）；复用记录页中文原因映射，由 ViewModel 从最近 ≤200 条记录按包名取最新一条派生，相对日期在组合时按 `LocalDate.now()` 实时计算。
- **受限设置一键打开应用信息页（D）**：开启无障碍服务页与设置页的受限设置引导卡新增“打开本应用的应用信息页”按钮（`ACTION_APPLICATION_DETAILS_SETTINGS` + `package:` URI），引导文案更新为三步；若系统无法打开则通过 Snackbar 提示手动路径“设置 → 应用 → 查看全部应用 → 清屏”。
- **快捷设置磁贴（E）**：新增 `SkipTileService` 快捷设置磁贴（声明系统持有的 `BIND_QUICK_SETTINGS_TILE` 绑定权限，不向用户申请任何权限、不保活）；`TileStatePolicy` 四态：未同意→“未设置”（点击打开主界面），总开关关闭→“已暂停”，总开关开启且服务运行→“已开启”，总开关开启但服务未连接→“服务未运行”；点击仅切换并持久化总开关，不直接操作无障碍服务；`onStartListening` / `onTileAdded` 读取最新状态，停止监听/移除/销毁时取消协程收集；设置页“反馈”分组补充添加磁贴说明。
- **规则强文案变体（F）**：`rules.json` 的 `strongText` 追加 6 条保守正则（`跳过此/本广告`、`跳过（开屏/启动）广告` 及带空格/括号/1–30 倒计时的形式、`跳过 N 秒 广告`、`Skip Ad ›/»/→`、`Skip >/›/»/→`），并同步写入 `descriptions`；`minScore`、安全区域、危险词以及“跳过 / 关闭 / × / Skip / 立即跳过 / 跳过引导”等弱文案保持不匹配。
- **最近 7 天跳过统计图（第 4 轮 A）**：记录页顶部新增“最近 7 天”卡片，用 Compose `Canvas` 绘制 7 根柱子（无图表库）：柱高按窗口内最大值等比缩放，今天用主题主色高亮、其余用柔和主色，柱顶显示非零次数，柱下方标星期（今天标“今天”）；标题右侧显示“共跳过 N 次”，空数据显示低调的空柱与“还没有跳过记录”，底部注明“基于最近 200 条记录统计”；整个图表合并为一个无障碍语义节点，`contentDescription` 为“最近 7 天跳过统计：周三 2 次，…，共 5 次”。纯函数 `buildWeeklySkipStats(records, today)` 只统计 `CLICK_VERIFIED_GONE`，窗口为含今天在内的最近 7 天，正确处理跨月、跨年、闰年 2 月 29 日，窗口外/未来记录与 0 条日期自动补 0。
- **应用专属“自定义识别文案”（第 4 轮 B）**：每个应用行新增 48dp“更多选项”图标按钮（`contentDescription = "更多选项：{应用名}"`），打开「{应用名}」的更多选项弹层：可为单个应用添加最多 5 条自定义文案（先 trim、长度 1–16 字符、禁止控制字符、按归一化结果去重、空列表等价于未设置），已添加项以可删除 chip 展示，输入不合法或达到上限时在弹层内显示提示文本（不弹 Toast），保存后立即写入 `SettingsRepository`（DataStore apps JSON）并更新内存状态。引擎把该应用的自定义文案归一化后用 RE2/J `Pattern.quote` 编译为**弱规则字面量**（整串匹配文本与 contentDescription），命中时 `isWeak = true`、`ruleId = custom-text-1..5`（不含用户原文）；沿用现有 `ActionGate`，因此自动点击前必须先有一次「仅识别」预览确认（`WEAK_RULE_NEEDS_PREVIEW`），新增自定义文案会重置该应用的弱规则预览确认标记；只对该应用生效，危险词/排除词、安全区域、尺寸、敏感页面中止等硬门槛不变；`rules.json` 与回退逻辑不受影响。
- **记录页按结果筛选（第 4 轮 C）**：在统计图与列表之间新增一行可横向滚动的 `FilterChip`：`全部` / `已跳过`（`CLICK_VERIFIED_GONE`）/ `仅识别`（`MATCH_ONLY`）/ `已点击`（`CLICK_DISPATCHED`）/ `未成功`（`CLICK_FAILED`、`SAFE_ABORT`、`NO_MATCH`）。筛选先于按天分组执行，没有结果的日期标题不显示；筛选后为空显示“没有符合条件的记录”与“清除筛选”按钮；筛选状态用 `rememberSaveable` 保存（切换底部标签后不丢），列表 key 保持稳定、仍逐条懒加载；顶部统计、7 天统计图与页脚仍基于全部记录。
- **设置备份与恢复（第 5 轮 A）**：设置页新增“备份与恢复”分组，使用系统 Storage Access Framework 文件选择器（`CreateDocument("application/json")` / `OpenDocument()`，**不申请任何存储权限**）。“导出设置”生成 `SplashSkipper-settings-YYYYMMDD.json`，内容仅包含 `format`（`splash-skipper-settings`）、`version`（1）、`masterEnabled`、`skipToastEnabled` 与每个应用的 `selected` / `autoClick` / `everMatchedInPreview` / `customTexts`，**不包含同意状态、同意版本、引导标记或记录**。“导入设置”读取后严格校验（JSON 结构、format/version、字段缺失/未知字段、类型不允许字符串冒充数字/布尔、包名格式、最多 500 个应用、256KB 大小上限、自定义文案复用 `CustomTextRules` 校验），任何不合法都不修改任何状态并 Snackbar 提示“文件格式不正确，未做任何修改”；合法时弹出确认对话框显示将导入的应用数、已勾选数与自动点击数量及将覆盖当前设置的提示，确认后通过一次 DataStore `edit {}` 原子写入并保留当前同意状态与记录；导入时所有应用的 `everMatchedInPreview` **一律重置为 false**（新环境必须重新完成预览确认），弹层/说明与 README 均明确告知。
- **导出处理记录为 CSV（第 5 轮 B）**：记录页“结果说明”卡片下方新增“导出记录”按钮，使用 `CreateDocument("text/csv")` 生成 `SplashSkipper-records-YYYYMMDD.csv`（同样不需要存储权限）。列为 `时间,包名,结果,候选类型,规则ID,原因代码`：时间用本地 `yyyy-MM-dd HH:mm:ss`，结果与候选类型复用现有中文标签（缺失留空），规则 ID 与原因代码保留原始代码；严格按 RFC 4180 转义（含逗号/引号/CR/LF 的字段加双引号并把 `"` 写成 `""`），每行（含表头与最后一行）以 `\r\n` 结尾；按时间戳倒序导出（最新在前，与存储/显示顺序一致）。空记录也能导出（只有表头）。文件写入时在开头添加 UTF-8 BOM（`\uFEFF`）以便 Excel 正确识别中文，纯函数 `buildRecordsCsv` 本身返回不含 BOM 的标准 CSV；写入失败 Snackbar 提示“导出失败，请重试”。不导出任何界面原文（记录本身也不包含）。
- **应用列表批量操作（第 5 轮 C）**：应用管理页“已选 N”下方新增三个紧凑文字按钮：`全选（仅识别）`（对当前全部可启动应用一次原子写入 `selected=true, autoClick=false`，不弹确认）、`全部设为仅识别`（确认文案“将所有应用的自动点击关闭，只保留识别与记录？”，把所有已选择应用的 `autoClick` 设为 false，保留选择状态、自定义文案与 `everMatchedInPreview`）、`清空选择`（确认文案“将取消全部已选择的应用，并停止处理它们。记录不会被删除。”，取消全部选择并停止处理）。三项操作均通过 `SettingsRepository` 新方法在单次 DataStore `edit {}` 内原子完成，失败沿用“保存失败，请重试”；列表加载中、出错或为空时三个按钮不可用。
- **自动化测试扩充至 189 项**（含 Robolectric 驱动的真实 `SkipCoordinator` 集成测试、`ShadowToast` 提示集成测试、`ClickExecutor` 线程归属测试、磁贴 Manifest/状态策略测试、7 天统计与自定义文案/筛选/备份/CSV/批量操作纯逻辑测试及 Compose UI 测试）。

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
        │   ├── AndroidManifest.xml               # 权限仅 RECEIVE_BOOT_COMPLETED/FOREGROUND_SERVICE/FOREGROUND_SERVICE_SPECIAL_USE/POST_NOTIFICATIONS/REQUEST_IGNORE_BATTERY_OPTIMIZATIONS；<queries> MAIN/LAUNCHER + MAIN/HOME；无障碍服务/磁贴/KeepAliveService(specialUse)/BootReceiver 声明
        │   ├── assets/rules.json                 # 静态规则包（schemaVersion=1）
        │   ├── res/drawable/ic_launcher_background.xml # 自适应图标蓝→青矢量渐变背景
        │   ├── res/drawable/ic_tile_skip.xml     # 快捷设置磁贴 24dp 双快进矢量图标
        │   ├── res/drawable-nodpi/               # 看板娘图片：img_hero.webp / img_hero_banner.webp / img_mascot.webp / img_mascot_small.webp（AI 生成，doubao-seedream-5.0-pro）
        │   ├── res/mipmap-xxxhdpi/               # ic_launcher_foreground.png（小清脸部前景）与 ic_launcher_monochrome.png（白色剪影）
        │   ├── res/mipmap-anydpi*/               # ic_launcher.xml 与 ic_launcher_round.xml（位图 foreground/monochrome + 渐变背景）
        │   ├── res/xml/accessibility_service_config.xml
        │   ├── res/xml/data_extraction_rules.xml # 禁止云备份与设备间迁移
        │   ├── res/values*/                       # 字符串（清屏/无障碍描述/通知渠道名）、主题、颜色
        │   └── java/com/example/splashskipper/
        │       ├── SplashSkipperApplication.kt
        │       ├── MainActivity.kt
        │       ├── di/AppContainer.kt             # 手动依赖注入（UI 与服务同进程共用）
        │       ├── data/
        │       │   ├── AppSettings.kt             # DataStore：同意(v3)、setup_completed（老用户自动迁移+同意版本静默刷新）、总开关、跳过提示开关、常驻通知保活开关(默认开)、误触保护开关(默认关)、白名单、每应用预览/自动/自定义文案/弱文案开关、规则版本；init 迁移、导入/批量/全选自动点击原子写入
        │       │   ├── CustomTextRules.kt         # 纯 Kotlin：应用自定义识别文案的 trim/长度/控制字符/去重/上限 5 条校验与清洗
        │       │   ├── SettingsBackup.kt          # 纯 Kotlin：设置备份 JSON 导出 toJson、严格校验 parse（不含同意/记录，导入重置预览标记）
        │       │   ├── RecordFactory.kt           # 纯 Kotlin 记录工厂（墙上时钟时间戳，可单测）
        │       │   ├── RecordsRepository.kt       # DataStore：最多 200 条最小记录（含诊断原因码/九宫格区域/误触目标包名）、今日/累计已跳过与识别计数、独立 perAppStats（今日/累计拦截与误触回弹）、写入失败提示流
        │       │   └── AppListRepository.kt       # MAIN/LAUNCHER 查询可启动应用、MAIN/HOME 解析默认桌面；按密度像素缓存图标
        │       ├── engine/                        # 纯 Kotlin，无 Android 依赖，JVM 可测
        │       │   ├── Models.kt                  # IntRect / ScreenInfo / UiNode / UiSnapshot
        │       │   ├── TextNormalizer.kt          # NFKC、去零宽、小写、空白折叠、截断
        │       │   ├── SessionTracker.kt          # 启动会话状态机（冷却/防抖、手势预算、桌面离开、内容布防）；markJumpRevertAttempted 每会话一次误触回弹并计入 2 次动作预算
        │       │   ├── CoordinatorPolicies.kt     # PendingArm(1500ms)/提取重试/连续两会话失败计数/复核/手势结果/退避/降噪/跨会话策略
        │       │   ├── CompiledRules.kt           # EffectiveRules / CompiledRules（RE2/J 编译，safeRegions 多区域）；withCustomTexts 追加单应用自定义弱规则字面量；withUserWeakText 应用级弱文案开关
        │       │   ├── RuleEngine.kt              # 硬门槛优先 + 信号评分 + 出口解析 + 近距未命中诊断（NearMiss，不含屏幕文字）；自定义文案/弱文案命中为弱规则
        │       │   ├── ActionPolicy.kt            # 预览/自动策略 + 单动作点击规划（INITIAL / GESTURE_DOWNGRADE）
        │       │   ├── CoordinatorPolicies.kt     # 另含 GestureSafetyPolicy：底部 5% 与左右 2% 边缘不做手势
        │       │   ├── SkipToastPolicy.kt         # 纯文本策略：哪些结果/原因显示哪种跳过反馈提示
        │       │   ├── TileStatePolicy.kt         # 纯策略：快捷设置磁贴四态与点击后的总开关目标状态
        │       │   ├── KeepAlivePolicy.kt         # 纯函数：KeepAlivePolicy（是否运行保活前台服务）、BootReceiverPolicy（开机决策）、NotificationUpdateThrottle（≥1s 节流）
        │       │   └── AccidentalJumpPolicy.kt    # 纯函数：常见浏览器/商店/购物/短视频落地页白名单与排除项、启动窗口判断
        │       ├── rules/
        │       │   ├── RulePack.kt                # @Serializable DTO、严格 JSON 校验、保守回退规则
        │       │   └── RuleRepository.kt          # 读取 assets/rules.json，失败回退内置保守规则
        │       ├── service/
        │       │   ├── SkipAccessibilityService.kt
        │       │   ├── SkipCoordinator.kt         # 单线程引擎 actor：会话/退避扫描/记录/手势降级/复核/点击结果看门狗/跳过提示/近距未命中诊断落库
        │       │   ├── SkipFeedback.kt            # SkipFeedbackNotifier 接口 + AndroidSkipToastNotifier（主线程显示系统 Toast）
        │       │   ├── SkipTileService.kt         # 快捷设置磁贴：读本地设置与服务状态、点击仅切换总开关
        │       │   ├── KeepAliveService.kt        # specialUse 前台保活服务：低优先级常驻通知、暂停动作、START_STICKY、onTaskRemoved 重建、通知文本节流更新
        │       │   ├── KeepAliveController.kt     # 进程内控制器：按 KeepAlivePolicy 随设置与服务连接状态启停保活服务（Application 创建）
        │       │   ├── BootReceiver.kt            # BOOT_COMPLETED 广播：按 BootReceiverPolicy 恢复保活或发“清屏未运行，点此重新开启”
        │       │   ├── CoordinatorGateway.kt      # 协调器与无障碍服务/PackageManager 的窄接口（含白名单应用名解析、performGlobalBack，可注入假实现测试）
        │       │   ├── NodeExtractor.kt           # 按安全区域外扩 8% 裁剪读取 + 敏感控件任意位置；软预算 3000 节点/40 层/300ms/200 子节点，超限返回 Success(truncated=true)
        │       │   ├── ClickExecutor.kt           # 引擎线程单动作执行 + 异步手势回调（onCompleted/onCancelled/800ms 超时）
        │       │   ├── AccessibilityStatus.kt     # 系统是否已启用本服务；服务四态（含“正在确认服务状态…”）
        │       │   ├── ScreenMetrics.kt
        │       │   └── ServiceRuntime.kt          # 服务 WeakReference、connected、unsupportedPackages（连续 2 次提取失败才标记）、filterApplyFailed
        │       ├── diagnostics/Diagnostics.kt     # 仅输出短代码的 debug 日志
        │       └── ui/
        │           ├── SplashSkipperRoot.kt       # 导航：起始 setup（setupCompleted==false）或主界面；保留欢迎/披露(同意|查看)/开启服务页面 + Snackbar；设置页重新运行向导入口
        │           ├── AppViewModel.kt            # UiState/AppListState、确认态、可取消刷新、撤回同意结果；setupCompleted 写入、全选自动点击、SAF 设置导入/导出与 CSV 导出读写、批量操作
        │           ├── UiLogic.kt                 # 纯逻辑：首页下一步/总开关副标题/运行副状态/应用列表空态
        │           ├── SetupWizardLogic.kt        # 纯逻辑：起始路由、第 N / 6 步标签、已选模式/全选自动点击判定、服务短标签、完成页汇总与待办判定
        │           ├── SnackbarMessage.kt
        │           ├── DisclosureText.kt          # 独立披露全文（版本 3，含误触保护仅读前台包名说明）+ CONSENT_VERSION_NOTE（同意版本静默刷新与重大变更更新说明）
        │           ├── SystemSettingsNavigator.kt # 打开无障碍/通用设置、应用信息页、ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS、ROM 自启动管理 Intent、电池优化/通知权限状态查询
        │           ├── components/Common.kt       # 自适应按钮/分段开关/统计行（数字 AnimatedContent 动效）、状态徽章、RecordRow（中文映射+长按）、受限设置引导卡
        │           ├── components/Mascot.kt       # 看板娘小清图片 MascotImage / FloatingMascot（2.6s 浮动，遵循系统动画缩放）
        │           ├── components/AppStats.kt     # 按应用统计纯函数 buildAppStatRows / appStatProgressFraction
        │           ├── components/RecordFormatting.kt / RecordLabels.kt / RecordListBuilder.kt / RecordSummary.kt / RecordFilter.kt  # 时间格式、中文映射、分组、应用行“上次结果”、记录结果筛选（含误触回弹）
        │           ├── components/WeeklySkipStats.kt / WeeklySkipChart.kt  # 最近 7 天统计纯函数 + Compose Canvas 柱状图卡片（显示于统计页）
        │           ├── components/RecordsCsv.kt   # RFC 4180 CSV 生成纯函数 buildRecordsCsv、BOM 常量与导出文件名
        │           ├── screens/SetupWizardScreen.kt # 首次设置向导 6 步：欢迎/同意/无障碍/应用与模式/保活与更多选项/完成（img_mascot+汇总）
        │           ├── screens/OnboardingScreens.kt # 旧欢迎页（img_hero 背景）/披露/开启无障碍服务页面（保留复用，含同意版本说明）
        │           ├── screens/HomeScreen.kt      # 首页：img_hero_banner 横幅+今日已跳过、下一步引导+浮动小清、三统计卡、最近记录
        │           ├── screens/AppsScreen.kt      # 应用列表、行内“更多选项”自定义文案/弱文案开关弹层、上次结果、批量操作按钮与确认弹窗
        │           ├── screens/StatsScreen.kt     # 统计页：横幅三数字、7 天图、按应用列表（进度条/已卸载/误触回弹）、小清空态
        │           ├── screens/RecordsScreen.kt   # 统计卡、导出记录按钮、结果筛选 chips（全部/已跳过/仅识别/已点击/误触回弹/未成功）、记录列表（7 天图已移至统计页）
        │           └── screens/SettingsScreen.kt  # 无障碍服务、受限设置、同意与隐私、反馈、开机自启与保活自检清单、误触保护、本地记录、备份与恢复、规则与隐私、关于清屏（含重新运行设置向导）、帮助
        ├── debug/
        │   ├── AndroidManifest.xml                # 注册 Debug 专用模拟开屏页面
        │   └── java/.../debug/FixtureActivity.kt  # 模拟开屏广告（仅用于真机验证，不代表任何真实 App）
        └── test/java/com/example/splashskipper/
            ├── data/FakeDataStore.kt（测试替身）+ RecordFactoryTest.kt / RecordsRepositoryTest.kt / SettingsRepositoryTest.kt / CustomTextRulesTest.kt / SettingsBackupTest.kt
            ├── engine/TestFixtures.kt
            ├── engine/RuleEngineTest.kt
            ├── engine/SessionTrackerTest.kt
            ├── engine/ActionPolicyTest.kt
            ├── engine/CoordinatorPoliciesTest.kt / SkipToastPolicyTest.kt / TileStatePolicyTest.kt / KeepAlivePolicyTest.kt / AccidentalJumpPolicyTest.kt
            ├── rules/RulePackValidatorTest.kt
            ├── service/SkipCoordinatorTest.kt / NodeExtractorTest.kt / ClickExecutorTest.kt / ServiceRuntimeTest.kt / SkipTileServiceManifestTest.kt / KeepAliveServiceManifestTest.kt  # Robolectric 协调器集成/裁剪提取/线程/运行时/磁贴与保活 Manifest/通知测试
            ├── ui/UiLogicTest.kt / SystemSettingsNavigatorTest.kt / BrandUiTest.kt / StatsScreenUiTest.kt / KeepAliveSettingsUiTest.kt / SetupWizardLogicTest.kt / SetupWizardUiTest.kt
            ├── ui/components/RecordListBuilderTest.kt / RecordLabelsTest.kt / RecordSummaryTest.kt / WeeklySkipStatsTest.kt / RecordFilterTest.kt / RecordsCsvTest.kt / AppStatsTest.kt
            └── ui/DisclosureBackStackUiTest.kt / AppsStatesUiTest.kt / ComposeUiSmokeTest.kt / HomeStatsUiTest.kt / RestrictedSettingsGuideUiTest.kt / AppsCustomTextUiTest.kt / RecordsScreenUiTest.kt / SettingsBackupUiTest.kt / AppsBatchActionsUiTest.kt  # Robolectric Compose UI 测试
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
| 测试依赖 | Compose `ui-test-junit4`（BOM 2024.12.01）、`ui-test-manifest`（仅 Debug）、Robolectric 4.14.1（让 Compose UI 测试在 JVM 上运行，无需真机/模拟器）；首次运行 Robolectric 需联网下载 `android-all-instrumented`（Maven Central） |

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
# JVM 单元测试（RuleEngine / SessionTracker / 协调策略 / 规则校验 / 策略与记录仓库 / UI 纯逻辑 / Robolectric Compose UI 测试）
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

Debug 构建会自动为“清屏”自身注入与示例 `com.example.fixture` 相同的测试专属规则（仅在 `BuildConfig.DEBUG` 下生效），用于测试内置模拟开屏页；Release 不注入。

---

## 4. 安装 APK

1. 使用 Android Studio 或命令行构建；或直接安装（推荐 Release 优化包）：
   ```bash
   adb install -r app/build/outputs/apk/release/app-release.apk
   # 或测试用 Debug 包（含模拟开屏页）
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
2. 也可把 APK 传到手机，用文件管理器/浏览器点击安装（需要允许“安装未知应用”）。
3. 首次启动后按 6 步设置向导完成：欢迎 → 阅读独立披露并勾选同意 → 在系统无障碍设置中手动开启服务（可稍后）→ 全部应用加入/自己勾选并选择默认模式（默认仅识别）→ 按需配置保活与通知（可跳过）→ 完成页点「开始使用」。完成后再次打开直接进入首页；老版本已同意用户覆盖升级不会看到向导。需要重走流程时在「设置 → 关于清屏 → 重新运行设置向导」进入（保留现有设置）。

> 注意：Release 构建已启用 R8/资源压缩，但为便于侧载测试，`signingConfig` 仍使用本机 debug 证书（与之前 Debug 包同一证书，可直接覆盖升级）；正式分发前请在 `app/build.gradle.kts` 中配置自己的正式签名 keystore。

---

## 5. 无障碍开启步骤

1. 打开本应用，完成欢迎页和独立的“无障碍服务用途说明”页面（需主动勾选并点击“同意并去开启”）。
2. 系统会自动跳到“无障碍”设置；在“已下载的应用 / 已安装的服务”中找到 **清屏**。
3. 点击进入并打开开关，按系统提示确认。
4. 返回本应用，首页“服务状态”应显示 **正在运行**。
5. 若显示 **未授权**：尚未同意披露或尚未在系统设置中开启无障碍服务。
6. 若显示 **已授权但未运行**：系统列表中已开启但服务尚未连接/被系统停止，请尝试在系统设置中关闭再重新开启无障碍服务，或重启手机后重试。

本应用不会自动开启或绕过系统无障碍设置。

### 快捷设置磁贴（可选，随时暂停/恢复）

“设置 → 反馈”分组内也提供添加磁贴的提示：下拉通知栏 → 编辑快捷开关（铅笔图标）→ 把「清屏」磁贴拖到快捷设置中。

- **不是保活手段**：磁贴服务 `SkipTileService` 只在系统快捷设置面板可见/监听期间读取本地设置与服务连接状态并在点击时写一次总开关；它自身不运行前台服务、不使用通知/悬浮窗/后台保活，也不会启动或停止无障碍服务（应用的「常驻通知与保活」是独立的可选功能，见第 7 节）。移除磁贴或停止监听时立即取消协程收集。
- **不申请任何权限**：Manifest 中的 `android.permission.BIND_QUICK_SETTINGS_TILE` 是由系统持有、仅用于限定谁能绑定磁贴服务的声明（系统在绑定磁贴时校验），不会向用户弹出授权请求，也不是普通应用权限。
- **四种状态**：
  - 尚未同意披露 → 副标题“未设置”（未激活），点击磁贴会打开本应用主界面；
  - 总开关已关闭 → 副标题“已暂停”（未激活）；
  - 总开关开启且无障碍服务已连接 → 副标题“已开启”（已激活）；
  - 总开关开启但无障碍服务未连接/未运行 → 副标题“服务未运行”（已激活，提示你去系统设置检查服务）。
- **点击行为**：已同意时仅将总开关在开/关之间切换并持久化到本地 DataStore（与首页总开关同一数据），随后刷新磁贴；不会直接开启/关闭系统无障碍服务，也不会清除白名单、记录或同意状态。
- **状态更新**：`onTileAdded`、`onStartListening` 读取最新状态；监听期间合并订阅设置流与服务连接状态；`onStopListening`、`onTileRemoved`、`onDestroy` 取消订阅并释放作用域，不留下监听或协程泄漏。
- 不同厂商 ROM 的快捷设置面板编辑方式略有差异；若桌面未提供磁贴入口，不影响无障碍服务本身的使用。

---

## 6. Android 13+ 受限设置（侧载 APK）

Android 13 及以上，通过浏览器/文件管理器等侧载安装的 APK 默认不能开启无障碍服务，开关可能灰显、自动弹回或提示“受限设置 / 为了安全，此设置目前不可用”。应用内“开启无障碍服务”页和“设置”页提供了三步文字引导，并提供“打开本应用的应用信息页”按钮（`ACTION_APPLICATION_DETAILS_SETTINGS` + `package:` URI）直达“应用信息”页；若系统无法打开该页面，会通过 Snackbar 提示手动路径“设置 → 应用 → 查看全部应用 → 清屏”：

1. 先在系统无障碍列表里尝试打开“清屏”，看到受限提示后点“知道了 / 确定”（必须先触发一次）。
2. 点击“打开本应用的应用信息页”（或手动：系统设置 → 应用 → 查看全部应用 → 找到“清屏”）。
3. 在应用信息页点击右上角 ⋮（部分机型在页面底部或“更多”中）→ 选择 **允许受限设置**，并按提示验证锁屏密码（部分国产系统显示为“信任该应用”）。
4. 返回本应用，再次前往无障碍设置开启服务。

Android 15/16 的增强确认模式流程类似。若设备开启了“高级保护模式”（Advanced Protection Mode），非无障碍工具类的无障碍服务可能被系统直接禁止或撤销，此时本应用无法工作；本应用不会尝试绕过这些限制。

---

## 7. 开机自启、后台保活与国产 ROM 限制说明

**原理**：无障碍服务一旦在系统设置中开启，**Android 系统会自动在开机后重新绑定它，并在进程被杀后重新拉起服务**——这是系统机制，不需要应用自己“自启”。但在国产 ROM 上，“自启动管理”未放开、电池优化未忽略、或一键清理时，系统可能延迟重连甚至关闭服务。因此清屏采取以下**合规、无对抗**的可选措施（不会 Root、Hook、静默修改系统设置或对抗系统清理）：

1. **`KeepAliveService`（「常驻通知与保活」，默认开启，可在设置中关闭）**：`foregroundServiceType="specialUse"` 的前台服务，显示低优先级常驻通知「清屏运行中 · 今日已拦截 N 次」（点击打开应用，带“暂停”动作 = 关闭总开关）。仅当“同意 + 总开关开启 + 常驻通知开关开启 + 无障碍服务已连接”时运行；关闭总开关、撤回同意或关闭开关时停止。使用 `START_STICKY`，`onTaskRemoved` 时尝试用 `startForegroundService` 重新启动自身（Android 12+ 后台启动 FGS 受限，失败则捕获并放弃、不重试）；拦截次数变化时更新通知文本（节流 ≥1s）。它只提升本进程优先级，不直接启动/停止无障碍服务，也不读取任何界面内容。
2. **`BootReceiver`（`RECEIVE_BOOT_COMPLETED`）**：开机完成后若满足条件则启动 `KeepAliveService`；并检查无障碍服务是否已在系统列表中启用——若未启用且通知权限已授予，则发一条普通通知「清屏未运行，点此重新开启」（点击打开应用）。决策逻辑为纯函数 `BootReceiverPolicy`。
3. **设置页「开机自启与保活」自检清单**：无障碍服务（运行中 / 未开启 →「去开启」）；常驻通知与保活开关（默认开）；电池优化（已忽略 / 未忽略 →「设置为不限制」调用 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 系统对话框，失败回退应用信息页）；自启动管理（小米/红米、华为/荣耀、OPPO、vivo、三星等，无法可靠检测，提供「去设置」尝试打开常见自启动管理页，失败回退应用信息页）并提示“请在系统里允许清屏自启动、后台运行，并在最近任务中锁定清屏”；以及开机自启说明“无障碍服务由系统在开机后自动重新连接，清屏会在开机后同时恢复常驻通知以确保尽快工作”。
4. **Android 13+ 通知权限（`POST_NOTIFICATIONS`，可选）**：在打开常驻通知开关时请求；**拒绝后保活服务仍运行，只是常驻通知不可见**，界面会显示“通知权限：未授权（拒绝后保活服务仍运行，但常驻通知不可见）”。

**ROM 限制**：MIUI/HyperOS、ColorOS、OriginOS、EMUI/MagicOS、HarmonyOS（兼容 Android 应用版本）等可能在省电、隐私保护、重启或清理后台时关闭无障碍服务，或对“侧载 + 无障碍”弹出安全提示。如果首页显示“已授权但未运行”，请：
1. 在系统无障碍设置中关闭再重新开启本服务；
2. 在设置页「开机自启与保活」中开启常驻通知、点击“设置为不限制”忽略电池优化；
3. 在「自启动管理」中允许清屏自启动与后台运行，并在最近任务中锁定清屏（不同品牌路径不同）；
4. 重新打开本应用确认状态。

已知限制：如果无障碍服务被系统停用后仍处于“系统列表已开启”状态但未重新绑定，界面会如实显示“已授权但未运行”，不会假装正在工作；前台服务也可能被系统或用户强杀，无法保证 100% 存活。HarmonyOS NEXT 不运行 Android APK，不在支持范围内。

---

## 8. 推荐验证流程：先用“仅识别（预览）”

1. 在“应用”页搜索并勾选要处理的应用；**新勾选的应用默认是“仅识别”**（按钮文案为“仅识别 / 自动点击”，旧称“仅识别（预览）”），只识别、不点击。已选择的应用自动置顶；支持“仅看已选择”筛选和搜索清除；从系统设置返回时自动刷新列表（若读取失败显示“读取应用列表失败”和“重试”；刷新失败保留旧列表并提示“刷新失败”，刷新期间禁用刷新按钮并显示进度条）。
2. 保持“仅识别”，像平常一样打开该应用一次（有开屏广告时）。大应用开屏会按安全区域外扩 8% 裁剪读取（只读取按钮可能出现的右上/右下附近与敏感控件），节点/深度/时间/子节点超预算时返回截断快照继续识别，不再因此安全中止；只有异常/根无效导致提取在**连续 2 个会话**的有限重试后仍失败时，应用列表行内才会以中性文案提示“可能不支持：界面结构无法读取”（同一应用只提示一次，并只记录一条安全中止；单次偶发失败静默且不记录）。
3. 回到本应用，打开“记录”页：
   - 若识别到疑似跳过按钮但被硬门槛拒绝（例如不在允许点击的区域、尺寸过大/过小、周围有需谨慎内容、或按钮只写“跳过/关闭/×”而该应用未开启弱文案识别），会话结束时会留下一条 **未匹配** 诊断记录：中文说明哪条门槛拒绝、候选类型与九宫格位置（如“发现疑似跳过按钮，但不在允许点击的区域（位置：右下）”“发现只写「跳过」的按钮…”）；**不保存任何屏幕文字**；普通无广告启动仍不写入记录；
   - 对“发现只写「跳过」的按钮”的记录，可点击记录行右下角 **“去设置”** 直达该应用的「更多选项」，打开“识别只写「跳过」的按钮”开关，再按第 4 步先用「仅识别」验证一次（首次命中只记录 `WEAK_RULE_NEEDS_PREVIEW`，确认一次后再次识别才会自动点击）；
   - 记录页顶部显示 **今日已跳过 / 累计已跳过** 与“识别次数（含预览）”；“最近 7 天”跳过统计图已移至底部导航的 **「统计」** 页（7 根柱子按每日 `CLICK_VERIFIED_GONE` 次数等比绘制，今天高亮，柱顶标非零次数，下方标星期/今天，右侧“共跳过 N 次”；无数据时显示空柱与“还没有跳过记录”；底部注明“基于最近 200 条记录统计”）；
   - 列表上方可按结果筛选：**全部 / 已跳过 / 仅识别 / 已点击 / 误触回弹 / 未成功**（“已跳过”仅含 `CLICK_VERIFIED_GONE`；“误触回弹”为 `JUMP_REVERTED`；“未成功”包含点击失败、安全中止、未匹配）；没有结果的日期标题不显示，筛选后为空时可点“清除筛选”；筛选状态在切换底部标签后仍保留；顶部统计与统计页 7 天图始终基于全部记录；
   - 记录按天分组、逐条懒加载；默认显示中文结果与原因说明，**长按任意记录**可查看规则 ID、候选类型、原因代码、诊断位置与误触目标包名等原始代码并复制；
   - 出现 **仅匹配**：说明识别到了候选但没有点击，原因如“预览模式，只识别不点击”“弱规则首次识别，先确认一次”；
   - 出现 **未匹配**：包括达到扫描上限、发现多个相似按钮，或第 7 轮新增的近距未命中诊断（不在允许区域/尺寸过大过小/周围内容需谨慎/只写“跳过”的按钮）；正常的无广告启动、超时、切走、熄屏在没有近距未命中时仍不写入未匹配记录；
   - 出现 **已退出误触跳转**：仅在开启「误触保护」后，开屏期间跳到常见浏览器/应用商店/购物/短视频等落地页且系统接受返回键动作时出现（详细目标包名可在长按详情查看）；
   - 出现 **安全中止**：页面包含密码输入/敏感授权界面、只能点击全屏广告容器，或节点提取在连续 2 个会话的有限重试后仍异常/根无效，已主动放弃（节点/深度/时间/子节点超预算自 v0.4.2 起改为软限制，不再触发安全中止；单次提取失败也不会写记录）；
   - 出现 **点击后按钮消失**：派发 600ms 后只读复核确认原候选确实消失；若复核时 root 不可读或已切到其他应用，记录保持“点击已派发”而不会误升级。
4. 确认多次预览结果正确后，再在应用页把该应用从“仅识别”切换为 **自动点击**（简短确认文案：“开启后，打开「应用名」出现跳过按钮时会自动点一下，每次打开最多点一次。”；尚无预览匹配记录时追加弱规则提示：“部分应用的按钮只写「跳过」两字，第一次会先记录不点击，确认一次后再自动点。”）。已完成预览匹配的弱规则应用，行内会直接出现“开启自动点击”按钮，走同一个确认弹窗。
5. 若节点点击动作未被系统接受，应用会在 150ms 后重新扫描；只有确认同一候选位置稳定才用新坐标派发一次手势点击，总动作不超过 2 次；重扫不稳定、候选消失、超时、离开前台或熄屏会写入“点击失败（重扫后按钮位置不稳定，已放弃）”，不会循环重试。
6. 预览结果在应用内“记录”页查看；只有「开机自启与保活」的可选常驻通知会用到通知权限（Android 13+，可拒绝，拒绝后保活仍运行但通知不可见）。
7. 打开底部 **「统计」** 页查看：顶部横幅的「今日拦截」「累计拦截」「识别次数（含预览）」、最近 7 天柱状图，以及「按应用」列表（图标 + 应用名 + 今日 N 次 / 累计 M 次 + 若有则显示“误触回弹 K 次” + 相对最大值细进度条；已卸载应用灰显并标注“已卸载”）；没有任何拦截统计时显示小清插画与“还没有拦截记录。先在「应用」里勾选应用，再打开它试试。”。
8. 已勾选但当前已卸载的应用会显示在“已卸载”分组，可点“移除”，且不再计入“已选择应用”数量。
9. 如需尝试实验性「误触保护」：先在「设置 → 误触保护」阅读风险并开启，保持「仅识别」打开应用；若开屏期间误跳到浏览器/应用商店等落地页，记录页会出现“已退出误触跳转（已退出跳转到：包名）”。该功能默认关闭，每会话最多按一次返回键，正常跳转也可能被退回。

补充：
- 单独的“跳过”“关闭”“×”等弱文案默认**不会**触发任何点击；只有规则包中为该 App 明确启用 `allowWeakText` 的专属规则，或用户在应用行「更多选项」中为该应用手动开启“识别只写「跳过」的按钮”后才可能匹配（`allowWeakText = 规则允许 || 应用设置允许`）；开启用户开关时仅把该应用的评分阈值下调到 40 以便弱文案可达，其余硬门槛不变，并且仍会以“弱信号 + 较低分值 + 较低阈值”评估（还必须位于安全区域、尺寸受限、上下文无危险词）。开启该开关会重置该应用的预览确认标记，需重新完成一次「仅识别」预览确认。
- 即使已切到自动点击，弱规则候选第一次被识别时也只会记录“仅匹配（原因 `WEAK_RULE_NEEDS_PREVIEW`，界面显示“弱规则首次识别，先确认一次”）”并标记该应用已有弱规则预览验证记录；之后再次识别到才会执行自动点击。强规则的预览匹配不会解锁弱规则，这确保弱规则至少经过一次预览验证。即使弱规则已有预览匹配，若主 `ACTION_CLICK` 之后需要手势降级，仍要重新扫描确认位置稳定才派发手势。

---

## 9. 行为与安全设计摘要

- **启动窗口**（可校准初始值）：`launchWindowMs=7000`、`scanThrottleMs=150`、`maxScans=45`；每次会话动作总数最多 2 次（一次主动作 + 至多一次手势降级，或“误触保护”的一次返回键动作计入同一 2 次上限），绝不循环连点。
- **冷却只针对真实点击（A7）**：仅 `CLICK_ATTEMPTED` 设置 ≥5000ms 冷却（`cooldownMs` 下限 5000ms）；超时、离开前台、熄屏、中断、预览匹配、安全中止、取消选择、关闭总开关等非点击结束只设置约 800ms 的重入防抖（`NON_CLICK_REARM_DEBOUNCE_MS`，可配置）。超时后约 0.8 秒即可重新布防；点击后 5 秒内不会再次点击。
- **扫描退避（A6）**：未发现候选时按 `150 → 150 → 300 → 600 → 1000ms` 退避（封顶 1000ms）；同包 content-changed 事件到来时重置退避；手势二次确认固定 150ms、不进入退避；`maxScans=45` 仍是硬上限。静态无广告页面 7 秒窗口内约扫描 10 次（旧实现会打满 45 次）。
- **冷启动瞬态失败（A2，v0.4.2 放宽窗口）**：
  - 窗口事件到达时若 `rootInActiveWindow` 为空或包名尚未切换，登记 `PendingArm`（**1500ms** 截止，v0.4.2 由 600ms 放宽），每 100ms 复查 root，匹配后走正常会话流程；到期静默放弃、不写记录；
  - 会话启动 **1200ms** 内（v0.4.2 由 600ms 放宽）root 为空/包名暂不一致时每 150ms 重扫（计入扫描次数），超过后以 `TRANSIENT_FAILURE` 静默结束，绝不在错包的树上点击；
  - 节点提取失败的预算（节点/深度/时间/子节点）自 v0.4.2 起是**软限制**，超限返回 `Success(truncated=true)` 并正常评测，不再算失败；只有框架异常或根无效才返回 `Failure`，按 `150 → 300 → 600 → 600ms` 有界重试；单次会话失败静默结束且不记录、不标记；**只有连续 2 个会话都因提取失败结束**（期间成功提取会重置计数），才按包名在进程内去重（`ServiceRuntime.unsupportedPackages`）并只写一条 `SAFE_ABORT`，应用列表行内以中性文案提示“可能不支持：界面结构无法读取”；
  - 敏感页面、候选冲突、只能点全屏区域等确定性问题仍立即中止并写一条记录。
- **从桌面返回重新布防（B）**：
  - `<queries>` 除 MAIN/LAUNCHER 外仅新增 MAIN/HOME，用于解析默认桌面包名；服务启用时 `packageNames = 白名单 + 默认桌面`（去重），未启用或白名单为空时为不存在的哨兵包；
  - 桌面包事件只作为“用户已离开”的信号：`handleWindowEvent` 收到桌面包时调用 `SessionTracker.onLeftForeground()`（结束活动会话不落库、清空 lastForeground、置 `rearmAfterBackground=true`）后立即返回，**不读取桌面 `rootInActiveWindow`、不抽取节点、不匹配规则、不写记录**；`handleContentEvent` 对桌面包同样直接忽略；
  - 重新进入同一应用时，`windowStateChanged` 或（`onContentChanged` 返回 false 后经 root 包名确认的）`tryArmFromContent()` 可重新建立会话；同一前台且没有离开信号时仍拒绝重新布防；
  - 服务连接后先使用哨兵过滤，收到设置后应用真实列表；设置变化或安装/卸载/变更广播触发重新解析默认桌面并刷新过滤；`updateEventPackages` 返回是否成功，失败时通过 `ServiceRuntime.filterApplyFailed` 提示“事件过滤设置失败，请在系统设置中关闭再开启无障碍服务。”；
  - 已知限制：切到未勾选应用再返回仍收不到离开信号，可能漏跳；若系统无法解析默认桌面（返回 null）或使用不发送窗口事件的桌面，离开信号不可用，行为退回保守策略。
- **跳过反馈 Toast（第 3 轮 A）**：
  - 纯策略 `SkipToastPolicy` 决定提示文本：`CLICK_VERIFIED_GONE` → “已跳过「应用名」的开屏广告”；`MATCH_ONLY` 且原因 `PREVIEW_MODE` → “已识别到「应用名」的跳过按钮（仅识别，未点击）”；`MATCH_ONLY` 且原因 `WEAK_RULE_NEEDS_PREVIEW` → “已识别到「应用名」的跳过按钮，确认记录后可开启自动点击”；其余结果（`CLICK_DISPATCHED`、`NO_MATCH`、`SAFE_ABORT`、`CLICK_FAILED`、`JUMP_REVERTED` 等）一律静默。预览匹配未写入新记录（重复预览）时不重复提示；
  - 应用名仅对当前白名单内应用调用 `PackageManager` 解析标签（裁剪到 64 字符），不在白名单或解析失败时回退为包名；提示文本只含应用名与结果，不含任何屏幕文字/节点内容；
  - 引擎线程只生成文本并通过 `SkipFeedbackNotifier` 投递到主线程 `Handler`，由主线程调用系统 `Toast.makeText(..., LENGTH_SHORT)`；投递/显示异常被 `runCatching` 吞掉，不影响点击与记录；
  - 设置项 `skipToastEnabled` 默认 `true`，设置页“反馈”分组“跳过时显示提示”可关闭；关闭后引擎不再显示任何 Toast；状态由设置快照同步，切换无需重启服务。
- **首页数字动效（第 3 轮 B）**：`今日已跳过`/`累计已跳过` 两个统计数字使用 `AnimatedContent`（`tween(250)` 纵向滑动 + 淡入淡出），卡片使用 `animateContentSize()` 平滑高度变化；动画使用 Compose 的 `MotionDurationScale`，系统关闭动画（动画时长缩放为 0/移除动画）时数值直接切换、不强行播放；仅 UI 表现，不改变统计口径与数据来源。
- **应用列表“上次结果”（第 3 轮 C）**：`latestRecordsByPackage` 从 ViewModel 已有最近 ≤200 条记录中按包名取时间戳最大的一条（不额外持久化、不扫描其他应用），`appLastRecordSummary` 生成“上次：{结果} · {日期}”：`CLICK_VERIFIED_GONE` → “已跳过”、`CLICK_DISPATCHED` → “点击已派发”、`MATCH_ONLY` → “仅匹配（未点击）”、`SAFE_ABORT` → “安全中止”、`CLICK_FAILED` → “点击失败”、`JUMP_REVERTED` → “已退出误触跳转”，`NO_MATCH` 复用 `RecordLabels.reasonCodeLabel` 显示具体原因（如“启动窗口内未发现跳过按钮”“发现多个相似按钮，已放弃”），无原因码时回退“未匹配”；日期部分：今天 → `今天 HH:mm`、昨天 → `昨天 HH:mm`、更早 → `M月d日`，无记录显示“尚未记录”；`LocalDate.now()` 在每次组合时读取，不在 ViewModel 中缓存，跨天/新记录到达后自动刷新；已安装与已卸载行都显示对应摘要。
- **受限设置一键打开应用信息页（第 3 轮 D）**：`SystemSettingsNavigator.openAppInfo` 以 `Settings.ACTION_APPLICATION_DETAILS_SETTINGS` + `Uri.parse("package:${context.packageName}")`（`FLAG_ACTIVITY_NEW_TASK`）启动系统应用信息页并返回是否启动成功；`RestrictedSettingsGuideCard` 在开启无障碍服务页与设置页共用，展示三步流程与“打开本应用的应用信息页”按钮；启动失败（如 `ActivityNotFoundException`）时 Snackbar 提示手动路径“设置 → 应用 → 查看全部应用 → 清屏”。该按钮只打开系统页面，不修改任何系统设置。
- **快捷设置磁贴（第 3 轮 E）**：`TileStatePolicy.state(consentAccepted, masterEnabled, serviceConnected)` 输出四态：未同意 → 非激活“未设置”（点击打开主界面）；总开关关闭 → 非激活“已暂停”；总开关开启 + 服务已连接 → 激活“已开启”；总开关开启 + 服务未连接 → 激活“服务未运行”。`toggledMasterEnabled` 在未同意时返回 `null`（不写设置、改为打开主界面），否则返回 `!masterEnabled`；点击后调用 `SettingsRepository.setMasterEnabled` 持久化再刷新磁贴；`SkipTileService` 不绑定/不启停无障碍服务、不保活、不申请权限；`onStartListening` 合并监听设置流与 `ServiceRuntime.connected`，`onStopListening` / `onTileRemoved` 取消订阅，`onDestroy` 取消作用域；`onStartListening`/`onTileAdded` 只读取 DataStore 已缓存的最新值。Android 14+ 打开主界面使用 `startActivityAndCollapse(PendingIntent)`，旧版本使用 `startActivityAndCollapse(Intent)`。
- **最近 7 天跳过统计图（第 4 轮 A）**：
  - 纯函数 `buildWeeklySkipStats(records, today)`：窗口为 `today.minusDays(6)..today`（含今天，共 7 天，按时间从旧到新），`DayStat(date, weekdayLabel, verifiedCount, isToday)` 中 `weekdayLabel` 为“周一…周日”，`displayLabel` 在今天返回“今天”；只统计 `CLICK_VERIFIED_GONE`，其他结果（`MATCH_ONLY`、`CLICK_DISPATCHED`、`CLICK_FAILED`、`SAFE_ABORT`、`NO_MATCH`）不计入，窗口外与未来日期的记录被忽略，无记录的日期补 0；全部使用 `java.time.LocalDate` 运算，正确处理跨月、跨年与闰年 2 月 29 日；
  - `WeeklySkipStats(totalVerified, maxCount, isEmpty)` 提供 7 天合计、单日最大值与空态判定；`weeklyStatsContentDescription` 生成“最近 7 天跳过统计：周三 0 次，周四 2 次，…，今天 1 次，共 5 次”；
  - `WeeklySkipChartCard` 用 Compose `Canvas` 逐根绘制圆角柱（无图表库）：非零柱高 `max(8dp, 面积高 × count / maxCount)`，零值/空数据画 3dp 低调空柱；有数据时今天恒用主题 `primary`、其余非零柱用 `primary.copy(alpha = 0.32f)`；柱顶仅非零显示数字，柱下显示星期/今天；整个 7 柱区域用 `clearAndSetSemantics` 合并为一个无障碍节点；卡片读取的是全部最近记录（不受结果筛选影响），与“基于最近 200 条记录统计”说明一致（RecordsRepository 最多保留 200 条）。**第 8 轮 B 起该卡片从记录页移动到底部导航「统计」页，记录页不再重复展示。**
- **应用专属自定义识别文案（第 4 轮 B）**：
  - 数据：`AppConfig.customTexts: List<String>` 存在 DataStore 的 `app_configs` JSON 内（旧 JSON 缺省为空列表）；`CustomTextRules` 纯校验：先 `trim`，长度 1–16 字符，禁止 ISO 控制字符，归一化后为空的不可见字符拒绝，按 `TextNormalizer.normalize` 结果去重（全角/大小写/多空格变体视为重复），每个应用最多 5 条，空列表等价于“未设置”；读取时 `sanitizeStored` 再次清洗（裁剪、丢弃非法项、去重、截断到 5 条），防止旧数据或篡改 JSON 绕过限制；
  - 写入：`SettingsRepository.addAppCustomText / removeAppCustomText` 在 `writeMutex` + DataStore `edit {}` 原子读改写中完成并立即更新内存状态；被拒绝的输入不修改数据，持久化失败返回 `SaveFailed`（ViewModel 通过 Snackbar 提示“保存失败，请重试”）；**新增**自定义文案会把该应用的 `everMatchedInPreview` 重置为 `false`（新弱规则字面量需要重新预览确认），删除不重置；
  - 界面：应用行右侧独立于整行开关语义的 48dp `IconButton`（`Icons.Outlined.MoreVert`，`contentDescription = "更多选项：{应用名}"`）打开应用内模态弹层（遮罩 + 居中卡片 + 返回键关闭，保持在同一窗口/组合内）：标题「{应用名}」的更多选项、说明文本、已添加项以可删除 `InputChip` 展示、输入框 + “添加”按钮；输入不合法或已满 5 条时在弹层内显示错误文本（不弹 Toast），添加/删除立即回调写入；
  - 引擎：`SkipCoordinator.rulesFor(packageName)` 取该包的基础 `EffectiveRules`，仅对该包追加 `withCustomTexts(appConfigs[packageName].customTexts)`；每个字面量经 `TextNormalizer.normalize` 后用 RE2/J `Pattern.quote` 编译为整串匹配模式（正则元字符按字面量处理），同时匹配节点 `text` 与 `contentDescription`；命中产生 `WEAK_TEXT`（35 分）或 `WEAK_DESCRIPTION`（30 分）弱信号、`isWeak = true`，`ruleId` 为 `custom-text-1..5`（序号对应规范化去重后的顺序，**不含用户原文**）；强规则、viewId 与静态 `allowWeakText` 语义优先/保持不变，追加自定义文案不会开启 pack 的通用弱文案（“跳过/关闭/×”）；
  - 预览门控：不改 `ActionGatePolicy`；自定义候选 `isWeak = true`，在自动点击模式下若该应用 `everMatchedInPreview = false` 仍先走 `WEAK_NEEDS_PREVIEW`——写入一条 `MATCH_ONLY(WEAK_RULE_NEEDS_PREVIEW)`（`ruleId` 如 `custom-text-1`，`candidateType` 为 `WEAK_TEXT`/`WEAK_DESCRIPTION`）并标记预览匹配，之后再次命中才会自动点击；新增自定义文案会重置该标记；
  - 安全门槛：候选包名、可见/可用、安全区域、尺寸限制、危险词/排除词（含候选描述与有限后代上下文、父节点子树）、敏感页面中止等全部先于评分执行，与静态规则完全一致；若自定义文案本身是危险词（如“下载”）永远被否决；因全局 `minScore=65` 针对强信号设计，仅当该应用存在至少 1 条自定义文案时把该包阈值下调为 `min(CUSTOM_TEXT_MIN_SCORE=40, 原 minScore)`（只降不升）：可点击自身（35+15=50）或合规可点击父节点（35+5=40）可命中，仅能手势的弱候选（35）仍低于阈值不命中；没有自定义文案的应用阈值、弱规则开关完全不变。
- **记录页按结果筛选（第 4 轮 C）**：
  - 纯函数 `RecordFilter`：`全部`；`已跳过` = `CLICK_VERIFIED_GONE`；`仅识别` = `MATCH_ONLY`；`已点击` = `CLICK_DISPATCHED`；`误触回弹` = `JUMP_REVERTED`（第 8 轮 D 新增，独立于“已跳过”）；`未成功` = `CLICK_FAILED`、`SAFE_ABORT`、`NO_MATCH`；`filterRecords` 保持原有新到旧顺序；
  - `RecordsScreen` 在“结果说明”卡片下方、列表上方渲染一行 `horizontalScroll` 的 Material3 `FilterChip`；筛选先于 `buildRecordListEntries` 执行：只对筛选结果按天分组并生成日期标题（无结果的日期不显示标题），条目 key 仍为 `day-{date}` / `record-{id}` 保持稳定、继续懒加载；`recordFilter` 用 `rememberSaveable` 保存，切换底部标签（`SaveableStateHolder` 保存/恢复）后不丢失；
  - 总记录非空但筛选结果为空时显示“没有符合条件的记录”与“清除筛选”按钮（恢复为 `全部`）；总记录为空时显示小清插画与原“还没有记录。先在「应用」里勾选一个应用，再打开它试试。”引导；顶部今日/累计统计与页脚仍基于全部记录，不随筛选变化（7 天统计图位于统计页，同样基于全部记录）。
- **品牌/看板娘 UI（第 8 轮 A）**：应用名、无障碍服务描述、快捷设置磁贴标签、通知渠道名与界面标题统一为「清屏」；自适应图标前景/单色层改为 `res/mipmap-xxxhdpi/ic_launcher_foreground.png` 与 `ic_launcher_monochrome.png`（背景仍为原矢量渐变）；`res/drawable-nodpi/` 存放 `img_hero.webp`（欢迎页整页背景，`ContentScale.Crop` + 顶部淡蓝→透明渐变遮罩，标题「清屏」+“开屏广告自动跳过，少一点打扰”+“本地运行 · 无需联网 · 只点官方「跳过」按钮”）、`img_hero_banner.webp`（首页 140dp/24dp 圆角横幅卡与统计页横幅卡）、`img_mascot.webp`、`img_mascot_small.webp`（首页下一步引导卡右侧与小清空态/关于卡片，`FloatingMascot` 2.6s 上下浮动 6dp，读取 `Settings.Global.ANIMATOR_DURATION_SCALE <= 0` 时保持静止）；相关图片均为 AI 生成插画（doubao-seedream-5.0-pro）。
- **按应用统计（第 8 轮 B）**：
  - `RecordsRepository` 新增独立持久化的 `perAppStats_json`（`Map<包名, AppStat(todayVerified, totalVerified, todayReverted, totalReverted)>`）：新增或升级为 `CLICK_VERIFIED_GONE` 时对应包 `todayVerified/totalVerified +1`（重复升级不重复计数）；新增 `JUMP_REVERTED` 时对应包 `todayReverted/totalReverted +1`；本地日期翻转时 `today*` 在内存读取与下一次写入时清零，累计值保留；与 200 条记录环形列表独立，淘汰记录不减计数；`clearAll` 全部清零并清空 `perAppStats`；`JUMP_REVERTED` 不计入识别次数（`countsAsTrigger` 不含它）与全局已跳过计数；CSV 导出仍为固定六列不变（结果列会输出中文标签“已退出误触跳转”）。
  - 底部导航顺序：首页 / 应用 / 统计 / 记录 / 设置（Material 3 `NavigationBar`，5 个目标，两字标签在窄屏/大字体下保持完整）；`StatsScreen` 使用 `LazyColumn` 逐项懒加载：`img_hero_banner` 横幅叠加今日拦截/累计拦截/识别次数（含预览）三组数字、「最近 7 天」柱状图、「按应用」卡片列表（`buildAppStatRows` 纯函数：过滤全零项、已安装应用解析名称、已卸载包标注“已卸载”、按累计降序再按误触回弹/名称稳定排序；`appStatProgressFraction` 相对最大值计算 0..1 进度条）；空态显示 `img_mascot_small` 与“还没有拦截记录。先在「应用」里勾选应用，再打开它试试。”。
- **开机自启与保活（第 8 轮 C）**：
  - 纯函数 `KeepAlivePolicy.shouldRun(consent, master, notificationToggle, connected)` 仅在四者全部为真时运行前台服务；`flagsEnabled`、`shouldStartAtBoot`（开机时无障碍只需系统列表已启用）、`shouldRestartOnTaskRemoved`；`BootReceiverPolicy.decide` 输出 `NONE / START_KEEP_ALIVE / NOTIFY_NOT_RUNNING` 三态（无障碍已启用→恢复保活；未启用且通知已授予→发“清屏未运行，点此重新开启”提醒；通知未授予保持静默）；`NotificationUpdateThrottle` 保证通知文本更新间隔 ≥1000ms；
  - `KeepAliveController` 在应用进程内合并设置流与 `ServiceRuntime.connected`：满足 `KeepAlivePolicy.shouldRun` 时启动 `KeepAliveService`，开关关闭、撤回同意、总开关关闭或先前已连接的无障碍服务断开时停止；`KeepAliveService` 为 `foregroundServiceType="specialUse"` 前台服务（Manifest 声明 `FOREGROUND_SERVICE_SPECIAL_USE` 与 `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`），通知内容“清屏运行中 · 今日已拦截 N 次”+“暂停”动作（关闭总开关）、点击打开主界面，`START_STICKY`，`onTaskRemoved` 在当前开关仍满足时尝试 `startForegroundService` 并以 `runCatching` 吞掉 Android 12+ 后台限制异常、不重试；`BootReceiver` 以 `goAsync` 异步等待设置加载后按纯函数决策执行；
  - 设置页「开机自启与保活」自检清单：无障碍服务状态与「去开启」；常驻通知与保活整行开关（`AppSettings.keepAliveNotificationEnabled` 默认 `true`，开启时若 Android 13+ 且未授权则请求 `POST_NOTIFICATIONS`，拒绝仍运行并显示未授权文案）；电池优化（`SystemSettingsNavigator.isIgnoringBatteryOptimizations`，未忽略时点击「设置为不限制」调用 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` + `package:` URI，失败回退 `openAppInfo`）；自启动管理（依次尝试小米/华为/荣耀/OPPO/一加/vivo/三星/魅族常见组件 Intent，全部失败回退 `openAppInfo`，并明确“无法可靠检测”）；开机自启说明文案。
- **误触跳转回弹（第 8 轮 D，实验性，默认关闭）**：
  - 设置项 `accidentalJumpGuardEnabled` 默认 `false`，设置页「误触保护」整行开关；`AccidentalJumpPolicy` 维护 `LANDING_PACKAGES` 白名单（系统/第三方浏览器、各应用商店、常见购物/短视频/内容 Deeplink 目标，可扩展）与 `EXCLUDED_PACKAGES`（`com.android.systemui`、常见输入法，并对包含 `inputmethod` 或 `.ime` 的包名兜底排除）；`isCandidate(rootPackage, targetPackage, ownPackage, defaultLauncherPackage)` 对目标应用自身、本应用、默认桌面、排除列表和未知包名一律返回 `false`；`isWithinWindow(startedAt, now, launchWindowMs)` 仅在会话启动窗口内为真；
  - `SkipCoordinator.performScan` 在读取 root 后先于普通 root 不匹配处理检查：开关开启、root 包名不等于目标包、处于启动窗口且 `AccidentalJumpPolicy.isCandidate` 为真时，调用 `tracker.markJumpRevertAttempted`（每会话最多一次，`actionAttempts +1`，计入每会话 2 次动作上限），随后通过 `CoordinatorGateway.performGlobalBack()`（生产为 `AccessibilityService.performGlobalAction(GLOBAL_ACTION_BACK)`）执行一次返回键并结束会话；成功写入 `JUMP_REVERTED`（`packageName` 仍为被保护的源应用，新增 `targetPackage` 为目标落地页包名，无原因码），失败写入 `CLICK_FAILED(CLICK_FAILED, targetPackage)`；记录页该结果计入“误触回弹”筛选 chip，长按详情显示“目标包名”；
  - 披露文案（版本 3）在“会读取哪些信息”“如何避免误点”“保存在本机的数据”补充误触保护说明（仅读取当前前台应用包名、不读取落地页内容）与记录/统计字段；旧版本同意需重新确认，白名单与记录保留。
- **打开哪些事件**：`typeWindowStateChanged` 与 `typeWindowContentChanged`，`canRetrieveWindowContent`、`canPerformGestures`、`flagReportViewIds`、`flagIncludeNotImportantViews`。
- **不配置与权限清单**：不配置截屏能力（`canTakeScreenshot`）、设备管理员、悬浮窗、使用情况访问；Manifest 不申请 `INTERNET`、`QUERY_ALL_PACKAGES`、`SYSTEM_ALERT_WINDOW`、`PACKAGE_USAGE_STATS` 或存储权限。v0.4.0 起的 `<uses-permission>` 恰好为：`RECEIVE_BOOT_COMPLETED`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`、`POST_NOTIFICATIONS`（运行时可选）、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`，以及 AndroidX 自动添加的应用私有签名级 `com.example.splashskipper.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`；`SkipTileService` 仅在 `<service>` 上声明系统持有的 `android.permission.BIND_QUICK_SETTINGS_TILE`，无障碍服务声明系统持有的 `BIND_ACCESSIBILITY_SERVICE`（均由系统在绑定时校验，不向用户申请）。Debug 构建额外合并 `ui-test-manifest` 的测试宿主 Activity（仅用于 JVM Compose UI 测试，不新增任何权限）。
- **事件范围**：通过 `setServiceInfo` 更新 `AccessibilityServiceInfo.packageNames`；事件入口仍会再次校验白名单、总开关、同意状态与 `rootInActiveWindow` 包名。不读取非白名单应用的界面内容，桌面包只识别窗口事件本身。
- **会话触发**：白名单 App 的窗口事件且 root 包名等于目标包名，或离开后重新进入时的 content 事件（root 包名等于目标包名且 tracker 接受）时创建会话；同一 App 内部 Activity 切换不重启、不延长窗口；系统弹窗（无启动入口的系统包）、通知栏、输入法、锁屏不会触发点击；分屏/小窗因窗口非全屏会安全中止。
- **节点提取（v0.4.2 关注区域裁剪 + 软限制）**（`NodeExtractor` + `CoordinatorGateway.scanRoot(safeRegions)`）：
  - 协调器把当前会话 `EffectiveRules.safeRegions` 传入扫描与点击后复核；`NodeExtractor.extract(root, screen, safeRegions)` 始终读取根节点；
  - **关注区域**：每个安全区域向外扩 8% 屏宽/屏高（默认右上 `(0.42,-0.08)-(1.08,0.38)`、右下 `(0.42,0.52)-(1.08,1.05)` 归一化坐标）；对每个已读取节点的子节点，仅当其屏幕边界与任一关注区域相交，或它是敏感控件（`isPassword` / `EditText` 类 / `editable`）时才读取并继续向下；否则整棵子树跳过且**不再调用其 `getChild`**；祖先链因边界覆盖关注区域而自然保留；被裁剪节点不会出现在 `UiSnapshot` 中；
  - **敏感控件**无论位置（含左半屏关注区域外）都会读取并进入快照，因此密码框、可编辑验证码输入框等仍可触发 `RuleEngine` 的整页“敏感页面中止”；危险词只作用于候选上下文的语义、安全区域/尺寸/可见性等硬门槛与 `isClickAreaConfirmed` 等按区域判断完全不变；
  - **软预算**：最大 **3000 节点**、最大深度 **40**、单次时间预算 **300ms**、每节点最多 **200** 个子节点；超过任何一项都**不再失败**：只要根节点已读取就停止继续遍历并返回 `ExtractionResult.Success(snapshot, nodeRefs, truncated=true)`，已读取部分正常进入评测；只有框架异常或根无效返回 `Failure` 并按上述有限重试；
  - `truncated=true` 只由协调器写入 debug 日志短码 `EXTRACTION_TRUNCATED`，**不写记录、不标记“可能不支持”**；协调器仍保守地只点击通过全部硬门槛的候选；
  - 提取与规则计算在独立 `HandlerThread` 上执行，主线程只做轻量事件转发、点击派发与 `setServiceInfo` 应用。
- **硬门槛**（先于评分，不能被高分覆盖）：
  - 候选包名必须等于目标包名；可见且可用；
  - 中心点位于**任一安全区域**（默认两个：右上 `left=0.5, top=0.0, right=1.0, bottom=0.3` 与右下 `left=0.5, top=0.60, right=1.0, bottom=0.97`；规则 `safeRegions` 可配置 1–8 个区域，旧字段 `safeRegion` 仍兼容）；
  - 尺寸限制：最小 24dp×20dp，最大宽 50% 屏宽、高 25% 屏高、面积 15% 屏幕面积；全屏/大面积容器一律拒绝；
  - 候选及其有限上下文（自身 + 后代 2 层，最多 16 个；父节点出口时再检查父节点自身与子树）出现危险词/排除词即拒绝：下载、安装、打开、登录、注册、支付、购买、同意、允许、授权、领取、立即体验、退出、关闭应用等；
  - 密码输入或明显敏感授权页面（如密码框、验证码、支付密码、同意并授权、实名认证等）→ 整次会话安全中止；
  - **不会因为页面其他位置存在“立即下载”等广告 CTA 而中止会话**：危险词只作用于候选上下文，不扫描整页。
- **信号与评分**（可校准初始值）：强文本 +70；强 contentDescription +65；viewId +70；弱文本 +35；弱描述 +30；自身可点击 +15；合规父节点可点击 +5。全局 `minScore=65`，`allowWeakText=false`；`com.example.fixture` 专属规则 `allowWeakText=true, minScore=40`。同分多候选不点击（`AMBIGUOUS_TARGETS`）。每应用可在「更多选项」开启“识别只写「跳过」的按钮”（`AppConfig.allowWeakText`，默认关闭）：`EffectiveRules.withUserWeakText` 合并 `allowWeakText = 规则允许 || 应用设置允许`，仅把该应用的 `minScore` 下调到 `WEAK_TEXT_MIN_SCORE=40`（弱文案 + 可点击自身 50、弱文案 + 可点击父节点 40、弱描述 + 可点击自身 45 可命中；仅能手势的弱候选 35/30 仍低于阈值），区域/尺寸/危险词/敏感页面等硬门槛不变，且弱文案候选仍须先完成一次「仅识别」预览确认（`WEAK_NEEDS_PREVIEW`）；开启开关时重置该应用的 `everMatchedInPreview`。
- **默认强规则**（文本/描述，经 NFKC、去零宽、小写、空白折叠后整串匹配，RE2/J 线性时间引擎）：
  - `跳过广告`、`跳过开屏广告`、`跳过启动广告`；
  - `跳过 3`、`跳过 3s`、`跳过 3 秒`、`跳过（3）`、`跳过广告 3s`（数字 1–30）；
  - `3s 跳过`、`3 秒跳过`、`3s 跳过广告`；
  - `Skip Ad`、`Skip Ad 3s`；
  - 第 3 轮追加的保守变体：`跳过广告` 前可加空格/全角空格与“开屏/启动”限定，并可带括号或不带括号的 1–30 倒计时，例如 `跳过 广告`、`跳过 开屏 广告`、`跳过广告（5s）`、`跳过广告 5`、`跳过广告(5秒)`；`跳过此/本广告`、`跳过此/本开屏广告`、`跳过此/本启动广告`；倒计时在前的 `跳过 5s 广告`、`跳过5秒广告`、`跳过 5s 开屏广告`；`Skip Ad` 后可带 `›`/`»`/`>`/`→`（如 `Skip Ad ›`）；以及 `Skip` 后直接跟 `>`/`›`/`»`/`→`（如 `Skip>`、`Skip ›`）。
  - 第 7 轮追加的保守变体（文本与描述同步）：`跳过` + `•`/`·`/`|`/`｜` + 1–30 倒计时（如 `跳过•5s`、`跳过 | 5`、`跳过·10`、`跳过｜5秒`）；`跳过` 或 `跳过广告` + 箭头 `>`/`›`/`»`/`→`（如 `跳过›`、`跳过广告 →`）。`跳过广告，立即进入` 因语义不确定（可能是广告 CTA 而非跳过按钮）**未加入**。
  - **不匹配**单独的“跳过”“关闭”“×”、`立即跳过`、`跳过引导`、`跳过 3 步`，以及 `Skip`、`Skip it`、`Skip > now`、`跳过广告。`、`跳过广告 0/31`、`跳过 0s/31s`、`跳过 100s 广告`、`跳过 广告领取`、`SKIP AD 99`、`跳过•0s/31s`、`跳过•5s 广告`、`跳过>现在`、`跳过 3 >`、`跳过广告，立即进入` 等模糊或带额外文字的文案（全部有测试固定）。
- **点击出口与手势降级**（`RuleEngine` + `ClickAttemptPlanner` + `ClickExecutor` + `SessionTracker`，A8）：
  1. 候选自身可点击 → 本次请求只规划 `ACTION_CLICK`（自身）；
  2. 否则向上最多 3 层寻找合规可点击父节点（面积 ≤20% 屏幕、中心在任一安全区域、bounds 包含候选中心、上下文无危险词）→ 本次请求只规划父节点 `ACTION_CLICK`；
  3. 若没有任何可点击祖先（`ClickOutlet.Gesture`）且允许手势且候选连续两次扫描位置稳定 → 对候选中心 `dispatchGesture`；**但候选中心 `y > 0.95`（底部系统手势区）或距屏幕左右边缘 `< 2%`（`GestureSafetyPolicy`）时不做手势**，此类候选只能通过节点点击出口（`ACTION_CLICK`）点击，无法节点点击时直接放弃；
  4. 若主 `ACTION_CLICK` 返回 false 且允许手势兜底：不写失败记录、不结束会话，登记“待重新确认”，150ms 后重扫一次；只有同一规则、同一候选类型、bounds 在容差内稳定时才用**新扫描得到的坐标**派发一次手势（`ClickPhase.GESTURE_DOWNGRADE`）；不稳定、候选消失、重扫被中止、超时、离开前台或熄屏时写入一次 `CLICK_FAILED(GESTURE_NOT_CONFIRMED)` 并结束会话；
  5. 每会话动作总数硬上限 2：`SessionTracker` 记录 `clickAttempted / actionAttempts / gestureFallbackAllowed / gestureAttempted`，允许兜底后必须至少完成一次新扫描才可标记手势，绝无第三次动作；
  6. 手势结果异步等待回调（`GestureOutcomePolicy`）：`onCompleted` → 已派发；`onCancelled` → 未派发 `GESTURE_CANCELLED`；`dispatchGesture` 被拒绝 → 未派发 `GESTURE_REJECTED`；800ms 有界超时未回调 → 按“已派发、结果未知”保持 `CLICK_DISPATCHED`；
  7. 若存在可点击祖先但不合规（过大/在安全区域外/含危险词）→ 放弃且不做手势；若该可点击祖先覆盖全屏广告区域 → 整次会话安全中止（`ONLY_FULLSCREEN_CLICKABLE`）；手势派发前再次检查屏幕边界、**任一安全区域**与 `GestureSafetyPolicy`（底部 5% 与左右 2% 边缘不做手势），并释放节点引用。
- **点击执行线程与结果看门狗（第 2 轮加固）**：
  - `ClickExecutor` 被注入协调器的**引擎 Handler**：`ACTION_CLICK`（`AccessibilityNodeInfo.performAction`）与 `dispatchGesture` 都直接在引擎线程执行，手势回调与 800ms 超时也投递到引擎线程；主线程只接收系统无障碍事件，不再执行任何点击/手势跨进程 Binder 调用。`ClickExecutor` 的 `gestureInFlight/gestureToken` 等内部状态只在引擎线程访问。
  - 每次点击请求带递增 `clickToken` 与在途信息；结果回调通过 `MSG_CLICK_OUTCOME` 回到同一引擎消息队列串行处理（避免重入）。开始点击时同时布置 `CLICK_RESULT_WATCHDOG_MS = 3000ms`（`SkipCoordinator` 构造参数可配置）看门狗：若在时限内没有收到回调（或点击执行器调用抛出异常），看门狗复位 `clickInFlight` 与在途信息、结束该会话（`EndReason.CLICK_ATTEMPTED`，进入 ≥5s 点击冷却）并写入唯一一条 `CLICK_FAILED(CLICK_RESULT_UNKNOWN)`（界面中文“未收到点击结果，已超时放弃”）；之后的迟到/重复结果按 token 识别为过期结果，只在其记录尚未写入时补写，绝不复位新会话的在途点击状态、不取消新会话调度、不重复写记录，引擎必然恢复可扫描与可点击状态。
- **点击后复核（A4）**：派发 600ms 后做一次只读检查；只有 root 非空、包名等于目标应用、提取成功、并且评测确认原候选消失（`NO_CANDIDATE`，或候选规则/类型/区域已不同；容差 `max(gestureTolerancePx, 8dp)`）时，才把记录升级为 `CLICK_VERIFIED_GONE`；root 为空、切到其他应用、提取失败、异常、候选仍在均保持 `CLICK_DISPATCHED`。复核不点击、不重调度。
- **结果记录与降噪（A1/A3/A5）**：
  - `仅匹配`（预览，或弱规则待预览验证）
  - `点击已派发`（系统接受动作，不代表广告已消失）
  - `点击后按钮消失`（复核确认原候选消失后才升级；无法确认时保持“点击已派发”）
  - `未匹配`（`MAX_SCANS_REACHED`、`AMBIGUOUS_TARGETS`，以及第 7 轮起的近距未命中诊断原因码；见下方诊断条目；无近距未命中的超时/离开前台/熄屏/中断/关闭总开关/取消选择/瞬态失败不写入）
  - `安全中止`（敏感页面/只能点全屏可点击区域/无法确认点击区域/界面结构异常且有限重试耗尽；提取失败按包名进程内去重只写一次）
  - `点击失败`（ACTION_CLICK 返回 false 且无可用降级、手势被取消/拒绝、重扫后位置不稳定、控件失效、点击结果看门狗超时 `CLICK_RESULT_UNKNOWN` 等，带对应原因码）
  - `已退出误触跳转`（第 8 轮 D，仅开启「误触保护」且 `performGlobalAction(GLOBAL_ACTION_BACK)` 被系统接受时写入；`packageName` 为被保护源应用，`targetPackage` 为误跳落地页包名）
  - 时间戳统一来自墙上时钟（`RecordFactory`），会话定时仍使用 `uptimeMillis`；每个会话最多写一条结果记录；
  - **近距未命中诊断（第 7 轮 B）**：`RuleEngine` 对疑似跳过节点（强文本/强描述/弱文本/弱描述/控件 ID）做硬门槛诊断 `NearMiss(gate, candidateType, region)`：门槛包括区域外（含屏幕外）、尺寸过大、尺寸过小、危险词/排除词上下文、不可见或禁用、包名不符，以及弱文案通过全部门槛但该应用未开启弱识别；`region` 只存九宫格名称（左上/中上/右上/左中/中部/右中/左下/中下/右下，按中心点归一化坐标划分），**不存任何按钮文字或屏幕内容**。`SkipCoordinator` 在会话内暂存最高优先级的近距未命中（区域外 > 过大 > 过小 > 危险上下文 > 弱文案未开启），仅在 `TIMEOUT`/`MAX_SCANS_REACHED`/`LEFT_FOREGROUND`/`SCREEN_OFF` 结束且 `outcomeWritten` 中没有任何结果记录时，写入至多一条 `NO_MATCH` 诊断（原因码 `NEAR_MISS_OUTSIDE_REGION`/`NEAR_MISS_TOO_LARGE`/`NEAR_MISS_TOO_SMALL`/`NEAR_MISS_DANGEROUS_CONTEXT`/`WEAK_TEXT_SEEN`，`candidateType` 为候选类型，`region` 为九宫格）；后续扫描真正匹配并预览/点击、或已有安全中止/点击失败等记录时不写诊断；不可见/禁用/包名不符没有对应原因码，不落库；没有任何近距未命中的普通超时仍然完全静默（A3 降噪原则不变）；记录页与“上次结果”复用中文映射，`WEAK_TEXT_SEEN` 记录行提供“去设置”按钮跳转到应用页并打开该应用的「更多选项」弹层；
  - 跨会话竞态隔离：迟到结果先调用 `tracker.endSession(sessionId, …)`，仅当返回非空（确实结束了同 ID 的当前会话）时才取消扫描/超时消息并清理 lastObservation；`SessionMessagePolicy` 保证旧会话迟到结果不会取消新会话调度；复核消息带 `sessionId` 且互不取消。
- **数据层并发与持久化（第 2 轮加固）**：
  - `SettingsRepository` 每次写入都在 DataStore `edit {}` 事务内做原子读改写（解析当前 prefs → 只改目标字段 → 写回），并由仓库内 `Mutex` 按调用顺序串行化写入与乐观内存状态更新；引擎线程的 `enqueueMarkPreviewMatched` 与 UI 的 `setAppAutoClick`/`setAppSelected` 并发时不会互相覆盖；
  - `todayVerified/totalVerified`、`todayTriggers/totalTriggers` 与 `today_date` 均持久化在本地 DataStore 中，进程被杀重启后从磁盘恢复；记录列表保留最新 200 条，淘汰最旧记录只影响 `records` 列表，不会回退累计/当日计数；跨天时首次写入会重置当日已跳过与识别计数；
  - **按应用统计（第 8 轮 B）**：`perAppStats_json` 独立保存 `Map<包名, AppStat(todayVerified, totalVerified, todayReverted, totalReverted)>`；读取与写入时若 `today_date` 不是本地当天则 `today*` 清零、累计值保留；新增或升级为 `CLICK_VERIFIED_GONE` 对应包 `todayVerified/totalVerified +1`（重复升级不重复计数，直接新增 `CLICK_VERIFIED_GONE` 同样计数）；新增 `JUMP_REVERTED` 对应源应用 `todayReverted/totalReverted +1`（不计入识别次数与全局已跳过）；淘汰 200 条以外记录不影响 `perAppStats`；`clearAll` 同时清空；
  - 记录写入失败提示在进程内按“失败连续段”去重（首次失败触发一次，之后持续失败不重复提示，任意一次成功写入后复位）；进程重启后状态从零开始，新进程首次写入失败会再次提示一次。
- **统计口径**：`todayVerified / totalVerified` 在新增 `CLICK_VERIFIED_GONE` 或由其他状态升级时各 +1（重复写入同一结果不重复计数），跨天自动重置当日值，`clearAll` 全部归零；`todayTriggers / totalTriggers` 仍统计识别次数（含预览与点击尝试，`JUMP_REVERTED` 不计入）；统计页横幅显示今日拦截/累计拦截/识别次数（含预览），最近 7 天图只统计最近 ≤200 条记录中的 `CLICK_VERIFIED_GONE`；按应用列表的今日/累计来自独立持久化的 `perAppStats`（淘汰记录不减计数），误触回弹次数取 `totalReverted`；已卸载（当前不在 MAIN/LAUNCHER 列表）的应用灰显并标注“已卸载”。CSV 导出保持六列不变，不包含 `region`/`targetPackage` 与 per-app 统计。
- **服务生命周期（第 2 轮加固）**：`onServiceConnected` 幂等：先释放任何旧的协调器/设置收集 Job/屏幕与包变化 Receiver，复位 `ServiceRuntime.filterApplyFailed`，用哨兵包初始化事件过滤，收到首个设置快照后经 `applyServiceInfo` 应用真实过滤（成功清除失败标记，失败置位）；`onInterrupt` 结束当前会话；`onUnbind`/`onDestroy` 停止协调器、注销 Receiver 并调用 `ServiceRuntime.onDisconnected` 复位 `connected` 与 `filterApplyFailed`，因此用户按提示在系统设置关闭再开启服务后，失败提示会自动消失而不会卡住。
- **空闲停止扫描**：没有会话时不创建任何定时器/轮询/Alarm；仅被动接收窗口事件并做 O(1) 判断。`onInterrupt`、`onUnbind`、`onDestroy` 以及关闭总开关时会移除全部待处理任务并结束会话。
- **不长期持有节点/窗口/Activity**：`SkipCoordinator` 不保存 `AccessibilityNodeInfo`、窗口或 Activity；节点引用只在单次扫描与点击期间存在，预览/拒绝/点击结束后立即清空；`ServiceRuntime` 仅持有服务的 `WeakReference`。

---

## 10. 静态规则文件（`app/src/main/assets/rules.json`）

- 使用 `kotlinx.serialization` 严格解析（未知字段、缺失必填字段、类型错误均失败），随后做语义校验：
  - `schemaVersion` 必须为 1；`version` 符合 `[A-Za-z0-9._-]{1,32}`；
  - `launchWindowMs` 1000–15000；`scanThrottleMs` 50–2000；`maxScans` 1–300；`cooldownMs` 5000–60000；`minScore` 0–500；
  - `safeRegions`：1–8 个归一化安全区域，每个区域各值 0–1 且 `left < right`、`top < bottom`（宽高至少 0.01），列表不得为空；旧字段 `safeRegion` 仍兼容（只写它时视为单元素列表，二者同时存在时以 `safeRegions` 为准；应用覆盖同样支持这两个字段，未指定时回退全局区域）；`safeRegions` 与 `safeRegion` 都没有时校验失败；
  - 模式列表最多 64 条、单条 ≤128 字符、禁控制字符、必须能被 **RE2/J** 编译、禁止 `.*`/`.+` 无界通配；
  - 负向/排除词为字面量，最多 64 条、单条 ≤32 字符；
  - `apps` 最多 100 个，`packageName` 必须是合法包名且不重复，覆盖字段范围同样校验。
- 任何不合法规则（JSON 损坏、数值越界、非法正则等）都会使 `RuleRepository` 安全回退到内置保守规则 `fallback-1`（禁用弱规则、无 viewId、无 App 覆盖），不会崩溃。
- 规则仅包含数据：模式、字面量、归一化区域与数值/布尔；**不支持脚本、URL、Shell、反射表达式或任意代码**，也没有远程更新/签名规则包（留到后续版本）。
- 规则优先级：全局安全门槛（不可关闭）→ App 专属覆盖（`com.example.fixture` 仅为示例，不是任何真实第三方 App 的已验证规则；Debug 构建把该覆盖复制给本应用自身以测试内置模拟页）→ 通用规则。App 覆盖是追加/收紧，不会移除全局危险词。
- **应用自定义文案不属于 `rules.json`**：它们来自本地 DataStore 的每应用配置（`AppConfig.customTexts`，最多 5 条 × 1–16 字符），不会写入规则包、不参与 `RulePackValidator` 校验，也不影响 `fallback-1` 回退；运行时由 `EffectiveRules.withCustomTexts` 归一化后用 RE2/J `Pattern.quote` 编译为**弱规则字面量**（整串匹配、无通配/脚本/远程更新），只对配置的应用生效，`ruleId` 为 `custom-text-N` 不含原文；危险词/排除词、安全区域、尺寸与敏感页面门槛始终先于自定义文案生效，预览确认门控沿用 `ActionGatePolicy`。

---

## 11. 隐私与本地数据

只保存在本机应用私有 DataStore 中：

- 是否同意无障碍披露（当前披露版本 `DISCLOSURE_VERSION = 3`）、披露版本、同意时间、是否已完成首次设置向导（`setup_completed`，v0.4.1 新增）；仅当同意版本低于 3 **且**从未完成向导时才视为需要重新同意（保留应用白名单与处理记录）；已完成向导的用户在披露版本更新时视为继续同意，并在本机 DataStore `edit {}` 内静默把 `consent_version` 刷新到当前版本（重大变更仍通过应用更新说明告知，披露页与向导同意步骤有说明）；从 v0.4.0 及更早版本覆盖升级且已有 `consentAccepted == true` 的老用户首次启动自动写入 `setup_completed = true` 并刷新落后的同意版本，不显示向导；
- 总开关、跳过时是否显示提示（`skip_toast_enabled`，默认开启）、常驻通知与保活开关（`keep_alive_notification_enabled`，默认开启）、误触保护开关（`accidental_jump_guard_enabled`，默认关闭）、已勾选应用白名单、每个应用“仅识别 / 自动点击”设置、是否已有预览匹配记录、每个应用的**弱文案识别开关**（`allowWeakText`，默认关闭），以及每个应用用户自行添加的**自定义识别文案**（`customTexts`，最多 5 条 × 1–16 字符，原样保存在本机 `app_configs` JSON 中）；
- 规则版本号；
- 最近最多 **200 条**处理记录：时间（墙上时钟 Unix 毫秒）、包名、结果状态、规则 ID、候选类型、原因代码，以及诊断记录可选的**九宫格位置**（`region`，仅“左上/中上/…/右下/中部”之一）和 `JUMP_REVERTED` 记录的**目标落地页包名**（`targetPackage`）；旧版本写入的错误时间戳（单调时钟值，早于 2020-01-01）在解析时自动过滤丢弃；
- 按应用统计 `perAppStats`（每包今日/累计拦截与误触回弹次数，独立于 200 条记录）；
- 今日/累计识别次数（原“今日/累计触发次数”，= 仅匹配/点击已派发/点击后按钮消失/点击失败）与今日/累计已跳过次数（`CLICK_VERIFIED_GONE`，新增或升级时计数且不重复计数）。

**不保存**：完整界面文字、contentDescription 原文、截图、完整节点树、密码/输入内容、设备标识符、浏览历史。节点文字仅在内存中归一化并用于单次扫描，扫描结束即丢弃；Debug 日志只输出短代码，不输出节点内容。默认桌面只提供窗口切换事件作为“已离开”信号，不读取桌面界面内容。

**第 3 轮新增功能的本地数据边界**：

- 跳过反馈 Toast 只显示“应用名 + 结果类型”（如“已跳过「某应用」的开屏广告”），**不包含任何屏幕文字、按钮文字、节点内容或页面信息**；应用名只对白名单应用查询 `PackageManager` 标签，不查询、不记录其他应用信息；
- 首页数字动效、应用列表“上次结果”只读取本地已有的计数与最近 200 条记录，不产生新的持久化字段，不联网；
- 受限设置引导按钮只发送打开本应用自身应用信息页的系统 Intent，不携带其他数据；
- 快捷设置磁贴只读取本地 DataStore 设置与进程内的服务连接状态，不读取任何界面内容、不收集设备信息；点击只写入本地总开关。

**第 4 轮新增功能的本地数据边界**：

- 自定义识别文案由用户主动输入并只保存在本机 DataStore 的 `app_configs` 中（不联网、不上传、不写入 `rules.json`）；仅在内存中归一化后用于匹配该应用的界面节点，节点原文仍不落盘；记录中的 `ruleId` 只写 `custom-text-N` 不含用户原文，Toast（“已识别到「应用名」的跳过按钮…”）也不包含自定义文案或任何界面文字；
- “最近 7 天”统计图与记录筛选完全由本地已有的最近 ≤200 条记录与计数派生，不新增持久化字段、不联网、不读取其他应用数据；
- 应用“更多选项”弹层仅在应用内显示用户自己填写的内容，输入校验提示不弹 Toast，关闭后不保留输入草稿（仅已在 DataStore 保存的文案保留）。

**第 7 轮新增功能的本地数据边界**：

- **识别诊断记录**属于 `NO_MATCH`，只包含：原因代码（`NEAR_MISS_OUTSIDE_REGION` / `NEAR_MISS_TOO_LARGE` / `NEAR_MISS_TOO_SMALL` / `NEAR_MISS_DANGEROUS_CONTEXT` / `WEAK_TEXT_SEEN`）、候选类型（强文本/强描述/弱文本/弱描述/控件 ID）和九宫格位置（由候选中心归一化坐标划分的 3×3 区域名称）；**不包含**任何按钮文字、contentDescription 原文、节点文本、截图或节点树；可见/禁用/包名不符等无原因码的门槛只用于内部判断、不落库；
- **应用级弱文案开关**（`allowWeakText`）只保存在本机 DataStore 的 `app_configs` 中，并随设置备份 JSON 的可选字段 `allowWeakText` 导出/导入（旧格式备份缺省按 `false` 处理）；开启后仅影响该应用的候选准入与评分阈值，不读取、不保存任何其他内容；
- 记录 CSV 导出仍为原有六列（时间、包名、结果、候选类型、规则 ID、原因代码），不新增九宫格列；长按记录详情的原始代码展示会显示“所在区域”。

**第 8 轮新增功能的本地数据边界**：

- **看板娘与品牌图片**为随包内置的本地静态资源（`res/drawable-nodpi/` 与 `res/mipmap-xxxhdpi/`），AI 生成插画（doubao-seedream-5.0-pro），不联网、不下载、不读取相册；
- **按应用统计**只保存在本机 DataStore 的 `per_app_stats_json` 与 `today_date`：包名、今日/累计拦截次数、今日/累计误触回弹次数；不含任何界面文字，不随备份导出，不联网；
- **常驻保活通知**只显示“清屏运行中 · 今日已拦截 N 次”与“暂停”动作，应用名/次数来自本地统计，不包含任何屏幕内容；点击打开本应用主界面；“暂停”只写本地总开关；`BootReceiver` 只读取本地设置与系统无障碍启用状态，通知权限未授予时不发通知；
- **误触保护**（默认关闭）在开屏启动窗口内只读取 `rootInActiveWindow.packageName`（仅包名）与 `AccidentalJumpPolicy` 的内置常见落地页包名列表比较，不读取落地页任何界面内容、不记录落地页内容；命中时只执行一次系统返回键，并在本地记录中保存源应用包名与目标包名（`targetPackage`），同时累加源应用的误触回弹统计；
- 统计页与记录页一样只从本地 DataStore 派生，不新增网络请求或第三方 SDK。

**第 9 轮（v0.4.1）新增功能的本地数据边界**：

- **首次设置向导**只读写本机既有 DataStore 字段：新增的 `setup_completed`（是否完成向导），以及 `consent_accepted` / `consent_version` / `consent_accepted_at_ms`、`master_enabled`、`skip_toast_enabled`、`keep_alive_notification_enabled`、`accidental_jump_guard_enabled` 与 `app_configs`（应用选择、仅识别/自动点击、自定义文案、弱文案开关等）；不新增网络请求、不新增权限、不新增任何屏幕内容采集，向导本身不执行识别或点击；
- 向导中的「去开启无障碍服务 / 打开本应用的应用信息页 / 设置为不限制 / 去设置」只发送既有系统设置 Intent 或系统对话框请求，是否开启由系统页面决定；Android 13+ 的 `POST_NOTIFICATIONS` 仅在用户打开常驻通知开关时通过系统权限对话框请求，拒绝后只在本地显示说明、不阻塞向导；
- 老用户升级迁移只在本机 DataStore 内补充 `setup_completed = true` 与刷新落后的 `consent_version`，不会修改白名单、应用模式、自定义文案、预览标记、处理记录或统计；「重新运行设置向导」只把 `setup_completed` 置回 `false`，不清空任何既有本地数据。

**第 10 轮（v0.4.2）新增功能的本地数据边界**：

- **按安全区域裁剪读取**只减少每次扫描读取的节点数量与范围（仅关注区域附近的子树、祖先链与敏感控件），不新增任何持久化字段，不保存屏幕原文、截图或节点树；密码/可编辑等敏感控件标记只在内存中用于裁剪判断与敏感页面中止，不落盘、不写日志；
- **软限制截断**（`ExtractionResult.Success.truncated=true`）只在 debug 构建输出短码 `EXTRACTION_TRUNCATED`，**不写入任何记录、不进入统计、不标记“可能不支持”**；`RecordLabels` 新增的 `EXTRACTION_TRUNCATED → 界面结构过大，已只读取按钮可能出现的位置` 仅作为 debug/长按详情的映射说明，正常不会作为记录原因码落库；
- **连续提取失败计数**（`ExtractionFailureTracker` / `ServiceRuntime`）只在进程内存中保存包名与连续失败次数，不写 DataStore；只有连续 2 个会话失败后才沿用既有 `SAFE_ABORT` 记录与进程内 `unsupportedPackages` 集合，不新增权限、不联网。

**第 5 轮新增功能的本地数据边界**：

- **设置导出文件**由用户通过系统文件选择器（SAF `CreateDocument`）主动保存到用户选择的位置，**只包含**：`format`（`splash-skipper-settings`）、`version`（1）、`masterEnabled`、`skipToastEnabled`、`apps`（每个包的 `selected`、`autoClick`、`everMatchedInPreview`、`customTexts` 与 v0.3.1 起导出的可选 `allowWeakText`，其中自定义文案是用户自行填写并已在本地保存的内容；旧备份缺少 `allowWeakText` 仍可导入并按 `false` 处理）；**不包含**披露同意状态/同意版本/同意时间、引导与服务确认标记、规则版本、处理记录、任何统计计数、设备标识符或屏幕/节点内容；导入只覆盖总开关、提示开关与 `apps`，不读取也不修改同意状态与记录，并在内存中把 `everMatchedInPreview` 一律重置为 false；文件读写仅通过 SAF 返回的 URI 进行，应用不申请任何存储权限；
- **记录 CSV 导出文件**由用户通过 SAF `CreateDocument("text/csv")` 主动保存，**只包含记录本身已有的六个字段**：时间（本地 `yyyy-MM-dd HH:mm:ss`）、包名、结果（中文标签）、候选类型（中文标签或空）、规则 ID（已有规则 ID 或 `custom-text-N`，不含自定义文案原文）、原因代码；不含屏幕原文、contentDescription、截图、节点树、设备信息，也不含设置、同意状态或统计计数；UTF-8 编码并在写入时添加 BOM；不申请存储权限；
- **批量操作**只修改本地 DataStore 中应用配置的 `selected` / `autoClick`：`全选（仅识别）` 与 `全部设为仅识别` 保留自定义文案与 `everMatchedInPreview`，`清空选择` 也不删除自定义文案、预览标记、处理记录或同意状态；不向任何外部组件发送数据。

`allowBackup=false`、`fullBackupContent=false`，并提供 `data_extraction_rules.xml` 排除云备份与设备间迁移。应用不申请 `INTERNET` 权限，不存在任何上传路径。

用户可在“设置”中：
- **撤回同意并关闭服务**：撤销同意、关闭总开关，等待本地写入确认（最多 2 秒）后才调用 `disableSelf()` 请求关闭无障碍服务；界面仅在持久化成功后提示结果（服务未连接时提示手动关闭并提供“打开无障碍设置”动作），写入失败会留在对话框内提示“撤回失败，请重试”；不会自动删除记录；
- **关闭无障碍服务**：调用系统 `disableSelf()` 并在约 500ms 后重新查询系统授权状态，结果通过 Snackbar 提示；重新使用需用户在系统设置中手动开启；
- **清除本地记录**：删除全部记录并把今日/累计 已跳过 与 识别 次数以及按应用拦截/误触回弹统计归零；
- 所有设置写入失败时通过 Snackbar 提示“保存失败，请重试”；记录写入失败只提示一次（不重复弹窗）；
- 在系统中直接关闭无障碍服务或卸载应用也会停止全部处理。

---

## 12. 已知能力边界（请务必阅读）

1. **不保证所有 App、所有版本均可跳过**。只处理能通过无障碍节点读到“跳过”按钮的原生开屏广告：
   - 支持：跳过按钮为独立节点/可点击小容器，文案为强规则形式，或有经过验证的 App 专属规则（含 viewId、弱文案等）。
   - 不支持：Canvas/SurfaceView/自绘/纯图片/游戏引擎开屏；不暴露节点的 WebView；没有跳过按钮；必须看完倒计时才出现或超过 7 秒窗口；需要长按/滑动/摇一摇；信息流、插屏、激励视频、网页广告；开屏之后的弹窗广告。
2. **已知漏跳场景**：
   - 从桌面返回同一应用已通过默认桌面离开信号支持重新识别（该信号只使用桌面的窗口切换事件，不读取桌面内容）；但**切到未勾选的应用再返回时**收不到离开信号，仍采用保守策略不重新布防，可能漏跳；若系统无法解析默认桌面或桌面不发送窗口事件，同样可能漏跳；
   - 离开应用后不足约 0.8 秒的重入防抖时间、或点击后 5 秒冷却期内重新打开同一应用时，本次不会重新布防；
   - **从已勾选应用 A 切到另一个已勾选应用 B，再在 A 因 `LEFT_FOREGROUND` 结束后的约 0.8 秒重入防抖内切回 A**：A 处于防抖冷却中被拒绝，本次不会重新布防，且前台基线已被置为 A，A 之后的内部切换也不会再布防；需要再次离开（回桌面或切到其他已勾选应用）并等待防抖结束后再进入；
   - 跳过按钮不在默认的两个安全区域（右上 `x≥0.5, y≤0.3` 与右下 `x≥0.5, 0.60≤y≤0.97`）、尺寸过小/过大、或被状态栏等更高层窗口遮挡时不会点击；**B 站/5E 等应用若跳过按钮位于左侧或中部仍不会点击；若其开屏广告是自绘 SurfaceView/游戏引擎/WebView/纯图片或按钮不暴露无障碍节点，仍无法识别**；位于底部系统手势区（中心 `y > 0.95`）或贴近左右边缘（`< 2%`）的按钮只有节点可点击时才会被点击，不会派发模拟手势（避免触发系统手势导航）；
   - 目标 App 改版或广告 SDK 更换控件结构后可能失效；
   - 节点/深度/时间/子节点预算自 v0.4.2 起为**软限制**（3000 节点 / 40 层 / 300ms / 每节点 200 子节点）：只读取安全区域外扩 8% 与敏感控件，超限时返回 `truncated=true` 的截断快照并继续正常评测，不再因此写入“安全中止”或提示“可能不支持”；`truncated` 仅记录 debug 日志短码 `EXTRACTION_TRUNCATED`，不落库；
   - 只有框架异常/根无效导致提取失败时才进入 `150→300→600→600ms` 有界重试；单次会话失败静默结束（不记录、不标记），**连续 2 个会话都失败**才写入一次 `SAFE_ABORT` 并在应用行提示“可能不支持：界面结构无法读取”（同一应用进程内只提示/记录一次，成功提取会重置连续失败计数）。**若开屏为自绘 SurfaceView / WebView / 游戏引擎 / 纯图片，节点不可读，仍无法识别**；
   - 勾选的应用在冷启动时若 `rootInActiveWindow` 超过 **1500ms** 仍未切换到目标包名，该次窗口事件会静默放弃（不写记录）；会话启动 **1200ms** 内 root 仍为空/包名不一致时每 150ms 重扫，超过后也会静默结束该次会话。`PendingArm` 到期后若同包 `content-changed` 事件到来且此时 `rootInActiveWindow` 已是目标包，会经 `tryArmFromContent` 尝试布防：此前有离开信号（如来自默认桌面）或前台基线为空时可以重新布防；若 tracker 仍认为该包处于同一前台且没有离开信号（例如该应用已在内部 Activity 切换），则继续保持不布防；
   - 默认桌面的内部窗口切换（抽屉、文件夹、搜索等）只会反复标记“已离开”，不会读取 root、扫描或写记录，也不影响之后重新打开应用时的布防；
   - 节点点击返回 false 后需要重新扫描确认候选位置稳定才做手势降级；若重扫时按钮位置变化、候选消失或页面跳转，会写入 `CLICK_FAILED(GESTURE_NOT_CONFIRMED)` 并放弃，绝不基于旧坐标点击；
   - 点击结果看门狗（默认 3 秒）超时后，本次点击结果无法得知，会结束会话并记录 `CLICK_FAILED(CLICK_RESULT_UNKNOWN)`，随后需等待 ≥5 秒点击冷却才能再次布防；迟到或重复的点击结果不会改写已写入的记录。
3. **不会绕过**：倒计时、登录/注册/实名、付费、DRM、系统权限弹窗、锁屏、输入法、通知栏均不处理；遇到密码或敏感授权页面直接中止会话。
4. **Debug 模拟页**（`FixtureActivity`）只是本应用 Debug 构建内的测试界面，**不是**任何真实第三方 App 已适配的证明；Release 不含该页面与 Debug 测试规则。
5. **平台限制**：Android 13+ 侧载受限设置、Android 15/16 增强确认模式、Android 17 高级保护模式（可能禁用非无障碍工具类无障碍服务）以及其他厂商策略都无法绕过；部分 ROM 或系统版本可能使本服务无法开启或随时被停止。
6. 不包含远程规则更新、签名规则包、OCR、截屏识屏、云端大模型；这些属于后续版本评估内容。
7. **跳过提示 Toast 的可见性**：设置为系统 `Toast.LENGTH_SHORT`（主线程调用），显示与否受系统通知/勿扰/Toast 队列策略、厂商 ROM 以及全屏/游戏场景影响；Toast 本身不使用通知、前台服务或悬浮窗（v0.4.0 起另有可选的保活常驻通知，与 Toast 无关且可在设置关闭）。Toast 未出现不代表没有识别或点击，实际结果以“记录”页为准；Toast 内容只含应用名与结果类型。
8. **首页数字动效**：动画时长 250ms，遵循系统动画时长缩放/移除动画设置；关闭动画时数字直接更新。动画只影响视觉呈现，统计数值与记录写入时机不变。
9. **快捷设置磁贴**：需要在系统快捷设置编辑器（下拉通知栏 → 编辑/铅笔）中手动添加；部分 ROM 可能不展示第三方磁贴或编辑方式不同。磁贴只读取并切换总开关，不会启动、重启或修复无障碍服务；显示“服务未运行”时需到系统设置检查服务。磁贴“已开启/服务未运行”依赖进程内 `ServiceRuntime.connected` 与本地设置流，若系统未及时回调磁贴监听，显示可能短暂滞后；点击后的总开关写入为异步，极慢存储下磁贴刷新可能稍有延迟。
10. **强文案变体规则的覆盖范围**：第 3 轮新增的 6 条 `strongText` 只是保守的格式化变体（可选空格/全角空格、`开屏/启动` 限定、`此/本`、1–30 倒计时及括号、`›/»/>/→` 箭头），不是语义理解；仍不匹配只写“跳过/关闭/×/Skip”的弱文案、带其他文字（如 `Skip > now`、`跳过广告。`、`跳过 广告领取`）或超出 1–30 的倒计时。各厂商广告 SDK 文案各不相同，无法保证覆盖；新增变体不放宽 `minScore`、安全区域、尺寸与危险词门槛。
11. **应用自定义识别文案的边界**：它只是“整串字面量匹配”（归一化后），不是语义/模糊/子串匹配——按钮文案必须与用户填写的文字完全一致（仅忽略全半角、大小写、首尾空白与连续空白差异），带额外文字不会命中；最多 5 条、每条 1–16 字符，不支持正则/通配/变量；只匹配该应用的 `text` 与 `contentDescription`；仍必须满足安全区域、尺寸限制、可见可用、非敏感页面、上下文无危险词/排除词等全部硬门槛，用户填写的危险词（如“下载”）会被否决；自定义规则是弱规则，自动点击前必须完成一次「仅识别」预览匹配（首次命中记录 `MATCH_ONLY(WEAK_RULE_NEEDS_PREVIEW)`，`ruleId` 为 `custom-text-N`），新增文案会重置该应用的预览确认标记；由于阈值下调到 40，仅能通过手势点击（无任何可点击自身/父节点，弱信号 35 分）的自定义文案候选不会命中；预览确认标记按应用记录而非按单条文案记录，一旦该应用完成过预览匹配，其余同应用自定义文案也会被视为已确认（沿用现有 `everMatchedInPreview` 语义）；修改/删除文案不会删除历史记录；按钮结构无法读取、WebView/自绘等不支持场景仍不支持。
12. **最近 7 天统计图与筛选的口径**：图表只统计本机保留的最近 ≤200 条记录中的 `CLICK_VERIFIED_GONE`，更早被淘汰的记录或清除记录后不计入；只按本机时区自然日划分，不跨设备同步；记录筛选只影响列表显示，不改变顶部统计、7 天统计图或页脚；筛选状态仅在当前页面生命周期/进程重建可保存范围内保留（`rememberSaveable`），卸载或清除应用数据后丢失。
13. **自定义文案设置入口的交互**：更多选项弹层采用应用内模态遮罩卡片（非系统 `AlertDialog` 窗口），以便保持在应用列表同一组合/窗口内；返回键或点击遮罩关闭，输入草稿与未提交错误提示不保存；写入失败时通过 Snackbar 提示“保存失败，请重试”，弹层内不会假装已添加。
14. **设置备份与恢复的边界**：导入确认后会**整体覆盖**当前的总开关、提示开关与全部应用配置（文件中没有的现有应用配置会被移除；文件中包含但当前未安装/已卸载的包会保留在本地配置中）；**导入会重置所有应用的 `everMatchedInPreview` 为 false**，因此导入后强规则仍可按原模式自动点击，但弱规则（包括自定义文案）首次识别只会记录 `WEAK_RULE_NEEDS_PREVIEW`，必须重新完成一次「仅识别」预览确认后才会自动点击；导入不包含也不修改同意状态、引导/服务确认标记、规则版本、记录与计数，若当前本机尚未同意披露（或旧同意需重新同意），即使备份中 `masterEnabled=true`，引擎仍不会处理任何应用，直到在本机重新同意；备份格式 `version` 只接受 1，未知字段、缺失字段、用字符串冒充数字/布尔、非法包名、超过 500 个应用、超过 256KB、超过 5 条或超过 16 字符/含控制字符/重复的自定义文案都会被整体拒绝且不做任何修改；备份文件未加密、未签名，只包含本应用选择与设置，请用户自行妥善保管导出文件；导出/导入/CSV 写入失败分别通过 Snackbar 提示“导出失败，请重试”/“保存失败，请重试”，读取失败提示“读取文件失败，请重试”。
15. **记录 CSV 导出的边界**：导出的是点击导出时本机保留的最近 ≤200 条记录快照（按时间戳倒序、相同时间保持原有顺序；不含更早被 200 条上限淘汰或已被“清除本地记录”删除的记录，也不包含累计/当日计数）；空记录时只导出表头行；结果与候选类型为现有中文标签，规则 ID 与原因代码为原始代码（可能为空）；标准为 RFC 4180 转义、每行以 `\r\n` 结尾、写入时加 UTF-8 BOM（纯函数 `buildRecordsCsv` 不含 BOM）；导出文件由系统文件选择器选择保存位置，文件名建议为 `SplashSkipper-records-YYYYMMDD.csv`，用户可在选择器中改名；不申请存储权限；CSV 内容不含任何屏幕原文/节点树/设备信息。
16. **应用列表批量操作的边界**：`全选（仅识别）` 只作用于当前可启动应用列表（`MAIN/LAUNCHER` 查询结果），会把其中所有应用（包括原本处于自动点击的应用）一次性设为已勾选且仅识别；已卸载但此前已勾选的条目不在可启动列表中，保持原状并继续显示在“已卸载”分组；`全部设为仅识别` 关闭所有已选择应用的自动点击，但保留选择状态、自定义文案与 `everMatchedInPreview`（重新开启自动点击时无需重新预览）；`清空选择` 取消所有已选择应用（含已卸载条目）并停止处理，不删除记录、自定义文案或预览标记；三项操作均为单次 DataStore `edit {}` 原子写入，写入失败时状态不变并提示“保存失败，请重试”；应用列表处于加载中、出错（包括刷新失败但保留旧列表）或为空时三个按钮不可用；若应用列表尚未加载完成，`全选（仅识别）` 不会选中任何应用。
17. **安全区域扩展与手势边缘限制的边界**：默认仅新增右下区域（`x≥0.5, 0.60≤y≤0.97`），左上/左下/中部以及屏幕最底部 3%（`y > 0.97`）仍不点击；规则包可配置 1–8 个区域，但不会自动适配每个 App 的真实按钮位置；位于底部系统手势区（中心 `y > 0.95`）或距左右边缘 `< 2%` 的候选即使命中也不会用 `dispatchGesture` 点击（仅当节点自身或其小父节点可点击时用 `ACTION_CLICK`）；`dispatchGesture` 前会再次复核任一安全区域与边缘限制，不满足时以 `UNCONFIRMED_CLICK_AREA` 失败且不重试。这一阈值只是保守估算，不同 ROM 的手势导航区域高度不同，可能仍漏跳贴近边缘的按钮。
18. **识别诊断与弱文案开关的边界**：诊断记录仅在会话以超时/达到扫描上限/离开前台/熄屏结束且该会话没有任何结果记录时写入至多一条，普通无近距未命中的超时仍不写记录；同一页面存在多个近距未命中时只记录优先级最高的一条（区域外 > 尺寸过大 > 尺寸过小 > 危险上下文 > 弱文案未开启）；“不可见/禁用/包名不符”没有独立原因码、不落库；九宫格位置按屏幕均分 3×3 计算，只保存区域名称（如“右下”），不保存坐标或任何屏幕文字；`WEAK_TEXT_SEEN` 只说明存在可见、可点击（自身或小父节点）、通过区域/尺寸/危险词门槛且仅写“跳过/关闭/×”的节点，不代表开启开关后一定能点击成功（该 App 若同时存在多个弱文案节点可能因同分而 `AMBIGUOUS_TARGETS` 放弃，或仍需预览确认）；弱文案开关开启后仅把该应用 `minScore` 降到 40，仅能手势的弱候选（35/30）仍不命中，且每次开启都会重置该应用的 `everMatchedInPreview`，必须重新用「仅识别」确认一次；关闭开关不会清除已有预览标记；诊断记录不影响 A3 统计口径（`NO_MATCH` 不计入识别次数与已跳过次数）。
19. **品牌、看板娘与图标资源边界**：看板娘「小清」插画（doubao-seedream-5.0-pro）与图标前景为随包内置的静态本地资源，不联网下载、不读取相册；欢迎页 `img_hero` 在极小屏/横屏/超大字体下可滚动查看底部按钮；不同桌面/启动器对 Android 13+ monochrome 主题图标的支持不同；产品更名「清屏」不改包名（`com.example.splashskipper`），可覆盖升级并保留原有设置与记录。
20. **开机自启与保活边界**：无障碍服务由 Android 系统在开机后自动重新绑定，清屏不实现也不承诺“自启无障碍”；`KeepAliveService` 仅在“同意 + 总开关开启 + 常驻通知开关开启且无障碍服务已连接”时运行，Android 13+ 拒绝 `POST_NOTIFICATIONS` 后保活仍运行但常驻通知不可见；`onTaskRemoved` 及开机恢复在 Android 12+ 受后台启动 FGS 限制，失败仅捕获一次不重试；`BootReceiver` 只监听 `BOOT_COMPLETED`（不监听直接启动/快速开机），开机后可能延迟；各 ROM 自启动管理页 Intent 不同且无法可靠检测是否成功，失败会回退应用信息页；电池优化对话框需用户手动确认；即使用户开启全部保活措施，系统或用户强杀仍可能终止进程。常驻通知开关与误触保护开关不包含在设置备份文件中。
21. **按应用统计边界**：`perAppStats` 自 v0.4.0 起独立累计，旧版本历史记录/计数不会回填为按应用统计（全局今日/累计已跳过计数保留）；每包今日次数在本地日期翻转后的读取/写入中清零，累计值保留；已卸载判断基于当前 MAIN/LAUNCHER 可启动列表，包名不在列表即灰显并标注“已卸载”（不保证在其他用户/工作资料下仍安装）；`JUMP_REVERTED` 不计入识别次数与“已跳过”，只计入独立「误触回弹」筛选与 `todayReverted/totalReverted`；按应用统计不受记录筛选影响，但会被“清除本地记录”一并清零；CSV 导出保持六列，不导出九宫格位置、目标包名和按应用统计。
22. **误触保护边界（实验性，默认关闭）**：仅在开屏启动窗口内、扫描到 root 包名切换到内置常见浏览器/应用商店/购物/短视频等内容落地页列表且不等于目标应用/本应用/默认桌面/`com.android.systemui`/输入法（含 `inputmethod` 或 `.ime` 兜底）时，执行一次 `GLOBAL_ACTION_BACK`（每会话最多一次、计入每会话 2 次动作上限）；不会触发于未知包名，也可能误退回用户在开屏期间主动发起的正常跳转；系统/ROM 忽略返回键或 `performGlobalAction` 返回 false 时写入 `CLICK_FAILED` 而不计数误触回弹；不读取落地页界面内容；开启后披露版本为 3。
23. **首次设置向导边界**：向导是本地配置流程，**不会自动开启无障碍服务，也不会静默修改电池优化或自启动设置**，也不能替代系统授权、Android 13+ 受限设置确认或厂商 ROM 的自启动/后台允许；Android 13+ 通知权限可以拒绝，拒绝后常驻保活仍运行但通知不可见，且不阻塞向导后续步骤。「全部应用加入（推荐）」只针对当前 MAIN/LAUNCHER 可启动应用并统一设为「仅识别」（不会包含未安装或当前不可见的应用）；「我来选择」内嵌列表与「应用」页共用同一白名单。完成页的「去开启」只跳转系统无障碍设置；无障碍未开启、未选择应用、常驻通知关闭等未完成项会以中性色列出提示，但不会阻止点击「开始使用」完成向导。「重新运行设置向导」保留现有设置、白名单、记录与统计，若未完成即退出，下次启动仍会进入向导。老用户自动迁移仅针对已有 `consentAccepted == true` 的安装；曾点“暂不开启，先看看”但从未同意过的用户会进入向导完成一次设置。已完成向导后披露版本更新视为继续同意并静默刷新同意版本，重大变更仍通过更新说明告知，用户可随时在设置中撤回同意。
24. **v0.4.2 关注区域裁剪与软限制边界**：裁剪读取只覆盖与“安全区域外扩 8% 屏宽/屏高”相交的节点子树、其祖先链，以及遍历可达的敏感控件（`isPassword` / `EditText` 类 / `editable`）；完全位于关注区域之外的非敏感子树整体跳过（不会调用其 `getChild`），因此深埋在被跳过子树内部的控件（包括敏感控件）不会出现在该次快照中——关注区域外的密码框/可编辑验证码框若其祖先未与关注区域相交，则可能无法触发敏感页面中止（默认关注区域覆盖右上/右下附近，典型登录/验证码页的输入框若位于左半屏且被独立左侧容器包裹，存在该保守裁剪带来的漏检可能；如需严格整页敏感判断可后续评估对关注区域外容器做有限只读探测）。被裁剪的节点不参与危险词上下文/签名，但规则硬门槛（安全区域中心点、尺寸、可见可用、危险词）保持不变；`truncated=true` 不影响候选安全判定，只表示读取不完整，仍只点击满足全部硬门槛的候选，且不会因此记录或标记“可能不支持”。预算超限只截断读取，不保证能读到被截断区域之后才出现的按钮，可能漏跳；旧版本本地记录中的 `TIME_BUDGET_EXCEEDED` / `NODE_LIMIT_EXCEEDED` / `DEPTH_LIMIT_EXCEEDED` / `EXTRACTION_EXCEPTION` 原因码仍保留中文映射，`EXTRACTION_TRUNCATED` 仅作为 debug/长按详情的说明映射，不会单独写入记录。

### 不使用无障碍服务的可行性与替代方案

在非 Root 的标准 Android 设备上，普通应用受沙箱与输入分发机制限制：**没有任何公开 API 可以读取其他应用的界面内容，也不能向其他应用注入点击/触摸事件**（`SYSTEM_ALERT_WINDOW` 只能显示悬浮窗，不能读取或点击其他应用；`MediaProjection` 截屏需要用户每次授权且只能“看”不能“点”；`UsageStatsManager` 只有粗粒度使用统计）。因此若完全不使用无障碍服务，能实现“自动跳过开屏”的可行路线只有以下两类，且都带明显额外代价：

1. **Shizuku / ADB 方案（可在后续作为可选模块评估）**：用户通过无线调试（或电脑 ADB）手动激活 Shizuku（本质是授予 shell 级 ADB 权限）；应用在用户授权后通过 `MediaProjection` 或 shell 截图获取屏幕画面，在本地运行 OCR/模板识别定位“跳过”按钮，再经 Shizuku/`input tap` 注入点击。代价与边界：需要用户每次重启后重新激活 Shizuku（部分设备无线调试配对步骤较繁琐）；持续截屏 + 本地 OCR 体积与耗电明显更大；截屏会接触整个屏幕画面（含敏感页面），必须重新做独立披露、隐私评审与本地处理保证；不同 ROM 对 ADB/截图的限制不同，且仍无法保证识别成功率。当前版本**不包含**该方案。
2. **Root / Xposed 方案（不在本产品范围）**：解锁 Bootloader 并 Root 后，通过 Xposed/LSPosed 等 Hook 目标应用的广告加载或开屏 Activity，或直接拦截广告请求。它需要用户解锁与 Root（会清除数据、影响保修与支付/银行类应用安全），属于高权限改造方案，与本产品“无 Root、无 Hook、不修改其他应用、最小权限”的定位冲突，因此**不纳入**。

**当前选择**：清屏采用“无障碍服务 + 安全区域裁剪读取 + 软预算 + 仅点击官方跳过按钮”的路线——不需要 Root、Shizuku、截屏或 OCR，不申请 `INTERNET`，常驻开销只有事件驱动扫描与可选低优先级前台通知，是本产品范围内最轻量、最省电、权限最小的可行方案。如果未来评估 Shizuku/OCR 模块，会作为完全独立的可选项重新征求同意并更新披露版本。

---

## 13. 测试覆盖概览（JVM 单元测试 + Robolectric Compose UI 测试）

`app/src/test` 共 **270** 个测试（43 个测试类），全部在 JVM 上运行，不需要模拟器或真机（Robolectric 4.14.1 + `androidx.compose.ui:ui-test-junit4` 驱动 Compose UI 测试、真实 `SkipCoordinator` 协调器集成测试、`ShadowToast` 提示集成测试与线程测试；设置备份/CSV/批量操作/按应用统计/保活/误触策略的纯函数与仓库原子写入测试同样在 JVM 上运行）；v0.4.2 已连续 2 次全量无缓存运行通过：

- `RuleEngineTest`（28）：强文本/数字变体命中与不过度匹配；弱文案默认不点；不可见/禁用/错误包名/全屏/越界/安全区域外不点；危险词只作用候选上下文，页面其他位置“立即下载”不误伤；敏感页面中止；同分多候选放弃；父节点出口合规/全屏祖先中止/手势兜底/越界；contentDescription、viewId、弱信号分值；**第 3 轮 F**：`extendedRealWorldSkipVariantsAreStrongText` 固定 22 个新增保守变体（`跳过此/本广告`、`跳过 开屏 广告`、`跳过广告（5s）`、`跳过 5s 广告`、`Skip Ad ›`、`Skip>`、`SKIP AD`、`SkipAd` 等）均以 `STRONG_TEXT` 85 分命中；`extendedVariantsDoNotOvermatchAmbiguousLabels` 固定 `跳过`、`Skip`、`Skip it`、`Skip > now`、`跳过广告。`、`跳过 0s/31s`、`跳过广告 0/31`、`跳过 100s 广告`、`跳过 广告领取` 等不匹配；**第 4 轮 B**：`customTextsAreWeakLiteralRulesMatchingTextAndDescription`（自定义文案以 `WEAK_TEXT` 50 分 / `WEAK_DESCRIPTION` 45 分命中，全角、大小写、连续空格/零宽字符归一化，`ruleId = custom-text-N` 不含原文，正则元字符 `()`/`*` 按字面量匹配，整串匹配不命中带尾随文字）；`customTextMatchesClickableParentOutletAtWeakThreshold`（可点击父节点 40 分命中，仅手势 35 分不命中）；`customTextsDoNotBypassSafetyGatesAndRemainWeakGated`（危害描述/子节点危险词/危险词文案、安全区域、全屏、不可见仍否决；`isWeak=true` 走 `WEAK_NEEDS_PREVIEW → AUTO_CLICK` 门控；不开启“跳过/关闭/×”；空列表不改 `minScore/allowWeakText`）；`customTextsDoNotMatchOtherAppsUsingBaseRules`（基础规则与其他包不命中自定义文案）；**第 7 轮 A/B/C/D**：`multipleSafeRegionsAllowTopRightAndBottomRightOnly`（右上/右下命中，左上/左下/中部拒绝并报告九宫格“左上/左下/中部”，右下父节点出口命中）、`gestureFallbackIsBlockedNearScreenEdgesAndBottomStrip`（底部 y>0.95 与左右 2% 边缘禁用手势但仍允许节点点击，范围内手势仍可用）、`rejectedSkipLikeNodesReportPrivacySafeNearMissGates`（OUTSIDE_REGION/TOO_LARGE/TOO_SMALL/DANGEROUS_CONTEXT/WEAK_TEXT_DISABLED 门槛与候选类型、九宫格 9 个命名、不可见/禁用/包名不符门槛、无点击父节点不报弱文案）、`userWeakTextSwitchOnlyWidensLabelAdmissionAndKeepsGates`（开启弱文案：跳过/关闭/× 50 分命中、父节点 40 分命中、手势 35 不命中，区域/尺寸/可见/危险词仍否决，需 `WEAK_NEEDS_PREVIEW`，关闭不改变规则，规则包覆盖不受影响）、`separatorCountdownAndArrowSkipVariantsAreStrongText`（`跳过•5s`/`跳过 | 5`/`跳过｜5秒`/`跳过·3s`/`跳过›`/`跳过广告 →` 等文本与描述命中，`跳过•0s/31s`、`跳过•5s 广告`、`跳过>现在`、`跳过 3 >`、`跳过广告，立即进入` 等不匹配）。
- `SessionTrackerTest`（29）：
  - 初始参数（7000/150/45/5000）；白名单与根包名校验；内部 Activity 切换不重启/不延长；会话结束后内部切换不重布防；切到另一白名单 App 再切回可重新布防；
  - A7：`CLICK_ATTEMPTED` 冷却 ≥5000ms（即使配置更小也被夹到 5000ms），其余 12 种结束原因只给 800ms 重入防抖；超时后 1 秒重新进入可重新布防（`reEnteringWithinOneSecondAfterTimeoutRearms`）；
  - 1.3：桌面内部多次 `windowStateChanged`（抽屉/文件夹/搜索）只是重复离开信号，不阻断/不重复布防；A 内 Activity 切换不重启/不延长也不误布防；A → 已勾选 B → 800ms 防抖内切回 A 时 B 结束且 A 不布防（预期行为已固定），之后通过桌面离开并等待防抖可重新布防；
  - 扫描节流、超时、最大扫描次数、每会话一次点击尝试；
  - A8：`allowGestureFallback` 仅一次且必须在主点击后、必须是新一轮扫描后才能 `markGestureAttempted`，总动作数硬上限 2、无第三次动作；过期/结束会话后拒绝兜底；
  - B：P → 桌面(`onLeftForeground`) → P 重新布防；P → 未勾选应用（无信号）→ P 保持不布防；`tryArmFromContent` 的接受与拒绝条件（冷却中不吞掉离开信号、同前台拒绝、停用拒绝等）；
  - 白名单变更/关闭总开关/熄屏/中断/服务停止清理；前台基线 prime；contentChanged 门控；900 次事件风暴与时间回退；旧会话 ID 迟到调用被拒绝。
- `ActionPolicyTest`（8）：预览/自动/弱规则策略；每次请求只规划一个动作（INITIAL 不内联手势）；`GESTURE_DOWNGRADE` 仅在允许且位置稳定时规划手势；`allowsGestureFallback` 只接受失败的 `ACTION_CLICK`（手势出口/已禁用/其他失败码均拒绝）；稳定性判定要求同规则、同候选类型、bounds 在容差内。
- `CoordinatorPoliciesTest`（17）：
  - `PendingArm` 窗口内匹配与超时静默过期；**第 10 轮 B**：默认 `PendingArm` 窗口 1500ms（14 次每 100ms Waiting 轮询后在第 1500ms 过期）、会话 root 重试窗口 1200ms（150ms 间隔共 9 次扫描，边界 2100ms 剩余 100ms/2150ms 剩余 50ms），`PendingArm` 到旧的 600ms 边界仍为 Waiting；root 为空 → 150ms 重试 → 成功（计入扫描次数）；重试耗尽按 `TRANSIENT_FAILURE` 静默结束；
  - 1.3：`PendingArm` 静默过期不会消费离开信号，之后同包 `tryArmFromContent` 在 root 就绪时可重新布防；若 tracker 仍处于同一前台且无离开信号则继续拒绝（两种情形均有测试固定）；
  - **第 10 轮 B**：提取失败退避序列仍为 `150/300/600/600ms`；`ExtractionFailureTracker` 只有连续 2 个会话失败才首次标记（第 1 次失败不记录、第 2 次记录一次、后续去重；另一包独立计数），成功提取会重置连续失败计数（失败→成功→失败不标记，再失败一次才标记）；
  - 记录降噪：仅 `MAX_SCANS_REACHED`/`AMBIGUOUS_TARGETS` 写 `NO_MATCH`，`TIMEOUT/LEFT_FOREGROUND/SCREEN_OFF/INTERRUPTED/DISABLED/SERVICE_STOPPED/WHITELIST_REMOVED/TRANSIENT_FAILURE/SAFETY_ABORT/PREVIEW_MATCHED/CLICK_ATTEMPTED` 均不写；
  - 点击复核（确认消失 / 无法确认 / 容差边界）；手势结果策略（完成 / 800ms 超时 / 取消 `GESTURE_CANCELLED` / 拒绝 `GESTURE_REJECTED`）；
  - 跨会话隔离：A 点击迟到结果（`endSession` 返回 null）不清理 B 的扫描/超时调度；
  - 扫描退避序列与重置；静态无广告页 7 秒内恰好 10 次扫描（远小于 45）；
  - A8 流程：`ACTION_CLICK=false → 重扫稳定 → 恰好一次手势`；重扫不稳定 → 放弃且不标记手势。
- `RulePackValidatorTest`（11）：随包 `rules.json` 合法且只含 `com.example.fixture` 覆盖；回退规则保守；非法 JSON/空/超大/未知字段；schemaVersion、版本格式、数值范围、安全区域、正则合法性/长度/无界通配/数量、词表、App 覆盖校验；合并后保留全局危险词；**第 7 轮 A**：`safeRegionsListIsValidatedAndLegacyFieldIsCompatible`（随包默认两个区域；仅旧字段 `safeRegion` 作为单元素兼容；二者并存以 `safeRegions` 为准；空列表/超过 8 个/越界/反向/过小/缺失均拒绝；应用覆盖列表校验；回退规则也含两个区域）。
- `RecordsRepositoryTest`（8）：`todayVerified/totalVerified` 在新增 `CLICK_VERIFIED_GONE`、从其他状态升级时计数且重复更新不重复计数、`NO_MATCH` 不计入、`clearAll` 归零；跨天重置当日计数；解析旧数据时过滤早于 2020-01-01 的时间戳并保留边界及有效记录；**1.4**：模拟进程重启（关闭旧 DataStore 后在同一文件重新打开）后已验证/识别计数与记录仍保留；写入 205 条并继续淘汰最旧记录时累计/当日计数只增不减（被淘汰记录的已验证计数仍保留在累计值中）；使用可控失败 DataStore 验证写入失败同一连续段只上报一次、成功写入后复位、新失败连续段再次上报；**第 8 轮 B**：`perAppStatsTrackAddUpgradeRevertDateFlipAndClear`（按应用：升级/新增 verified +1、重复升级不重复计数、`JUMP_REVERTED` 只增加 reverted 且不计识别次数/全局已跳过、日期翻转清零 today* 保留累计、`clearAll` 清空）、`perAppStatsSurviveEvictionAndRestartAndZeroStaleTodayOnRead`（淘汰 200 条记录不减按应用累计；新仓库在次日读取时 today* 为 0、累计保留）。
- `SettingsRepositoryTest`（20）：**第 9 轮 A**：`newInstallStartsWithSetupIncompleteAndCompletionPersists`（全新安装 `setupCompleted=false`、仅同意不完成向导、`setSetupCompleted(true)` 同时持久化标记与旧引导确认并静默补齐同意版本、冷重启仍为 true）、`legacyConsentUserIsMigratedToSetupCompletedAndConsentVersionIsSilentlyRefreshed`（旧版已同意且版本落后用户首次启动自动写 `setup_completed=true`、静默刷新 `consent_version=3`、保留白名单/自动点击/同意时间，DataStore 持久化且再次冷启动一致）、`legacyUserWhoNeverAcceptedRemainsSetupIncompleteAndCanBePrompted`（从未同意过的老用户不会被迁移为已完成）、`setSetupCompletedFalseKeepsWhitelistAndCurrentConsentForRerunWizard`（重新运行向导保留白名单与当前同意）、`setAllSelectedAutoClickUpdatesOnlySelectedAppsAtomically`（仅修改已选应用 `autoClick` 且一次原子写入、保留自定义文案/预览标记/未选应用、失败返回 false 且状态不变）；`outdatedConsentRequiresReconsentWhileKeepingWhitelistAndConfigs` 明确仅在 `setup_completed=false` 且同意版本落后时要求重新同意；`consentEffectiveOnlyForCurrentDisclosureVersion` 补充完成向导后沿用同意的三参判定；**第 8 轮 C/D**：`keepAliveAndAccidentalJumpSettingsDefaultsAndPersistence`（常驻通知默认开启、误触保护默认关闭；写入后重新加载 DataStore 保持；写入失败返回 false 且状态不变）、披露版本 3 文案包含误触保护仅读取前台包名说明；**第 7 轮 C**：`allowWeakTextSettingPersistsAndEnablingResetsPreviewMarker`（默认 false；开启持久化并重置 `everMatchedInPreview`；重新加载保持；关闭保留预览标记；写入失败返回 false 且状态不变）；`DISCLOSURE_VERSION = 3` 生效判定（v2 及更早需重新同意）；旧版本同意视为需重新同意但保留白名单、自动点击与预览标记；重新同意/撤回同意；各写方法成功返回 true 并更新状态；披露文案说明默认桌面仅作离开信号且不读取桌面内容；**1.4**：写入失败时所有写方法返回 false 且内存状态保持上一次成功值，恢复后正常写入；引擎 `enqueueMarkPreviewMatched` 与 UI 并发修改 `autoClick` 时互不覆盖（`edit {}` 原子读改写 + 仓库写入互斥）；**第 3 轮 A**：`skipToastSettingDefaultsToTrueAndPersists` 验证默认开启、写入 false 后重新加载 DataStore 仍保持关闭；**第 4 轮 B**：`customTextsPersistPerAppRejectInvalidInputAndSurviveOtherEdits`（按应用分别保存/trims/归一化去重/空白、超长、控制字符拒绝/16 与 17 字符边界/5 条上限/其他设置写入保留文案/删除与未知删除/全部删除回到未设置/新增文案重置 `everMatchedInPreview`/重新加载 DataStore 持久化一致）；`customTextWriteFailureKeepsPreviousStateAndStoredValuesAreSanitizedOnLoad`（加载时裁剪、丢弃空/超长/控制字符/归一化重复并截断到 5 条；写入失败返回 `SaveFailed` 且内存状态不变，恢复后可增删）；**第 5 轮 A**：`importSettingsAppliesBackupAtomicallyResetsPreviewAndPreservesConsentAndRecords`（导入整体替换 `apps` 映射、总开关/提示开关生效、`everMatchedInPreview` 一律重置、`consentAccepted/consentVersion/consentAcceptedAtMs/serviceSetupAcknowledged` 保持、记录保持不变，手动构造 `SettingsBackupData` 也会重置标记）；`importSettingsWriteFailureKeepsPreviousState`（写入失败返回 false 且总开关/提示开关/白名单不变，恢复后导入成功）；**第 5 轮 C**：`batchOperationsSelectAllPreviewDisableAutoClickAndClearAtomically`（`selectAllForPreview` 一次写入选中列出的全部包并设为仅识别、保留自定义文案与预览标记、列表外应用不变；`disableAllAutoClick` 关闭所有已选择应用的自动点击但保留选择/预览标记/自定义文案；`clearAllSelections` 一次写入清空选择并保留预览标记/自定义文案）；`batchOperationWriteFailureReturnsFalseAndKeepsPreviousState`（写入失败三个批量方法均返回 false 且状态完全不变，恢复后生效）。
- `SettingsBackupTest`（7，第 5 轮 A）：**第 7 轮 C**：`allowWeakTextIsExportedImportedAndOptionalForOlderBackups`（导出包含 `allowWeakText` 并往返恢复、旧备份缺省为 false、非布尔类型与未知字段拒绝）；`toJson` → `parse` 往返一致且包含 format/version/masterEnabled/skipToastEnabled/apps 全部字段，JSON 不含 consent/ruleVersion/records/onboarding；`everMatchedInPreview` 无论文件值为何导入后均为 false；空 apps 合法且未安装（已卸载）包保留、自定义文案 trim；非法/空白/非对象 JSON、尾部多余内容（合法 JSON 后追加 `{}`）、错 format、错 version（2/0/字符串 "1"/小数 1.0/负数 -1）、缺失字段、未知顶层/应用字段、字符串冒充布尔/数字、apps 非对象、null 条目、customTexts 非数组、非法包名、超过 500 个应用、超过 256KB 全部返回 `Invalid`；自定义文案超过 5 条、17 字符、换行/制表控制字符、空白、空串、纯零宽字符、完全重复与归一化重复（全角/多空格）全部拒绝，恰好 5 条且含 16 字符的边界组合接受；导入时可选的前导 UTF-8 BOM 被容忍；导出文件名 `SplashSkipper-settings-YYYYMMDD.json`。
- `CustomTextRulesTest`（4）：trim 与 1–16 字符边界、空白/控制字符/纯零宽字符拒绝；归一化重复（全角/大小写/多空格）拒绝与“折叠但不删除空白”区分；5 条上限与 `sanitizeStored` 截断；删除与 `sanitizeStored` 保序丢非法项。
- `ClickExecutorTest`（1，Robolectric）：**1.2** 验证 `ClickExecutor.execute` 从调用线程跳转到传入的 Handler looper 线程（模拟引擎线程）并在该线程回调，证明执行与手势回调不再绑定主线程。
- `SkipCoordinatorTest`（20，Robolectric 真实协调器集成测试，注入假 `CoordinatorGateway` 与假 `ClickRunner`/可控时间源）：**第 10 轮 A/B**：`scanRootReceivesSessionSafeRegionsAndTruncatedSuccessIsEvaluatedNormally`（Gateway 收到的安全区域等于当前会话 `EffectiveRules.safeRegions`（默认右上/右下两个区域）；`truncated=true` 的 Success 仍正常点击并写 `CLICK_DISPATCHED`，不写 `SAFE_ABORT`、不标记不支持）、`twoConsecutiveExtractionFailureSessionsMarkUnsupportedAndWriteOneSafeAbort`（用假 Gateway 返回 `ExtractionResult.Failure(EXTRACTION_EXCEPTION)` 驱动真实 5 次扫描重试：第 1 个会话静默无记录不标记；经过 800ms 防抖进入第 2 个连续失败会话后标记 `unsupportedPackages` 并只写一条 `SAFE_ABORT(EXTRACTION_EXCEPTION)`）；`pendingArmExpiresSilentlyAndLaterContentEventRearms` 适配 1500ms 窗口；**第 9 轮 B**：新增确定性等待辅助 `awaitEngineIdle`（通过 `onPackageStateChanged` 的 `applied` 计数器建立引擎 Handler 屏障，确保扫描/点击结果消息及其延迟重扫/复核登记完成后再推进暂停时钟）与 `awaitClickRequests`（在 10 秒真实上限内小步推进 `ShadowSystemClock` 并重发内容变化事件，释放节流重扫）；`nearMissDiagnosticIsSkippedWhenRealCandidateIsHandledLater` 在首次弱扫描后先建立屏障再推进 200ms 并切换强候选，其余 6 处“等待点击请求”断言以及近距诊断、超时静默、误触回弹等推进时钟/断言静默的用例均改用屏障与确定性等待，消除全量无缓存运行时的偶发超时；**第 8 轮 D**：`accidentalJumpGuardRevertsLandingPageAndRecordsJumpReverted`（开启误触保护后模拟 root 从目标应用切到 `com.android.chrome`：假 Gateway 断言调用 BACK 一次、写入 `JUMP_REVERTED`（packageName=源应用、targetPackage=浏览器、reasonCode=null）、源应用 perAppStats `todayReverted/totalReverted +1`、不产出点击请求且后续不再按 BACK）、`accidentalJumpGuardIsOffByDefaultAndDoesNotPressBack`（默认关闭时不调 BACK、不写 `JUMP_REVERTED` 与按应用统计）；**第 7 轮 B/C**：`everyNearMissGateMapsToItsPersistedDiagnosticReasonCode`（每个门槛映射到对应原因码，不可见/禁用/包名不符返回 null 不落库）、`nearMissDiagnosticIsWrittenOnceOnTimeoutWithoutScreenText`（弱文案“跳过”在默认规则下不点击；超时后只写一条 `NO_MATCH(WEAK_TEXT_SEEN)`，候选类型 `WEAK_TEXT`、区域“右上”，任何字段都不含按钮文字）、`nearMissDiagnosticIsSkippedWhenRealCandidateIsHandledLater`（近距未命中后同会话出现强按钮并点击，只写 `CLICK_DISPATCHED` 不写诊断）、`plainTimeoutWithoutNearMissStaysSilent`（无近距未命中的普通超时静默）、`multipleNearMissesInOneSessionWriteSingleHighestPriorityRecord`（同会话多个近距未命中只写优先级最高的一条：区域外强文本“跳过广告”左上优先于弱文案）、`appAllowWeakTextNeedsOnePreviewMatchThenClicksBareSkipLabel`（开启应用级弱文案后只写“跳过”首次 `MATCH_ONLY(WEAK_RULE_NEEDS_PREVIEW)` 不点击，预览确认后下一次会话以 `WEAK_TEXT` 50 分自动点击）、`appAllowWeakTextOffDoesNotMatchBareSkipLabel`（关闭时不命中、不点击，超时只写 `WEAK_TEXT_SEEN` 诊断）；
  - **1.1** 回调永不到达：点击请求发出后安排 250ms 看门狗，推进时钟后写入唯一一条 `CLICK_FAILED(CLICK_RESULT_UNKNOWN)`（含包名、规则 ID、候选类型、墙上时钟时间戳）；随后推进 5 秒冷却并回到桌面再打开目标应用，第二个会话可正常扫描并完成 `CLICK_DISPATCHED` 点击（记录总数 2，不重复）；
  - **1.3** `PendingArm` 1500ms 窗口（v0.4.2 放宽）到期静默（无点击、无记录），root 就绪后同包内容变更事件经 `tryArmFromContent` 重新布防并完成点击；
  - **1.3** 连续桌面窗口事件不读取 `rootInActiveWindow`、不调用扫描/提取、不写记录；
  - **1.6** 事件过滤设置失败时 `ServiceRuntime.filterApplyFailed` 置位，下一次成功应用后自动清除；
  - **第 3 轮 A**：`previewToastUsesResolvedAppLabelAndCanBeDisabled`（预览匹配经真实 `AndroidSkipToastNotifier` 在主线程显示 `已识别到「示例应用」的跳过按钮（仅识别，未点击）`，关闭 `skipToastEnabled` 后第二次预览记录不再显示）；`verifiedGoneShowsSkipToastButDispatchedAloneDoesNot`（仅派发 `CLICK_DISPATCHED` 时静默；推进 650ms 后复核升级为 `CLICK_VERIFIED_GONE` 并显示 `已跳过「示例应用」的开屏广告`）；`weakRulePreviewShowsConfirmationToast`（弱规则首次识别显示 `已识别到「…」的跳过按钮，确认记录后可开启自动点击`）；
  - **第 4 轮 B**：`customTextWeakRuleNeedsPreviewThenClicksWithOpaqueRuleId`（自定义文案“免广告”首次命中只写 `MATCH_ONLY(WEAK_RULE_NEEDS_PREVIEW)`，`candidateType=WEAK_TEXT`、`ruleId=custom-text-1` 不含原文且不点击；预览确认后的下一次会话自动点击并写入 `CLICK_DISPATCHED`，点击请求候选 `isWeak=true`、`ruleId=custom-text-1`）；`customTextForOneAppDoesNotMatchAnotherApp`（仅给 target 配置自定义文案时，另一个应用出现同样文字不命中、不点击、不写记录）。
- `NodeExtractorTest`（8，Robolectric + `ShadowAccessibilityNodeInfo.addChild` 构造真实 `AccessibilityNodeInfo` 树，第 10 轮 A）：`fiveThousandNodeTreePrunesLeftHalfWithoutTruncationAndStillFindsCandidate`（5000 节点树，左半屏 4800 个节点位于关注区域外整棵跳过、只读根 + 右侧容器 + 198 子节点 = 200 个快照节点，`truncated=false`，RuleEngine 仍以 `STRONG_TEXT` 命中“跳过广告”）；`sensitiveControlOutsideFocusOnLeftHalfIsStillReadAndAbortsSensitivePage`（左半屏密码 EditText 与可编辑“请输入验证码”EditText 均被读取，分别触发 `SENSITIVE_PAGE_PASSWORD` / `SENSITIVE_PAGE_AUTH`）；`softBudgetConstantsAreWidened`（3000/40/300ms/200/8%/`EXTRACTION_TRUNCATED`）；`overDefaultNodeBudgetReturnsTruncatedSuccessInsteadOfFailure`（3217 个关注区内节点在默认 3000 节点预算下返回 `Success(truncated=true)` 且快照恰好 3000 节点）；`overTimeBudgetReturnsTruncatedSuccessWithRootInsteadOfFailure`（默认 300ms 时间预算超限仍返回含根节点的截断 Success）；`depthAndChildrenBudgetOverflowAreSoftTruncations`（超过 2 层/每节点 2 子节点时返回截断 Success 并保留已读节点）；`failureIsReturnedForFrameworkException`（异常才返回 `Failure(EXTRACTION_EXCEPTION)`）；`safeRegionExpansionByEightPercentBoundaryIsInclusiveOnlyWhenIntersecting`（1080×2400 下关注区左边界 453.6px、下边界 912px：454px/900px 读取，453px/913px 跳过）。
- `SkipToastPolicyTest`（4）：`CLICK_VERIFIED_GONE` 提示文本；`PREVIEW_MODE` 与 `WEAK_RULE_NEEDS_PREVIEW` 两种预览提示互不相同且包含应用名；`CLICK_DISPATCHED / NO_MATCH / SAFE_ABORT / CLICK_FAILED` 及未知原因均静默；`SkipRecord` 重载与结果/原因重载一致。
- `TileStatePolicyTest`（4）：未同意 → 非激活“未设置”且点击打开主界面（`openMainOnClick=true`、`toggledMasterEnabled=null`）；总开关关闭 → 非激活“已暂停”；总开关开启且服务已连接 → 激活“已开启”；总开关开启但服务未连接 → 激活“服务未运行”；已同意时 `toggledMasterEnabled` 返回取反值。
- `SkipTileServiceManifestTest`（1，Robolectric）：解析合并后 Manifest，断言 `SkipTileService` 已声明、`exported=true`、具备 `BIND_QUICK_SETTINGS_TILE` 权限与 `android.service.quicksettings.action.QS_TILE` intent-filter、磁贴图标资源存在且非空。
- `SystemSettingsNavigatorTest`（4，Robolectric）：`openAppInfo` 启动 `ACTION_APPLICATION_DETAILS_SETTINGS`、数据为 `package:<本应用包名>`、带 `FLAG_ACTIVITY_NEW_TASK` 并返回 true；`startActivity` 抛 `ActivityNotFoundException` 时返回 false；**第 8 轮 C**：`requestIgnoreBatteryOptimizationsLaunchesSystemDialogForOwnPackage`（`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` + `package:` URI + NEW_TASK）、`openAutoStartSettingsFallsBackToAppInfoWhenNoOemPageExists`（无 OEM 页面时回退应用信息页）。
- `RestrictedSettingsGuideUiTest`（1，Compose UI / Robolectric）：受限设置引导卡显示三步文案与“打开本应用的应用信息页”按钮，点击按钮触发回调。
- `HomeStatsUiTest`（1，Compose UI / Robolectric）：首页“今日已跳过 12 / 累计已跳过 34”在数值更新为 13/35 并经动效时长后显示新数字。
- `BrandUiTest`（3，Compose UI / Robolectric，第 8 轮 A）：欢迎页显示标题「清屏」、一句话“开屏广告自动跳过，少一点打扰”、副文案“本地运行 · 无需联网 · 只点官方「跳过」按钮”与“开始设置/暂不开启，先看看”；首页显示横幅卡 `home_banner`、“今日已跳过 7”、服务状态“无障碍服务运行中”与浮动小清 `home_next_mascot`；设置页“关于清屏”卡片含版本号与“看板娘：小清（AI 生成插画，doubao-seedream-5.0-pro）”。
- `StatsScreenUiTest`（2，Compose UI / Robolectric，第 8 轮 B）：统计页横幅三数字（今日拦截/累计拦截/识别次数含预览，testTag 校验数值）、从记录页移入的“最近 7 天”图、“按应用”行（今日 N 次 / 累计 M 次、误触回弹 K 次、已卸载标注）；空态小清插画与“还没有拦截记录。先在「应用」里勾选应用，再打开它试试。”。
- `AppStatsTest`（2）：`buildAppStatRows` 过滤全零、累计降序（同分按误触回弹/名称稳定排序）、已安装名称映射、已卸载标记；
 `appStatProgressFraction` 相对最大值与 0 边界。
- `KeepAlivePolicyTest`（3）：`KeepAlivePolicy.shouldRun` 四条件与 `flagsEnabled/shouldStartAtBoot/shouldRestartOnTaskRemoved`；`BootReceiverPolicy.decide` 全部分支（未同意/总开关关/通知开关关→NONE、无障碍启用→START_KEEP_ALIVE、未启用且通知已授予→NOTIFY_NOT_RUNNING、未授予→NONE）；`NotificationUpdateThrottle` 至少 1 秒节流。
- `KeepAliveServiceManifestTest`（2，Robolectric，第 8 轮 C）：`KeepAliveService` 未导出且 `foregroundServiceType=specialUse`、`BootReceiver` 导出并监听 `BOOT_COMPLETED`；运行通知标题“清屏运行中 · 今日已拦截 5 次”含 1 个“暂停”动作与 contentIntent，未运行通知标题“清屏未运行，点此重新开启”。
- `KeepAliveSettingsUiTest`（3，Compose UI / Robolectric，第 8 轮 C/D）：设置页显示「开机自启与保活」清单（常驻通知开关默认开、电池优化未忽略及按钮、自启动管理无法可靠检测及去设置、开机自启说明），点击开关/按钮触发回调；电池已忽略与通知权限未授权文案；「误触保护」开关“开屏期间自动退出误触跳转（实验）”默认关并可切换。
- `SetupWizardLogicTest`（6，第 9 轮 A）：`setupStartRoute` 在 `setupCompleted=false/true` 时分别返回 `setup`/`main_home`；`setupStepLabel` 生成「第 1 / 6 步」…「第 6 / 6 步」并夹取越界输入；`setupSelectedMode`/`setupAllSelectedAutoClick` 只统计已选应用（未选自动点击项忽略、混合模式视为仅识别）；服务四态短标签；`buildSetupSummary` 汇总已选数量/模式/服务/保活（通知关、电池已忽略、未忽略可选）及未开启/已授权未运行需提示、确认中不提示；`CONSENT_VERSION_NOTE` 说明静默更新与重大变更通过更新说明告知。
- `SetupWizardUiTest`（12，Compose UI / Robolectric，第 9 轮 A）：欢迎页品牌文案与进度点「第 1 / 6 步」及“开始设置”；同意步骤复用披露全文、必须勾选才启用下一步、写入成功后才进入服务步骤并可返回保留勾选；同意写入失败留在本步显示“保存失败，请重试”且不前进；已同意用户重跑向导默认勾选且不重复写入；服务步骤显示未授权/受限设置引导/应用信息页入口且未开启可跳过、返回后已连接显示“正在运行”；应用与模式步骤「全部应用加入（推荐）」、内嵌选择列表逐项勾选与已选数量、「自动点击」确认弹窗文案（取消不写入、确认回调一次、切回仅识别回调 false）、未选应用时不弹窗；保活与更多选项步骤的通知权限拒绝说明、常驻通知开关、电池优化/自启动按钮与刷新、默认折叠的更多选项内 Toast 默认开/误触保护默认关开关与磁贴说明、可跳过进入完成页；完成页 `img_mascot`、「一切就绪」、已选数/模式/服务/保活汇总、无障碍未开启与未选择应用/通知关闭的中性色待办卡片及「去开启」回调、「开始使用」按顺序先持久化后回调完成；完成写入失败显示重试并留在完成页、重试成功后结束；设置页「关于清屏」卡片「重新运行设置向导」按钮触发回调并展示保留设置说明。
- `AccidentalJumpPolicyTest`（4，第 8 轮 D）：浏览器/应用商店/购物/短视频落地页返回 true；目标应用/本应用/默认桌面/`com.android.systemui`/常见与自定义输入法/null/未知包返回 false；启动窗口边界（含 `launchWindowMs` 恰好等于）；`SessionTracker.markJumpRevertAttempted` 每会话仅一次、计入动作预算并使后续扫描被拒绝、冷却后新会话可再次使用。
- `RecordSummaryTest`（2）：乱序记录按包名取最新一条；`appLastRecordSummary` 覆盖今天（`今天 HH:mm`）、昨天、更早日期（`M月d日`）、各结果/原因中文映射与无记录“尚未记录”；第 7 轮补充近距未命中诊断摘要（含九宫格位置“（位置：右下）”与弱文案提示）。
- `RecordFactoryTest`（3）：记录时间戳来自注入的墙上时钟而非单调时钟；默认工厂使用 `System.currentTimeMillis()` 且落在当前时间附近；每次调用重新读取时钟与 ID。
- `RecordLabelsTest`（5）：候选类型与全部原因代码（含 `GESTURE_CANCELLED`、`CLICK_RESULT_UNKNOWN`、第 7 轮 5 个诊断原因码、旧提取失败码与第 10 轮 `EXTRACTION_TRUNCATED → 界面结构过大，已只读取按钮可能出现的位置`）中文映射；记录行次级说明隐藏原始代码与规则 ID；长按原始详情包含原始代码、所在区域与目标包名；`nearMissReasonLabelsIncludeGridRegionAndKeepRawCodeInDetails` 验证“（位置：右下）”中文格式、原始代码保留以及 `JUMP_REVERTED` 中文标签“已退出误触跳转”与“已退出跳转到：com.android.vending”。
- `RecordListBuilderTest`（4）：200 条同日记录生成 1 个日期标题 + 200 条记录 item，共 201 个唯一 key；多天分组标题“今天/昨天/日期”与先后顺序；重复记录 ID 时 key 仍唯一；空列表。
- `WeeklySkipStatsTest`（8，第 4 轮 A）：空列表生成含今天在内的 7 个连续 0 值日期与星期/今天标签；只统计 `CLICK_VERIFIED_GONE`（今日多条按本地日期累计，其余 5 种结果忽略且单独不产生非空图）；跨月窗口（2026-02-24..03-02）7 天连续；跨年窗口（2025-12-27..2026-01-02）；闰年 2024-02-29 在窗口内被统计且 `今天` 标记为周四，非闰年 2025 年窗口不出现 2 月 29 日；窗口外（早于起始日、起始日 00:00 前 1ms）与未来日期记录忽略；`weeklyStatsContentDescription` 汇总 7 天次数（今天标“今天”）与总数。
- `RecordFilterTest`（2，第 4 轮 C / 第 8 轮 D）：`RecordFilter` 标签为 `全部/已跳过/仅识别/已点击/误触回弹/未成功`，7 种 `RecordResult` 与筛选器的精确映射（`JUMP_REVERTED` 只匹配 `ALL` 与 `REVERTED`，不在 `VERIFIED` 或 `UNSUCCESSFUL`；未成功包含 `CLICK_FAILED`、`SAFE_ABORT`、`NO_MATCH`）；`filterRecords` 保持原顺序、空列表与无匹配返回空。
- `RecordsCsvTest`（4，第 5 轮 B）：空记录只导出表头 `时间,包名,结果,候选类型,规则ID,原因代码\r\n` 且不含 BOM；乱序输入按时间戳倒序导出（最新在前），时间格式 `yyyy-MM-dd HH:mm:ss`，结果与候选类型使用现有中文标签（`弱文案按钮`/`按钮说明`/`控件 ID` 等），规则 ID/原因代码保留原始代码、缺失留空；含逗号/双引号/换行/CRLF 的字段按 RFC 4180 用双引号包裹并双写内部引号（含 `escapeCsvField` 单元断言）；`CSV_UTF8_BOM == "\uFEFF"`、带 BOM 表头前缀与文件名 `SplashSkipper-records-YYYYMMDD.csv`。
- `UiLogicTest`（5）：C1 首页五种下一步引导与确认态；F1 总开关副标题反映有效状态且永不出现“自动识别已启用”；C5 运行副状态仅运行态显示；C5/F4 服务四态与 1.5 秒确认窗口；F8 应用页五种空态及行存在/刷新失败保留旧列表等边界。
- `ServiceRuntimeTest`（3，Robolectric）：**1.6** `filterApplyFailed` 可置位并被重新应用/重连清除；`markUnsupportedOnce` 按包名去重并更新 `unsupportedPackages`；**第 10 轮 B** `extractionFailureRequiresTwoConsecutiveSessionsAndSuccessResetsStreak`（首次失败不标记不汇报、第二次连续失败标记一次、后续去重；成功后重置连续失败计数，再失败一次不标记、再连续失败才标记）。
- `DisclosureBackStackUiTest`（3，Compose UI / Robolectric）：F6 首次跳过清栈后首页为唯一内容入口、首页 → 设置 → 查看披露（Review）→ 关闭回到设置、系统返回键不会回到披露页、再次打开用“我已了解”关闭；Consent 模式整行复选可切换、未勾选禁用、点击后进入 pending 并忽略重复点击、写入完成后才跳转；写入失败留在披露页显示“保存失败，请重试”并可重试，“暂不开启”回调正常。
- `AppsStatesUiTest`（5，Compose UI / Robolectric）：F5/C6/F8 加载中 → 初始失败（重试）→ 刷新中（保留旧列表 + 进度条 + 禁用刷新）→ 刷新失败（保留旧列表 + “刷新失败” + 重试）→ 无可启动应用（刷新）→ 正常列表与页脚；搜索/已选筛选的“还没有选择应用 / 已选择的应用中没有匹配项 / 没有找到「关键词」”与清除搜索；已卸载分组不计入“已选 N”并可移除；不支持提示、行内“开启自动点击”按钮与简短弹窗/弱规则提示文案；**第 3 轮 C**：`appRowsShowLastRecordSummaryOrNotRecordedYet` 验证应用行分别显示“上次：已跳过 · 今天 08:12”“上次：安全中止 · 昨天 21:40”与“尚未记录”。
- `AppsCustomTextUiTest`（3，Compose UI / Robolectric，第 4 轮 B / 第 7 轮 C/B）：应用行“更多选项：应用A”按钮打开「应用A」的更多选项模态弹层，验证标题、说明文本与空态；空白与 17 字符输入在弹层内提示错误且不回调；合法输入 trim 后立即回调并显示可删除 chip、输入框清空；归一化重复提示“该文案已添加”；添加第 5 条后显示达到上限提示，第 6 条提示“最多添加 5 条自定义文案”且不回调；点击 chip 立即回调删除并清除错误；点击“关闭”关闭弹层；第 7 轮新增 `moreOptionsDialogTogglesWeakTextRecognitionRow`（“识别只写「跳过」的按钮”整行可点、开关状态与副文案、回调 true/false）与 `openOptionsPackageOpensThatAppsMoreOptionsDialog`（由 `WEAK_TEXT_SEEN`“去设置”触发的 `openOptionsPackage` 打开对应应用弹层并回调处理）。
- `RecordsScreenUiTest`（6，Compose UI / Robolectric，第 4 轮 A/C 与第 5 轮 B / 第 7 轮 B / 第 8 轮 B/D）：`nearMissDiagnosticsShowChineseReasonAndWeakTextRecordHasGoToSettings`（诊断中文原因、九宫格位置显示，`WEAK_TEXT_SEEN` 记录行“去设置”回调该包名）；`statsCardsAndFilterChipsRenderWithoutWeeklyChart`（记录页不再渲染“最近 7 天”与 200 条说明，保留今日/累计已跳过统计卡、6 个 FilterChip 含“误触回弹”与导出按钮）；`revertedFilterShowsOnlyJumpRevertedRecords`（切到“误触回弹”只显示 `JUMP_REVERTED` 记录与“已退出跳转到：包名”）；逐一切换 `仅识别/已点击/未成功/已跳过/全部` 验证列表内容与日期标题（无匹配日期标题隐藏、恢复全部后重现）；切到“已跳过”显示“没有符合条件的记录”与“清除筛选”，点击后恢复全部与列表；通过 `rememberSaveableStateHolder` 模拟切换底部标签后筛选状态（`仅识别` 选中与过滤结果）保持。
- `SettingsBackupUiTest`（1，Compose UI / Robolectric，第 5 轮 A）：设置页显示“备份与恢复”分组、说明文案（“只包含本应用的选择与设置…不包含同意状态，也不包含记录。”）与“导出设置”“导入设置”按钮（SAF launcher 在 ComponentActivity 中正常注册）；传入校验后的备份数据时弹出“导入设置？”确认对话框，显示“将导入 3 个应用的设置（其中已勾选 2 个、自动点击 1 个）”、覆盖当前设置提示与预览标记重置说明；取消只触发取消回调、确认仅触发一次导入回调并关闭对话框。
- `AppsBatchActionsUiTest`（2，Compose UI / Robolectric，第 5 轮 C）：应用列表加载中、出错（保留旧列表）与空列表时“全选（仅识别）/全部设为仅识别/清空选择”三个按钮存在但不可用，列表正常非空时启用；点击“全选（仅识别）”立即回调不弹确认；“全部设为仅识别”与“清空选择”分别弹出指定确认文案的对话框，取消不触发回调，确认仅触发对应回调一次并关闭对话框。
- `ComposeUiSmokeTest`（1，Compose UI / Robolectric）：最小组件渲染冒烟测试。

> 说明：`SkipCoordinator` 已可通过 `CoordinatorGateway` / `ClickRunner` 注入假实现，并在 Robolectric 下以真实 `HandlerThread` 与可控时钟进行看门狗、PendingArm、桌面事件与过滤失败集成测试；`ClickExecutor.performAction` / `dispatchGesture` 的真实跨进程无障碍 IPC 与 `setServiceInfo` 的系统行为仍依赖真机验证，需按第 5 节与真机清单手工确认。

---

## 14. 后续建议（下一阶段）

- 在真机上按第 8 节流程验证 Debug 模拟页，再用 1–2 个真实 App 仅开启预览模式采集观察结果（该版本不包含自动样本导出工具，需人工查看记录）。
- 发布/分发前重新评估 Google Play 与国内应用商店对 `AccessibilityService` 的政策、披露与声明要求，并注意 Android 15/16/17 的受限设置与高级保护模式变化。
- 后续可评估：远程签名规则包（先离线导入）、OCR 兜底（需增加披露与隐私评审）、更精细的前台切换感知（在不增加敏感权限前提下）。
