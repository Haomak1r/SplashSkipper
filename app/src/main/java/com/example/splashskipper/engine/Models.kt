package com.example.splashskipper.engine

/**
 * Pure Kotlin UI snapshot models used by NodeExtractor, RuleEngine and unit tests.
 * Nothing in this package depends on the Android framework.
 * Snapshots are kept in memory for the duration of a single scan and are never persisted.
 */

data class IntRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val area: Long get() = width.toLong() * height.toLong()
    val centerX: Int get() = left + width / 2
    val centerY: Int get() = top + height / 2

    fun contains(x: Int, y: Int): Boolean = x in left until right && y in top until bottom

    fun contains(other: IntRect): Boolean =
        other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

    fun intersects(other: IntRect): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom

    fun intersectionArea(other: IntRect): Long {
        val l = maxOf(left, other.left)
        val t = maxOf(top, other.top)
        val r = minOf(right, other.right)
        val b = minOf(bottom, other.bottom)
        if (r <= l || b <= t) return 0L
        return (r - l).toLong() * (b - t).toLong()
    }

    companion object {
        val EMPTY = IntRect(0, 0, 0, 0)
    }
}

data class ScreenInfo(
    val widthPx: Int,
    val heightPx: Int,
    val density: Float
)

enum class NodeClass {
    BUTTON,
    TEXT,
    IMAGE,
    EDIT_TEXT,
    CONTAINER,
    CHECKBOX,
    OTHER;

    companion object {
        fun fromClassName(className: String?): NodeClass {
            val name = className?.lowercase().orEmpty()
            return when {
                name.endsWith("edittext") || name.endsWith("autocompletetextview") -> EDIT_TEXT
                name.endsWith("button") -> BUTTON
                name.endsWith("checkbox") || name.endsWith("switch") || name.endsWith("togglebutton") -> CHECKBOX
                name.endsWith("imageview") || name.endsWith("imagebutton") -> IMAGE
                name.endsWith("textview") || name.endsWith("checkedtextview") -> TEXT
                name.contains("layout") || name.contains("viewgroup") || name.endsWith("view") ||
                    name.contains("recyclerview") || name.contains("scrollview") ||
                    name.contains("listview") || name.contains("cardview") -> CONTAINER
                else -> OTHER
            }
        }
    }
}

/**
 * In-memory representation of one accessibility node.
 *
 * [text] and [description] are normalized and truncated copies. They live only as long as the
 * scan snapshot exists and are never written to disk, logs or records.
 */
data class UiNode(
    val index: Int,
    val parentIndex: Int?,
    val childIndices: List<Int>,
    val depth: Int,
    val packageName: String,
    val className: String,
    val nodeClass: NodeClass,
    val text: String,
    val description: String,
    val viewId: String,
    val visibleToUser: Boolean,
    val enabled: Boolean,
    val clickable: Boolean,
    val editable: Boolean,
    val password: Boolean,
    val bounds: IntRect,
    val isRoot: Boolean = parentIndex == null
)

data class UiSnapshot(
    val rootPackage: String?,
    val screen: ScreenInfo,
    val nodes: List<UiNode>
)
