package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val activeSpaceId: String = "",
    val appLockEnabled: Boolean = false,
    val pinHash: String = "",
    val screenshotProtection: Boolean = true,
    val readReceiptsEnabled: Boolean = true,
    val hidePreviews: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PairSpace(
    @DocumentId val id: String = "",
    val spaceCode: String = "",
    val ownerUid: String = "",
    val ownerName: String = "",
    val partnerUid: String = "",
    val partnerName: String = "",
    val memberUids: List<String> = emptyList(),
    val ownerPhotoAccessApproved: Boolean = false,
    val partnerPhotoAccessApproved: Boolean = false,
    val ownerAutoSyncEnabled: Boolean = false,
    val partnerAutoSyncEnabled: Boolean = false,
    val ownerAutoDeleteDays: Long = 0L,
    val partnerAutoDeleteDays: Long = 0L,
    val status: String = "waiting",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun isOwner(uid: String): Boolean = ownerUid == uid
    fun isPartner(uid: String): Boolean = partnerUid.isNotBlank() && partnerUid == uid
    fun isPaired(): Boolean = status == "active" && partnerUid.isNotBlank()

    fun myName(uid: String): String = if (isOwner(uid)) ownerName else partnerName
    fun partnerDisplayName(uid: String): String =
        if (isOwner(uid)) {
            partnerName.ifBlank { "Waiting for partner" }
        } else {
            ownerName.ifBlank { "Your partner" }
        }

    fun myPhotoAccessApproved(uid: String): Boolean =
        if (isOwner(uid)) ownerPhotoAccessApproved else partnerPhotoAccessApproved

    fun otherPhotoAccessApproved(uid: String): Boolean =
        if (isOwner(uid)) partnerPhotoAccessApproved else ownerPhotoAccessApproved

    fun mutualPhotoAccessActive(): Boolean =
        ownerPhotoAccessApproved && partnerPhotoAccessApproved

    fun myAutoSyncEnabled(uid: String): Boolean =
        if (isOwner(uid)) ownerAutoSyncEnabled else partnerAutoSyncEnabled

    fun otherAutoSyncEnabled(uid: String): Boolean =
        if (isOwner(uid)) partnerAutoSyncEnabled else ownerAutoSyncEnabled

    fun mutualAutoSyncActive(): Boolean =
        ownerAutoSyncEnabled && partnerAutoSyncEnabled && mutualPhotoAccessActive()

    fun myAutoDeleteDays(uid: String): Int =
        (if (isOwner(uid)) ownerAutoDeleteDays else partnerAutoDeleteDays).toInt()
}

enum class MessageType(val wire: String) {
    TEXT("text"),
    PHOTO("photo"),
    VIDEO("video"),
    SYSTEM("system");

    companion object {
        fun fromWire(raw: String): MessageType =
            entries.firstOrNull { it.wire == raw } ?: TEXT
    }
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val spaceId: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val type: String = "text",
    val text: String = "",
    val mediaId: String = "",
    val mediaPreviewBase64: String = "",
    val mediaDurationSec: Long = 0L,
    val mediaCaption: String = "",
    val syncedToGallery: Boolean = false,
    val readByPartner: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val messageType: MessageType
        get() = MessageType.fromWire(type)
}

enum class GalleryMediaType(val wire: String) {
    PHOTO("photo"),
    VIDEO("video");

    companion object {
        fun fromWire(raw: String): GalleryMediaType =
            entries.firstOrNull { it.wire == raw } ?: PHOTO
    }
}

@Keep
@IgnoreExtraProperties
data class GalleryItem(
    @DocumentId val id: String = "",
    val spaceId: String = "",
    val uploaderUid: String = "",
    val uploaderName: String = "",
    val memberUids: List<String> = emptyList(),
    val mediaType: String = "photo",
    val title: String = "",
    val previewBase64: String = "",
    val widthPx: Long = 0L,
    val heightPx: Long = 0L,
    val durationSec: Long = 0L,
    val sizeBytes: Long = 0L,
    val mimeType: String = "image/jpeg",
    val source: String = "manual",
    val favorite: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val kind: GalleryMediaType
        get() = GalleryMediaType.fromWire(mediaType)
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
