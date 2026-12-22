package com.example.splashskipper.service

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.example.splashskipper.engine.IntRect
import com.example.splashskipper.engine.NodeClass
import com.example.splashskipper.engine.ScreenInfo
import com.example.splashskipper.engine.TextNormalizer
import com.example.splashskipper.engine.UiNode
import com.example.splashskipper.engine.UiSnapshot

sealed interface ExtractionResult {
    /**
     * [nodeRefs] are transient Android node references aligned by index with snapshot.nodes.
     * They are cleared by the coordinator right after the click attempt or rejection.
     */
    data class Success(
        val snapshot: UiSnapshot,
        val nodeRefs: ArrayList<AccessibilityNodeInfo>
    ) : ExtractionResult

    data class Failure(val reason: String) : ExtractionResult
}

/**
 * Converts an AccessibilityNodeInfo tree into a pure Kotlin [UiSnapshot].
 *
 * Initial limits (calibratable):
 * - max nodes: 800
 * - max depth: 25
 * - time budget: 50 ms
 * Exceeding any limit or any framework exception fails safely (Failure result, no click, no crash).
 */
class NodeExtractor(
    private val maxNodes: Int = MAX_NODES,
    private val maxDepth: Int = MAX_DEPTH,
    private val timeBudgetMs: Long = TIME_BUDGET_MS,
    private val maxChildrenPerNode: Int = MAX_CHILDREN_PER_NODE,
    private val clock: () -> Long = { SystemClock.uptimeMillis() }
) {
    private data class QueueItem(
        val node: AccessibilityNodeInfo,
        val depth: Int,
        val parentIndex: Int?
    )

    fun extract(root: AccessibilityNodeInfo, screen: ScreenInfo): ExtractionResult {
        return try {
            extractInternal(root, screen)
        } catch (e: Exception) {
            ExtractionResult.Failure(REASON_EXCEPTION)
        }
    }

    private fun extractInternal(root: AccessibilityNodeInfo, screen: ScreenInfo): ExtractionResult {
        val start = clock()
        val deadline = start + timeBudgetMs
        val queue = ArrayDeque<QueueItem>()
        queue.add(QueueItem(root, 0, null))

        val builders = ArrayList<UiNode>(minOf(maxNodes, 256))
        val childLists = ArrayList<MutableList<Int>>(minOf(maxNodes, 256))
        val refs = ArrayList<AccessibilityNodeInfo>(minOf(maxNodes, 256))
        val rect = Rect()
        val rootPackage = root.packageName?.toString()

        while (queue.isNotEmpty()) {
            if (clock() > deadline) return ExtractionResult.Failure(REASON_TIME_BUDGET)
            if (builders.size >= maxNodes) return ExtractionResult.Failure(REASON_NODE_LIMIT)

            val item = queue.removeFirst()
            if (item.depth > maxDepth) return ExtractionResult.Failure(REASON_DEPTH_LIMIT)

            val node = item.node
            val index = builders.size
            val parentIndex = item.parentIndex
            val className = node.className?.toString().orEmpty().take(MAX_CLASS_NAME_CHARS)
            val nodeClass = NodeClass.fromClassName(className)
            val text = TextNormalizer.normalize(node.text?.toString())
            val description = TextNormalizer.normalize(node.contentDescription?.toString())
            val viewId = node.viewIdResourceName.orEmpty().lowercase().take(MAX_VIEW_ID_CHARS)
            node.getBoundsInScreen(rect)
            val bounds = IntRect(rect.left, rect.top, rect.right, rect.bottom)

            if (parentIndex != null) {
                val parentChildren = childLists.getOrNull(parentIndex)
                    ?: return ExtractionResult.Failure(REASON_TREE_INVALID)
                parentChildren.add(index)
            }

            builders.add(
                UiNode(
                    index = index,
                    parentIndex = parentIndex,
                    childIndices = emptyList(),
                    depth = item.depth,
                    packageName = node.packageName?.toString().orEmpty(),
                    className = className,
                    nodeClass = nodeClass,
                    text = text,
                    description = description,
                    viewId = viewId,
                    visibleToUser = node.isVisibleToUser,
                    enabled = node.isEnabled,
                    clickable = node.isClickable,
                    editable = node.isEditable || nodeClass == NodeClass.EDIT_TEXT,
                    password = node.isPassword,
                    bounds = bounds,
                    isRoot = parentIndex == null
                )
            )
            childLists.add(ArrayList())
            refs.add(node)

            if (item.depth < maxDepth) {
                val childCount = node.childCount
                if (childCount > 0) {
                    if (childCount > maxChildrenPerNode) return ExtractionResult.Failure(REASON_NODE_LIMIT)
                    if (builders.size + queue.size + childCount > maxNodes) {
                        return ExtractionResult.Failure(REASON_NODE_LIMIT)
                    }
                    for (i in 0 until childCount) {
                        if (clock() > deadline) return ExtractionResult.Failure(REASON_TIME_BUDGET)
                        val child = try {
                            node.getChild(i)
                        } catch (e: Exception) {
                            return ExtractionResult.Failure(REASON_EXCEPTION)
                        } ?: continue
                        queue.add(QueueItem(child, item.depth + 1, index))
                    }
                }
            }
        }

        val finalNodes = ArrayList<UiNode>(builders.size)
        for (i in builders.indices) {
            finalNodes.add(builders[i].copy(childIndices = childLists[i].toList()))
        }
        return ExtractionResult.Success(
            snapshot = UiSnapshot(rootPackage = rootPackage, screen = screen, nodes = finalNodes),
            nodeRefs = refs
        )
    }

    companion object {
        // Initial limits (calibratable).
        const val MAX_NODES = 800
        const val MAX_DEPTH = 25
        const val TIME_BUDGET_MS = 50L
        const val MAX_CHILDREN_PER_NODE = 64
        private const val MAX_CLASS_NAME_CHARS = 96
        private const val MAX_VIEW_ID_CHARS = 128

        const val REASON_TIME_BUDGET = "TIME_BUDGET_EXCEEDED"
        const val REASON_NODE_LIMIT = "NODE_LIMIT_EXCEEDED"
        const val REASON_DEPTH_LIMIT = "DEPTH_LIMIT_EXCEEDED"
        const val REASON_TREE_INVALID = "TREE_INVALID"
        const val REASON_EXCEPTION = "EXTRACTION_EXCEPTION"
    }
}
