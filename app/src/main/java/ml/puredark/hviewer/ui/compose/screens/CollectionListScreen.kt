package ml.puredark.hviewer.ui.compose.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.ripple
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import ml.puredark.hviewer.beans.Collection
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.components.pressScale
import ml.puredark.hviewer.ui.compose.components.rememberBoundedImageRequest
import ml.puredark.hviewer.ui.compose.components.staggerEnter
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar
import ml.puredark.hviewer.ui.compose.components.ValuePill
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Shared Compose collection list screen replacing activity_collection_list.xml
 * and item_collection.xml for HistoryActivity & FavouriteActivity.
 */
@Composable
fun CollectionListScreen(
    title: String,
    items: List<Collection>,
    emptyText: String = "暂无记录",
    onBack: () -> Unit,
    onClearAll: (() -> Unit)? = null,
    onItemClick: (Collection) -> Unit,
    onItemLongClick: (Collection) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Entrance plays only on first load; scroll-back must not replay it.
    val seenCardKeys = remember(title) { mutableSetOf<String>() }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            HViewerTopBar(
                title = title,
                onBack = onBack,
                actions = {
                    if (onClearAll != null && items.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(HViewerTheme.extendedColors.oiDangerBg)
                                .clickable(onClick = onClearAll),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = HViewerIcons.DeleteOutline,
                                contentDescription = "清空",
                                tint = HViewerTheme.extendedColors.oiDangerText,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(
                    items = items,
                    key = { _, item -> "c_${item.cid}_${item.idCode ?: ""}" },
                    contentType = { _, _ -> "collection_item" },
                ) { idx, item ->
                    val cardKey = "c_${item.cid}_${item.idCode ?: ""}"
                    val shouldAnimate = remember(cardKey) { seenCardKeys.add(cardKey) }
                    CollectionItemCard(
                        modifier = Modifier.staggerEnter(idx, replayKey = cardKey, animate = shouldAnimate),
                        collection = item,
                        onClick = { onItemClick(item) },
                        onLongClick = { onItemLongClick(item) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CollectionItemCard(
    collection: Collection,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = HViewerTheme.extendedColors.oiSurface,
        modifier = modifier
            .pressScale(interaction, pressedScale = 0.94f)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 88.dp, height = 118.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                if (!collection.cover.isNullOrEmpty()) {
                    val coverModel = rememberBoundedImageRequest(
                        url = collection.cover,
                        width = 88.dp,
                        height = 118.dp,
                        referer = collection.referer,
                    )
                    AsyncImage(
                        model = coverModel,
                        contentDescription = collection.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(118.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = collection.title ?: "未命名",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!collection.uploader.isNullOrEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = collection.uploader,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (!collection.category.isNullOrEmpty()) {
                        ValuePill(text = collection.category)
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (collection.rating > 0f) {
                            Icon(
                                imageVector = HViewerIcons.Star,
                                contentDescription = null,
                                tint = Color(0xFFF59E0B),
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = "%.1f".format(collection.rating),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        if (!collection.datetime.isNullOrEmpty()) {
                            Text(
                                text = collection.datetime,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
