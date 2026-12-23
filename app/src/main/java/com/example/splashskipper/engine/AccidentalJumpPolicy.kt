package com.example.splashskipper.engine

/**
 * Experimental accidental-jump guard policy (default off). During an active launch session, when
 * the scanned root window belongs to a different package which is a common ad landing page
 * (browser, app store, shopping / short-video deeplink target) the coordinator presses the system
 * BACK key once to return to the protected app.
 *
 * Never triggers for the protected app itself, this app, the default launcher, com.android.systemui
 * or input methods. The package list is intentionally explicit and easy to extend.
 */
object AccidentalJumpPolicy {
    val LANDING_PACKAGES: Set<String> = setOf(
        // ---- System / third-party browsers ----
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.android.browser",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "com.microsoft.emmx",
        "com.UCMobile",
        "com.uc.browser",
        "com.tencent.mtt",
        "com.tencent.mtt.huawei",
        "com.quark.browser",
        "com.baidu.searchbox",
        "com.baidu.searchbox.lite",
        "com.mi.globalbrowser",
        "com.miui.browser",
        "com.heytap.browser",
        "com.coloros.browser",
        "com.vivo.browser",
        "com.huawei.browser",
        "com.samsung.android.sbrowser",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.kiwi.browser",
        "com.brave.browser",
        "com.ecosia.android",
        "com.duckduckgo.mobile.android",
        // ---- App stores ----
        "com.android.vending",
        "com.xiaomi.market",
        "com.huawei.appmarket",
        "com.honor.appmarket",
        "com.heytap.market",
        "com.oppo.market",
        "com.bbk.appstore",
        "com.tencent.android.qqdownloader",
        "com.qihoo.appstore",
        "com.baidu.appsearch",
        "com.wandoujia.phoenix2",
        "com.samsung.android.galaxyapps",
        "com.sec.android.app.samsungapps",
        "com.meizu.mstore",
        "com.lenovo.leos.appstore",
        // ---- Shopping deeplink targets ----
        "com.taobao.taobao",
        "com.tmall.wireless",
        "com.tmall.tmallandroid",
        "com.jingdong.app.mall",
        "com.xunmeng.pinduoduo",
        "com.sankuai.meituan",
        "com.taobao.idlefish",
        "com.achievo.vipshop",
        "com.kaola",
        "com.suning.mobile.ebuy",
        "com.taobao.litetao",
        "com.alibaba.wireless",
        "com.taobao.trip",
        "com.dianping.v1",
        "com.smzdm.client.android",
        // ---- Short-video / content / social deeplink targets ----
        "com.ss.android.ugc.aweme",
        "com.ss.android.ugc.aweme.lite",
        "com.ss.android.ugc.live",
        "com.smile.gifmaker",
        "com.kuaishou.nebula",
        "com.xingin.xhs",
        "com.zhiliaoapp.musically",
        "com.ss.android.article.news",
        "com.ss.android.article.lite",
        "com.ss.android.article.video",
        "com.netease.newsreader.activity",
        "com.tencent.news",
        "tv.danmaku.bili",
        "com.bilibili.app.in",
        "com.tencent.mm",
        "com.tencent.mobileqq",
        "com.sina.weibo",
        "com.zhihu.android",
        "com.autonavi.minimap",
        "com.baidu.BaiduMap",
        "com.sdu.didi.psnger",
        "com.eg.android.AlipayGphone"
    )

    /** System UI and common input methods are never treated as accidental jumps. */
    val EXCLUDED_PACKAGES: Set<String> = setOf(
        "com.android.systemui",
        "com.android.inputmethod.latin",
        "com.google.android.inputmethod.latin",
        "com.sohu.inputmethod.sogou",
        "com.sogou.inputmethod.sogou",
        "com.baidu.input",
        "com.baidu.input_mi",
        "com.baidu.input_huawei",
        "com.iflytek.inputmethod",
        "com.iflytek.inputmethod.miui",
        "com.tencent.wetype",
        "com.samsung.android.honeyboard",
        "com.touchtype.swiftkey",
        "com.emoji.keyboard.touchpal",
        "com.android.inputmethod"
    )

    fun isCandidate(
        rootPackage: String?,
        targetPackage: String,
        ownPackage: String,
        defaultLauncherPackage: String?
    ): Boolean {
        val pkg = rootPackage?.trim().orEmpty()
        if (pkg.isEmpty()) return false
        if (pkg == targetPackage) return false
        if (pkg == ownPackage) return false
        if (pkg == defaultLauncherPackage) return false
        if (pkg in EXCLUDED_PACKAGES) return false
        if (isInputMethodLike(pkg)) return false
        return pkg in LANDING_PACKAGES
    }

    /** True only within the session launch window (from session start, inclusive). */
    fun isWithinWindow(sessionStartedAtMs: Long, nowMs: Long, launchWindowMs: Long): Boolean =
        nowMs >= sessionStartedAtMs && nowMs - sessionStartedAtMs <= launchWindowMs

    private fun isInputMethodLike(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower.contains("inputmethod") || lower.endsWith(".ime")
    }
}
