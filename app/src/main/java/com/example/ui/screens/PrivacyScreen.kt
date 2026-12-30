package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PairSpace
import com.example.data.SecurityUtils
import com.example.data.UserProfile

@Composable
fun PrivacyScreen(
    profile: UserProfile,
    space: PairSpace,
    currentUserId: String,
    syncFolderUri: String,
    isSyncRunning: Boolean,
    themeMode: String,
    onTogglePhotoAccess: (Boolean) -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onSelectAutoDeleteDays: (Int) -> Unit,
    onSaveSyncFolder: (String) -> Unit,
    onClearSyncFolder: () -> Unit,
    onRunSyncNow: () -> Unit,
    onRequestSetupPin: () -> Unit,
    onDisablePin: () -> Unit,
    onLockNow: () -> Unit,
    onToggleScreenshotProtection: (Boolean) -> Unit,
    onToggleHidePreviews: (Boolean) -> Unit,
    onToggleReadReceipts: (Boolean) -> Unit,
    onChangeThemeMode: (String) -> Unit,
    onCopiedNotice: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            onSaveSyncFolder(uri.toString())
        }
    }

    val myPhotoApproved = space.myPhotoAccessApproved(currentUserId)
    val partnerPhotoApproved = space.otherPhotoAccessApproved(currentUserId)
    val myAutoSync = space.myAutoSyncEnabled(currentUserId)
    val partnerAutoSync = space.otherAutoSyncEnabled(currentUserId)
    val myAutoDelete = space.myAutoDeleteDays(currentUserId)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            shadowElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                Text(
                    text = stringResource(R.string.privacy_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Signed in as ${profile.email.ifBlank { profile.displayName }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Pair Space Invite Card
            SectionCard(title = "Private Space") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (space.isPaired()) "Paired with ${space.partnerDisplayName(currentUserId)}"
                            else "Waiting for partner to join",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Code: ${SecurityUtils.formatSpaceCodeForDisplay(space.spaceCode)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    IconButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("BlueHeart Code", space.spaceCode))
                            onCopiedNotice("Invite code copied!")
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copy invite code",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Join my private BlueHeart 💙 space with invite code: ${space.spaceCode}"
                                )
                            }
                            context.startActivity(Intent.createChooser(intent, "Share invite code"))
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share invite code",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Mutual Photo Access & Automatic Photo Syncing Card
            SectionCard(title = stringResource(R.string.privacy_mutual_heading)) {
                ToggleRow(
                    icon = Icons.Filled.PhotoLibrary,
                    title = stringResource(R.string.privacy_photo_access_title),
                    subtitle = "Both partners must approve before mutual gallery access is active.",
                    checked = myPhotoApproved,
                    onCheckedChange = onTogglePhotoAccess,
                    testTag = "toggle_photo_access"
                )
                MutualStatusChips(
                    myApproved = myPhotoApproved,
                    partnerApproved = partnerPhotoApproved,
                    partnerLabel = if (space.isPaired()) space.partnerDisplayName(currentUserId) else "Partner"
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                ToggleRow(
                    icon = Icons.Filled.Sync,
                    title = stringResource(R.string.privacy_auto_sync_title),
                    subtitle = "Automatically sync shared chat media and your chosen folder to Shared Gallery.",
                    checked = myAutoSync,
                    onCheckedChange = onToggleAutoSync,
                    testTag = "toggle_auto_sync"
                )
                MutualStatusChips(
                    myApproved = myAutoSync,
                    partnerApproved = partnerAutoSync,
                    partnerLabel = if (space.isPaired()) space.partnerDisplayName(currentUserId) else "Partner"
                )

                Spacer(Modifier.height(10.dp))

                // Optional zero-permission SAF folder sync
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.privacy_folder_sync_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Text(
                            text = if (syncFolderUri.isBlank()) {
                                "Pick a single album folder without granting broad storage access."
                            } else {
                                "Folder connected securely. New photos/videos sync when you tap Sync now."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { folderPicker.launch(null) },
                                modifier = Modifier.testTag("pick_sync_folder_button")
                            ) {
                                Text(stringResource(R.string.privacy_folder_sync_pick))
                            }
                            if (syncFolderUri.isNotBlank()) {
                                Button(
                                    onClick = onRunSyncNow,
                                    enabled = !isSyncRunning,
                                    modifier = Modifier.testTag("run_sync_now_button")
                                ) {
                                    if (isSyncRunning) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Text(stringResource(R.string.privacy_folder_sync_now))
                                    }
                                }
                                TextButton(onClick = onClearSyncFolder) {
                                    Text("Clear")
                                }
                            }
                        }
                    }
                }
            }

            // Security Controls Card
            SectionCard(title = stringResource(R.string.privacy_security_heading)) {
                ToggleRow(
                    icon = Icons.Filled.Lock,
                    title = stringResource(R.string.privacy_app_lock_title),
                    subtitle = "Require a salted, hashed 4-digit PIN when opening BlueHeart.",
                    checked = profile.appLockEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled) onRequestSetupPin() else onDisablePin()
                    },
                    testTag = "toggle_pin_lock"
                )
                if (profile.appLockEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onRequestSetupPin) { Text("Change PIN") }
                        TextButton(onClick = onLockNow) { Text("Lock now") }
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 6.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                ToggleRow(
                    icon = Icons.Filled.Security,
                    title = stringResource(R.string.privacy_screenshot_title),
                    subtitle = "Prevents screenshots and screen recording inside BlueHeart.",
                    checked = profile.screenshotProtection,
                    onCheckedChange = onToggleScreenshotProtection,
                    testTag = "toggle_screenshot_protection"
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 6.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                ToggleRow(
                    icon = Icons.Filled.VisibilityOff,
                    title = stringResource(R.string.privacy_previews_title),
                    subtitle = "Blur incoming photos and videos until you tap to view.",
                    checked = profile.hidePreviews,
                    onCheckedChange = onToggleHidePreviews,
                    testTag = "toggle_hide_previews"
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 6.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                ToggleRow(
                    icon = Icons.Outlined.DoneAll,
                    title = stringResource(R.string.privacy_receipts_title),
                    subtitle = "Let your partner know when you read private messages.",
                    checked = profile.readReceiptsEnabled,
                    onCheckedChange = onToggleReadReceipts,
                    testTag = "toggle_read_receipts"
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 6.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Disappearing message preference",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Off", 1 to "24h", 7 to "7d", 30 to "30d").forEach { (days, label) ->
                        FilterChip(
                            selected = myAutoDelete == days,
                            onClick = { onSelectAutoDeleteDays(days) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            // Appearance Card
            SectionCard(title = "Appearance") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system" to "System", "light" to "Light Blue", "dark" to "Midnight").forEach { (mode, label) ->
                        FilterChip(
                            selected = themeMode == mode,
                            onClick = { onChangeThemeMode(mode) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            // Sign Out
            OutlinedButton(
                onClick = onSignOut,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("privacy_sign_out_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.privacy_sign_out))
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun MutualStatusChips(
    myApproved: Boolean,
    partnerApproved: Boolean,
    partnerLabel: String
) {
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatusChip(label = "You", approved = myApproved)
        StatusChip(label = partnerLabel, approved = partnerApproved)
    }
}

@Composable
private fun StatusChip(label: String, approved: Boolean) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (approved) MaterialTheme.colorScheme.tertiaryContainer
        else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (approved) Icons.Filled.CheckCircle else Icons.Outlined.HourglassTop,
                contentDescription = null,
                tint = if (approved) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "$label: ${if (approved) "Approved" else "Pending"}",
                style = MaterialTheme.typography.labelSmall,
                color = if (approved) MaterialTheme.colorScheme.onTertiaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
