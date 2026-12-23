package com.example.splashskipper.service

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.example.splashskipper.engine.AbortReason
import com.example.splashskipper.engine.CandidateType
import com.example.splashskipper.engine.EvalOutcome
import com.example.splashskipper.engine.IntRect
import com.example.splashskipper.engine.NodeClass
import com.example.splashskipper.engine.RuleEngine
import com.example.splashskipper.engine.SafeRegion
import com.example.splashskipper.engine.ScreenInfo
import com.example.splashskipper.engine.TestFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** Round 10 A: focus-area pruned extraction, widened soft budgets and sensitive-control preservation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NodeExtractorTest {
    private val pkg = TestFixtures.TARGET
    private val screen = ScreenInfo(widthPx = 1080, heightPx = 2400, density = 1f)
    private val full = Rect(0, 0, 1080, 2400)
    private val defaultSafeRegions = listOf(
        SafeRegion(left = 0.5, top = 0.0, right = 1.0, bottom = 0.3),
        SafeRegion(left = 0.5, top = 0.6, right = 1.0, bottom = 0.97)
    )

    private fun node(
        bounds: Rect,
        className: String = "android.widget.FrameLayout",
        text: String = "",
        description: String = "",
        clickable: Boolean = false,
        editable: Boolean = false,
        password: Boolean = false,
        visible: Boolean = true,
        enabled: Boolean = true,
        viewId: String? = null,
        children: List<AccessibilityNodeInfo> = emptyList()
    ): AccessibilityNodeInfo {
        val n = AccessibilityNodeInfo.obtain()
        n.setPackageName(pkg)
        n.setClassName(className)
        n.setText(text)
        n.setContentDescription(description)
        n.setBoundsInScreen(bounds)
        n.setVisibleToUser(visible)
        n.setEnabled(enabled)
        n.setClickable(clickable)
        n.setEditable(editable)
        n.setPassword(password)
        if (viewId != null) n.setViewIdResourceName(viewId)
        val shadow = Shadows.shadowOf(n)
        children.forEach { shadow.addChild(it) }
        return n
    }

    private fun skipButton(): AccessibilityNodeInfo = node(
        bounds = Rect(880, 120, 1040, 190),
        className = "android.widget.Button",
        text = "跳过广告",
        clickable = true
    )

    // ------------------------------------------------------------------ 5000-node tree + pruning

    @Test
    fun fiveThousandNodeTreePrunesLeftHalfWithoutTruncationAndStillFindsCandidate() {
        // Left branch: 4800 nodes total (leftGroup + 24 sub-containers + 4775 leaves), all entirely
        // left of the 8%-expanded right-side focus area (x max 380 < 0.42*1080 = 453.6).
        val subContainers = ArrayList<AccessibilityNodeInfo>(24)
        var leftLeaves = 0
        for (c in 0 until 24) {
            val count = if (c < 23) 200 else 175
            val kids = (0 until count).map { i ->
                node(
                    bounds = Rect(0, (i % 200) * 10, 360, (i % 200) * 10 + 20),
                    className = "android.widget.TextView",
                    text = "left-$c-$i"
                )
            }
            leftLeaves += kids.size
            subContainers += node(
                bounds = Rect(0, 0, 380, 2400),
                className = "android.widget.FrameLayout",
                children = kids
            )
        }
        assertEquals(4775, leftLeaves)
        val leftGroup = node(
            bounds = Rect(0, 0, 380, 2400),
            className = "android.widget.FrameLayout",
            children = subContainers
        )
        assertEquals(4800, 1 + subContainers.size + leftLeaves)

        // Right branch: container + 198 children (skip button + 197 in-focus labels) = 200 nodes.
        val rightChildren = ArrayList<AccessibilityNodeInfo>(198)
        rightChildren += skipButton()
        repeat(197) { i ->
            val top = 20 + (i % 40) * 10
            rightChildren += node(
                bounds = Rect(700, top, 800, top + 30),
                className = "android.widget.TextView",
                text = "right-$i"
            )
        }
        val rightContainer = node(
            bounds = Rect(540, 0, 1080, 2400),
            className = "android.widget.FrameLayout",
            children = rightChildren
        )
        val root = node(bounds = full, className = "android.widget.FrameLayout", children = listOf(leftGroup, rightContainer))
        // 1 root + 4800 left + 1 right container + 198 right children = 5000 nodes in total.
        assertEquals(5000, 1 + 4800 + 1 + 198)

        val result = NodeExtractor().extract(root, screen, defaultSafeRegions)
        assertTrue("expected Success, got $result", result is ExtractionResult.Success)
        val success = result as ExtractionResult.Success
        assertFalse("pruned tree with 5000 nodes must not be truncated", success.truncated)
        // Only root + rightContainer + its 198 children were read; the 4800-node left subtree was skipped.
        assertEquals(200, success.snapshot.nodes.size)
        assertEquals(success.snapshot.nodes.size, success.nodeRefs.size)
        assertTrue(success.snapshot.nodes.any { it.isRoot })
        assertTrue(success.snapshot.nodes.none { it.text.startsWith("left-") })
        assertTrue(success.snapshot.nodes.any { it.text == "跳过广告" })
        assertTrue(success.snapshot.nodes.any { it.text == "right-196" })

        // The pruned snapshot still yields the strong skip candidate inside the right-top safe region.
        val outcome = RuleEngine().evaluate(pkg, success.snapshot, TestFixtures.globalRules())
        assertTrue("expected candidate, got $outcome", outcome is EvalOutcome.ClickCandidateFound)
        val candidate = (outcome as EvalOutcome.ClickCandidateFound).candidate
        assertEquals(CandidateType.STRONG_TEXT, candidate.candidateType)
        assertEquals(IntRect(880, 120, 1040, 190), candidate.bounds)
    }

    // ------------------------------------------------------------------ sensitive controls anywhere

    @Test
    fun sensitiveControlOutsideFocusOnLeftHalfIsStillReadAndAbortsSensitivePage() {
        // Password EditText in the left half (far outside both right-side safe regions).
        val passwordField = node(
            bounds = Rect(40, 300, 300, 380),
            className = "android.widget.EditText",
            editable = true,
            password = true
        )
        val root = node(bounds = full, children = listOf(passwordField, skipButton()))
        val success = NodeExtractor().extract(root, screen, defaultSafeRegions) as ExtractionResult.Success
        assertFalse(success.truncated)
        assertTrue(
            "sensitive control outside focus must be present in snapshot",
            success.snapshot.nodes.any {
                it.bounds.left == 40 && it.password && it.editable && it.nodeClass == NodeClass.EDIT_TEXT
            }
        )
        val outcome = RuleEngine().evaluate(pkg, success.snapshot, TestFixtures.globalRules())
        assertEquals(EvalOutcome.Abort(AbortReason.SENSITIVE_PAGE_PASSWORD), outcome)

        // Editable verification-code field outside focus: still read -> sensitive auth page abort.
        val codeField = node(
            bounds = Rect(40, 500, 300, 580),
            className = "android.widget.EditText",
            text = "请输入验证码",
            editable = true
        )
        val codeRoot = node(bounds = full, children = listOf(codeField, skipButton()))
        val codeSuccess = NodeExtractor().extract(codeRoot, screen, defaultSafeRegions) as ExtractionResult.Success
        assertFalse(codeSuccess.truncated)
        assertTrue(codeSuccess.snapshot.nodes.any { it.text == "请输入验证码" && it.editable })
        val codeOutcome = RuleEngine().evaluate(pkg, codeSuccess.snapshot, TestFixtures.globalRules())
        assertEquals(EvalOutcome.Abort(AbortReason.SENSITIVE_PAGE_AUTH), codeOutcome)
    }

    // ------------------------------------------------------------------ soft limits return truncated Success

    @Test
    fun softBudgetConstantsAreWidened() {
        assertEquals(3000, NodeExtractor.MAX_NODES)
        assertEquals(40, NodeExtractor.MAX_DEPTH)
        assertEquals(300L, NodeExtractor.TIME_BUDGET_MS)
        assertEquals(200, NodeExtractor.MAX_CHILDREN_PER_NODE)
        assertEquals(0.08, NodeExtractor.SAFE_REGION_EXPAND_MARGIN, 1e-9)
        assertEquals("EXTRACTION_TRUNCATED", NodeExtractor.CODE_TRUNCATED)
    }

    @Test
    fun overDefaultNodeBudgetReturnsTruncatedSuccessInsteadOfFailure() {
        // 1 root + 16 containers + 16*200 leaves = 3217 focus-intersecting nodes (> 3000 budget).
        val containers = (0 until 16).map { c ->
            val kids = (0 until 200).map { i ->
                node(
                    bounds = Rect(600, 100, 700, 160),
                    className = "android.widget.TextView",
                    text = "n-$c-$i"
                )
            }
            node(bounds = Rect(540, 0, 1080, 2400), children = kids)
        }
        val root = node(bounds = full, children = containers)

        val result = NodeExtractor().extract(root, screen, defaultSafeRegions)
        assertTrue("node budget overflow must be Success, got $result", result is ExtractionResult.Success)
        val success = result as ExtractionResult.Success
        assertTrue("exceeding 3000 nodes must set truncated=true", success.truncated)
        assertEquals(NodeExtractor.MAX_NODES, success.snapshot.nodes.size)
        assertEquals(NodeExtractor.MAX_NODES, success.nodeRefs.size)
        assertTrue(success.snapshot.nodes.first().isRoot)
    }

    @Test
    fun overTimeBudgetReturnsTruncatedSuccessWithRootInsteadOfFailure() {
        var calls = 0
        // Default time budget is 300ms; after the first (start) reading, the fake clock reports 301ms.
        val extractor = NodeExtractor(clock = {
            calls++
            if (calls <= 1) 0L else 301L
        })
        val root = node(bounds = full, children = listOf(skipButton()))
        val result = extractor.extract(root, screen, defaultSafeRegions)
        assertTrue("time budget overflow must be Success, got $result", result is ExtractionResult.Success)
        val success = result as ExtractionResult.Success
        assertTrue(success.truncated)
        assertEquals(1, success.snapshot.nodes.size)
        assertTrue(success.snapshot.nodes.single().isRoot)
        assertEquals(1, success.nodeRefs.size)
    }

    @Test
    fun depthAndChildrenBudgetOverflowAreSoftTruncations() {
        // Depth limit 2: root -> depth1 -> depth2 -> depth3 (must stop at depth2 with truncated=true).
        val depth3 = node(bounds = Rect(600, 100, 700, 160), text = "d3")
        val depth2 = node(bounds = Rect(600, 100, 700, 160), children = listOf(depth3), text = "d2")
        val depth1 = node(bounds = Rect(540, 0, 1080, 2400), children = listOf(depth2), text = "d1")
        val root = node(bounds = full, children = listOf(depth1), text = "root")
        val depthResult = NodeExtractor(maxDepth = 2).extract(root, screen, defaultSafeRegions)
        assertTrue(depthResult is ExtractionResult.Success)
        val depthSuccess = depthResult as ExtractionResult.Success
        assertTrue(depthSuccess.truncated)
        assertEquals(3, depthSuccess.snapshot.nodes.size)
        assertTrue(depthSuccess.snapshot.nodes.none { it.text == "d3" })

        // Children limit 2: root with 5 in-focus children reads the first 2 and truncates.
        val manyChildren = (0 until 5).map { i ->
            node(bounds = Rect(600, 100 + i * 10, 700, 160 + i * 10), text = "c$i")
        }
        val wideRoot = node(bounds = full, children = manyChildren, text = "root")
        val childResult = NodeExtractor(maxChildrenPerNode = 2).extract(wideRoot, screen, defaultSafeRegions)
        assertTrue(childResult is ExtractionResult.Success)
        val childSuccess = childResult as ExtractionResult.Success
        assertTrue(childSuccess.truncated)
        assertEquals(3, childSuccess.snapshot.nodes.size)
        assertTrue(childSuccess.snapshot.nodes.any { it.text == "c0" })
        assertTrue(childSuccess.snapshot.nodes.any { it.text == "c1" })
        assertTrue(childSuccess.snapshot.nodes.none { it.text == "c2" })
    }

    @Test
    fun failureIsReturnedForFrameworkException() {
        // Any exception during extraction (e.g. a framework call failing) is caught and returned as
        // Failure(EXTRACTION_EXCEPTION); budgets never return Failure anymore.
        val extractor = NodeExtractor(clock = { throw IllegalStateException("simulated framework failure") })
        val root = node(bounds = full, children = listOf(skipButton()))
        val result = extractor.extract(root, screen, defaultSafeRegions)
        assertTrue("exception must fail safely, got $result", result is ExtractionResult.Failure)
        assertEquals(NodeExtractor.REASON_EXCEPTION, (result as ExtractionResult.Failure).reason)
    }

    // ------------------------------------------------------------------ 8% expansion boundary

    @Test
    fun safeRegionExpansionByEightPercentBoundaryIsInclusiveOnlyWhenIntersecting() {
        // Single safe region 0.5..1.0 x 0.0..0.3 on 1080x2400:
        // expanded left = 0.42*1080 = 453.6px, bottom = 0.38*2400 = 912px (top/right expanded too).
        val region = listOf(SafeRegion(left = 0.5, top = 0.0, right = 1.0, bottom = 0.3))
        val outsideLeft = node(bounds = Rect(400, 0, 453, 50), text = "outside-left")
        val edgeInsideLeft = node(bounds = Rect(400, 0, 454, 50), text = "edge-inside-left")
        val insideLeft = node(bounds = Rect(454, 0, 500, 50), text = "inside-left")
        val insideBottom = node(bounds = Rect(600, 900, 700, 910), text = "inside-bottom")
        val outsideBottom = node(bounds = Rect(600, 913, 700, 950), text = "outside-bottom")
        val root = node(
            bounds = full,
            children = listOf(outsideLeft, edgeInsideLeft, insideLeft, insideBottom, outsideBottom)
        )
        val result = NodeExtractor().extract(root, screen, region) as ExtractionResult.Success
        val texts = result.snapshot.nodes.map { it.text }
        assertFalse(result.truncated)
        assertTrue("just outside 8% left margin must be skipped", "outside-left" !in texts)
        assertTrue("pixel at 454px crosses the 453.6px expanded edge", "edge-inside-left" in texts)
        assertTrue("inside expanded left edge must be read", "inside-left" in texts)
        assertTrue("inside expanded bottom (912px) must be read", "inside-bottom" in texts)
        assertTrue("starting at 913px is beyond expanded bottom", "outside-bottom" !in texts)
        // Far-left nodes outside the focus are absent entirely (subtree skipped), root always present.
        assertEquals(4, result.snapshot.nodes.size) // root + 3 intersecting children
    }
}
