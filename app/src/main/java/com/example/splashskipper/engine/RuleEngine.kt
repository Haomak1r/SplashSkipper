package com.example.splashskipper.engine

import com.google.re2j.Pattern
import kotlin.math.ceil

/** Rule-matched candidate classification, stored in records (never raw button text). */
enum class CandidateType {
    STRONG_TEXT,
    STRONG_DESCRIPTION,
    VIEW_ID,
    WEAK_TEXT,
    WEAK_DESCRIPTION
}

enum class AbortReason {
    ROOT_PACKAGE_MISMATCH,
    TREE_INVALID,
    SENSITIVE_PAGE_PASSWORD,
    SENSITIVE_PAGE_AUTH,
    ONLY_FULLSCREEN_CLICKABLE,
    UNCONFIRMED_CLICK_AREA
}

enum class NoMatchReason {
    NO_CANDIDATE,
    AMBIGUOUS_TARGETS
}

/** Which hard gate rejected a skip-like candidate (diagnostics only). */
enum class NearMissGate {
    OUTSIDE_REGION,
    TOO_LARGE,
    TOO_SMALL,
    DANGEROUS_CONTEXT,
    INVISIBLE_OR_DISABLED,
    WRONG_PACKAGE,

    /** Weak label ("跳过/关闭/×") passed every gate but weak recognition is off for this app. */
    WEAK_TEXT_DISABLED
}

/**
 * Privacy-safe near-miss diagnostic for one rejected skip-like node: which gate rejected it, the
 * candidate type and the coarse 3x3 grid cell of its center (e.g. "右下", "左上", "中部").
 * It never contains button text, contentDescription or any other screen content.
 */
data class NearMiss(
    val gate: NearMissGate,
    val candidateType: CandidateType,
    val region: String
) {
    /** Higher wins when several near misses are seen in one session. */
    val priority: Int
        get() {
            val gateRank = when (gate) {
                NearMissGate.OUTSIDE_REGION -> 9
                NearMissGate.TOO_LARGE -> 8
                NearMissGate.TOO_SMALL -> 7
                NearMissGate.DANGEROUS_CONTEXT -> 6
                NearMissGate.WEAK_TEXT_DISABLED -> 5
                NearMissGate.INVISIBLE_OR_DISABLED -> 2
                NearMissGate.WRONG_PACKAGE -> 1
            }
            val typeRank = when (candidateType) {
                CandidateType.WEAK_TEXT, CandidateType.WEAK_DESCRIPTION -> 0
                else -> 1
            }
            return gateRank * 2 + typeRank
        }
}

/** Coarse 3x3 grid name for a normalized point, e.g. "左上", "右上", "中部", "右下". */
internal fun regionGridName(nx: Double, ny: Double): String {
    val x = nx.coerceIn(0.0, 1.0)
    val y = ny.coerceIn(0.0, 1.0)
    val col = when {
        x < 1.0 / 3.0 -> "左"
        x > 2.0 / 3.0 -> "右"
        else -> "中"
    }
    val row = when {
        y < 1.0 / 3.0 -> "上"
        y > 2.0 / 3.0 -> "下"
        else -> "中"
    }
    return if (col == "中" && row == "中") "中部" else "$col$row"
}

sealed interface ClickOutlet {
    val outletNodeIndex: Int
    data class Self(override val outletNodeIndex: Int) : ClickOutlet
    data class Parent(override val outletNodeIndex: Int) : ClickOutlet

    /** No clickable self or eligible parent; tap the verified candidate's center instead. */
    data class Gesture(override val outletNodeIndex: Int) : ClickOutlet
}

data class ClickCandidate(
    val nodeIndex: Int,
    val outlet: ClickOutlet,
    val ruleId: String,
    val candidateType: CandidateType,
    val isWeak: Boolean,
    val score: Int,
    val bounds: IntRect,
    val centerX: Int,
    val centerY: Int
)

sealed interface EvalOutcome {
    data class ClickCandidateFound(val candidate: ClickCandidate) : EvalOutcome
    data class NoMatch(val reason: NoMatchReason, val nearMiss: NearMiss? = null) : EvalOutcome
    data class Abort(val reason: AbortReason) : EvalOutcome
}

/**
 * Hard gates first, scoring second. Pure Kotlin, no Android dependencies, unit-testable on the JVM.
 *
 * Initial values below are calibratable; they are collected here so tests can exercise them.
 */
data class EngineConfig(
    val minTargetWidthDp: Double = 24.0,
    val minTargetHeightDp: Double = 20.0,
    val maxTargetWidthRatio: Double = 0.5,
    val maxTargetHeightRatio: Double = 0.25,
    val maxTargetAreaRatio: Double = 0.15,
    val maxParentClickDepth: Int = 3,
    val maxClickableAncestorScanDepth: Int = 6,
    val maxContextChildren: Int = 16,
    val allowGestureFallback: Boolean = true,
    val gestureTolerancePx: Int = 4,
    val fullscreenAreaRatio: Double = 0.4,
    val fullscreenMinWidthRatio: Double = 0.9,
    val fullscreenMinHeightRatio: Double = 0.6
)

/** All score weights are calibratable initial values. */
object ScoreWeights {
    const val STRONG_TEXT = 70
    const val STRONG_DESCRIPTION = 65
    const val VIEW_ID = 70
    const val WEAK_TEXT = 35
    const val WEAK_DESCRIPTION = 30
    const val CLICKABLE_SELF = 15
    const val CLICKABLE_PARENT = 5
}

class RuleEngine(private val config: EngineConfig = EngineConfig()) {

    /** [ruleId] overrides the pack rule id (used by user-defined custom weak texts); never raw text. */
    private data class Signal(
        val type: CandidateType,
        val score: Int,
        val weak: Boolean,
        val ruleId: String? = null
    )
    private data class SignalSet(
        val textSignal: Signal?,
        val descSignal: Signal?,
        val viewIdHit: Boolean,
        val weakTextPatternHit: Boolean,
        val weakDescPatternHit: Boolean
    ) {
        val hasRealMatch: Boolean get() = textSignal != null || descSignal != null || viewIdHit

        val diagnosticType: CandidateType?
            get() = when {
                textSignal?.type == CandidateType.STRONG_TEXT -> CandidateType.STRONG_TEXT
                descSignal?.type == CandidateType.STRONG_DESCRIPTION -> CandidateType.STRONG_DESCRIPTION
                viewIdHit -> CandidateType.VIEW_ID
                textSignal != null -> textSignal.type
                descSignal != null -> descSignal.type
                weakTextPatternHit -> CandidateType.WEAK_TEXT
                weakDescPatternHit -> CandidateType.WEAK_DESCRIPTION
                else -> null
            }
    }
    private data class OutletResolution(val outlet: ClickOutlet?, val abort: AbortReason? = null)
    private enum class SizeCheck { OK, TOO_SMALL, TOO_LARGE }

    fun evaluate(targetPackage: String, snapshot: UiSnapshot, rules: EffectiveRules): EvalOutcome {
        if (snapshot.rootPackage != targetPackage) return EvalOutcome.Abort(AbortReason.ROOT_PACKAGE_MISMATCH)
        val screen = snapshot.screen
        if (screen.widthPx <= 0 || screen.heightPx <= 0 || screen.density <= 0f) return EvalOutcome.Abort(AbortReason.TREE_INVALID)
        if (snapshot.nodes.isEmpty()) return EvalOutcome.Abort(AbortReason.TREE_INVALID)
        if (snapshot.nodes.none { it.isRoot }) return EvalOutcome.Abort(AbortReason.TREE_INVALID)

        // Sensitive-page detection is intentionally narrow: password inputs and strong auth markers
        // only. Ordinary ad creatives containing "立即下载" etc. must NOT abort the whole page.
        for (node in snapshot.nodes) {
            if (!node.visibleToUser) continue
            if (node.password) return EvalOutcome.Abort(AbortReason.SENSITIVE_PAGE_PASSWORD)
            if (node.editable &&
                (containsAny(node.text, PASSWORD_HINTS) || containsAny(node.description, PASSWORD_HINTS))
            ) {
                return EvalOutcome.Abort(AbortReason.SENSITIVE_PAGE_PASSWORD)
            }
            if (containsAny(node.text, SENSITIVE_AUTH_MARKERS) || containsAny(node.description, SENSITIVE_AUTH_MARKERS)) {
                return EvalOutcome.Abort(AbortReason.SENSITIVE_PAGE_AUTH)
            }
        }

        val index = HashMap<Int, UiNode>(snapshot.nodes.size * 2)
        for (n in snapshot.nodes) index[n.index] = n

        val screenRect = IntRect(0, 0, screen.widthPx, screen.heightPx)
        val minWidthPx = ceil(config.minTargetWidthDp * screen.density).toInt().coerceAtLeast(1)
        val minHeightPx = ceil(config.minTargetHeightDp * screen.density).toInt().coerceAtLeast(1)
        val candidates = ArrayList<ClickCandidate>()
        var nearMiss: NearMiss? = null
        fun considerNearMiss(candidate: NearMiss?) {
            if (candidate == null) return
            val current = nearMiss
            if (current == null || candidate.priority > current.priority) nearMiss = candidate
        }

        for (node in snapshot.nodes) {
            val signals = evaluateSignals(node, rules)
            val bounds = node.bounds
            val hasArea = bounds.width > 0 && bounds.height > 0
            val centerX = if (hasArea) bounds.centerX else 0
            val centerY = if (hasArea) bounds.centerY else 0
            val nx = if (hasArea) centerX.toDouble() / screen.widthPx else 0.0
            val ny = if (hasArea) centerY.toDouble() / screen.heightPx else 0.0

            // ---- Hard gates (cannot be overridden by score) ----
            val realEligible = hasArea &&
                node.packageName == targetPackage &&
                node.visibleToUser &&
                node.enabled &&
                screenRect.contains(centerX, centerY) &&
                rules.isInSafeRegion(nx, ny) &&
                sizeAllowed(bounds, screen, minWidthPx, minHeightPx) &&
                signals.hasRealMatch

            if (realEligible) {
                val textSignal = signals.textSignal
                val descSignal = signals.descSignal
                val viewIdHit = signals.viewIdHit
                // Limited context: candidate itself + its descendants (up to 2 levels / maxContextChildren).
                // We deliberately do NOT scan the whole page here: an ad CTA elsewhere ("立即下载") is fine.
                if (!isNodeNegative(node, rules) && !descendantsHaveNegative(node.index, index, rules)) {
                    val primary = when {
                        textSignal?.type == CandidateType.STRONG_TEXT -> textSignal
                        descSignal?.type == CandidateType.STRONG_DESCRIPTION -> descSignal
                        viewIdHit -> Signal(CandidateType.VIEW_ID, ScoreWeights.VIEW_ID, weak = false)
                        textSignal != null -> textSignal
                        else -> descSignal!!
                    }
                    val hasStrongSignal = textSignal?.weak == false || descSignal?.weak == false || viewIdHit
                    val isWeak = !hasStrongSignal

                    val resolution = resolveOutlet(node, index, rules, screen, minWidthPx, minHeightPx)
                    if (resolution.abort != null) return EvalOutcome.Abort(resolution.abort)
                    val outlet = resolution.outlet
                    if (outlet != null) {
                        val parentRejected = if (outlet is ClickOutlet.Parent) {
                            val parent = index[outlet.outletNodeIndex]
                            // The parent button's own text/description and its small subtree (limited)
                            // must be safe: this catches e.g. a clickable container that bundles
                            // "跳过" with "立即下载".
                            parent == null ||
                                isNodeNegative(parent, rules) ||
                                descendantsHaveNegative(parent.index, index, rules)
                        } else {
                            false
                        }
                        if (!parentRejected) {
                            var score = 0
                            textSignal?.let { score += it.score }
                            descSignal?.let { score += it.score }
                            if (viewIdHit) score += ScoreWeights.VIEW_ID
                            score += when (outlet) {
                                is ClickOutlet.Self -> ScoreWeights.CLICKABLE_SELF
                                is ClickOutlet.Parent -> ScoreWeights.CLICKABLE_PARENT
                                is ClickOutlet.Gesture -> 0
                            }
                            if (score >= rules.minScore) {
                                candidates += ClickCandidate(
                                    nodeIndex = node.index,
                                    outlet = outlet,
                                    ruleId = primary.ruleId ?: rules.ruleId,
                                    candidateType = primary.type,
                                    isWeak = isWeak,
                                    score = score,
                                    bounds = bounds,
                                    centerX = centerX,
                                    centerY = centerY
                                )
                                continue // a real candidate is never reported as a near miss
                            }
                        }
                    }
                }
            }

            considerNearMiss(
                nearMissForNode(
                    node = node,
                    signals = signals,
                    targetPackage = targetPackage,
                    rules = rules,
                    screen = screen,
                    index = index,
                    screenRect = screenRect,
                    minWidthPx = minWidthPx,
                    minHeightPx = minHeightPx
                )
            )
        }

        if (candidates.isEmpty()) return EvalOutcome.NoMatch(NoMatchReason.NO_CANDIDATE, nearMiss)
        candidates.sortByDescending { it.score }
        val top = candidates.first()
        val second = candidates.getOrNull(1)
        if (second != null && second.score == top.score) {
            // Equal scores for distinct nodes: never pick arbitrarily.
            return EvalOutcome.NoMatch(NoMatchReason.AMBIGUOUS_TARGETS)
        }
        return EvalOutcome.ClickCandidateFound(top)
    }

    private fun evaluateSignals(node: UiNode, rules: EffectiveRules): SignalSet = SignalSet(
        textSignal = matchText(node.text, rules),
        descSignal = matchDescription(node.description, rules),
        viewIdHit = node.viewId.isNotEmpty() && rules.viewIds.any { it.matches(node.viewId) },
        weakTextPatternHit = node.text.isNotEmpty() && rules.weakText.any { it.matches(node.text) },
        weakDescPatternHit = node.description.isNotEmpty() && rules.weakText.any { it.matches(node.description) }
    )

    /**
     * Diagnostic-only re-check of the hard gates for a node that looks like a skip button but was
     * not turned into a candidate. Returns only the gate name, candidate type and 3x3 grid cell;
     * never any node text.
     */
    private fun nearMissForNode(
        node: UiNode,
        signals: SignalSet,
        targetPackage: String,
        rules: EffectiveRules,
        screen: ScreenInfo,
        index: Map<Int, UiNode>,
        screenRect: IntRect,
        minWidthPx: Int,
        minHeightPx: Int
    ): NearMiss? {
        val type = signals.diagnosticType ?: return null
        val bounds = node.bounds
        if (bounds.width <= 0 || bounds.height <= 0) return null
        val centerX = bounds.centerX
        val centerY = bounds.centerY
        val nx = centerX.toDouble() / screen.widthPx
        val ny = centerY.toDouble() / screen.heightPx
        val region = regionGridName(nx, ny)
        if (node.packageName != targetPackage) return NearMiss(NearMissGate.WRONG_PACKAGE, type, region)
        if (!node.visibleToUser || !node.enabled) return NearMiss(NearMissGate.INVISIBLE_OR_DISABLED, type, region)
        if (!screenRect.contains(centerX, centerY)) return NearMiss(NearMissGate.OUTSIDE_REGION, type, region)
        if (!rules.isInSafeRegion(nx, ny)) return NearMiss(NearMissGate.OUTSIDE_REGION, type, region)
        when (sizeCheck(bounds, screen, minWidthPx, minHeightPx)) {
            SizeCheck.TOO_SMALL -> return NearMiss(NearMissGate.TOO_SMALL, type, region)
            SizeCheck.TOO_LARGE -> return NearMiss(NearMissGate.TOO_LARGE, type, region)
            SizeCheck.OK -> Unit
        }
        if (isNodeNegative(node, rules) || descendantsHaveNegative(node.index, index, rules)) {
            return NearMiss(NearMissGate.DANGEROUS_CONTEXT, type, region)
        }
        // Weak labels ("跳过/关闭/×") are always probed for diagnostics even when weak text
        // recognition is disabled. If the node passed region/size/dangerous gates and is clickable
        // (itself or a small clickable ancestor), enabling weak recognition could reach it.
        if (!signals.hasRealMatch &&
            (signals.weakTextPatternHit || signals.weakDescPatternHit) &&
            isClickableOrHasClickableAncestor(node, index)
        ) {
            return NearMiss(NearMissGate.WEAK_TEXT_DISABLED, type, region)
        }
        return null
    }

    private fun isClickableOrHasClickableAncestor(node: UiNode, index: Map<Int, UiNode>): Boolean {
        if (node.clickable && node.enabled) return true
        var current = node.parentIndex
        var depth = 1
        var scanned = 0
        while (current != null && scanned < config.maxClickableAncestorScanDepth) {
            val parent = index[current] ?: break
            scanned++
            if (parent.clickable && parent.enabled && parent.visibleToUser && parent.packageName == node.packageName) {
                if (depth <= config.maxParentClickDepth) return true
            }
            current = parent.parentIndex
            depth++
        }
        return false
    }

    private fun matchText(text: String, rules: EffectiveRules): Signal? {
        if (text.isEmpty()) return null
        if (rules.strongText.any { it.matches(text) }) {
            return Signal(CandidateType.STRONG_TEXT, ScoreWeights.STRONG_TEXT, weak = false)
        }
        if (rules.allowWeakText && rules.weakText.any { it.matches(text) }) {
            return Signal(CandidateType.WEAK_TEXT, ScoreWeights.WEAK_TEXT, weak = true)
        }
        // Per-app custom texts are always evaluated as weak literal rules (independent of the
        // pack's allowWeakText switch); they never widen matching for any other package.
        val custom = rules.customWeakText.firstOrNull { it.pattern.matches(text) }
        if (custom != null) {
            return Signal(CandidateType.WEAK_TEXT, ScoreWeights.WEAK_TEXT, weak = true, ruleId = custom.ruleId)
        }
        return null
    }

    private fun matchDescription(description: String, rules: EffectiveRules): Signal? {
        if (description.isEmpty()) return null
        if (rules.descriptions.any { it.matches(description) }) {
            return Signal(CandidateType.STRONG_DESCRIPTION, ScoreWeights.STRONG_DESCRIPTION, weak = false)
        }
        if (rules.allowWeakText && rules.weakText.any { it.matches(description) }) {
            return Signal(CandidateType.WEAK_DESCRIPTION, ScoreWeights.WEAK_DESCRIPTION, weak = true)
        }
        val custom = rules.customWeakText.firstOrNull { it.pattern.matches(description) }
        if (custom != null) {
            return Signal(CandidateType.WEAK_DESCRIPTION, ScoreWeights.WEAK_DESCRIPTION, weak = true, ruleId = custom.ruleId)
        }
        return null
    }

    private fun sizeCheck(bounds: IntRect, screen: ScreenInfo, minWidthPx: Int, minHeightPx: Int): SizeCheck {
        if (bounds.width < minWidthPx || bounds.height < minHeightPx) return SizeCheck.TOO_SMALL
        if (bounds.width.toDouble() > screen.widthPx * config.maxTargetWidthRatio) return SizeCheck.TOO_LARGE
        if (bounds.height.toDouble() > screen.heightPx * config.maxTargetHeightRatio) return SizeCheck.TOO_LARGE
        val area = bounds.width.toDouble() * bounds.height.toDouble()
        if (area > screen.widthPx.toDouble() * screen.heightPx * config.maxTargetAreaRatio) return SizeCheck.TOO_LARGE
        return SizeCheck.OK
    }

    private fun sizeAllowed(bounds: IntRect, screen: ScreenInfo, minWidthPx: Int, minHeightPx: Int): Boolean =
        sizeCheck(bounds, screen, minWidthPx, minHeightPx) == SizeCheck.OK

    private fun resolveOutlet(
        node: UiNode,
        index: Map<Int, UiNode>,
        rules: EffectiveRules,
        screen: ScreenInfo,
        minWidthPx: Int,
        minHeightPx: Int
    ): OutletResolution {
        // 1) Clickable candidate itself.
        if (node.clickable && node.enabled) return OutletResolution(ClickOutlet.Self(node.index))

        // 2) Walk up (at most maxParentClickDepth for clicking, more for safety detection).
        var current = node.parentIndex
        var depth = 1
        var scanned = 0
        var firstIneligibleClickable: UiNode? = null
        while (current != null && scanned < config.maxClickableAncestorScanDepth) {
            val parent = index[current] ?: break
            scanned++
            if (parent.clickable && parent.enabled && parent.visibleToUser && parent.packageName == node.packageName) {
                if (depth <= config.maxParentClickDepth &&
                    isEligibleParent(parent, node, rules, screen, minWidthPx, minHeightPx)
                ) {
                    return OutletResolution(ClickOutlet.Parent(parent.index))
                }
                if (firstIneligibleClickable == null) firstIneligibleClickable = parent
            }
            current = parent.parentIndex
            depth++
        }

        if (firstIneligibleClickable != null) {
            // A clickable ancestor exists but is not a safe outlet. Tapping the candidate center would
            // hit that ancestor, so never gesture here. If it covers a full-screen ad region, the whole
            // session is aborted as required.
            return if (isFullScreenLike(firstIneligibleClickable.bounds, screen)) {
                OutletResolution(null, AbortReason.ONLY_FULLSCREEN_CLICKABLE)
            } else {
                OutletResolution(null)
            }
        }

        // 3) No clickable self / ancestor at all: gesture on the verified candidate center.
        if (!config.allowGestureFallback) return OutletResolution(null)
        if (!isClickAreaConfirmed(node, rules, screen)) {
            return OutletResolution(null, AbortReason.UNCONFIRMED_CLICK_AREA)
        }
        // Never synthesize a gesture in the bottom system-gesture strip or within 2% of the left /
        // right screen edges; such candidates are only clickable via a node click outlet.
        if (!GestureSafetyPolicy.isGestureAllowedAt(
                node.bounds.centerX,
                node.bounds.centerY,
                screen.widthPx,
                screen.heightPx
            )
        ) {
            return OutletResolution(null)
        }
        return OutletResolution(ClickOutlet.Gesture(node.index))
    }

    private fun isEligibleParent(
        parent: UiNode,
        candidate: UiNode,
        rules: EffectiveRules,
        screen: ScreenInfo,
        minWidthPx: Int,
        minHeightPx: Int
    ): Boolean {
        val bounds = parent.bounds
        if (bounds.width <= 0 || bounds.height <= 0) return false
        if (!bounds.contains(candidate.bounds.centerX, candidate.bounds.centerY)) return false
        if (!sizeAllowed(bounds, screen, minWidthPx, minHeightPx)) return false
        val nx = bounds.centerX.toDouble() / screen.widthPx
        val ny = bounds.centerY.toDouble() / screen.heightPx
        if (!rules.isInSafeRegion(nx, ny)) return false
        return true
    }

    private fun isFullScreenLike(bounds: IntRect, screen: ScreenInfo): Boolean {
        val w = bounds.width.toDouble()
        val h = bounds.height.toDouble()
        val screenArea = screen.widthPx.toDouble() * screen.heightPx
        if (w * h >= screenArea * config.fullscreenAreaRatio) return true
        return w >= screen.widthPx * config.fullscreenMinWidthRatio && h >= screen.heightPx * config.fullscreenMinHeightRatio
    }

    private fun isClickAreaConfirmed(node: UiNode, rules: EffectiveRules, screen: ScreenInfo): Boolean {
        val b = node.bounds
        if (b.width <= 0 || b.height <= 0) return false
        if (b.centerX < 0 || b.centerX >= screen.widthPx || b.centerY < 0 || b.centerY >= screen.heightPx) return false
        if (b.left < 0 || b.top < 0 || b.right > screen.widthPx || b.bottom > screen.heightPx) return false
        val nx = b.centerX.toDouble() / screen.widthPx
        val ny = b.centerY.toDouble() / screen.heightPx
        return rules.isInSafeRegion(nx, ny)
    }

    private fun isNodeNegative(node: UiNode, rules: EffectiveRules): Boolean {
        for (word in rules.negativeText) {
            if (node.text.contains(word) || node.description.contains(word) || node.viewId.contains(word)) return true
        }
        for (word in rules.excludeText) {
            if (node.text.contains(word) || node.description.contains(word)) return true
        }
        return false
    }

    private fun descendantsHaveNegative(rootIndex: Int, index: Map<Int, UiNode>, rules: EffectiveRules): Boolean {
        val root = index[rootIndex] ?: return false
        var visited = 0
        val queue = ArrayDeque<Pair<Int, Int>>()
        for (c in root.childIndices) queue.add(c to 1)
        while (queue.isNotEmpty() && visited < config.maxContextChildren) {
            val (childIndex, level) = queue.removeFirst()
            val child = index[childIndex] ?: continue
            visited++
            if (isNodeNegative(child, rules)) return true
            if (level < 2) {
                for (c in child.childIndices) queue.add(c to level + 1)
            }
        }
        return false
    }

    private fun containsAny(text: String, keywords: List<String>): Boolean {
        if (text.isEmpty()) return false
        for (k in keywords) if (text.contains(k)) return true
        return false
    }

    private fun Pattern.matches(input: String): Boolean = matcher(input).matches()

    companion object {
        /** Strong sensitive-auth markers (not general ad CTA words). */
        private val SENSITIVE_AUTH_MARKERS = listOf(
            "输入密码", "支付密码", "请输入密码", "验证码", "短信验证码", "银行卡号", "身份证号",
            "授权登录", "同意授权", "同意并授权", "实名认证", "人脸识别", "指纹支付", "面容支付", "开启权限"
        )
        private val PASSWORD_HINTS = listOf("密码", "password")
    }
}
