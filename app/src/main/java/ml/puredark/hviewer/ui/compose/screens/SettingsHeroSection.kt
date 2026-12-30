package ml.puredark.hviewer.ui.compose.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest
import ml.puredark.hviewer.ui.compose.components.liquid.LiquidSwitch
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
                progress = {
                    (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                        .coerceIn(0f, 1f)
                },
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
 * Two-dot page indicator with liquid glass droplet morph, following the
 * LiquidBottomTabs example from Kyant0/AndroidLiquidGlass: the capsule is
 * drawn with [drawBackdrop] (lens / highlight / shadow / inner shadow over
 * the dots layer), its position follows the pager progress through a
 * critically damped spring (DampedDragAnimation's value spec), and the
 * spring velocity drives scaleX/scaleY deformation with the example's
 * formula, so the droplet stretches while moving and elastically
 * contracts on settle. Follows the finger via pager progress.
 */
@Composable
private fun LiquidPageIndicator(
    progress: () -> Float,
    activeColor: Color,
    inactiveColor: Color,
) {
    val valueAnimation = remember { Animatable(progress(), 0.001f) }

    LaunchedEffect(Unit) {
        snapshotFlow { progress() }.collectLatest { target ->
            // DampedDragAnimation value spec from the library example.
            valueAnimation.animateTo(target, spring(1f, 1000f, 0.001f))
        }
    }

    val dotsBackdrop = rememberLayerBackdrop()

    Box(modifier = Modifier.size(width = 36.dp, height = 10.dp)) {
        // Inactive dots, captured as the backdrop the droplet refracts.
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .layerBackdrop(dotsBackdrop),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(2) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(inactiveColor),
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .graphicsLayer {
                    translationX = valueAnimation.value * 18.dp.toPx()
                }
                .drawBackdrop(
                    backdrop = dotsBackdrop,
                    shape = { Capsule() },
                    effects = {
                        val stretch = (abs(valueAnimation.velocity) / 3f).coerceIn(0f, 1f)
                        lens(
                            6f.dp.toPx() * stretch,
                            8f.dp.toPx() * stretch,
                            chromaticAberration = true,
                        )
                    },
                    highlight = {
                        val stretch = (abs(valueAnimation.velocity) / 3f).coerceIn(0f, 1f)
                        Highlight.Default.copy(alpha = stretch)
                    },
                    shadow = {
                        val stretch = (abs(valueAnimation.velocity) / 3f).coerceIn(0f, 1f)
                        Shadow(alpha = stretch)
                    },
                    innerShadow = {
                        val stretch = (abs(valueAnimation.velocity) / 3f).coerceIn(0f, 1f)
                        InnerShadow(radius = 4f.dp * stretch, alpha = stretch)
                    },
                    layerBlock = {
                        // LiquidBottomTabs velocity deformation formula
                        // (velocity in pages/sec, scaled like the example).
                        val velocity = abs(valueAnimation.velocity) / 10f
                        scaleX = 1f / (1f - (velocity * 0.75f).coerceIn(0f, 0.2f))
                        scaleY = 1f - (velocity * 0.25f).coerceIn(0f, 0.2f)
                    },
                    onDrawSurface = {
                        drawRect(activeColor.copy(alpha = 0.92f))
                    },
                )
                .size(width = 18.dp, height = 6.dp),
        )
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
            LiquidSwitch(
                checked = checked,
                onCheckedChange = onToggle,
            )
        }
    }
}
