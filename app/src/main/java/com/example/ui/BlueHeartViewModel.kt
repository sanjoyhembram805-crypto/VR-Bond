package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BlueHeartRepository
import com.example.data.ChatMessage
import com.example.data.GalleryItem
import com.example.data.MediaProcessor
import com.example.data.PairSpace
import com.example.data.ProcessedMedia
import com.example.data.SyncPrefsDataStore
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.friendlyFirestoreMessage
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class BlueHeartViewModel(
    private val repository: BlueHeartRepository,
    private val syncPrefs: SyncPrefsDataStore,
    val currentUserId: String,
    private val initialDisplayName: String,
    private val initialEmail: String
) : ViewModel() {

    private val _busy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _pinUnlocked = MutableStateFlow(false)
    val pinUnlocked: StateFlow<Boolean> = _pinUnlocked.asStateFlow()

    private val _pendingMedia = MutableStateFlow<ProcessedMedia?>(null)
    val pendingMedia: StateFlow<ProcessedMedia?> = _pendingMedia.asStateFlow()

    private val _selectedSpaceOverride = MutableStateFlow<String?>(null)
    private val _syncRunning = MutableStateFlow(false)
    val isSyncRunning: StateFlow<Boolean> = _syncRunning.asStateFlow()

    val themeMode: StateFlow<String> = syncPrefs.observeThemeMode()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), "system")

    val syncFolderUri: StateFlow<String> = syncPrefs.observeFolderUri(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), "")

    val profileState: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId)
            .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
            .catch { error -> handleStreamError("profile", error) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val mySpacesState: StateFlow<UiState<List<PairSpace>>> =
        repository.observeMySpaces(currentUserId)
            .map<List<PairSpace>, UiState<List<PairSpace>>> { UiState.Success(it) }
            .catch { error -> handleStreamError("spaces", error) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val activeSpaceId: StateFlow<String?> = combine(
        profileState,
        mySpacesState,
        _selectedSpaceOverride
    ) { profState, spacesState, overrideId ->
        val profSpaceId = (profState as? UiState.Success)?.data?.activeSpaceId.orEmpty()
        val spaces = (spacesState as? UiState.Success)?.data.orEmpty()
        when {
            !overrideId.isNullOrBlank() -> overrideId
            profSpaceId.isNotBlank() && spaces.any { it.spaceCode == profSpaceId } -> profSpaceId
            spaces.isNotEmpty() -> spaces.first().spaceCode
            else -> null
        }
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val activeSpaceState: StateFlow<UiState<PairSpace?>> = activeSpaceId
        .flatMapLatest { id ->
            if (id.isNullOrBlank()) {
                flowOf<UiState<PairSpace?>>(UiState.Success(null))
            } else {
                repository.observeSpace(id)
                    .map<PairSpace?, UiState<PairSpace?>> { UiState.Success(it) }
                    .catch { error -> handleStreamError("active_space", error) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val messagesState: StateFlow<UiState<List<ChatMessage>>> = activeSpaceId
        .flatMapLatest { id ->
            if (id.isNullOrBlank()) {
                flowOf<UiState<List<ChatMessage>>>(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(id, currentUserId)
                    .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
                    .catch { error -> handleStreamError("messages", error) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val galleryState: StateFlow<UiState<List<GalleryItem>>> = activeSpaceId
        .flatMapLatest { id ->
            if (id.isNullOrBlank()) {
                flowOf<UiState<List<GalleryItem>>>(UiState.Success(emptyList()))
            } else {
                repository.observeGallery(id, currentUserId)
                    .map<List<GalleryItem>, UiState<List<GalleryItem>>> { UiState.Success(it) }
                    .catch { error -> handleStreamError("gallery", error) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    init {
        viewModelScope.launch {
            val result = repository.ensureUserProfile(initialDisplayName, initialEmail)
            result.onFailure { err ->
                _bannerMessage.value = friendlyFirestoreMessage(err, "Could not load your profile.")
            }
        }
        // Keep older owner items visible to partner immediately once pairing completes
        viewModelScope.launch {
            combine(activeSpaceState, messagesState, galleryState) { s, m, g ->
                Triple(
                    (s as? UiState.Success)?.data,
                    (m as? UiState.Success)?.data.orEmpty(),
                    (g as? UiState.Success)?.data.orEmpty()
                )
            }.collect { (space, messages, gallery) ->
                if (space != null && space.isPaired()) {
                    val needsBackfill = messages.any {
                        it.senderUid == currentUserId && it.memberUids != space.memberUids
                    } || gallery.any {
                        it.uploaderUid == currentUserId && it.memberUids != space.memberUids
                    }
                    if (needsBackfill) {
                        repository.backfillMemberUidsIfNeeded(space, messages, gallery)
                    }
                }
            }
        }
    }

    private suspend fun kotlinx.coroutines.flow.FlowCollector<UiState<Nothing>>.handleStreamError(
        tag: String,
        error: Throwable
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, "Error observing $tag", root)
        emit(UiState.Error(friendlyFirestoreMessage(root, "Could not sync $tag.")))
    }

    private fun currentDisplayName(): String =
        (profileState.value as? UiState.Success)?.data?.displayName
            ?.takeIf { it.isNotBlank() }
            ?: initialDisplayName.ifBlank { "Member" }

    private fun currentSpace(): PairSpace? =
        (activeSpaceState.value as? UiState.Success)?.data

    fun consumeBannerMessage() {
        _bannerMessage.value = null
    }

    fun showMessage(msg: String) {
        _bannerMessage.value = msg
    }

    fun unlockWithPin() {
        _pinUnlocked.value = true
    }

    fun relock() {
        _pinUnlocked.value = false
    }

    fun createSpace() {
        viewModelScope.launch {
            _busy.value = true
            repository.createSpace(currentDisplayName())
                .onSuccess { space ->
                    _selectedSpaceOverride.value = space.spaceCode
                    _bannerMessage.value = "Private space created! Share your code to invite your partner."
                }
                .onFailure { err ->
                    _bannerMessage.value = friendlyFirestoreMessage(err, "Could not create space.")
                }
            _busy.value = false
        }
    }

    fun joinSpace(rawCode: String) {
        viewModelScope.launch {
            _busy.value = true
            repository.joinSpace(rawCode, currentDisplayName())
                .onSuccess { space ->
                    _selectedSpaceOverride.value = space.spaceCode
                    _bannerMessage.value = "Connected to your private space!"
                }
                .onFailure { err ->
                    _bannerMessage.value = err.message ?: friendlyFirestoreMessage(err, "Could not join space.")
                }
            _busy.value = false
        }
    }

    fun sendTextMessage(text: String) {
        val space = currentSpace() ?: return
        viewModelScope.launch {
            repository.sendTextMessage(space, currentDisplayName(), text)
                .onFailure { err ->
                    _bannerMessage.value = friendlyFirestoreMessage(err, "Message failed to send.")
                }
        }
    }

    fun prepareChatMedia(context: Context, uri: Uri) {
        viewModelScope.launch {
            _busy.value = true
            val mediaId = repository.newMediaId()
            MediaProcessor.processPickedMedia(context, uri, mediaId)
                .onSuccess { processed -> _pendingMedia.value = processed }
                .onFailure { err ->
                    _bannerMessage.value = err.message ?: "Could not prepare selected media."
                }
            _busy.value = false
        }
    }

    fun clearPendingMedia() {
        _pendingMedia.value = null
    }

    fun sendPendingMedia(caption: String, syncToGallery: Boolean) {
        val space = currentSpace() ?: return
        val media = _pendingMedia.value ?: return
        viewModelScope.launch {
            _busy.value = true
            repository.sendMediaMessage(space, currentDisplayName(), media, caption, syncToGallery)
                .onSuccess {
                    _pendingMedia.value = null
                    if (syncToGallery) {
                        _bannerMessage.value = "Shared & synced to Shared Gallery."
                    }
                }
                .onFailure { err ->
                    _bannerMessage.value = friendlyFirestoreMessage(err, "Failed to share media.")
                }
            _busy.value = false
        }
    }

    fun saveChatMediaToGallery(message: ChatMessage) {
        val space = currentSpace() ?: return
        viewModelScope.launch {
            repository.saveChatMediaToGallery(space, message, currentDisplayName())
                .onSuccess { _bannerMessage.value = "Saved to Shared Gallery." }
                .onFailure { err ->
                    _bannerMessage.value = friendlyFirestoreMessage(err, "Could not save to gallery.")
                }
        }
    }

    fun uploadDirectToGallery(context: Context, uris: List<Uri>) {
        val space = currentSpace() ?: return
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _busy.value = true
            var uploaded = 0
            for (uri in uris.take(10)) {
                val mediaId = repository.newMediaId()
                val processed = MediaProcessor.processPickedMedia(context, uri, mediaId).getOrNull()
                if (processed != null) {
                    val res = repository.addGalleryMedia(space, currentDisplayName(), processed, "manual")
                    if (res.isSuccess) uploaded++
                }
            }
            _busy.value = false
            _bannerMessage.value = if (uploaded > 0) {
                if (uploaded == 1) "Added 1 memory to Shared Gallery." else "Added $uploaded memories to Shared Gallery."
            } else {
                "Could not upload selected media."
            }
        }
    }

    fun toggleGalleryFavorite(item: GalleryItem) {
        val space = currentSpace() ?: return
        viewModelScope.launch {
            repository.toggleGalleryFavorite(space.spaceCode, item)
                .onFailure { err ->
                    _bannerMessage.value = friendlyFirestoreMessage(err, "Could not update favorite.")
                }
        }
    }

    fun renameGalleryItem(item: GalleryItem, title: String) {
        val space = currentSpace() ?: return
        viewModelScope.launch {
            repository.renameGalleryItem(space.spaceCode, item.id, title)
                .onSuccess { _bannerMessage.value = "Title updated." }
                .onFailure { err ->
                    _bannerMessage.value = friendlyFirestoreMessage(err, "Could not rename item.")
                }
        }
    }

    fun deleteGalleryItem(item: GalleryItem) {
        val space = currentSpace() ?: return
        viewModelScope.launch {
            repository.deleteGalleryItem(space.spaceCode, item.id)
                .onSuccess { _bannerMessage.value = "Removed from Shared Gallery." }
                .onFailure { err ->
                    _bannerMessage.value = friendlyFirestoreMessage(err, "Only the uploader can remove this item.")
                }
        }
    }

    fun deleteMessage(message: ChatMessage) {
        val space = currentSpace() ?: return
        viewModelScope.launch {
            repository.deleteMessage(space.spaceCode, message.id)
                .onFailure { err ->
                    _bannerMessage.value = friendlyFirestoreMessage(err, "Could not delete message.")
                }
        }
    }

    fun markVisibleMessagesRead(messages: List<ChatMessage>) {
        val space = currentSpace() ?: return
        val receiptsEnabled = (profileState.value as? UiState.Success)?.data?.readReceiptsEnabled ?: true
        if (!receiptsEnabled) return
        val unread = messages.filter { it.senderUid != currentUserId && !it.readByPartner }
        if (unread.isEmpty()) return
        viewModelScope.launch {
            repository.markMessagesRead(space, unread)
        }
    }

    // --- Mutual Photo Access & Auto-Sync Controls ---

    fun setPhotoAccessApproved(approved: Boolean) {
        val space = currentSpace() ?: return
        viewModelScope.launch {
            repository.updateMySpacePreference(space, photoAccessApproved = approved)
                .onSuccess {
                    _bannerMessage.value = if (approved) {
                        "Your photo access approval is now ON."
                    } else {
                        "Your photo access approval has been paused."
                    }
                }
                .onFailure { err ->
                    _bannerMessage.value = friendlyFirestoreMessage(err, "Could not update approval.")
                }
        }
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        val space = currentSpace() ?: return
        viewModelScope.launch {
            repository.updateMySpacePreference(space, autoSyncEnabled = enabled)
                .onSuccess {
                    _bannerMessage.value = if (enabled) {
                        "Automatic photo syncing approved."
                    } else {
                        "Automatic photo syncing turned off."
                    }
                }
                .onFailure { err ->
                    _bannerMessage.value = friendlyFirestoreMessage(err, "Could not update auto-sync.")
                }
        }
    }

    fun setAutoDeleteDays(days: Int) {
        val space = currentSpace() ?: return
        viewModelScope.launch {
            repository.updateMySpacePreference(space, autoDeleteDays = days)
                .onSuccess {
                    _bannerMessage.value = if (days == 0) {
                        "Messages stay saved indefinitely."
                    } else {
                        "Disappearing preference set to $days day(s)."
                    }
                }
                .onFailure { err ->
                    _bannerMessage.value = friendlyFirestoreMessage(err, "Could not update timer.")
                }
        }
    }

    fun saveSyncFolder(uriString: String) {
        viewModelScope.launch {
            syncPrefs.saveFolderUri(currentUserId, uriString)
            _bannerMessage.value = "Auto-sync folder connected. Tap Sync now anytime."
        }
    }

    fun clearSyncFolder() {
        viewModelScope.launch {
            syncPrefs.clearFolderUri(currentUserId)
            _bannerMessage.value = "Auto-sync folder disconnected."
        }
    }

    fun runFolderAutoSync(context: Context) {
        val space = currentSpace() ?: return
        val folder = syncFolderUri.value
        if (folder.isBlank()) {
            _bannerMessage.value = "Choose a folder first to enable automatic syncing."
            return
        }
        if (!space.myPhotoAccessApproved(currentUserId) || !space.myAutoSyncEnabled(currentUserId)) {
            _bannerMessage.value = "Turn on Photo Access Approval & Auto-Sync first."
            return
        }
        viewModelScope.launch {
            _syncRunning.value = true
            val treeUri = Uri.parse(folder)
            val candidates = MediaProcessor.listFolderMedia(context, treeUri, maxItems = 6)
            val syncedKeys = syncPrefs.getSyncedKeys(currentUserId)
            var count = 0
            for ((docUri, dedupeKey) in candidates) {
                if (dedupeKey in syncedKeys) continue
                val mediaId = repository.newMediaId()
                val processed = MediaProcessor.processPickedMedia(context, docUri, mediaId).getOrNull()
                if (processed != null) {
                    val res = repository.addGalleryMedia(space, currentDisplayName(), processed, "auto_sync")
                    if (res.isSuccess) {
                        syncPrefs.addSyncedKey(currentUserId, dedupeKey)
                        count++
                    }
                }
            }
            _syncRunning.value = false
            _bannerMessage.value = if (count > 0) {
                "Auto-synced $count new item(s) to Shared Gallery."
            } else {
                "Shared Gallery is already up to date."
            }
        }
    }

    // --- Security & Privacy Controls ---

    fun updateDisplayName(name: String) {
        val safe = name.trim().take(60)
        if (safe.isBlank()) return
        viewModelScope.launch {
            repository.updatePrivacySettings(mapOf("displayName" to safe))
                .onSuccess { _bannerMessage.value = "Display name updated." }
                .onFailure { err -> _bannerMessage.value = friendlyFirestoreMessage(err, "Update failed.") }
        }
    }

    fun updateScreenshotProtection(enabled: Boolean) {
        viewModelScope.launch {
            repository.updatePrivacySettings(mapOf("screenshotProtection" to enabled))
                .onFailure { err -> _bannerMessage.value = friendlyFirestoreMessage(err, "Update failed.") }
        }
    }

    fun updateReadReceipts(enabled: Boolean) {
        viewModelScope.launch {
            repository.updatePrivacySettings(mapOf("readReceiptsEnabled" to enabled))
                .onFailure { err -> _bannerMessage.value = friendlyFirestoreMessage(err, "Update failed.") }
        }
    }

    fun updateHidePreviews(enabled: Boolean) {
        viewModelScope.launch {
            repository.updatePrivacySettings(mapOf("hidePreviews" to enabled))
                .onFailure { err -> _bannerMessage.value = friendlyFirestoreMessage(err, "Update failed.") }
        }
    }

    fun enablePinLock(hashedPin: String) {
        viewModelScope.launch {
            repository.updatePrivacySettings(
                mapOf("appLockEnabled" to true, "pinHash" to hashedPin)
            ).onSuccess {
                _pinUnlocked.value = true
                _bannerMessage.value = "4-digit PIN lock enabled."
            }.onFailure { err ->
                _bannerMessage.value = friendlyFirestoreMessage(err, "Could not save PIN lock.")
            }
        }
    }

    fun disablePinLock() {
        viewModelScope.launch {
            repository.updatePrivacySettings(
                mapOf("appLockEnabled" to false, "pinHash" to "")
            ).onSuccess {
                _pinUnlocked.value = true
                _bannerMessage.value = "PIN lock turned off."
            }.onFailure { err ->
                _bannerMessage.value = friendlyFirestoreMessage(err, "Could not update PIN lock.")
            }
        }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch {
            syncPrefs.setThemeMode(mode)
        }
    }

    private companion object {
        const val TAG = "BlueHeartVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
