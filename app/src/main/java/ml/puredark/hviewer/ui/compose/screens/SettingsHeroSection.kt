package ml.puredark.hviewer.ui.compose.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ml.puredark.hviewer.ui.compose.components.DraggableSwitch
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Migrated from res/layout/view_settings_hero.xml + HeroPageIndicatorView.java.
 * Swipeable WARP / VLESS Hero Card powered by Compose HorizontalPager.
 */
@Composable
fun SettingsHeroSection(
    activePage: Int,
    warpTitle: String,
    warpStatus: String,
    warpEnabled: Boolean,
    vlessTitle: String,
    vlessStatus: String,
    vlessEnabled: Boolean,
    onPageChanged: (Int) -> Unit,
    onWarpCardClick: () -> Unit,
    onWarpToggle: (Boolean) -> Unit,
    onVlessCardClick: () -> Unit,
    onVlessToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState(initialPage = activePage.coerceIn(0, 1)) { 2 }

    LaunchedEffect(activePage) {
        val target = activePage.coerceIn(0, 1)
        if (pagerState.currentPage != target && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(target)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            onPageChanged(page)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Text(
            text = "设置",
            style = MaterialTheme.typography.displaySmall.copy(fontSize = 32.sp),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 10.dp, bottom = 16.dp),
        )

        HorizontalPager(
            state = pagerState,
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            if (page == 0) {
                ProxyHeroCard(
                    icon = HViewerIcons.Bolt,
                    title = warpTitle,
                    status = warpStatus,
                    checked = warpEnabled,
                    onCardClick = onWarpCardClick,
                    onToggle = onWarpToggle,
                )
            } else {
                ProxyHeroCard(
                    icon = HViewerIcons.Public,
                    title = vlessTitle,
                    status = vlessStatus,
                    checked = vlessEnabled,
                    onCardClick = onVlessCardClick,
                    onToggle = onVlessToggle,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LiquidPageIndicator(
                // currentPage + offsetFraction stays continuous across the
                // halfway page flip, so the droplet tracks the finger (and
                // the settle animation) frame by frame.
                progress = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                    .coerceIn(0f, 1f),
                activeColor = MaterialTheme.colorScheme.primary,
                inactiveColor = MaterialTheme.colorScheme.outlineVariant,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "左右滑动切换 WARP / VLESS",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Two-dot page indicator with a liquid droplet morph: as [progress] moves
 * 0 -> 1 the active capsule's leading edge reaches out first while the
 * trailing edge lags, so the blob stretches, thins and pinches in the
 * middle like a droplet being pulled, then contracts onto the next dot.
 * Symmetric in reverse. Driven directly by pager scroll progress, so it
 * follows the finger rather than playing after release.
 */
@Composable
private fun LiquidPageIndicator(
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
) {
    Canvas(modifier = Modifier.size(width = 36.dp, height = 10.dp)) {
        val dp = density
        val centerY = size.height / 2f
        val dotRadius = 3f * dp
        val center0 = 12f * dp
        val center1 = 30f * dp

        // Inactive dots underneath; the droplet covers whichever it sits on.
        drawCircle(inactiveColor, dotRadius, Offset(center0, centerY))
        drawCircle(inactiveColor, dotRadius, Offset(center1, centerY))

        fun smoothstep(x: Float): Float {
            val t = x.coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
        fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

        // Capsule edges at rest: 18dp wide, 6dp tall.
        val halfCapsule = 9f * dp
        val leftRest0 = center0 - halfCapsule
        val leftRest1 = center1 - halfCapsule
        val rightRest0 = center0 + halfCapsule
        val rightRest1 = center1 + halfCapsule

        // Leading (right) edge moves early, trailing (left) edge late.
        val right = lerp(rightRest0, rightRest1, smoothstep(progress / 0.7f))
        val left = lerp(leftRest0, leftRest1, smoothstep((progress - 0.3f) / 0.7f))
        val width = right - left

        // Stretch thins the droplet and pinches its neck.
        val stretch = ((width - 18f * dp) / (12f * dp)).coerceIn(0f, 1f)
        val height = 6f * dp * (1f - 0.28f * stretch)
        val halfH = height / 2f
        val pinch = halfH * 0.55f * stretch
        val midX = (left + right) / 2f
        val neck = width * 0.18f

        val path = Path().apply {
            moveTo(left + halfH, centerY - halfH)
            // Top edge, dipping toward the centre when stretched.
            cubicTo(
                midX - neck, centerY - halfH + pinch,
                midX + neck, centerY - halfH + pinch,
                right - halfH, centerY - halfH,
            )
            // Right cap.
            cubicTo(
                right, centerY - halfH,
                right, centerY + halfH,
                right - halfH, centerY + halfH,
            )
            // Bottom edge, mirroring the pinch.
            cubicTo(
                midX + neck, centerY + halfH - pinch,
                midX - neck, centerY + halfH - pinch,
                left + halfH, centerY + halfH,
            )
            // Left cap.
            cubicTo(
                left, centerY + halfH,
                left, centerY - halfH,
                left + halfH, centerY - halfH,
            )
            close()
        }
        drawPath(path, activeColor)
    }
}

@Composable
private fun ProxyHeroCard(
    icon: ImageVector,
    title: String,
    status: String,
    checked: Boolean,
    onCardClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val ext = HViewerTheme.extendedColors
    val cardBg by animateColorAsState(
        if (checked) MaterialTheme.colorScheme.primaryContainer else ext.oiSurface,
        label = "hero_bg",
    )
    val iconBg by animateColorAsState(
        if (checked) MaterialTheme.colorScheme.primary else ext.warpBadgeOffBg,
        label = "hero_icon_bg",
    )
    val iconTint = if (checked) Color.White else MaterialTheme.colorScheme.primary

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cardBg,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onCardClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                    color = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (checked) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            DraggableSwitch(
                checked = checked,
                onCheckedChange = onToggle,
            )
        }
    }
}
