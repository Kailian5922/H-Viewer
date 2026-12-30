package ml.puredark.hviewer.ui.compose.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Shared Material 3 Expressive / open-ui top app bar matching activity_text.xml &
 * activity_preference.xml with a 40dp circular back icon button.
 */
@Composable
fun HViewerTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    titleAlpha: Float = 1f,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Surface(
        color = containerColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .padding(start = 4.dp, end = 12.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = HViewerIcons.ArrowBack,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .alpha(titleAlpha),
            )
            actions()
        }
    }
}

/**
 * Expressive large display header migrated from view_subpage_header.xml.
 */
@Composable
fun SubPageHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 26.dp, top = 4.dp, end = 26.dp, bottom = 10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (!subtitle.isNullOrEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Section label migrated from pref_category.xml.
 */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 26.dp, top = 20.dp, end = 26.dp, bottom = 7.dp),
    )
}

/**
 * Computes segmented card corner shape matching bg_pref_group_{single,top,middle,bottom}.xml.
 */
fun segmentedCardShape(index: Int, count: Int): Shape = when {
    count <= 1 -> RoundedCornerShape(22.dp)
    index == 0 -> RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
    index == count - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 22.dp, bottomEnd = 22.dp)
    else -> RoundedCornerShape(6.dp)
}

/**
 * Container for a single elevated rounded card matching bg_pref_group_single.xml.
 */
@Composable
fun HViewerCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    containerColor: Color = HViewerTheme.extendedColors.oiSurface,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = shape,
        color = containerColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(content = content)
    }
}

/**
 * Tonal value pill badge migrated from bg_openui_value_pill.xml.
 */
@Composable
fun ValuePill(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = HViewerTheme.extendedColors.valuePillBg,
    contentColor: Color = HViewerTheme.extendedColors.valuePillText,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
        modifier = modifier.widthIn(max = 148.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/**
 * Segmented settings row migrated from pref_item.xml & PreferenceCardHelper.java.
 */
@Composable
fun SettingsRow(
    title: String,
    summary: String? = null,
    pillText: String? = null,
    shape: Shape = RoundedCornerShape(22.dp),
    enabled: Boolean = true,
    destructive: Boolean = false,
    showChevron: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Surface(
        shape = shape,
        color = HViewerTheme.extendedColors.oiSurface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 1.5.dp)
            .alpha(if (enabled) 1f else 0.48f)
            .clip(shape)
            .then(
                if (enabled && onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(start = 20.dp, top = 14.dp, end = 18.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (destructive) {
                        HViewerTheme.extendedColors.oiDangerText
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!summary.isNullOrEmpty() && pillText == null) {
                    Spacer(Modifier.height(2.5.dp))
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!pillText.isNullOrEmpty()) {
                Spacer(Modifier.width(10.dp))
                ValuePill(text = pillText)
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            } else if (showChevron && onClick != null) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = HViewerIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * Follow-finger switch: drag the thumb and release to snap on/off, or tap to
 * toggle. Track colour lerps with drag progress. [onCheckedChange] fires
 * once, only when the settled state actually changes, so a half-drag that
 * springs back never toggles (important for WARP/VLESS start/stop).
 */
@Composable
fun DraggableSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val density = LocalDensity.current
    val trackWidth = 52.dp
    val trackHeight = 32.dp
    val thumbSize = 26.dp
    val travelPx = with(density) { (trackWidth - thumbSize - 6.dp).toPx() }
    val fraction = remember { Animatable(if (checked) 1f else 0f) }
    var dragging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snapSpec = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    // External state changes animate the thumb; while dragging the finger wins.
    LaunchedEffect(checked) {
        if (!dragging) fraction.animateTo(if (checked) 1f else 0f, snapSpec)
    }

    fun settle(target: Boolean) {
        scope.launch { fraction.animateTo(if (target) 1f else 0f, snapSpec) }
        if (target != checked) onCheckedChange?.invoke(target)
    }

    val interactive = enabled && onCheckedChange != null
    val progress = fraction.value.coerceIn(0f, 1f)
    val trackColor = lerp(
        MaterialTheme.colorScheme.surfaceContainer,
        MaterialTheme.colorScheme.primary,
        progress,
    )
    Box(
        modifier = modifier
            .size(trackWidth, trackHeight)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
            .semantics {
                role = Role.Switch
                toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
            }
            .then(
                if (interactive) {
                    Modifier
                        .pointerInput(checked) {
                            detectTapGestures { settle(!checked) }
                        }
                        .pointerInput(checked) {
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    dragging = true
                                    scope.launch { fraction.stop() }
                                },
                                onDragEnd = {
                                    dragging = false
                                    settle(fraction.value > 0.5f)
                                },
                                onDragCancel = {
                                    dragging = false
                                    settle(checked)
                                },
                            ) { change, dragAmount ->
                                change.consume()
                                scope.launch {
                                    fraction.snapTo(
                                        (fraction.value + dragAmount / travelPx)
                                            .coerceIn(0f, 1f),
                                    )
                                }
                            }
                        }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = (3.dp.toPx() + progress * travelPx).roundToInt(),
                        y = 0,
                    )
                }
                .size(thumbSize)
                .clip(CircleShape)
                .background(
                    lerp(
                        MaterialTheme.colorScheme.onSurfaceVariant,
                        Color.White,
                        progress,
                    ),
                ),
        )
    }
}

/**
 * Segmented settings toggle row replacing SwitchPreference + pref_widget_switch.xml.
 */
@Composable
fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    summary: String? = null,
    shape: Shape = RoundedCornerShape(22.dp),
    enabled: Boolean = true,
) {
    SettingsRow(
        title = title,
        summary = summary,
        shape = shape,
        enabled = enabled,
        showChevron = false,
        onClick = { onCheckedChange(!checked) },
        trailing = {
            DraggableSwitch(
                checked = checked,
                onCheckedChange = if (enabled) onCheckedChange else null,
                enabled = enabled,
            )
        },
    )
}

/**
 * Small status pill badge for WARP/VLESS/version badges.
 */
@Composable
fun StatusPill(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val ext = HViewerTheme.extendedColors
    Surface(
        shape = RoundedCornerShape(50),
        color = if (active) ext.warpBadgeOnBg else ext.warpBadgeOffBg,
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = if (active) ext.warpBadgeOnText else ext.warpBadgeOffText,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
