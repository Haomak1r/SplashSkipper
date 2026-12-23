package com.example.splashskipper.service

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.example.splashskipper.engine.IntRect
import com.example.splashskipper.engine.NodeClass
import com.example.splashskipper.engine.SafeRegion
import com.example.splashskipper.engine.ScreenInfo
import com.example.splashskipper.engine.TextNormalizer
import com.example.splashskipper.engine.UiNode
import com.example.splashskipper.engine.UiSnapshot

sealed interface ExtractionResult {
    /**
     * [nodeRefs] are transient Android node references aligned by index with snapshot.nodes.
     * They are cleared by the coordinator right after the click attempt or rejection.
     *
     * [truncated] is true when a soft budget (nodes / depth / time / children per node) stopped
     * the traversal early. The snapshot is still valid and evaluated normally; truncation is
     * never treated as an extraction failure, never writes a record and never marks the app as
     * unsupported.
     */
    data class Success(
        val snapshot: UiSnapshot,
        val nodeRefs: ArrayList<AccessibilityNodeInfo>,
        val truncated: Boolean = false
    ) : ExtractionResult

    data class Failure(val reason: String) : ExtractionResult
}

/**
 * Converts an AccessibilityNodeInfo tree into a pure Kotlin [UiSnapshot].
 *
 * v0.4.2 (round 10): the traversal is pruned by the configured safe regions. The engine only
 * clicks small buttons whose center lies inside a safe region (default top-right / bottom-right),
 * so only nodes whose screen bounds intersect a safe region expanded outward by 8% of the screen
 * width/height — plus sensitive controls (password / EditText / editable) anywhere — are read.
 * Every other subtree is skipped without calling getChild on it. Ancestors of a kept node are
 * naturally kept because their bounds cover the focus area.
 *
 * Soft limits (calibratable):
 * - max nodes: 3000
 * - max depth: 40
 * - time budget: 300 ms
 * - max children per node: 200
 * Exceeding any budget stops the traversal and returns Success(truncated = true) as long as the
 * root was read; only framework exceptions or an invalid root return Failure. A rejected/partial
 * tree is never clicked unless the pure RuleEngine confirms a candidate inside the read nodes.
 */
class NodeExtractor(
    private val maxNodes: Int = MAX_NODES,
    private val maxDepth: Int = MAX_DEPTH,
    private val timeBudgetMs: Long = TIME_BUDGET_MS,
    private val maxChildrenPerNode: Int = MAX_CHILDREN_PER_NODE,
    private val clock: () -> Long = { SystemClock.uptimeMillis() }
) {
    private data class FocusArea(
        val left: Double,
        val top: Double,
        val right: Double,
        val bottom: Double
    ) {
        /** Same half-open intersection convention as IntRect.intersects. */
        fun intersects(bounds: IntRect): Boolean {
            if (bounds.width <= 0 || bounds.height <= 0) return false
            return bounds.left.toDouble() < right &&
                left < bounds.right.toDouble() &&
                bounds.top.toDouble() < bottom &&
                top < bounds.bottom.toDouble()
        }
    }

    private data class NodeBasics(
        val className: String,
        val nodeClass: NodeClass,
        val bounds: IntRect,
        val sensitive: Boolean
    )

    private data class QueueItem(
        val node: AccessibilityNodeInfo,
        val depth: Int,
        val parentIndex: Int?,
        val basics: NodeBasics
    )

    fun extract(
        root: AccessibilityNodeInfo,
        screen: ScreenInfo,
        safeRegions: List<SafeRegion>
    ): ExtractionResult {
        return try {
            extractInternal(root, screen, safeRegions)
        } catch (e: Exception) {
            ExtractionResult.Failure(REASON_EXCEPTION)
        }
    }

    private fun buildFocusAreas(screen: ScreenInfo, safeRegions: List<SafeRegion>): List<FocusArea> {
        if (screen.widthPx <= 0 || screen.heightPx <= 0 || safeRegions.isEmpty()) return emptyList()
        val width = screen.widthPx.toDouble()
        val height = screen.heightPx.toDouble()
        return safeRegions.map { region ->
            FocusArea(
                left = (region.left - SAFE_REGION_EXPAND_MARGIN) * width,
                top = (region.top - SAFE_REGION_EXPAND_MARGIN) * height,
                right = (region.right + SAFE_REGION_EXPAND_MARGIN) * width,
                bottom = (region.bottom + SAFE_REGION_EXPAND_MARGIN) * height
            )
        }
    }

    private fun readBasics(node: AccessibilityNodeInfo, rect: Rect): NodeBasics {
        val className = node.className?.toString().orEmpty().take(MAX_CLASS_NAME_CHARS)
        val nodeClass = NodeClass.fromClassName(className)
        node.getBoundsInScreen(rect)
        val bounds = IntRect(rect.left, rect.top, rect.right, rect.bottom)
        val sensitive = node.isPassword || node.isEditable || nodeClass == NodeClass.EDIT_TEXT
        return NodeBasics(className = className, nodeClass = nodeClass, bounds = bounds, sensitive = sensitive)
    }

    private fun extractInternal(
        root: AccessibilityNodeInfo,
        screen: ScreenInfo,
        safeRegions: List<SafeRegion>
    ): ExtractionResult {
        val start = clock()
        val deadline = start + timeBudgetMs
        val focusAreas = buildFocusAreas(screen, safeRegions)
        val rect = Rect()
        val rootPackage = root.packageName?.toString()
        val rootBasics = readBasics(root, rect)

        val queue = ArrayDeque<QueueItem>()
        queue.add(QueueItem(root, 0, null, rootBasics))

        val nodeBudget = maxNodes.coerceAtLeast(1)
        val builders = ArrayList<UiNode>(minOf(nodeBudget, 256))
        val childLists = ArrayList<MutableList<Int>>(minOf(nodeBudget, 256))
        val refs = ArrayList<AccessibilityNodeInfo>(minOf(nodeBudget, 256))
        var truncated = false
        var rootRead = false

        while (queue.isNotEmpty()) {
            if (rootRead) {
                if (clock() > deadline) {
                    truncated = true
                    break
                }
                if (builders.size >= nodeBudget) {
                    truncated = true
                    break
                }
            }

            val item = queue.removeFirst()
            if (item.depth > maxDepth) {
                truncated = true
                break
            }

            val node = item.node
            val index = builders.size
            val parentIndex = item.parentIndex
            if (parentIndex != null) {
                val parentChildren = childLists.getOrNull(parentIndex)
                    ?: return ExtractionResult.Failure(REASON_TREE_INVALID)
                parentChildren.add(index)
            }

            val className = item.basics.className
            val nodeClass = item.basics.nodeClass
            builders.add(
                UiNode(
                    index = index,
                    parentIndex = parentIndex,
                    childIndices = emptyList(),
                    depth = item.depth,
                    packageName = node.packageName?.toString().orEmpty(),
                    className = className,
                    nodeClass = nodeClass,
                    text = TextNormalizer.normalize(node.text?.toString()),
                    description = TextNormalizer.normalize(node.contentDescription?.toString()),
                    viewId = node.viewIdResourceName.orEmpty().lowercase().take(MAX_VIEW_ID_CHARS),
                    visibleToUser = node.isVisibleToUser,
                    enabled = node.isEnabled,
                    clickable = node.isClickable,
                    editable = node.isEditable || nodeClass == NodeClass.EDIT_TEXT,
                    password = node.isPassword,
                    bounds = item.basics.bounds,
                    isRoot = parentIndex == null
                )
            )
            childLists.add(ArrayList())
            refs.add(node)
            rootRead = true

            val childCount = node.childCount
            if (childCount <= 0) continue
            if (item.depth >= maxDepth) {
                truncated = true
                continue
            }
            val allowedChildren = maxChildrenPerNode.coerceAtLeast(0)
            val limit = if (childCount > allowedChildren) {
                truncated = true
                allowedChildren
            } else {
                childCount
            }

            var i = 0
            while (i < limit) {
                if (clock() > deadline) {
                    truncated = true
                    break
                }
                val child = node.getChild(i)
                i++
                if (child == null) continue
                val basics = readBasics(child, rect)
                val inFocus = focusAreas.any { it.intersects(basics.bounds) }
                if (!inFocus && !basics.sensitive) {
                    // Entire subtree skipped: getChild is never called on this child.
                    continue
                }
                if (builders.size + queue.size >= nodeBudget) {
                    // Keep processing the already-queued nodes up to the node budget, but do not
                    // discover any more children (soft truncation).
                    truncated = true
                    break
                }
                queue.add(QueueItem(child, item.depth + 1, index, basics))
            }
        }

        val finalNodes = ArrayList<UiNode>(builders.size)
        for (i in builders.indices) {
            finalNodes.add(builders[i].copy(childIndices = childLists[i].toList()))
        }
        return ExtractionResult.Success(
            snapshot = UiSnapshot(rootPackage = rootPackage, screen = screen, nodes = finalNodes),
            nodeRefs = refs,
            truncated = truncated
        )
    }

    companion object {
        // v0.4.2 soft limits (calibratable).
        const val MAX_NODES = 3000
        const val MAX_DEPTH = 40
        const val TIME_BUDGET_MS = 300L
        const val MAX_CHILDREN_PER_NODE = 200
        /** Safe regions are expanded outward by 8% of screen width/height for the read focus area. */
        const val SAFE_REGION_EXPAND_MARGIN = 0.08

        private const val MAX_CLASS_NAME_CHARS = 96
        private const val MAX_VIEW_ID_CHARS = 128

        /** Debug / raw-details short code for a truncated snapshot (never persisted as a record). */
        const val CODE_TRUNCATED = "EXTRACTION_TRUNCATED"

        // Legacy failure reasons (kept for old local records' Chinese label mapping; no longer
        // returned by v0.4.2 since the budgets above became soft limits).
        const val REASON_TIME_BUDGET = "TIME_BUDGET_EXCEEDED"
        const val REASON_NODE_LIMIT = "NODE_LIMIT_EXCEEDED"
        const val REASON_DEPTH_LIMIT = "DEPTH_LIMIT_EXCEEDED"
        const val REASON_TREE_INVALID = "TREE_INVALID"
        const val REASON_EXCEPTION = "EXTRACTION_EXCEPTION"
    }
}
