package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class BlueHeartRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to continue.")

    // --- Real-time Streams (two-tier safe, aligned with firestore.rules) ---

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in account changed." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamFailure(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeSpace(spaceId: String): Flow<PairSpace?> = flow {
        val uid = requireUserId()
        val path = "spaces/$spaceId"
        emitAll(
            db.collection("spaces").document(spaceId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(PairSpace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamFailure(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeMySpaces(userId: String): Flow<List<PairSpace>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in account changed." }
        val path = "spaces"
        emitAll(
            db.collection("spaces")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(PairSpace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { error ->
                    logStreamFailure(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeMessages(spaceId: String, userId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in account changed." }
        val path = "spaces/$spaceId/messages"
        emitAll(
            db.collection("spaces").document(spaceId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                }
                .catch { error ->
                    logStreamFailure(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeGallery(spaceId: String, userId: String): Flow<List<GalleryItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in account changed." }
        val path = "spaces/$spaceId/gallery"
        emitAll(
            db.collection("spaces").document(spaceId).collection("gallery")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(GalleryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    logStreamFailure(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    private fun logStreamFailure(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val target = firestoreError ?: (error as? Exception)
        if (target != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(target, op, path)
        }
    }

    // --- User Profile & Privacy Settings ---

    suspend fun ensureUserProfile(
        displayName: String,
        email: String
    ): Result<UserProfile> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val snap = ref.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (existing != null) return Result.success(existing)
            }
            val safeName = displayName.trim().take(60).ifBlank { "BlueHeart Member" }
            val safeEmail = email.trim().take(120)
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "displayName" to safeName,
                "appLockEnabled" to false,
                "screenshotProtection" to true,
                "readReceiptsEnabled" to true,
                "hidePreviews" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (safeEmail.isNotEmpty()) {
                payload["email"] = safeEmail
            }
            ref.set(payload).await()
            val created = ref.get().await()
                .toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: UserProfile(id = uid, userId = uid, displayName = safeName, email = safeEmail)
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePrivacySettings(updates: Map<String, Any>): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val allowed = setOf(
                "displayName", "activeSpaceId", "appLockEnabled",
                "pinHash", "screenshotProtection", "readReceiptsEnabled", "hidePreviews"
            )
            val sanitized = updates.filterKeys { it in allowed }.toMutableMap()
            sanitized["updatedAt"] = FieldValue.serverTimestamp()
            ref.update(sanitized).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Two-User Space Creation & Joining ---

    suspend fun createSpace(ownerName: String): Result<PairSpace> {
        var path = "spaces/new"
        return try {
            val uid = requireUserId()
            val code = SecurityUtils.generateSpaceCode()
            val safeName = ownerName.trim().take(60).ifBlank { "Member" }
            val spaceRef = db.collection("spaces").document(code)
            path = spaceRef.path
            val payload = mapOf(
                "spaceCode" to code,
                "ownerUid" to uid,
                "ownerName" to safeName,
                "partnerUid" to "",
                "partnerName" to "",
                "memberUids" to listOf(uid),
                "ownerPhotoAccessApproved" to false,
                "partnerPhotoAccessApproved" to false,
                "ownerAutoSyncEnabled" to false,
                "partnerAutoSyncEnabled" to false,
                "ownerAutoDeleteDays" to 0L,
                "partnerAutoDeleteDays" to 0L,
                "status" to "waiting",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            spaceRef.set(payload).await()
            db.collection("users").document(uid).update(
                mapOf("activeSpaceId" to code, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(
                PairSpace(
                    id = code,
                    spaceCode = code,
                    ownerUid = uid,
                    ownerName = safeName,
                    memberUids = listOf(uid),
                    status = "waiting"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinSpace(rawCode: String, partnerName: String): Result<PairSpace> {
        val code = SecurityUtils.normalizeSpaceCode(rawCode)
        if (code.length < 6) {
            return Result.failure(IllegalArgumentException("Enter the full invite code from your partner."))
        }
        val path = "spaces/$code"
        return try {
            val uid = requireUserId()
            val safeName = partnerName.trim().take(60).ifBlank { "Partner" }
            val spaceRef = db.collection("spaces").document(code)
            val snap = spaceRef.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalStateException("No private space found for that code."))
            }
            val space = snap.toObject(PairSpace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Could not read invite space."))

            if (uid !in space.memberUids) {
                if (space.status != "waiting" || space.partnerUid.isNotBlank()) {
                    return Result.failure(IllegalStateException("This private space already has two members."))
                }
                spaceRef.update(
                    mapOf(
                        "partnerUid" to uid,
                        "partnerName" to safeName,
                        "memberUids" to listOf(space.ownerUid, uid),
                        "status" to "active",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            db.collection("users").document(uid).update(
                mapOf("activeSpaceId" to code, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            val updated = spaceRef.get().await()
                .toObject(PairSpace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: space.copy(partnerUid = uid, partnerName = safeName, memberUids = listOf(space.ownerUid, uid), status = "active")
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMySpacePreference(
        space: PairSpace,
        photoAccessApproved: Boolean? = null,
        autoSyncEnabled: Boolean? = null,
        autoDeleteDays: Int? = null
    ): Result<Unit> {
        val path = "spaces/${space.spaceCode}"
        return try {
            val uid = requireUserId()
            val isOwner = space.isOwner(uid)
            val isPartner = space.isPartner(uid)
            require(isOwner || isPartner) { "You are not a member of this space." }

            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isOwner) {
                photoAccessApproved?.let { updates["ownerPhotoAccessApproved"] = it }
                autoSyncEnabled?.let { updates["ownerAutoSyncEnabled"] = it }
                autoDeleteDays?.let {
                    require(it in listOf(0, 1, 7, 30)) { "Invalid disappearing timer" }
                    updates["ownerAutoDeleteDays"] = it.toLong()
                }
            } else {
                photoAccessApproved?.let { updates["partnerPhotoAccessApproved"] = it }
                autoSyncEnabled?.let { updates["partnerAutoSyncEnabled"] = it }
                autoDeleteDays?.let {
                    require(it in listOf(0, 1, 7, 30)) { "Invalid disappearing timer" }
                    updates["partnerAutoDeleteDays"] = it.toLong()
                }
            }
            db.collection("spaces").document(space.spaceCode).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // Backfills memberUids onto messages/gallery items created by owner before partner joined
    suspend fun backfillMemberUidsIfNeeded(
        space: PairSpace,
        messages: List<ChatMessage>,
        galleryItems: List<GalleryItem>
    ): Result<Unit> {
        if (!space.isPaired() || space.memberUids.size != 2) return Result.success(Unit)
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            var ops = 0
            messages.filter { it.senderUid == uid && it.memberUids != space.memberUids }.forEach { msg ->
                val ref = db.collection("spaces").document(space.spaceCode)
                    .collection("messages").document(msg.id)
                batch.update(
                    ref,
                    mapOf("memberUids" to space.memberUids, "updatedAt" to FieldValue.serverTimestamp())
                )
                ops++
            }
            galleryItems.filter { it.uploaderUid == uid && it.memberUids != space.memberUids }.forEach { item ->
                val ref = db.collection("spaces").document(space.spaceCode)
                    .collection("gallery").document(item.id)
                batch.update(
                    ref,
                    mapOf("memberUids" to space.memberUids, "updatedAt" to FieldValue.serverTimestamp())
                )
                ops++
            }
            if (ops > 0) batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "spaces/${space.spaceCode}")
            Result.failure(e)
        }
    }

    // --- Private Chat Messaging ---

    suspend fun sendTextMessage(
        space: PairSpace,
        senderName: String,
        text: String
    ): Result<Unit> {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return Result.success(Unit)
        val bounded = cleaned.take(2000)
        var path = "spaces/${space.spaceCode}/messages"
        return try {
            val uid = requireUserId()
            val msgRef = db.collection("spaces").document(space.spaceCode)
                .collection("messages").document()
            path = msgRef.path
            val payload = mapOf(
                "spaceId" to space.spaceCode,
                "senderUid" to uid,
                "senderName" to senderName.trim().take(60).ifBlank { "Member" },
                "memberUids" to space.memberUids,
                "type" to MessageType.TEXT.wire,
                "text" to bounded,
                "mediaId" to "",
                "syncedToGallery" to false,
                "readByPartner" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            msgRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendMediaMessage(
        space: PairSpace,
        senderName: String,
        media: ProcessedMedia,
        caption: String,
        alsoSyncToGallery: Boolean
    ): Result<Unit> {
        var path = "spaces/${space.spaceCode}/messages"
        return try {
            val uid = requireUserId()
            val safeName = senderName.trim().take(60).ifBlank { "Member" }
            val safeCaption = caption.trim().take(300)
            val msgRef = db.collection("spaces").document(space.spaceCode)
                .collection("messages").document()
            path = msgRef.path

            val msgPayload = mutableMapOf<String, Any>(
                "spaceId" to space.spaceCode,
                "senderUid" to uid,
                "senderName" to safeName,
                "memberUids" to space.memberUids,
                "type" to media.mediaType.wire,
                "text" to safeCaption,
                "mediaId" to media.mediaId,
                "mediaPreviewBase64" to media.previewBase64,
                "mediaDurationSec" to media.durationSec.toLong(),
                "mediaCaption" to safeCaption,
                "syncedToGallery" to alsoSyncToGallery,
                "readByPartner" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            batch.set(msgRef, msgPayload)

            if (alsoSyncToGallery) {
                val galleryRef = db.collection("spaces").document(space.spaceCode)
                    .collection("gallery").document(media.mediaId)
                batch.set(
                    galleryRef,
                    mapOf(
                        "spaceId" to space.spaceCode,
                        "uploaderUid" to uid,
                        "uploaderName" to safeName,
                        "memberUids" to space.memberUids,
                        "mediaType" to media.mediaType.wire,
                        "title" to safeCaption.ifBlank { media.title }.take(120),
                        "previewBase64" to media.previewBase64,
                        "widthPx" to media.widthPx.toLong(),
                        "heightPx" to media.heightPx.toLong(),
                        "durationSec" to media.durationSec.toLong(),
                        "sizeBytes" to media.sizeBytes,
                        "mimeType" to media.mimeType,
                        "source" to "chat_sync",
                        "favorite" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveChatMediaToGallery(
        space: PairSpace,
        message: ChatMessage,
        uploaderName: String
    ): Result<Unit> {
        if (message.mediaId.isBlank() || message.syncedToGallery) return Result.success(Unit)
        val path = "spaces/${space.spaceCode}/gallery/${message.mediaId}"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            val galleryRef = db.collection("spaces").document(space.spaceCode)
                .collection("gallery").document(message.mediaId)
            val msgRef = db.collection("spaces").document(space.spaceCode)
                .collection("messages").document(message.id)

            val mediaType = if (message.messageType == MessageType.VIDEO) "video" else "photo"
            batch.set(
                galleryRef,
                mapOf(
                    "spaceId" to space.spaceCode,
                    "uploaderUid" to uid,
                    "uploaderName" to uploaderName.trim().take(60).ifBlank { "Member" },
                    "memberUids" to space.memberUids,
                    "mediaType" to mediaType,
                    "title" to message.mediaCaption.ifBlank {
                        if (mediaType == "video") "Shared video" else "Shared photo"
                    }.take(120),
                    "previewBase64" to message.mediaPreviewBase64,
                    "widthPx" to 0L,
                    "heightPx" to 0L,
                    "durationSec" to message.mediaDurationSec,
                    "sizeBytes" to 0L,
                    "mimeType" to if (mediaType == "video") "video/mp4" else "image/jpeg",
                    "source" to "chat_sync",
                    "favorite" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                msgRef,
                mapOf("syncedToGallery" to true, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun markMessagesRead(space: PairSpace, unreadFromPartner: List<ChatMessage>): Result<Unit> {
        if (unreadFromPartner.isEmpty()) return Result.success(Unit)
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            unreadFromPartner
                .filter { it.senderUid != uid && !it.readByPartner && it.id.isNotBlank() }
                .take(25)
                .forEach { msg ->
                    val ref = db.collection("spaces").document(space.spaceCode)
                        .collection("messages").document(msg.id)
                    batch.update(
                        ref,
                        mapOf("readByPartner" to true, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "spaces/${space.spaceCode}/messages")
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(spaceCode: String, messageId: String): Result<Unit> {
        val path = "spaces/$spaceCode/messages/$messageId"
        return try {
            requireUserId()
            db.collection("spaces").document(spaceCode)
                .collection("messages").document(messageId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Shared Gallery ---

    suspend fun addGalleryMedia(
        space: PairSpace,
        uploaderName: String,
        media: ProcessedMedia,
        source: String
    ): Result<Unit> {
        val path = "spaces/${space.spaceCode}/gallery/${media.mediaId}"
        return try {
            val uid = requireUserId()
            val validSource = if (source in listOf("manual", "chat_sync", "auto_sync")) source else "manual"
            db.collection("spaces").document(space.spaceCode)
                .collection("gallery").document(media.mediaId)
                .set(
                    mapOf(
                        "spaceId" to space.spaceCode,
                        "uploaderUid" to uid,
                        "uploaderName" to uploaderName.trim().take(60).ifBlank { "Member" },
                        "memberUids" to space.memberUids,
                        "mediaType" to media.mediaType.wire,
                        "title" to media.title.take(120),
                        "previewBase64" to media.previewBase64,
                        "widthPx" to media.widthPx.toLong(),
                        "heightPx" to media.heightPx.toLong(),
                        "durationSec" to media.durationSec.toLong(),
                        "sizeBytes" to media.sizeBytes,
                        "mimeType" to media.mimeType,
                        "source" to validSource,
                        "favorite" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleGalleryFavorite(spaceCode: String, item: GalleryItem): Result<Unit> {
        val path = "spaces/$spaceCode/gallery/${item.id}"
        return try {
            requireUserId()
            db.collection("spaces").document(spaceCode)
                .collection("gallery").document(item.id)
                .update(
                    mapOf(
                        "favorite" to !item.favorite,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun renameGalleryItem(spaceCode: String, mediaId: String, title: String): Result<Unit> {
        val path = "spaces/$spaceCode/gallery/$mediaId"
        return try {
            requireUserId()
            db.collection("spaces").document(spaceCode)
                .collection("gallery").document(mediaId)
                .update(
                    mapOf(
                        "title" to title.trim().take(120),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteGalleryItem(spaceCode: String, mediaId: String): Result<Unit> {
        val path = "spaces/$spaceCode/gallery/$mediaId"
        return try {
            requireUserId()
            db.collection("spaces").document(spaceCode)
                .collection("gallery").document(mediaId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun newMediaId(): String =
        db.collection("spaces").document().id
}
