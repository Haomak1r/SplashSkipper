package com.example.splashskipper.engine

import com.example.splashskipper.rules.RulePackValidator
import java.io.File

object TestFixtures {
    const val TARGET = "com.example.target"
    const val OTHER = "com.example.other"
    const val FIXTURE = "com.example.fixture"

    val SCREEN = ScreenInfo(widthPx = 1080, heightPx = 2400, density = 1f)
    val SAFE_BOUNDS = IntRect(880, 120, 1040, 190) // center (960,155) -> normalized (0.889, 0.065)
    val FULL_SCREEN = IntRect(0, 0, 1080, 2400)

    fun assetJson(): String {
        val candidates = listOf(File("src/main/assets/rules.json"), File("app/src/main/assets/rules.json"))
        return candidates.firstOrNull { it.isFile }?.readText(Charsets.UTF_8)
            ?: error("rules.json not found from working dir ${File(".").absolutePath}")
    }

    fun compiledFromAsset(): CompiledRules {
        val result = RulePackValidator.parseAndValidate(assetJson())
        check(result.isValid) { "asset rules.json invalid: ${result.errors}" }
        return CompiledRules.compile(result.pack!!)
    }

    fun globalRules(): EffectiveRules = compiledFromAsset().forPackage(TARGET)

    fun fixtureRules(): EffectiveRules = compiledFromAsset().forPackage(FIXTURE)

    fun node(
        index: Int,
        parentIndex: Int? = null,
        childIndices: List<Int> = emptyList(),
        text: String = "",
        desc: String = "",
        viewId: String = "",
        pkg: String = TARGET,
        visible: Boolean = true,
        enabled: Boolean = true,
        clickable: Boolean = false,
        editable: Boolean = false,
        password: Boolean = false,
        bounds: IntRect = SAFE_BOUNDS,
        className: String = if (clickable) "android.widget.Button" else "android.widget.TextView",
        depth: Int = if (parentIndex == null) 0 else 1
    ): UiNode = UiNode(
        index = index,
        parentIndex = parentIndex,
        childIndices = childIndices,
        depth = depth,
        packageName = pkg,
        className = className,
        nodeClass = NodeClass.fromClassName(className),
        text = TextNormalizer.normalize(text),
        description = TextNormalizer.normalize(desc),
        viewId = viewId.lowercase(),
        visibleToUser = visible,
        enabled = enabled,
        clickable = clickable,
        editable = editable,
        password = password,
        bounds = bounds,
        isRoot = parentIndex == null
    )

    fun root(
        childIndices: List<Int> = emptyList(),
        bounds: IntRect = FULL_SCREEN,
        clickable: Boolean = false,
        text: String = "",
        desc: String = "",
        pkg: String = TARGET
    ): UiNode = node(
        index = 0,
        parentIndex = null,
        childIndices = childIndices,
        text = text,
        desc = desc,
        pkg = pkg,
        clickable = clickable,
        bounds = bounds,
        className = "android.widget.FrameLayout"
    )

    fun snapshot(vararg nodes: UiNode, rootPkg: String? = TARGET, screen: ScreenInfo = SCREEN): UiSnapshot =
        UiSnapshot(rootPackage = rootPkg, screen = screen, nodes = nodes.toList())
}
