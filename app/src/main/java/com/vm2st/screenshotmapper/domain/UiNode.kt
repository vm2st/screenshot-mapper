package com.vm2st.screenshotmapper.domain

data class UiNode(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val text: String?,
    val className: String?,
    val depth: Int,
)

val UiNode.width: Int get() = (right - left).coerceAtLeast(0)
val UiNode.height: Int get() = (bottom - top).coerceAtLeast(0)

fun UiNode.isProbablyRound(): Boolean {
    val maxSide = maxOf(width, height).coerceAtLeast(1)
    val almostSquare = kotlin.math.abs(width - height) <= maxSide * 0.10f
    val name = className.orEmpty()
    return almostSquare && (name.contains("Image", true) || name.contains("Circle", true))
}
