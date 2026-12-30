package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.GalleryItem
import com.example.data.GalleryMediaType
import com.example.data.PairSpace
import com.example.ui.components.Base64MediaImage
import com.example.ui.components.MediaLightboxDialog
import com.example.ui.components.VideoDurationPill
import java.text.SimpleDateFormat
import java.util.Locale

private enum class GalleryFilter { ALL, PHOTOS, VIDEOS, FAVORITES }

@Composable
fun GalleryScreen(
    space: PairSpace,
    currentUserId: String,
    items: List<GalleryItem>,
    hidePreviews: Boolean,
    isBusy: Boolean,
    onAddMediaUris: (List<Uri>) -> Unit,
    onToggleFavorite: (GalleryItem) -> Unit,
    onDeleteItem: (GalleryItem) -> Unit,
    onOpenPrivacyTab: () -> Unit
) {
    var filter by remember { mutableStateOf(GalleryFilter.ALL) }
    var viewingItem by remember { mutableStateOf<GalleryItem?>(null) }
    var deletingItem by remember { mutableStateOf<GalleryItem?>(null) }

    val multiMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris ->
        if (uris.isNotEmpty()) onAddMediaUris(uris)
    }

    val filtered = remember(items, filter) {
        when (filter) {
            GalleryFilter.ALL -> items
            GalleryFilter.PHOTOS -> items.filter { it.kind == GalleryMediaType.PHOTO }
            GalleryFilter.VIDEOS -> items.filter { it.kind == GalleryMediaType.VIDEO }
            GalleryFilter.FAVORITES -> items.filter { it.favorite }
        }
    }

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_pairing_empty)
    } else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                shadowElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.gallery_title),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${items.size} shared memories",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.5.dp
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Mutual consent live badge
                    val mutualReady = space.mutualPhotoAccessActive()
                    val autoSyncReady = space.mutualAutoSyncActive()
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (mutualReady) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenPrivacyTab)
                            .testTag("gallery_consent_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (autoSyncReady) Icons.Filled.Sync
                                else if (mutualReady) Icons.Filled.CheckCircle
                                else Icons.Outlined.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = when {
                                    autoSyncReady -> "Mutual photo access & auto-sync active"
                                    mutualReady -> "Mutual photo access approved • Tap for auto-sync"
                                    space.myPhotoAccessApproved(currentUserId) ->
                                        "You approved photo access • Waiting on partner"
                                    else -> "Tap to approve mutual photo access & auto-sync"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = filter == GalleryFilter.ALL,
                            onClick = { filter = GalleryFilter.ALL },
                            label = { Text(stringResource(R.string.gallery_filter_all)) }
                        )
                        FilterChip(
                            selected = filter == GalleryFilter.PHOTOS,
                            onClick = { filter = GalleryFilter.PHOTOS },
                            label = { Text(stringResource(R.string.gallery_filter_photos)) }
                        )
                        FilterChip(
                            selected = filter == GalleryFilter.VIDEOS,
                            onClick = { filter = GalleryFilter.VIDEOS },
                            label = { Text(stringResource(R.string.gallery_filter_videos)) }
                        )
                        FilterChip(
                            selected = filter == GalleryFilter.FAVORITES,
                            onClick = { filter = GalleryFilter.FAVORITES },
                            label = { Text(stringResource(R.string.gallery_filter_favorites)) }
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AsyncImage(
                            model = R.drawable.img_pairing_empty,
                            contentDescription = "Empty shared gallery",
                            placeholder = previewPainter,
                            error = previewPainter,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth(0.62f)
                                .aspectRatio(4f / 3f)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.gallery_empty_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.gallery_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 154.dp),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 92.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filtered, key = { it.id }) { item ->
                        GalleryTile(
                            item = item,
                            hidePreview = hidePreviews && item.uploaderUid != currentUserId,
                            onOpen = { viewingItem = item },
                            onToggleFavorite = { onToggleFavorite(item) }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                multiMediaPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                )
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .testTag("gallery_add_media_fab")
        ) {
            Icon(
                imageVector = Icons.Filled.AddPhotoAlternate,
                contentDescription = stringResource(R.string.gallery_add_media)
            )
        }
    }

    val openItem = viewingItem
    if (openItem != null) {
        val dateText = openItem.createdAt?.toDate()?.let {
            SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(it)
        }.orEmpty()
        MediaLightboxDialog(
            mediaId = openItem.id,
            title = openItem.title,
            subtitle = buildString {
                append(openItem.uploaderName)
                if (dateText.isNotEmpty()) append(" • $dateText")
                when (openItem.source) {
                    "auto_sync" -> append(" • Auto-synced")
                    "chat_sync" -> append(" • From chat")
                }
            },
            isVideo = openItem.kind == GalleryMediaType.VIDEO,
            durationSec = openItem.durationSec,
            previewBase64 = openItem.previewBase64,
            isFavorite = openItem.favorite,
            canDelete = openItem.uploaderUid == currentUserId,
            onToggleFavorite = {
                onToggleFavorite(openItem)
                viewingItem = openItem.copy(favorite = !openItem.favorite)
            },
            onDelete = {
                deletingItem = openItem
                viewingItem = null
            },
            onDismiss = { viewingItem = null }
        )
    }

    val toDelete = deletingItem
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingItem = null },
            title = { Text("Remove from Shared Gallery?") },
            text = { Text("This deletes the item for both you and your partner.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteItem(toDelete)
                        deletingItem = null
                    }
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { deletingItem = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun GalleryTile(
    item: GalleryItem,
    hidePreview: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.9f)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Base64MediaImage(
                cacheKey = item.id,
                base64 = item.previewBase64,
                contentDescription = item.title,
                blurPreview = hidePreview,
                modifier = Modifier.fillMaxSize()
            )

            // Bottom subtle gradient for crisp caption legibility
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                        )
                    )
            )

            if (item.kind == GalleryMediaType.VIDEO) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f))
                        .align(Alignment.Center),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Video",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
                VideoDurationPill(
                    durationSec = item.durationSec,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                )
            }

            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Icon(
                    imageVector = if (item.favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = "Favorite memory",
                    tint = if (item.favorite) Color(0xFF7CB6FF) else Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    text = item.title.ifBlank {
                        if (item.kind == GalleryMediaType.VIDEO) "Video" else "Photo"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.uploaderName,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.8f),
                    maxLines = 1
                )
            }
        }
    }
}
