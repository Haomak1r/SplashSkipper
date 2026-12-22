package com.example.splashskipper.engine

/** Visual state of the Quick Settings tile derived from settings + engine connectivity. */
data class TilePolicyState(
    val active: Boolean,
    val subtitle: String,
    /** True only when the tile cannot toggle anything (no consent yet) and should open the app. */
    val openMainOnClick: Boolean
)

/**
 * Pure Quick Settings tile logic (no Android dependencies, JVM-testable).
 * - no consent: inactive "未设置", tap opens the app;
 * - consent + master off: inactive "已暂停";
 * - consent + master on + service connected: active "已开启";
 * - consent + master on + service not connected: active "服务未运行".
 */
object TileStatePolicy {
    fun state(consentAccepted: Boolean, masterEnabled: Boolean, serviceConnected: Boolean): TilePolicyState = when {
        !consentAccepted -> TilePolicyState(active = false, subtitle = "未设置", openMainOnClick = true)
        !masterEnabled -> TilePolicyState(active = false, subtitle = "已暂停", openMainOnClick = false)
        serviceConnected -> TilePolicyState(active = true, subtitle = "已开启", openMainOnClick = false)
        else -> TilePolicyState(active = true, subtitle = "服务未运行", openMainOnClick = false)
    }

    /**
     * Returns the master switch value a tile tap should persist, or null when consent is missing
     * (in that case the tile opens the app main UI instead of toggling).
     */
    fun toggledMasterEnabled(consentAccepted: Boolean, masterEnabled: Boolean): Boolean? =
        if (!consentAccepted) null else !masterEnabled
}
