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
    data class NoMatch(val reason: NoMatchReason) : EvalOutcome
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
    private data class OutletResolution(val outlet: ClickOutlet?, val abort: AbortReason? = null)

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

        for (node in snapshot.nodes) {
            // ---- Hard gates (cannot be overridden by score) ----
            if (node.packageName != targetPackage) continue
            if (!node.visibleToUser || !node.enabled) continue
            val bounds = node.bounds
            if (bounds.width <= 0 || bounds.height <= 0) continue
            val centerX = bounds.centerX
            val centerY = bounds.centerY
            if (!screenRect.contains(centerX, centerY)) continue
            val nx = centerX.toDouble() / screen.widthPx
            val ny = centerY.toDouble() / screen.heightPx
            if (!rules.safeRegion.containsNormalized(nx, ny)) continue
            if (!sizeAllowed(bounds, screen, minWidthPx, minHeightPx)) continue

            val textSignal = matchText(node.text, rules)
            val descSignal = matchDescription(node.description, rules)
            val viewIdHit = node.viewId.isNotEmpty() && rules.viewIds.any { it.matches(node.viewId) }
            if (textSignal == null && descSignal == null && !viewIdHit) continue

            // Limited context: candidate itself + its descendants (up to 2 levels / maxContextChildren).
            // We deliberately do NOT scan the whole page here: an ad CTA elsewhere ("立即下载") is fine.
            if (isNodeNegative(node, rules)) continue
            if (descendantsHaveNegative(node.index, index, rules)) continue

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
            val outlet = resolution.outlet ?: continue

            if (outlet is ClickOutlet.Parent) {
                val parent = index[outlet.outletNodeIndex] ?: continue
                // The parent button's own text/description and its small subtree (limited) must be safe:
                // this catches e.g. a clickable container that bundles "跳过" with "立即下载".
                if (isNodeNegative(parent, rules) || descendantsHaveNegative(parent.index, index, rules)) continue
            }

            var score = 0
            textSignal?.let { score += it.score }
            descSignal?.let { score += it.score }
            if (viewIdHit) score += ScoreWeights.VIEW_ID
            score += when (outlet) {
                is ClickOutlet.Self -> ScoreWeights.CLICKABLE_SELF
                is ClickOutlet.Parent -> ScoreWeights.CLICKABLE_PARENT
                is ClickOutlet.Gesture -> 0
            }
            if (score < rules.minScore) continue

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
        }

        if (candidates.isEmpty()) return EvalOutcome.NoMatch(NoMatchReason.NO_CANDIDATE)
        candidates.sortByDescending { it.score }
        val top = candidates.first()
        val second = candidates.getOrNull(1)
        if (second != null && second.score == top.score) {
            // Equal scores for distinct nodes: never pick arbitrarily.
            return EvalOutcome.NoMatch(NoMatchReason.AMBIGUOUS_TARGETS)
        }
        return EvalOutcome.ClickCandidateFound(top)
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

    private fun sizeAllowed(bounds: IntRect, screen: ScreenInfo, minWidthPx: Int, minHeightPx: Int): Boolean {
        if (bounds.width < minWidthPx || bounds.height < minHeightPx) return false
        if (bounds.width.toDouble() > screen.widthPx * config.maxTargetWidthRatio) return false
        if (bounds.height.toDouble() > screen.heightPx * config.maxTargetHeightRatio) return false
        val area = bounds.width.toDouble() * bounds.height.toDouble()
        if (area > screen.widthPx.toDouble() * screen.heightPx * config.maxTargetAreaRatio) return false
        return true
    }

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
        if (!rules.safeRegion.containsNormalized(nx, ny)) return false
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
        return rules.safeRegion.containsNormalized(nx, ny)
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
