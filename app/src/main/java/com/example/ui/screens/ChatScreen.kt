package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ChatMessage
import com.example.data.GalleryMediaType
import com.example.data.MessageType
import com.example.data.PairSpace
import com.example.data.ProcessedMedia
import com.example.data.SecurityUtils
import com.example.ui.components.Base64MediaImage
import com.example.ui.components.BlueHeartBadge
import com.example.ui.components.MediaLightboxDialog
import com.example.ui.components.VideoDurationPill
import com.example.ui.theme.CobaltGradientEnd
import com.example.ui.theme.CobaltGradientStart
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun ChatScreen(
    space: PairSpace,
    currentUserId: String,
    messages: List<ChatMessage>,
    hidePreviews: Boolean,
    isBusy: Boolean,
    pendingMedia: ProcessedMedia?,
    onSendText: (String) -> Unit,
    onPickMediaUri: (Uri) -> Unit,
    onConfirmSendMedia: (caption: String, syncToGallery: Boolean) -> Unit,
    onCancelPendingMedia: () -> Unit,
    onSaveToGallery: (ChatMessage) -> Unit,
    onDeleteMessage: (ChatMessage) -> Unit,
    onMessagesVisible: (List<ChatMessage>) -> Unit,
    onCopiedNotice: (String) -> Unit,
    onOpenPrivacyTab: () -> Unit
) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }
    var viewingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var deletingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    val listState = rememberLazyListState()

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickMediaUri(uri)
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
            onMessagesVisible(messages)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        // Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            shadowElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BlueHeartBadge(sizeDp = 42)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = space.partnerDisplayName(currentUserId),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (space.isPaired()) Color(0xFF0EA5E9)
                                    else MaterialTheme.colorScheme.outline
                                )
                        )
                        Text(
                            text = when {
                                space.mutualAutoSyncActive() -> "Private chat • Auto-sync active"
                                space.isPaired() -> "Private space for two"
                                else -> "Invite pending"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onOpenPrivacyTab,
                    modifier = Modifier.testTag("chat_privacy_shortcut")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = "Privacy settings",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Waiting for partner banner
        if (!space.isPaired()) {
            val formattedCode = SecurityUtils.formatSpaceCodeForDisplay(space.spaceCode)
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Invite your partner",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = formattedCode,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    IconButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("BlueHeart Invite", space.spaceCode))
                            onCopiedNotice("Invite code copied!")
                        },
                        modifier = Modifier.testTag("copy_invite_code_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copy invite code",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Join my private BlueHeart 💙 space with invite code: ${space.spaceCode}"
                                )
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Share invite code"))
                        },
                        modifier = Modifier.testTag("share_invite_code_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share invite code",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Messages list
        if (messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BlueHeartBadge(sizeDp = 56)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.chat_empty_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.chat_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id.ifBlank { "${it.senderUid}_${it.createdAt}" } }) { msg ->
                    val isMine = msg.senderUid == currentUserId
                    MessageBubble(
                        message = msg,
                        isMine = isMine,
                        hidePreviews = hidePreviews && !isMine,
                        onOpenMedia = { viewingMessage = msg },
                        onSaveToGallery = { onSaveToGallery(msg) },
                        onRequestDelete = { if (isMine) deletingMessage = msg }
                    )
                }
            }
        }

        // Composer bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = {
                        mediaPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                        )
                    },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("chat_attach_media_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.AddPhotoAlternate,
                            contentDescription = stringResource(R.string.chat_attach_media),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 2000) draft = it },
                    placeholder = { Text(stringResource(R.string.chat_input_placeholder)) },
                    shape = RoundedCornerShape(24.dp),
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.background,
                        unfocusedContainerColor = MaterialTheme.colorScheme.background,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input")
                )

                Surface(
                    shape = CircleShape,
                    color = if (draft.isNotBlank()) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = draft.isNotBlank()) {
                            val text = draft
                            draft = ""
                            onSendText(text)
                        }
                        .testTag("chat_send_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.chat_send),
                            tint = if (draft.isNotBlank()) Color.White
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    // Caption + auto-sync confirmation dialog before sending photo/video
    if (pendingMedia != null) {
        var caption by remember(pendingMedia.mediaId) { mutableStateOf("") }
        val defaultSync = space.myAutoSyncEnabled(currentUserId) || space.mutualAutoSyncActive()
        var syncToGallery by remember(pendingMedia.mediaId) { mutableStateOf(defaultSync) }

        AlertDialog(
            onDismissRequest = onCancelPendingMedia,
            title = {
                Text(
                    if (pendingMedia.mediaType == GalleryMediaType.VIDEO) "Share video"
                    else "Share photo"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f / 3f)
                            .clip(RoundedCornerShape(16.dp))
                    ) {
                        Base64MediaImage(
                            cacheKey = pendingMedia.mediaId,
                            base64 = pendingMedia.previewBase64,
                            contentDescription = pendingMedia.title,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (pendingMedia.mediaType == GalleryMediaType.VIDEO) {
                            VideoDurationPill(
                                durationSec = pendingMedia.durationSec.toLong(),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = caption,
                        onValueChange = { if (it.length <= 300) caption = it },
                        label = { Text("Caption (optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Also sync to Shared Gallery",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Switch(
                            checked = syncToGallery,
                            onCheckedChange = { syncToGallery = it }
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmSendMedia(caption, syncToGallery) },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("confirm_send_media_button")
                ) {
                    Text("Send")
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelPendingMedia) { Text("Cancel") }
            }
        )
    }

    // Lightbox viewer for photos/videos in chat
    val viewerMsg = viewingMessage
    if (viewerMsg != null) {
        MediaLightboxDialog(
            mediaId = viewerMsg.mediaId.ifBlank { viewerMsg.id },
            title = viewerMsg.mediaCaption.ifBlank { viewerMsg.senderName },
            subtitle = formatTime(viewerMsg.createdAt?.toDate()?.time),
            isVideo = viewerMsg.messageType == MessageType.VIDEO,
            durationSec = viewerMsg.mediaDurationSec,
            previewBase64 = viewerMsg.mediaPreviewBase64,
            canDelete = viewerMsg.senderUid == currentUserId,
            onDelete = {
                deletingMessage = viewerMsg
                viewingMessage = null
            },
            onDismiss = { viewingMessage = null }
        )
    }

    val toDelete = deletingMessage
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingMessage = null },
            title = { Text("Delete message?") },
            text = { Text("This removes the message from your private chat.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteMessage(toDelete)
                        deletingMessage = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deletingMessage = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    isMine: Boolean,
    hidePreviews: Boolean,
    onOpenMedia: () -> Unit,
    onSaveToGallery: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val isMedia = message.messageType == MessageType.PHOTO || message.messageType == MessageType.VIDEO
    val shape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = if (isMine) 20.dp else 6.dp,
        bottomEnd = if (isMine) 6.dp else 20.dp
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 290.dp)
                .clip(shape)
                .then(
                    if (isMine) {
                        Modifier.background(
                            Brush.linearGradient(listOf(CobaltGradientStart, CobaltGradientEnd))
                        )
                    } else {
                        Modifier.background(MaterialTheme.colorScheme.surface)
                    }
                )
        ) {
            Column(modifier = Modifier.padding(if (isMedia) 6.dp else 12.dp)) {
                if (isMedia) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f / 3f)
                            .clip(RoundedCornerShape(15.dp))
                            .clickable(onClick = onOpenMedia)
                    ) {
                        Base64MediaImage(
                            cacheKey = message.mediaId.ifBlank { message.id },
                            base64 = message.mediaPreviewBase64,
                            contentDescription = message.mediaCaption.ifBlank { "Shared media" },
                            blurPreview = hidePreviews,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (message.messageType == MessageType.VIDEO) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .align(Alignment.Center),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Play video",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            VideoDurationPill(
                                durationSec = message.mediaDurationSec,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                            )
                        }
                    }

                    if (message.mediaCaption.isNotBlank()) {
                        Text(
                            text = message.mediaCaption,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (message.syncedToGallery) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = if (isMine) Color.White.copy(alpha = 0.85f)
                                    else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(R.string.chat_synced),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isMine) Color.White.copy(alpha = 0.85f)
                                    else MaterialTheme.colorScheme.primary
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onSaveToGallery)
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudUpload,
                                    contentDescription = null,
                                    tint = if (isMine) Color.White else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(R.string.chat_sync_to_gallery),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isMine) Color.White else MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (isMine) {
                            IconButton(onClick = onRequestDelete) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "Delete media",
                                    tint = Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = formatTime(message.createdAt?.toDate()?.time),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isMine) {
                Icon(
                    imageVector = if (message.readByPartner) Icons.Filled.DoneAll else Icons.Filled.Check,
                    contentDescription = if (message.readByPartner) "Read" else "Sent",
                    tint = if (message.readByPartner) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

private fun formatTime(millis: Long?): String {
    if (millis == null || millis <= 0L) return "Sending…"
    val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
    return fmt.format(millis)
}
