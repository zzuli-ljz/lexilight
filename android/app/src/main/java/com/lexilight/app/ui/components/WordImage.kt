package com.lexilight.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.lexilight.app.core.Config
import com.lexilight.app.theme.LexiColor

/**
 * 统一配图组件：Supabase Storage URL → Coil 内存/磁盘缓存
 * - 没有图片路径 / 加载失败：不渲染任何容器，绝不出现空图框
 * - 加载中：柔和微光骨架
 * - 仅按需加载当前卡片图片
 */
@Composable
fun WordImage(
    bucket: String,
    path: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    corner: Dp = 20.dp
) {
    val url = Config.publicImageUrl(bucket, path) ?: return
    key(url) {
        WordImageContent(url, modifier, contentScale, corner)
    }
}

@Composable
private fun WordImageContent(
    url: String,
    modifier: Modifier,
    contentScale: ContentScale,
    corner: Dp
) {
    val c = LexiColor
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    if (failed) return

    val request = remember(url) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(true)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    Box(
        modifier = modifier.clip(RoundedCornerShape(corner)).background(c.bgSurfaceAlt),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = request,
            contentDescription = "单词配图",
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
            onLoading = { loading = true; failed = false },
            onSuccess = { loading = false; failed = false },
            onError = { loading = false; failed = true }
        )
        if (loading) {
            val shimmer by rememberInfiniteTransition(label = "shimmer").animateFloat(
                initialValue = 0f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
                label = "shimmerProgress"
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(
                        listOf(c.bgSurfaceAlt, c.brandPrimarySoft, c.bgSurfaceAlt),
                        start = Offset(shimmer * 600f - 200f, 0f),
                        end = Offset(shimmer * 600f + 200f, 0f)
                    )
                )
            )
        }
    }
}
