package com.lexilight.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * LexiLight 自主矢量图标库
 * 规范：24x24 viewport，2dp 圆头圆角描边，不使用 emoji，不依赖第三方图标包。
 * 颜色由 Icon(tint = ...) 统一着色，此处以白色为基底。
 * 注意：Compose 1.7 的 path(pathData, ...) 首参是路径名，节点来自 lambda，
 * 因此这里显式用 addPathNodes 解析 SVG path 字符串后调用 addPath。
 */
private fun icon(name: String, vararg paths: String, filled: Boolean = false): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach { d ->
            addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                name = name,
                fill = if (filled) SolidColor(Color.White) else null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
    }.build()

object LexiIcons {
    val Home = icon("Home", "M3 10.5L12 3L21 10.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z")
    val LibraryBook = icon("LibraryBook", "M4 4h5v16H4z", "M11 4h5v16h-5z", "M18 6l3-1v14l-3 1")
    val BookOpen = icon("BookOpen", "M12 6c-3-2-6-2-9-1v13c3-1 6-1 9 1 3-2 6-2 9-1V5c-3-1-6-1-9 1z", "M12 6v13")
    val Reader = icon("Reader", "M4 5.5A2.5 2.5 0 0 1 6.5 3H19v17H6.5A2.5 2.5 0 0 0 4 22z", "M8 7h7", "M8 11h7", "M8 15h4")
    val User = icon("User", "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8z", "M4 21c0-4 3.6-6 8-6s8 2 8 6")
    val CloudSync = icon("CloudSync", "M6.5 18a3.5 3.5 0 0 1-.4-6.98A5.5 5.5 0 0 1 16.8 9.6 3.5 3.5 0 0 1 17.5 18", "M14 15h3.5v3.5")
    val CloudOff = icon("CloudOff", "M3 3l18 18", "M6.5 18a3.5 3.5 0 0 1-.3-6.99", "M10 6.3A5.5 5.5 0 0 1 18.6 10a3.5 3.5 0 0 1 1 6.8")
    val CheckCircle = icon("CheckCircle", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", "M8 12.5l2.5 2.5L16 9.5")
    val AlertCircle = icon("AlertCircle", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", "M12 8v5", "M12 16.5h.01")
    val Speaker = icon("Speaker", "M4 9v6h4l5 4V5L8 9z", "M17 9a4 4 0 0 1 0 6", "M19.5 6.5a7.5 7.5 0 0 1 0 11")
    val Star = icon("Star", "M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1L3.2 9.5l6.1-.9z")
    val StarFilled = icon("StarFilled", "M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1L3.2 9.5l6.1-.9z", filled = true)
    val Bookmark = icon("Bookmark", "M6 3h12v18l-6-4.5L6 21z")
    val BookmarkFilled = icon("BookmarkFilled", "M6 3h12v18l-6-4.5L6 21z", filled = true)
    val Search = icon("Search", "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14z", "M16.2 16.2L21 21")
    val Plus = icon("Plus", "M12 5v14", "M5 12h14")
    val Close = icon("Close", "M6 6l12 12", "M18 6L6 18")
    val ArrowBack = icon("ArrowBack", "M19 12H5", "M11 6l-6 6 6 6")
    val ArrowForward = icon("ArrowForward", "M5 12h14", "M13 6l6 6-6 6")
    val FlipCard = icon("FlipCard", "M4 8a8 8 0 0 1 13.7-5.6L20 5", "M20 4v4h-4", "M20 16a8 8 0 0 1-13.7 5.6L4 19", "M4 20v-4h4")
    val Refresh = icon("Refresh", "M20 12a8 8 0 1 1-2.3-5.7L20 8.5", "M20 4v4.5h-4.5")
    val Settings = icon("Settings",
        "M12 8.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7z",
        "M19.4 15a1.6 1.6 0 0 0 .3 1.8l.1.1a2 2 0 0 1-2.8 2.8l-.1-.1a1.6 1.6 0 0 0-1.8-.3 1.6 1.6 0 0 0-1 1.5V21a2 2 0 0 1-4 0v-.1a1.6 1.6 0 0 0-1-1.5 1.6 1.6 0 0 0-1.8.3l-.1.1a2 2 0 0 1-2.8-2.8l.1-.1a1.6 1.6 0 0 0 .3-1.8 1.6 1.6 0 0 0-1.5-1H3a2 2 0 0 1 0-4h.1a1.6 1.6 0 0 0 1.5-1 1.6 1.6 0 0 0-.3-1.8l-.1-.1a2 2 0 0 1 2.8-2.8l.1.1a1.6 1.6 0 0 0 1.8.3H9a1.6 1.6 0 0 0 1-1.5V3a2 2 0 0 1 4 0v.1a1.6 1.6 0 0 0 1 1.5 1.6 1.6 0 0 0 1.8-.3l.1-.1a2 2 0 0 1 2.8 2.8l-.1.1a1.6 1.6 0 0 0-.3 1.8V9a1.6 1.6 0 0 0 1.5 1H21a2 2 0 0 1 0 4h-.1a1.6 1.6 0 0 0-1.5 1z")
    val Moon = icon("Moon", "M20 14.5A8.5 8.5 0 0 1 9.5 4 8.5 8.5 0 1 0 20 14.5z")
    val Sun = icon("Sun", "M12 7a5 5 0 1 0 0 10 5 5 0 0 0 0-10z", "M12 2v2", "M12 20v2", "M4.9 4.9l1.4 1.4", "M17.7 17.7l1.4 1.4", "M2 12h2", "M20 12h2", "M4.9 19.1l1.4-1.4", "M17.7 6.3l1.4-1.4")
    val Bell = icon("Bell", "M18 8a6 6 0 1 0-12 0c0 6-2 7-2 7h16s-2-1-2-7z", "M10 20a2 2 0 0 0 4 0")
    val Download = icon("Download", "M12 3v12", "M7 10l5 5 5-5", "M4 20h16")
    val Upload = icon("Upload", "M12 16V4", "M7 9l5-5 5 5", "M4 20h16")
    val Trash = icon("Trash", "M4 7h16", "M9 7V4h6v3", "M6 7l1 13h10l1-13", "M10 11v6", "M14 11v6")
    val Edit = icon("Edit", "M4 20h4L20 8l-4-4L4 16z", "M14 6l4 4")
    val Filter = icon("Filter", "M3 5h18l-7 8v6l-4 2v-8z")
    val Calendar = icon("Calendar", "M4 6h16v15H4z", "M8 3v4", "M16 3v4", "M4 11h16")
    val Chart = icon("Chart", "M4 20V10", "M10 20V4", "M16 20v-7", "M22 20H2")
    val Trophy = icon("Trophy", "M7 4h10v5a5 5 0 0 1-10 0z", "M7 6H4v2a3 3 0 0 0 3 3", "M17 6h3v2a3 3 0 0 1-3 3", "M12 14v4", "M8 20h8")
    val Target = icon("Target", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", "M12 7a5 5 0 1 0 0 10 5 5 0 0 0 0-10z", "M12 11a1 1 0 1 0 0 2 1 1 0 0 0 0-2z")
    val Sparkle = icon("Sparkle", "M12 3c0 4 2 6 6 6-4 0-6 2-6 6 0-4-2-6-6-6 4 0 6-2 6-6z", "M19 15c0 2 1 3 3 3-2 0-3 1-3 3 0-2-1-3-3-3 2 0 3-1 3-3z")
    val Menu = icon("Menu", "M4 7h16", "M4 12h16", "M4 17h16")
    val More = icon("More", "M6 12h.01", "M12 12h.01", "M18 12h.01")
    val Retry = icon("Retry", "M20 12a8 8 0 0 1-13.7 5.7L4 15.5", "M4 20v-4.5h4.5", "M4 12a8 8 0 0 1 13.7-5.7L20 8.5", "M20 4v4.5h-4.5")
    val Mic = icon("Mic", "M12 3a3 3 0 0 1 3 3v6a3 3 0 0 1-6 0V6a3 3 0 0 1 3-3z", "M5 11a7 7 0 0 0 14 0", "M12 18v3", "M9 21h6")
    val Play = icon("Play", "M8 5l11 7-11 7z")
    val Pause = icon("Pause", "M8 5v14", "M16 5v14")
    val ToggleCheck = icon("ToggleCheck", "M4 12l5 5L20 6")
    val TextSize = icon("TextSize", "M4 19L9 5l5 14", "M6 14h6", "M15.5 19l3-8 3 8", "M16.6 16.2h3.8")
    val Lock = icon("Lock", "M5 11h14v10H5z", "M8 11V7a4 4 0 0 1 8 0v4")
}
