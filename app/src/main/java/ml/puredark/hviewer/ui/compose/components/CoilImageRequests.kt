package ml.puredark.hviewer.ui.compose.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.size.Precision

/**
 * Builds a Coil 3 [ImageRequest] bounded to [widthPx] x [heightPx] with
 * [Precision.INEXACT] so 2K/4K source images used as list covers or grid
 * thumbnails never allocate full-resolution bitmaps during scrolling.
 */
fun buildBoundedImageRequest(
    context: Context,
    url: String?,
    widthPx: Int,
    heightPx: Int,
    referer: String? = null,
): ImageRequest? {
    if (url.isNullOrEmpty()) return null
    val safeW = widthPx.coerceAtLeast(1)
    val safeH = heightPx.coerceAtLeast(1)
    val builder = ImageRequest.Builder(context)
        .data(url)
        .size(safeW, safeH)
        .precision(Precision.INEXACT)
    if (!referer.isNullOrEmpty()) {
        builder.httpHeaders(NetworkHeaders.Builder().set("Referer", referer).build())
    }
    return builder.build()
}

/**
 * Remembers a bounded Coil 3 [ImageRequest] sized from fixed dp dimensions
 * (e.g. 1-column list covers and compact card thumbnails).
 */
@Composable
fun rememberBoundedImageRequest(
    url: String?,
    width: Dp,
    height: Dp,
    referer: String? = null,
): ImageRequest? {
    val context = LocalContext.current
    val density = LocalDensity.current
    val widthPx = with(density) { width.roundToPx() }.coerceAtLeast(1)
    val heightPx = with(density) { height.roundToPx() }.coerceAtLeast(1)
    return remember(url, referer, widthPx, heightPx, context) {
        buildBoundedImageRequest(
            context = context,
            url = url,
            widthPx = widthPx,
            heightPx = heightPx,
            referer = referer,
        )
    }
}

/**
 * Remembers a bounded Coil 3 [ImageRequest] sized proportionally to screen
 * width divided by a fixed [columns] count and [aspectRatio] (`width / height`).
 */
@Composable
fun rememberGridImageRequest(
    url: String?,
    columns: Int,
    aspectRatio: Float,
    horizontalPadding: Dp = 20.dp,
    columnSpacing: Dp = 8.dp,
    referer: String? = null,
): ImageRequest? {
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val cols = columns.coerceAtLeast(1)
    val cellWidthDp = ((screenWidthDp - horizontalPadding - columnSpacing * (cols - 1)) / cols)
        .coerceAtLeast(64.dp)
    val safeAspect = aspectRatio.coerceAtLeast(0.1f)
    val widthPx = with(density) { cellWidthDp.roundToPx() }.coerceAtLeast(1)
    val heightPx = (widthPx / safeAspect).toInt().coerceAtLeast(1)
    return remember(url, referer, widthPx, heightPx, context) {
        buildBoundedImageRequest(
            context = context,
            url = url,
            widthPx = widthPx,
            heightPx = heightPx,
            referer = referer,
        )
    }
}

/**
 * Remembers a bounded Coil 3 [ImageRequest] sized proportionally for a
 * `GridCells.Adaptive(minSize = minCellWidth)` grid.
 */
@Composable
fun rememberAdaptiveGridImageRequest(
    url: String?,
    minCellWidth: Dp,
    aspectRatio: Float,
    horizontalPadding: Dp = 20.dp,
    columnSpacing: Dp = 8.dp,
    referer: String? = null,
): ImageRequest? {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val availDp = (screenWidthDp - horizontalPadding).coerceAtLeast(minCellWidth)
    val cols = (((availDp + columnSpacing) / (minCellWidth + columnSpacing)).toInt())
        .coerceAtLeast(1)
    return rememberGridImageRequest(
        url = url,
        columns = cols,
        aspectRatio = aspectRatio,
        horizontalPadding = horizontalPadding,
        columnSpacing = columnSpacing,
        referer = referer,
    )
}
