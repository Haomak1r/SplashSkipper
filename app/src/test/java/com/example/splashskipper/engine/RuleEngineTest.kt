package com.example.splashskipper.engine

import com.example.splashskipper.engine.TestFixtures.TARGET
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleEngineTest {

    private val engine = RuleEngine()
    private val rules = TestFixtures.globalRules()
    private val fixtureRules = TestFixtures.fixtureRules()

    private fun singleClickable(
        text: String,
        bounds: IntRect = TestFixtures.SAFE_BOUNDS,
        clickable: Boolean = true,
        visible: Boolean = true,
        enabled: Boolean = true,
        pkg: String = TARGET,
        rootPkg: String = TARGET,
        viewId: String = "",
        desc: String = ""
    ): UiSnapshot {
        val root = TestFixtures.root(childIndices = listOf(1), pkg = rootPkg)
        val candidate = TestFixtures.node(
            index = 1, parentIndex = 0, text = text, desc = desc, viewId = viewId,
            clickable = clickable, visible = visible, enabled = enabled, pkg = pkg, bounds = bounds
        )
        return TestFixtures.snapshot(root, candidate, rootPkg = rootPkg)
    }

    @Test
    fun strongTextVariantsClick() {
        val variants = listOf(
            "跳过广告", "跳过开屏广告", "跳过启动广告", "跳过广告 3s",
            "跳过 3", "跳过3", "跳过 3s", "跳过3s", "跳过 3 秒", "跳过3秒",
            "跳过(3)", "跳过（3秒）", "3s 跳过", "3 秒 跳过", "3s跳过广告",
            "Skip Ad", "skip ad 3s", "SKIP AD"
        )
        for (variant in variants) {
            val outcome = engine.evaluate(TARGET, singleClickable(variant), rules)
            assertTrue(
                "variant [$variant] should be a click candidate, got $outcome",
                outcome is EvalOutcome.ClickCandidateFound
            )
            val candidate = (outcome as EvalOutcome.ClickCandidateFound).candidate
            assertEquals(CandidateType.STRONG_TEXT, candidate.candidateType)
            assertFalse(candidate.isWeak)
            assertEquals(ClickOutlet.Self(1), candidate.outlet)
            assertEquals(85, candidate.score)
            assertEquals(rules.ruleId, candidate.ruleId)
        }
    }

    @Test
    fun strongTextDoesNotOvermatch() {
        val negatives = listOf(
            "立即跳过", "跳过引导", "跳过教程", "跳过设置", "跳过登录", "跳过广告领取奖励",
            "跳过 3 步", "跳过了吗", "跳过 0s", "跳过 31s", "跳过广告 99", "skip tutorial",
            "skip ad in 3s", "关闭广告", "跳过广告。"
        )
        for (text in negatives) {
            val outcome = engine.evaluate(TARGET, singleClickable(text), rules)
            assertTrue("text [$text] must not match, got $outcome", outcome is EvalOutcome.NoMatch)
        }
    }

    @Test
    fun bareSkipAndCloseLabelsNeverClickByDefault() {
        for (text in listOf("跳过", "关闭", "×", "✕", "x", "X")) {
            val outcome = engine.evaluate(TARGET, singleClickable(text), rules)
            assertTrue("bare [$text] must not click with global rules, got $outcome", outcome is EvalOutcome.NoMatch)
        }
    }

    @Test
    fun fixtureAppOverrideAllowsWeakLabelsOnlyWhenEnabled() {
        assertTrue(fixtureRules.allowWeakText)
        assertFalse(rules.allowWeakText)
        for (text in listOf("跳过", "关闭", "×")) {
            val outcome = engine.evaluate(
                TestFixtures.FIXTURE,
                singleClickable(text, pkg = TestFixtures.FIXTURE, rootPkg = TestFixtures.FIXTURE),
                fixtureRules
            )
            assertTrue("fixture weak label [$text] should match, got $outcome", outcome is EvalOutcome.ClickCandidateFound)
            val candidate = (outcome as EvalOutcome.ClickCandidateFound).candidate
            assertEquals(CandidateType.WEAK_TEXT, candidate.candidateType)
            assertTrue(candidate.isWeak)
            assertEquals(50, candidate.score) // 35 weak text + 15 clickable self, threshold 40
            assertTrue(candidate.ruleId.contains("+app:${TestFixtures.FIXTURE}"))
        }
        // The same label in another app (no override) still never matches.
        assertTrue(engine.evaluate(TARGET, singleClickable("跳过"), rules) is EvalOutcome.NoMatch)
    }

    @Test
    fun invisibleDisabledAndWrongPackageNodesAreRejected() {
        assertTrue(engine.evaluate(TARGET, singleClickable("跳过广告", visible = false), rules) is EvalOutcome.NoMatch)
        assertTrue(engine.evaluate(TARGET, singleClickable("跳过广告", enabled = false), rules) is EvalOutcome.NoMatch)
        assertTrue(engine.evaluate(TARGET, singleClickable("跳过广告", pkg = TestFixtures.OTHER), rules) is EvalOutcome.NoMatch)
    }

    @Test
    fun fullscreenLargeAndOutOfSafeRegionNodesAreRejected() {
        // Full-screen clickable ad container with matching text.
        assertTrue(
            engine.evaluate(TARGET, singleClickable("跳过广告", bounds = TestFixtures.FULL_SCREEN), rules) is EvalOutcome.NoMatch
        )
        // Too tall.
        assertTrue(
            engine.evaluate(TARGET, singleClickable("跳过广告", bounds = IntRect(800, 80, 1070, 700)), rules) is EvalOutcome.NoMatch
        )
        // Top-left, outside safe region (x < 0.5).
        assertTrue(
            engine.evaluate(TARGET, singleClickable("跳过广告", bounds = IntRect(100, 120, 260, 190)), rules) is EvalOutcome.NoMatch
        )
        // Bottom-right, below safe region (y > 0.3).
        assertTrue(
            engine.evaluate(TARGET, singleClickable("跳过广告", bounds = IntRect(880, 1900, 1040, 1970)), rules) is EvalOutcome.NoMatch
        )
        // Too small (20x15 px at density 1 < 24x20 dp).
        assertTrue(
            engine.evaluate(TARGET, singleClickable("跳过广告", bounds = IntRect(880, 120, 900, 135)), rules) is EvalOutcome.NoMatch
        )
    }

    @Test
    fun dangerousWordsRejectCandidateAndLimitedContext() {
        // viewId would otherwise score 70 + 15 = 85, but text says download.
        assertTrue(
            engine.evaluate(
                TARGET,
                singleClickable("立即下载", viewId = "com.example.target:id/splash_skip_btn"),
                rules
            ) is EvalOutcome.NoMatch
        )
        // Candidate child contains a dangerous operation word ("同意").
        val root = TestFixtures.root(childIndices = listOf(1))
        val candidate = TestFixtures.node(1, 0, childIndices = listOf(2), text = "跳过广告", clickable = true)
        val child = TestFixtures.node(2, 1, text = "同意", bounds = IntRect(890, 130, 950, 170))
        assertTrue(engine.evaluate(TARGET, TestFixtures.snapshot(root, candidate, child), rules) is EvalOutcome.NoMatch)

        // Parent outlet with dangerous own text is rejected.
        val parent = TestFixtures.node(
            1, 0, childIndices = listOf(2), text = "立即打开", clickable = true,
            bounds = IntRect(860, 100, 1060, 210), className = "android.widget.Button"
        )
        val textChild = TestFixtures.node(2, 1, text = "跳过 3s")
        assertTrue(
            engine.evaluate(
                TARGET,
                TestFixtures.snapshot(TestFixtures.root(listOf(1), clickable = false), parent, textChild),
                rules
            ) is EvalOutcome.NoMatch
        )
    }

    @Test
    fun adCtaElsewhereOnPageDoesNotBlockRealSkipButton() {
        val root = TestFixtures.root(childIndices = listOf(1, 2, 3, 4))
        val skip = TestFixtures.node(1, 0, text = "跳过广告", clickable = true)
        val adCta = TestFixtures.node(
            2, 0, text = "立即下载", clickable = true,
            bounds = IntRect(300, 1500, 780, 1620)
        )
        val adText = TestFixtures.node(3, 0, text = "立即体验", bounds = IntRect(200, 800, 880, 900))
        val adDetail = TestFixtures.node(4, 0, desc = "查看详情", bounds = IntRect(200, 1000, 880, 1100))
        val outcome = engine.evaluate(TARGET, TestFixtures.snapshot(root, skip, adCta, adText, adDetail), rules)
        assertTrue("real skip button should still be evaluated, got $outcome", outcome is EvalOutcome.ClickCandidateFound)
        val candidate = (outcome as EvalOutcome.ClickCandidateFound).candidate
        assertEquals(1, candidate.nodeIndex)
        assertEquals(CandidateType.STRONG_TEXT, candidate.candidateType)
        assertEquals(85, candidate.score)
    }

    @Test
    fun sensitivePagesAndInvalidTreesAbortSession() {
        val root = TestFixtures.root(childIndices = listOf(1, 2))
        val skip = TestFixtures.node(1, 0, text = "跳过广告", clickable = true)

        val passwordNode = TestFixtures.node(
            2, 0, text = "", editable = true, password = true,
            bounds = IntRect(120, 900, 900, 1000), className = "android.widget.EditText"
        )
        assertEquals(
            EvalOutcome.Abort(AbortReason.SENSITIVE_PAGE_PASSWORD),
            engine.evaluate(TARGET, TestFixtures.snapshot(root, skip, passwordNode), rules)
        )

        val authNode = TestFixtures.node(2, 0, text = "同意并授权", bounds = IntRect(200, 1200, 800, 1300))
        assertEquals(
            EvalOutcome.Abort(AbortReason.SENSITIVE_PAGE_AUTH),
            engine.evaluate(TARGET, TestFixtures.snapshot(root, skip, authNode), rules)
        )

        assertEquals(
            EvalOutcome.Abort(AbortReason.ROOT_PACKAGE_MISMATCH),
            engine.evaluate(TARGET, TestFixtures.snapshot(root, skip, rootPkg = TestFixtures.OTHER), rules)
        )
        assertEquals(
            EvalOutcome.Abort(AbortReason.TREE_INVALID),
            engine.evaluate(TARGET, TestFixtures.snapshot(), rules)
        )
    }

    @Test
    fun equalScoreCandidatesAreNotClickedAndUniqueTopWins() {
        val root = TestFixtures.root(childIndices = listOf(1, 2))
        val a = TestFixtures.node(1, 0, text = "跳过广告", clickable = true, bounds = IntRect(880, 120, 1040, 190))
        val b = TestFixtures.node(2, 0, text = "跳过广告", clickable = true, bounds = IntRect(680, 120, 840, 190))
        val outcome = engine.evaluate(TARGET, TestFixtures.snapshot(root, a, b), rules)
        assertEquals(EvalOutcome.NoMatch(NoMatchReason.AMBIGUOUS_TARGETS), outcome)

        val aWithId = TestFixtures.node(
            1, 0, text = "跳过广告", clickable = true,
            viewId = "com.example.target:id/splash_skip_btn", bounds = IntRect(880, 120, 1040, 190)
        )
        val bPlain = TestFixtures.node(2, 0, text = "跳过广告", clickable = true, bounds = IntRect(680, 120, 840, 190))
        val unique = engine.evaluate(TARGET, TestFixtures.snapshot(root, aWithId, bPlain), rules)
        assertTrue(unique is EvalOutcome.ClickCandidateFound)
        assertEquals(1, (unique as EvalOutcome.ClickCandidateFound).candidate.nodeIndex)
    }

    @Test
    fun parentOutletRequiresSmallClickableSafeParent() {
        val root = TestFixtures.root(childIndices = listOf(1), clickable = false)
        val parent = TestFixtures.node(
            1, 0, childIndices = listOf(2), text = "", clickable = true,
            bounds = IntRect(860, 100, 1060, 210), className = "android.widget.Button"
        )
        val textChild = TestFixtures.node(2, 1, text = "跳过 3s", clickable = false)
        val outcome = engine.evaluate(TARGET, TestFixtures.snapshot(root, parent, textChild), rules)
        assertTrue(outcome is EvalOutcome.ClickCandidateFound)
        val candidate = (outcome as EvalOutcome.ClickCandidateFound).candidate
        assertEquals(2, candidate.nodeIndex)
        assertEquals(ClickOutlet.Parent(1), candidate.outlet)
        assertEquals(75, candidate.score) // 70 + 5
    }

    @Test
    fun parentSubtreeDangerRejectsParentOutlet() {
        val pkg = TestFixtures.FIXTURE
        val root = TestFixtures.root(childIndices = listOf(1), clickable = false, pkg = pkg)
        val parent = TestFixtures.node(
            1, 0, childIndices = listOf(2, 3), text = "", clickable = true,
            bounds = IntRect(820, 100, 1060, 210), className = "android.widget.Button", pkg = pkg
        )
        val skipText = TestFixtures.node(2, 1, text = "跳过", clickable = false, bounds = IntRect(880, 120, 960, 190), pkg = pkg)
        val ctaText = TestFixtures.node(3, 1, text = "立即下载", clickable = false, bounds = IntRect(970, 120, 1050, 190), pkg = pkg)
        val outcome = engine.evaluate(pkg, TestFixtures.snapshot(root, parent, skipText, ctaText, rootPkg = pkg), fixtureRules)
        assertTrue("parent button contains a dangerous sibling, got $outcome", outcome is EvalOutcome.NoMatch)
    }

    @Test
    fun fullscreenClickableAncestorAbortsSession() {
        val root = TestFixtures.root(childIndices = listOf(1), clickable = true, bounds = TestFixtures.FULL_SCREEN)
        val label = TestFixtures.node(1, 0, text = "跳过 3s", clickable = false)
        val outcome = engine.evaluate(TARGET, TestFixtures.snapshot(root, label), rules)
        assertEquals(EvalOutcome.Abort(AbortReason.ONLY_FULLSCREEN_CLICKABLE), outcome)
    }

    @Test
    fun largeNonFullscreenClickableAncestorRejectsCandidateWithoutGesture() {
        // 1080x900 clickable container: larger than allowed target size, not full-screen-like.
        val container = TestFixtures.node(
            0, null, childIndices = listOf(1), text = "", clickable = true,
            bounds = IntRect(0, 0, 1080, 900), className = "android.widget.FrameLayout"
        )
        val label = TestFixtures.node(1, 0, text = "跳过 3s", clickable = false)
        val outcome = engine.evaluate(TARGET, TestFixtures.snapshot(container, label), rules)
        assertTrue("should not gesture inside an ineligible clickable ancestor, got $outcome", outcome is EvalOutcome.NoMatch)
    }

    @Test
    fun gestureFallbackWhenNoClickableAncestorExists() {
        val outcome = engine.evaluate(TARGET, singleClickable("跳过 3s", clickable = false), rules)
        assertTrue(outcome is EvalOutcome.ClickCandidateFound)
        val candidate = (outcome as EvalOutcome.ClickCandidateFound).candidate
        assertEquals(ClickOutlet.Gesture(1), candidate.outlet)
        assertEquals(70, candidate.score)

        val noGesture = RuleEngine(EngineConfig(allowGestureFallback = false))
        assertTrue(noGesture.evaluate(TARGET, singleClickable("跳过 3s", clickable = false), rules) is EvalOutcome.NoMatch)
    }

    @Test
    fun gestureWithOutOfScreenBoundsAbortsAsUnconfirmedArea() {
        val outcome = engine.evaluate(
            TARGET,
            singleClickable("跳过 3s", clickable = false, bounds = IntRect(950, 120, 1100, 190)),
            rules
        )
        assertEquals(EvalOutcome.Abort(AbortReason.UNCONFIRMED_CLICK_AREA), outcome)
    }

    @Test
    fun descriptionAndViewIdSignals() {
        val byDesc = engine.evaluate(TARGET, singleClickable("", desc = "跳过广告"), rules)
        assertTrue(byDesc is EvalOutcome.ClickCandidateFound)
        val descCandidate = (byDesc as EvalOutcome.ClickCandidateFound).candidate
        assertEquals(CandidateType.STRONG_DESCRIPTION, descCandidate.candidateType)
        assertEquals(80, descCandidate.score) // 65 + 15

        val byId = engine.evaluate(
            TARGET,
            singleClickable("", viewId = "com.example.target:id/splash_skip_btn"),
            rules
        )
        assertTrue(byId is EvalOutcome.ClickCandidateFound)
        val idCandidate = (byId as EvalOutcome.ClickCandidateFound).candidate
        assertEquals(CandidateType.VIEW_ID, idCandidate.candidateType)
        assertFalse(idCandidate.isWeak)
        assertEquals(85, idCandidate.score) // 70 + 15

        val weakButId = engine.evaluate(
            TestFixtures.FIXTURE,
            singleClickable(
                "关闭",
                pkg = TestFixtures.FIXTURE,
                rootPkg = TestFixtures.FIXTURE,
                viewId = "com.example.fixture:id/splash_skip"
            ),
            fixtureRules
        )
        assertTrue(weakButId is EvalOutcome.ClickCandidateFound)
        val weakIdCandidate = (weakButId as EvalOutcome.ClickCandidateFound).candidate
        assertEquals(CandidateType.VIEW_ID, weakIdCandidate.candidateType)
        assertFalse(weakIdCandidate.isWeak)
        assertEquals(120, weakIdCandidate.score) // 70 viewId + 35 weak text + 15 self
    }
}
