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
    fun extendedRealWorldSkipVariantsAreStrongText() {
        val variants = listOf(
            // New conservative variants added in feature F:
            "跳过此广告", "跳过本广告", "跳过此开屏广告",
            "跳过 广告", "跳过　广告", "跳过 开屏 广告",
            "跳过广告（5s）", "跳过广告 5", "跳过广告 5s", "跳过广告(5秒)",
            "跳过 5s 广告", "跳过5秒广告", "跳过 5s 开屏广告",
            "Skip Ad ›", "Skip Ad >", "Skip Ad »", "Skip Ad →",
            "Skip>", "Skip >", "Skip ›", "SKIP AD", "SkipAd"
        )
        for (variant in variants) {
            val outcome = engine.evaluate(TARGET, singleClickable(variant), rules)
            assertTrue(
                "variant [$variant] should be a strong click candidate, got $outcome",
                outcome is EvalOutcome.ClickCandidateFound
            )
            val candidate = (outcome as EvalOutcome.ClickCandidateFound).candidate
            assertEquals("variant [$variant]", CandidateType.STRONG_TEXT, candidate.candidateType)
            assertFalse("variant [$variant] must not be weak", candidate.isWeak)
            assertEquals(ClickOutlet.Self(1), candidate.outlet)
            assertEquals(85, candidate.score)
            assertEquals(rules.ruleId, candidate.ruleId)
        }
    }

    @Test
    fun extendedVariantsDoNotOvermatchAmbiguousLabels() {
        val negatives = listOf(
            "跳过", "Skip", "skip", "Skip it", "Skip > now", "跳过广告。",
            "立即跳过", "跳过引导", "跳过教程", "跳过 3 步", "跳过 0s", "跳过 31s",
            "跳过广告 0", "跳过广告 31", "跳过 100s 广告", "跳过 广告领取", "SKIP AD 99"
        )
        for (text in negatives) {
            val outcome = engine.evaluate(TARGET, singleClickable(text), rules)
            assertTrue("text [$text] must not match as strong text, got $outcome", outcome is EvalOutcome.NoMatch)
        }
    }

    @Test
    fun separatorCountdownAndArrowSkipVariantsAreStrongText() {
        val variants = listOf(
            // 跳过 + separator (• · | ｜) + 1..30 optional s/秒
            "跳过•5s", "跳过•5", "跳过•5秒", "跳过·3s", "跳过·10", "跳过|5", "跳过 | 5", "跳过｜5s",
            "跳过|5秒", "跳过 • 3 秒", "跳过｜ 30",
            // 跳过 / 跳过广告 + arrow (> › » →)
            "跳过广告>", "跳过广告›", "跳过广告»", "跳过广告→", "跳过广告 ›",
            "跳过>", "跳过›", "跳过»", "跳过→", "跳过 →"
        )
        for (variant in variants) {
            val outcome = engine.evaluate(TARGET, singleClickable(variant), rules)
            assertTrue("variant [$variant] should be a strong candidate, got $outcome", outcome is EvalOutcome.ClickCandidateFound)
            val candidate = (outcome as EvalOutcome.ClickCandidateFound).candidate
            assertEquals("variant [$variant]", CandidateType.STRONG_TEXT, candidate.candidateType)
            assertFalse("variant [$variant] must not be weak", candidate.isWeak)
            assertEquals("variant [$variant]", 85, candidate.score)
        }
        // Description matching is kept in sync with the text patterns.
        for (desc in listOf("跳过•5s", "跳过 | 5", "跳过›", "跳过广告→")) {
            val outcome = engine.evaluate(TARGET, singleClickable("", desc = desc), rules)
            assertTrue("desc [$desc] should be a strong description, got $outcome", outcome is EvalOutcome.ClickCandidateFound)
            assertEquals(CandidateType.STRONG_DESCRIPTION, (outcome as EvalOutcome.ClickCandidateFound).candidate.candidateType)
        }
        val negatives = listOf(
            "跳过•", "跳过•0s", "跳过•31s", "跳过•99秒", "跳过•abc", "跳过•5s 广告", "跳过•5秒广告",
            "跳过|", "跳过||5", "跳过广告。", "跳过>现在", "跳过> 5", "跳过 3 >", "跳过广告 → 立即下载",
            // "跳过广告，立即进入" is intentionally NOT added (ambiguous semantics).
            "跳过广告，立即进入", "跳过广告立即进入", "跳过广告领取", "立即跳过"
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
        // Middle-right, between the two safe regions (0.3 < y < 0.6).
        assertTrue(
            engine.evaluate(TARGET, singleClickable("跳过广告", bounds = IntRect(880, 900, 1040, 970)), rules) is EvalOutcome.NoMatch
        )
        // Bottom-right strip below the lower safe region (y > 0.97).
        assertTrue(
            engine.evaluate(TARGET, singleClickable("跳过广告", bounds = IntRect(880, 2340, 1040, 2395)), rules) is EvalOutcome.NoMatch
        )
        // Too small (20x15 px at density 1 < 24x20 dp).
        assertTrue(
            engine.evaluate(TARGET, singleClickable("跳过广告", bounds = IntRect(880, 120, 900, 135)), rules) is EvalOutcome.NoMatch
        )
    }

    @Test
    fun multipleSafeRegionsAllowTopRightAndBottomRightOnly() {
        // Top-right region (x >= 0.5, y <= 0.3).
        val topRight = engine.evaluate(TARGET, singleClickable("跳过广告", bounds = IntRect(880, 120, 1040, 190)), rules)
        assertTrue(topRight is EvalOutcome.ClickCandidateFound)
        // Bottom-right region (x >= 0.5, 0.60 <= y <= 0.97): center (960, 1935) -> (0.889, 0.806).
        val bottomRight = engine.evaluate(TARGET, singleClickable("跳过广告", bounds = IntRect(880, 1900, 1040, 1970)), rules)
        assertTrue("bottom-right candidate should be accepted, got $bottomRight", bottomRight is EvalOutcome.ClickCandidateFound)
        assertEquals(85, (bottomRight as EvalOutcome.ClickCandidateFound).candidate.score)

        // Left-top, left-bottom and center are rejected and reported with their 3x3 grid cell.
        val rejected = listOf(
            IntRect(100, 120, 260, 190) to "左上",
            IntRect(100, 1900, 260, 1970) to "左下",
            IntRect(470, 1100, 610, 1170) to "中部"
        )
        for ((bounds, grid) in rejected) {
            val outcome = engine.evaluate(TARGET, singleClickable("跳过广告", bounds = bounds), rules)
            assertTrue("bounds $bounds should be rejected, got $outcome", outcome is EvalOutcome.NoMatch)
            val near = (outcome as EvalOutcome.NoMatch).nearMiss
            assertEquals("grid for $bounds", grid, near?.region)
            assertEquals(NearMissGate.OUTSIDE_REGION, near?.gate)
            assertEquals(CandidateType.STRONG_TEXT, near?.candidateType)
        }

        // Parent outlet also accepts a parent centered in the bottom-right region.
        val root = TestFixtures.root(childIndices = listOf(1), clickable = false)
        val parent = TestFixtures.node(
            1, 0, childIndices = listOf(2), text = "", clickable = true,
            bounds = IntRect(860, 1880, 1060, 1990), className = "android.widget.Button"
        )
        val child = TestFixtures.node(2, 1, text = "跳过 3s", clickable = false, bounds = IntRect(880, 1900, 1040, 1970))
        val parentOutcome = engine.evaluate(TARGET, TestFixtures.snapshot(root, parent, child), rules)
        assertTrue(parentOutcome is EvalOutcome.ClickCandidateFound)
        assertEquals(ClickOutlet.Parent(1), (parentOutcome as EvalOutcome.ClickCandidateFound).candidate.outlet)
    }

    @Test
    fun gestureFallbackIsBlockedNearScreenEdgesAndBottomStrip() {
        // Center y = 2305 / 2400 = 0.9604 > 0.95 (inside the bottom-right safe region, <= 0.97).
        val bottomStrip = IntRect(880, 2290, 1040, 2320)
        val noNodeClick = engine.evaluate(TARGET, singleClickable("跳过 3s", clickable = false, bounds = bottomStrip), rules)
        assertTrue("gesture must not be dispatched in the bottom strip, got $noNodeClick", noNodeClick is EvalOutcome.NoMatch)
        val nodeClick = engine.evaluate(TARGET, singleClickable("跳过 3s", clickable = true, bounds = bottomStrip), rules)
        assertTrue("node click outlet stays available, got $nodeClick", nodeClick is EvalOutcome.ClickCandidateFound)
        assertEquals(ClickOutlet.Self(1), (nodeClick as EvalOutcome.ClickCandidateFound).candidate.outlet)

        // Center x = 1064 / 1080 = 0.9852, within 2% of the right edge.
        val rightEdge = IntRect(1050, 1500, 1078, 1550)
        assertTrue(
            engine.evaluate(TARGET, singleClickable("跳过 3s", clickable = false, bounds = rightEdge), rules) is EvalOutcome.NoMatch
        )
        val edgeNodeClick = engine.evaluate(TARGET, singleClickable("跳过 3s", clickable = true, bounds = rightEdge), rules)
        assertTrue(edgeNodeClick is EvalOutcome.ClickCandidateFound)
        assertEquals(ClickOutlet.Self(1), (edgeNodeClick as EvalOutcome.ClickCandidateFound).candidate.outlet)

        // Left edge within 2% is blocked for gestures too.
        val leftEdge = IntRect(2, 1500, 30, 1550)
        // x = 16 / 1080 = 0.0148 < 0.02; it is outside the safe regions anyway, so use a custom rule
        // with a left region to prove the gesture edge rule itself.
        val leftRegionRules = rules.copy(safeRegions = listOf(SafeRegion(0.0, 0.6, 0.3, 0.97)))
        assertTrue(
            engine.evaluate(TARGET, singleClickable("跳过 3s", clickable = false, bounds = leftEdge), leftRegionRules) is EvalOutcome.NoMatch
        )
        assertTrue(
            engine.evaluate(TARGET, singleClickable("跳过 3s", clickable = true, bounds = leftEdge), leftRegionRules) is EvalOutcome.ClickCandidateFound
        )

        // Inside the margin (center x = 1000 / 1080 = 0.9259) the gesture fallback still works.
        val insideEdge = IntRect(980, 1500, 1020, 1550)
        val insideGesture = engine.evaluate(TARGET, singleClickable("跳过 3s", clickable = false, bounds = insideEdge), rules)
        assertTrue(insideGesture is EvalOutcome.ClickCandidateFound)
        assertEquals(ClickOutlet.Gesture(1), (insideGesture as EvalOutcome.ClickCandidateFound).candidate.outlet)
    }

    @Test
    fun rejectedSkipLikeNodesReportPrivacySafeNearMissGates() {
        // OUTSIDE_REGION (strong text)
        val outside = engine.evaluate(TARGET, singleClickable("跳过广告", bounds = IntRect(100, 120, 260, 190)), rules)
        assertEquals(
            NearMiss(NearMissGate.OUTSIDE_REGION, CandidateType.STRONG_TEXT, "左上"),
            (outside as EvalOutcome.NoMatch).nearMiss
        )

        // TOO_LARGE: 550px wide (> 50% of 1080) centered inside the top-right region (0.745, 0.104).
        val tooLarge = engine.evaluate(TARGET, singleClickable("跳过广告", bounds = IntRect(530, 0, 1080, 500)), rules)
        assertEquals(
            NearMiss(NearMissGate.TOO_LARGE, CandidateType.STRONG_TEXT, "右上"),
            (tooLarge as EvalOutcome.NoMatch).nearMiss
        )

        // TOO_SMALL: 20x15 px inside the top-right region.
        val tooSmall = engine.evaluate(TARGET, singleClickable("跳过广告", bounds = IntRect(880, 120, 900, 135)), rules)
        assertEquals(
            NearMiss(NearMissGate.TOO_SMALL, CandidateType.STRONG_TEXT, "右上"),
            (tooSmall as EvalOutcome.NoMatch).nearMiss
        )

        // DANGEROUS_CONTEXT: own text is a dangerous word; the viewId signal determines the type.
        val dangerous = engine.evaluate(
            TARGET,
            singleClickable("立即下载", viewId = "com.example.target:id/splash_skip_btn"),
            rules
        )
        assertEquals(
            NearMiss(NearMissGate.DANGEROUS_CONTEXT, CandidateType.VIEW_ID, "右上"),
            (dangerous as EvalOutcome.NoMatch).nearMiss
        )
        // DANGEROUS_CONTEXT in the limited child context.
        val root = TestFixtures.root(childIndices = listOf(1))
        val candidate = TestFixtures.node(1, 0, childIndices = listOf(2), text = "跳过广告", clickable = true)
        val child = TestFixtures.node(2, 1, text = "同意", bounds = IntRect(890, 130, 950, 170))
        val dangerousChild = engine.evaluate(TARGET, TestFixtures.snapshot(root, candidate, child), rules)
        assertEquals(
            NearMiss(NearMissGate.DANGEROUS_CONTEXT, CandidateType.STRONG_TEXT, "右上"),
            (dangerousChild as EvalOutcome.NoMatch).nearMiss
        )

        // WEAK_TEXT_SEEN candidate: bare "跳过" is visible/clickable and passes region/size/danger
        // gates, but weak recognition is disabled for this app.
        val weak = engine.evaluate(TARGET, singleClickable("跳过"), rules)
        assertEquals(
            NearMiss(NearMissGate.WEAK_TEXT_DISABLED, CandidateType.WEAK_TEXT, "右上"),
            (weak as EvalOutcome.NoMatch).nearMiss
        )
        // A weak label failing the region gate reports the region gate instead.
        val weakOutside = engine.evaluate(TARGET, singleClickable("关闭", bounds = IntRect(100, 1900, 260, 1970)), rules)
        assertEquals(
            NearMiss(NearMissGate.OUTSIDE_REGION, CandidateType.WEAK_TEXT, "左下"),
            (weakOutside as EvalOutcome.NoMatch).nearMiss
        )
        // A weak label without a clickable self/ancestor is not reported as WEAK_TEXT_SEEN.
        val weakNoClick = engine.evaluate(TARGET, singleClickable("跳过", clickable = false), rules)
        assertTrue(weakNoClick is EvalOutcome.NoMatch)
        assertEquals(null, (weakNoClick as EvalOutcome.NoMatch).nearMiss)

        // Invisible / disabled / wrong-package gates are reported (without a persisted reason code).
        assertEquals(
            NearMissGate.INVISIBLE_OR_DISABLED,
            (engine.evaluate(TARGET, singleClickable("跳过广告", visible = false), rules) as EvalOutcome.NoMatch).nearMiss?.gate
        )
        assertEquals(
            NearMissGate.INVISIBLE_OR_DISABLED,
            (engine.evaluate(TARGET, singleClickable("跳过广告", enabled = false), rules) as EvalOutcome.NoMatch).nearMiss?.gate
        )
        assertEquals(
            NearMissGate.WRONG_PACKAGE,
            (engine.evaluate(TARGET, singleClickable("跳过广告", pkg = TestFixtures.OTHER), rules) as EvalOutcome.NoMatch).nearMiss?.gate
        )

        // Nine-grid naming.
        val gridNames = mapOf(
            (0.1 to 0.1) to "左上", (0.5 to 0.1) to "中上", (0.9 to 0.1) to "右上",
            (0.1 to 0.5) to "左中", (0.5 to 0.5) to "中部", (0.9 to 0.5) to "右中",
            (0.1 to 0.9) to "左下", (0.5 to 0.9) to "中下", (0.9 to 0.9) to "右下"
        )
        for ((point, name) in gridNames) {
            assertEquals("grid for $point", name, regionGridName(point.first, point.second))
        }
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

    // ---------------------------------------------------------------- C per-app weak text switch

    @Test
    fun userWeakTextSwitchOnlyWidensLabelAdmissionAndKeepsGates() {
        val weakRules = rules.withUserWeakText(true)
        assertTrue(weakRules.allowWeakText)
        assertEquals(WEAK_TEXT_MIN_SCORE, weakRules.minScore)
        for (label in listOf("跳过", "关闭", "×")) {
            val outcome = engine.evaluate(TARGET, singleClickable(label), weakRules)
            assertTrue("[$label] should match with weak enabled, got $outcome", outcome is EvalOutcome.ClickCandidateFound)
            val cand = (outcome as EvalOutcome.ClickCandidateFound).candidate
            assertEquals(CandidateType.WEAK_TEXT, cand.candidateType)
            assertTrue(cand.isWeak)
            assertEquals(50, cand.score) // 35 weak text + 15 clickable self
        }
        // Clickable parent outlet is reachable at the 40 threshold.
        val root = TestFixtures.root(childIndices = listOf(1), clickable = false)
        val parent = TestFixtures.node(
            1, 0, childIndices = listOf(2), clickable = true,
            bounds = IntRect(860, 100, 1060, 210), className = "android.widget.Button"
        )
        val child = TestFixtures.node(2, 1, text = "跳过", clickable = false)
        val parentOutcome = engine.evaluate(TARGET, TestFixtures.snapshot(root, parent, child), weakRules)
        assertTrue(parentOutcome is EvalOutcome.ClickCandidateFound)
        val parentCandidate = (parentOutcome as EvalOutcome.ClickCandidateFound).candidate
        assertEquals(ClickOutlet.Parent(1), parentCandidate.outlet)
        assertEquals(40, parentCandidate.score) // 35 weak text + 5 clickable parent
        assertTrue(parentCandidate.isWeak)

        // Gesture-only weak labels (35) stay below the threshold.
        assertTrue(engine.evaluate(TARGET, singleClickable("跳过", clickable = false), weakRules) is EvalOutcome.NoMatch)
        // Hard gates still apply: region, size, visibility, dangerous context.
        assertTrue(engine.evaluate(TARGET, singleClickable("跳过", bounds = IntRect(100, 120, 260, 190)), weakRules) is EvalOutcome.NoMatch)
        assertTrue(engine.evaluate(TARGET, singleClickable("跳过", bounds = IntRect(530, 0, 1080, 500)), weakRules) is EvalOutcome.NoMatch)
        assertTrue(engine.evaluate(TARGET, singleClickable("跳过", visible = false), weakRules) is EvalOutcome.NoMatch)
        assertTrue(engine.evaluate(TARGET, singleClickable("跳过", desc = "立即下载"), weakRules) is EvalOutcome.NoMatch)

        // Weak candidates still require one preview match before auto clicking.
        assertEquals(
            ActionGate.WEAK_NEEDS_PREVIEW,
            ActionGatePolicy.decide(selected = true, autoClick = true, everMatchedInPreview = false, candidateIsWeak = true)
        )
        assertEquals(
            ActionGate.AUTO_CLICK,
            ActionGatePolicy.decide(selected = true, autoClick = true, everMatchedInPreview = true, candidateIsWeak = true)
        )

        // Disabled switch leaves rules untouched and bare weak labels unmatched.
        val offRules = rules.withUserWeakText(false)
        assertFalse(offRules.allowWeakText)
        assertEquals(rules.minScore, offRules.minScore)
        assertTrue(engine.evaluate(TARGET, singleClickable("跳过"), offRules) is EvalOutcome.NoMatch)
        // Rule-pack weak overrides (fixture) stay as configured: unchanged and still matching.
        val fixtureWeak = fixtureRules.withUserWeakText(false)
        assertTrue(fixtureWeak.allowWeakText)
        assertEquals(40, fixtureWeak.minScore)
        assertTrue(engine.evaluate(TARGET, singleClickable("跳过"), fixtureWeak) is EvalOutcome.ClickCandidateFound)
        // Enabling the user switch on an override that already allows weak text is a no-op.
        val fixtureWeakOn = fixtureRules.withUserWeakText(true)
        assertEquals(fixtureRules.allowWeakText, fixtureWeakOn.allowWeakText)
        assertEquals(fixtureRules.minScore, fixtureWeakOn.minScore)
    }

    // ---------------------------------------------------------------- 4.B per-app custom texts

    @Test
    fun customTextsAreWeakLiteralRulesMatchingTextAndDescription() {
        val custom = rules.withCustomTexts(listOf("免广告", "VIP 免广告"))
        assertEquals(2, custom.customWeakText.size)
        assertEquals(listOf("custom-text-1", "custom-text-2"), custom.customWeakText.map { it.ruleId })
        assertFalse("custom texts must not enable the pack's global weak labels", custom.allowWeakText)
        assertEquals(CUSTOM_TEXT_MIN_SCORE, custom.minScore)

        val textOutcome = engine.evaluate(TARGET, singleClickable("免广告"), custom)
        assertTrue(textOutcome is EvalOutcome.ClickCandidateFound)
        val textCandidate = (textOutcome as EvalOutcome.ClickCandidateFound).candidate
        assertEquals(CandidateType.WEAK_TEXT, textCandidate.candidateType)
        assertTrue(textCandidate.isWeak)
        assertEquals(50, textCandidate.score) // 35 weak text + 15 clickable self
        assertEquals("custom-text-1", textCandidate.ruleId)
        assertFalse("ruleId must never contain the user's raw text", textCandidate.ruleId.contains("免广告"))

        val second = engine.evaluate(TARGET, singleClickable("VIP 免广告"), custom)
        assertTrue(second is EvalOutcome.ClickCandidateFound)
        val secondCandidate = (second as EvalOutcome.ClickCandidateFound).candidate
        assertEquals("custom-text-2", secondCandidate.ruleId)
        assertTrue(secondCandidate.isWeak)
        assertFalse(secondCandidate.ruleId.contains("VIP"))

        // Normalization: full-width characters (NFKC), letter case and whitespace runs collapse.
        for (variant in listOf("VIP 免广告", "ｖｉｐ　免广告", "  vip   免广告  ", "Vip 免\u200B广告")) {
            val outcome = engine.evaluate(TARGET, singleClickable(variant), custom)
            assertTrue("normalized variant [$variant] should match, got $outcome", outcome is EvalOutcome.ClickCandidateFound)
            val candidate = (outcome as EvalOutcome.ClickCandidateFound).candidate
            assertEquals("variant [$variant]", CandidateType.WEAK_TEXT, candidate.candidateType)
            assertEquals("variant [$variant]", "custom-text-2", candidate.ruleId)
            assertTrue(candidate.isWeak)
        }

        // contentDescription is matched too, as a weak description signal (30 + 15 = 45).
        val descOutcome = engine.evaluate(TARGET, singleClickable("", desc = "ＶＩＰ　免广告"), custom)
        assertTrue(descOutcome is EvalOutcome.ClickCandidateFound)
        val descCandidate = (descOutcome as EvalOutcome.ClickCandidateFound).candidate
        assertEquals(CandidateType.WEAK_DESCRIPTION, descCandidate.candidateType)
        assertTrue(descCandidate.isWeak)
        assertEquals(45, descCandidate.score)
        assertEquals("custom-text-2", descCandidate.ruleId)

        // The literal is quoted (RE2/J Pattern.quote): regex metacharacters are matched literally.
        val literal = rules.withCustomTexts(listOf("免广告(限时)"))
        assertTrue(engine.evaluate(TARGET, singleClickable("免广告（限时）"), literal) is EvalOutcome.ClickCandidateFound)
        assertTrue(engine.evaluate(TARGET, singleClickable("免广告限时"), literal) is EvalOutcome.NoMatch)
        val star = rules.withCustomTexts(listOf("免*广告"))
        assertTrue(engine.evaluate(TARGET, singleClickable("免*广告"), star) is EvalOutcome.ClickCandidateFound)
        assertTrue(engine.evaluate(TARGET, singleClickable("免广告"), star) is EvalOutcome.NoMatch)
        // Whole-string matching only: extra trailing text does not match.
        assertTrue(engine.evaluate(TARGET, singleClickable("免广告领取"), custom) is EvalOutcome.NoMatch)
    }

    @Test
    fun customTextMatchesClickableParentOutletAtWeakThreshold() {
        val custom = rules.withCustomTexts(listOf("免广告"))
        val root = TestFixtures.root(childIndices = listOf(1), clickable = false)
        val parent = TestFixtures.node(
            1, 0, childIndices = listOf(2), text = "", clickable = true,
            bounds = IntRect(860, 100, 1060, 210), className = "android.widget.Button"
        )
        val child = TestFixtures.node(2, 1, text = "免广告", clickable = false)
        val outcome = engine.evaluate(TARGET, TestFixtures.snapshot(root, parent, child), custom)
        assertTrue("custom weak text on a button child should use the parent outlet, got $outcome", outcome is EvalOutcome.ClickCandidateFound)
        val candidate = (outcome as EvalOutcome.ClickCandidateFound).candidate
        assertEquals(ClickOutlet.Parent(1), candidate.outlet)
        assertEquals(CandidateType.WEAK_TEXT, candidate.candidateType)
        assertTrue(candidate.isWeak)
        assertEquals(40, candidate.score) // 35 weak text + 5 clickable parent
        assertEquals("custom-text-1", candidate.ruleId)

        // Gesture-only custom weak candidates score 35 < 40 and stay conservative.
        assertTrue(engine.evaluate(TARGET, singleClickable("免广告", clickable = false), custom) is EvalOutcome.NoMatch)
    }

    @Test
    fun customTextsDoNotBypassSafetyGatesAndRemainWeakGated() {
        val custom = rules.withCustomTexts(listOf("免广告"))

        // Dangerous word in the candidate's own description vetoes the custom match.
        assertTrue(engine.evaluate(TARGET, singleClickable("免广告", desc = "立即下载"), custom) is EvalOutcome.NoMatch)
        // Dangerous word in the candidate's limited context (child) vetoes it too.
        val root = TestFixtures.root(childIndices = listOf(1))
        val candidate = TestFixtures.node(1, 0, childIndices = listOf(2), text = "免广告", clickable = true)
        val child = TestFixtures.node(2, 1, text = "领取", bounds = IntRect(890, 130, 950, 170))
        assertTrue(engine.evaluate(TARGET, TestFixtures.snapshot(root, candidate, child), custom) is EvalOutcome.NoMatch)
        // A custom text that is itself a dangerous word can never be clicked.
        val dangerousCustom = rules.withCustomTexts(listOf("下载"))
        assertTrue(engine.evaluate(TARGET, singleClickable("下载"), dangerousCustom) is EvalOutcome.NoMatch)
        // Safe region, size and fullscreen gates still apply.
        assertTrue(engine.evaluate(TARGET, singleClickable("免广告", bounds = IntRect(100, 120, 260, 190)), custom) is EvalOutcome.NoMatch)
        assertTrue(engine.evaluate(TARGET, singleClickable("免广告", bounds = TestFixtures.FULL_SCREEN), custom) is EvalOutcome.NoMatch)
        assertTrue(engine.evaluate(TARGET, singleClickable("免广告", visible = false), custom) is EvalOutcome.NoMatch)

        // Weak-rule preview gating: a custom hit is weak, so ActionGate requires one preview first.
        val hit = engine.evaluate(TARGET, singleClickable("免广告"), custom)
        assertTrue(hit is EvalOutcome.ClickCandidateFound)
        val candidateHit = (hit as EvalOutcome.ClickCandidateFound).candidate
        assertTrue(candidateHit.isWeak)
        assertEquals(
            ActionGate.WEAK_NEEDS_PREVIEW,
            ActionGatePolicy.decide(selected = true, autoClick = true, everMatchedInPreview = false, candidateIsWeak = candidateHit.isWeak)
        )
        assertEquals(
            ActionGate.PREVIEW_ONLY,
            ActionGatePolicy.decide(selected = true, autoClick = false, everMatchedInPreview = true, candidateIsWeak = candidateHit.isWeak)
        )
        assertEquals(
            ActionGate.AUTO_CLICK,
            ActionGatePolicy.decide(selected = true, autoClick = true, everMatchedInPreview = true, candidateIsWeak = candidateHit.isWeak)
        )

        // Adding custom texts never enables the pack's bare weak labels ("跳过", "关闭", "×").
        for (label in listOf("跳过", "关闭", "×")) {
            assertTrue("bare [$label] must stay unmatched", engine.evaluate(TARGET, singleClickable(label), custom) is EvalOutcome.NoMatch)
        }
        // An empty custom list is a no-op: minScore / allowWeakText / patterns are unchanged.
        val unchanged = rules.withCustomTexts(emptyList())
        assertEquals(rules.minScore, unchanged.minScore)
        assertEquals(rules.allowWeakText, unchanged.allowWeakText)
        assertTrue(unchanged.customWeakText.isEmpty())
    }

    @Test
    fun customTextsDoNotMatchOtherAppsUsingBaseRules() {
        val customForTarget = rules.withCustomTexts(listOf("免广告"))
        val otherSnapshot = singleClickable("免广告", pkg = TestFixtures.OTHER, rootPkg = TestFixtures.OTHER)
        // Base rules (what every other package receives) never match the custom text.
        assertTrue(engine.evaluate(TARGET, singleClickable("免广告"), rules) is EvalOutcome.NoMatch)
        assertTrue(engine.evaluate(TestFixtures.OTHER, otherSnapshot, rules) is EvalOutcome.NoMatch)
        assertTrue(engine.evaluate(TestFixtures.OTHER, otherSnapshot, rules.withCustomTexts(emptyList())) is EvalOutcome.NoMatch)
        // Only the configured app's effective rules recognize it.
        assertTrue(engine.evaluate(TARGET, singleClickable("免广告"), customForTarget) is EvalOutcome.ClickCandidateFound)
        // And the configured app's rules do not make the same text match a different package's node.
        assertTrue(engine.evaluate(TARGET, singleClickable("免广告", pkg = TestFixtures.OTHER, rootPkg = TARGET), customForTarget) is EvalOutcome.NoMatch)
    }
}
