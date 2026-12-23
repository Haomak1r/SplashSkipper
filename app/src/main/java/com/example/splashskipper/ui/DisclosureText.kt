package com.example.splashskipper.ui

data class DisclosureSection(val heading: String, val body: String)

/**
 * Consent-version policy note shown on the disclosure page and in the setup wizard consent step.
 * Completed first-run setups continue consenting across disclosure-version bumps; the stored
 * version is refreshed silently, and material changes are announced in release notes.
 */
const val CONSENT_VERSION_NOTE =
    "完成首次设置向导后，若后续披露版本更新，将视为继续同意并在本机静默更新同意版本；涉及数据收集或使用方式的重大变更仍会通过应用更新说明告知。你可以随时在“设置”中重新查看本文或撤回同意。"

/**
 * In-app accessibility disclosure. Rendered on its own full screen before any consent is recorded.
 * Not hidden inside the privacy policy or behind a settings menu.
 */
val DISCLOSURE_SECTIONS: List<DisclosureSection> = listOf(
    DisclosureSection(
        "为什么需要无障碍服务",
        "本应用的核心功能是：在你勾选的应用进入前台后的启动窗口内，识别该应用自己提供的开屏广告“跳过”按钮，并替你点击一次。Android 只有“无障碍服务（AccessibilityService）”这一公开能力，能在你明确授权后读取界面控件并代你执行点击。本应用不会自动开启无障碍服务，也不会绕过系统限制；必须由你在系统设置中手动开启。"
    ),
    DisclosureSection(
        "会读取哪些信息",
        "仅在你勾选的应用进入前台后的有限启动窗口内（初始约 7 秒、最多 45 次扫描），读取当前界面控件的文字、内容描述、控件 ID、是否可见、是否可用、是否可点击以及控件在屏幕上的位置，用来判断是否存在“跳过广告”“跳过 3s”“3 秒跳过”等跳过按钮。为了判断你何时离开应用（例如按下 Home 键回到桌面后再重新打开同一应用），系统会向我们转交默认桌面的窗口切换事件，我们只把它当作“已离开”的信号，不会读取桌面的任何界面内容。开启「误触保护」时，开屏期间会读取当前前台应用的包名（仅包名，不读取内容）以判断是否发生了跳转。所有识别都在设备本机的内存中完成，不依赖服务器或云端大模型。"
    ),
    DisclosureSection(
        "不会做什么",
        "不会读取或保存密码、输入内容、聊天内容、剪贴板和验证码；不会截屏或录屏；不会保存屏幕原始文字、contentDescription 原文或完整节点树；不会上传任何数据（本应用不申请 INTERNET 联网权限）；不会拦截网络广告，也不处理信息流、激励视频、网页广告或“摇一摇”广告；不会绕过倒计时、登录验证、付费墙或任何授权验证；不会修改其他应用。"
    ),
    DisclosureSection(
        "如何避免误点",
        "只对你勾选的应用生效。下载、安装、打开、登录、注册、支付、购买、同意、允许、授权、领取、立即体验、退出、关闭应用等危险操作词会被拒绝点击；检测到密码输入或明显敏感授权界面时，整次会话会安全中止；按钮必须位于配置的安全区域内且尺寸受限，全屏或大面积广告容器不会被点击；每次启动最多点击一次，失败后不会连续重试；可以先用“只识别、不点击”的预览模式确认；无法确认时不点击。可选的「误触保护」（默认关闭）会在开屏启动窗口内、误跳到浏览器/应用商店/常见购物或短视频等落地页时自动按一次系统返回键尝试退回源应用，每会话最多一次且计入每会话最多 2 次动作上限，仅读取当前前台应用包名，不读取落地页内容。"
    ),
    DisclosureSection(
        "保存在本机的数据",
        "只在本机保存：你是否同意本披露及同意时间、总开关、常驻通知与误触保护等开关、应用白名单、每个应用的“仅识别/自动点击”设置、规则版本、最近最多 200 条处理记录（只包含时间、包名、结果状态、规则 ID、候选类型、原因代码、诊断九宫格位置与误触跳转目标包名）、按应用的今日/累计拦截与误触回弹统计以及今日/累计触发次数。不保存界面原文、截图、完整节点树、输入内容或设备标识符，也不会上传。"
    ),
    DisclosureSection(
        "如何关闭服务与删除记录",
        "你可以在首页关闭总开关（立即停止识别与点击）；在“设置”中点击“撤回同意并关闭服务”（会同时关闭系统无障碍服务，之后需要时须由你在系统设置中重新手动开启）；在“设置”或“记录”中点击“清除本地记录”删除全部处理记录与计数；也可以在系统设置 → 无障碍中关闭本服务，或直接卸载本应用。"
    ),
    DisclosureSection(
        "已知边界与系统限制",
        "本工具不保证支持所有应用、所有版本：只能处理无障碍节点可读、且应用自己提供“跳过”按钮的开屏广告；自绘/纯图片/部分网页广告无法识别。Android 13 及以上通过侧载安装时，系统要求先在应用详情中“允许受限设置”才能开启无障碍服务；部分国产系统或开启“高级保护模式”的设备可能限制、关闭或禁止非无障碍工具类服务。为保证安全，识别不确定或无法判断是否离开应用时会保守处理，可能漏跳。"
    )
)
