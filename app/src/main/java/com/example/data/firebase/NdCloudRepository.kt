package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.FavoriteDoc
import com.example.data.model.HistoryDoc
import com.example.data.model.MediaType
import com.example.data.model.PlaylistSourceDoc
import com.example.data.model.SourceType
import com.example.data.model.UserPreferencesDoc
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class NdCloudRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("Connexion Google requise pour la synchronisation cloud.")
        }
        return uid
    }

    private fun safeIdFromUrl(url: String): String {
        val hash = url.trim().hashCode().toUInt().toString(16)
        return "item_$hash"
    }

    fun observePlaylists(): Flow<List<PlaylistSourceDoc>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/playlists"
        emitAll(
            db.collection("users").document(uid).collection("playlists")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        PlaylistSourceDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error -> logAndRethrow(error, OperationType.LIST, path, uid) }
        )
    }

    suspend fun savePlaylistSource(
        name: String,
        sourceType: SourceType,
        url: String,
        username: String? = null,
        macAddress: String? = null,
        epgUrl: String? = null,
        autoRefreshHours: Long = 12L,
        itemCount: Long = 0L,
        existingId: String? = null
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/playlists"
        return try {
            val uid = requireUserId()
            val col = db.collection("users").document(uid).collection("playlists")
            val docRef = if (!existingId.isNullOrBlank()) col.document(existingId) else col.document()
            docPath = docRef.path

            val safeName = name.trim().take(120).ifBlank { "Playlist ND" }
            val safeUrl = url.trim().take(2000)
            val safeRefresh = autoRefreshHours.coerceIn(0L, 168L)
            val safeCount = itemCount.coerceIn(0L, 500_000L)

            if (!existingId.isNullOrBlank()) {
                val updates = mutableMapOf<String, Any?>(
                    "name" to safeName,
                    "url" to safeUrl,
                    "autoRefreshHours" to safeRefresh,
                    "itemCount" to safeCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                username?.trim()?.take(200)?.takeIf { it.isNotEmpty() }?.let { updates["username"] = it }
                macAddress?.trim()?.take(40)?.takeIf { it.isNotEmpty() }?.let { updates["macAddress"] = it }
                epgUrl?.trim()?.take(2000)?.takeIf { it.isNotEmpty() }?.let { updates["epgUrl"] = it }
                docRef.update(updates.filterValues { it != null }).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "name" to safeName,
                    "sourceType" to sourceType.name,
                    "url" to safeUrl,
                    "username" to username?.trim()?.take(200)?.takeIf { it.isNotEmpty() },
                    "macAddress" to macAddress?.trim()?.take(40)?.takeIf { it.isNotEmpty() },
                    "epgUrl" to epgUrl?.trim()?.take(2000)?.takeIf { it.isNotEmpty() },
                    "autoRefreshHours" to safeRefresh,
                    "itemCount" to safeCount,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updatePlaylistItemCount(playlistId: String, itemCount: Long): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/playlists/$playlistId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("playlists").document(playlistId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "itemCount" to itemCount.coerceIn(0L, 500_000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePlaylistSource(playlistId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/playlists/$playlistId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("playlists").document(playlistId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeFavorites(): Flow<List<FavoriteDoc>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/favorites"
        emitAll(
            db.collection("users").document(uid).collection("favorites")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        FavoriteDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error -> logAndRethrow(error, OperationType.LIST, path, uid) }
        )
    }

    suspend fun toggleFavorite(
        title: String,
        streamUrl: String,
        category: String,
        mediaType: MediaType,
        logoUrl: String? = null,
        tvgId: String? = null,
        sourceId: String? = null,
        currentlyFavorite: Boolean
    ): Result<Unit> {
        val favId = safeIdFromUrl(streamUrl)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/favorites/$favId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("favorites").document(favId)
            docPath = docRef.path
            if (currentlyFavorite) {
                docRef.delete().await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "title" to title.trim().take(200).ifBlank { "Flux favori" },
                    "streamUrl" to streamUrl.trim().take(2000),
                    "category" to category.trim().take(100),
                    "mediaType" to mediaType.name,
                    "logoUrl" to logoUrl?.trim()?.take(2000)?.takeIf { it.isNotEmpty() },
                    "tvgId" to tvgId?.trim()?.take(150)?.takeIf { it.isNotEmpty() },
                    "sourceId" to sourceId?.trim()?.take(128)?.takeIf { it.isNotEmpty() },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeHistory(): Flow<List<HistoryDoc>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/history"
        emitAll(
            db.collection("users").document(uid).collection("history")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(30)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        HistoryDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error -> logAndRethrow(error, OperationType.LIST, path, uid) }
        )
    }

    suspend fun saveHistory(
        title: String,
        streamUrl: String,
        mediaType: MediaType,
        positionMs: Long,
        durationMs: Long,
        logoUrl: String? = null,
        category: String? = null
    ): Result<Unit> {
        val histId = safeIdFromUrl(streamUrl)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/history/$histId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("history").document(histId)
            docPath = docRef.path
            val existing = docRef.get().await()
            val safePos = positionMs.coerceIn(0L, 864_000_000L)
            val safeDur = durationMs.coerceIn(0L, 864_000_000L)
            if (existing.exists()) {
                val updates = mutableMapOf<String, Any?>(
                    "title" to title.trim().take(200).ifBlank { "Flux" },
                    "streamUrl" to streamUrl.trim().take(2000),
                    "mediaType" to mediaType.name,
                    "positionMs" to safePos,
                    "durationMs" to safeDur,
                    "logoUrl" to logoUrl?.trim()?.take(2000)?.takeIf { it.isNotEmpty() },
                    "category" to category?.trim()?.take(100)?.takeIf { it.isNotEmpty() },
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updates).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "title" to title.trim().take(200).ifBlank { "Flux" },
                    "streamUrl" to streamUrl.trim().take(2000),
                    "mediaType" to mediaType.name,
                    "positionMs" to safePos,
                    "durationMs" to safeDur,
                    "logoUrl" to logoUrl?.trim()?.take(2000)?.takeIf { it.isNotEmpty() },
                    "category" to category?.trim()?.take(100)?.takeIf { it.isNotEmpty() },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observePreferences(): Flow<UserPreferencesDoc> = flow {
        val uid = requireUserId()
        val path = "users/$uid/preferences/settings"
        emitAll(
            db.collection("users").document(uid).collection("preferences").document("settings")
                .snapshots()
                .map { snap ->
                    snap.toObject(
                        UserPreferencesDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: UserPreferencesDoc(userId = uid)
                }
                .catch { error -> logAndRethrow(error, OperationType.GET, path, uid) }
        )
    }

    suspend fun savePreferences(
        parentalEnabled: Boolean,
        pinHash: String?,
        dataSaverMode: Boolean,
        customUserAgent: String,
        preferredSubtitleLang: String,
        legalAccepted: Boolean
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/preferences/settings"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("preferences").document("settings")
            docPath = docRef.path
            val existing = docRef.get().await()
            val safeUa = customUserAgent.trim().take(300)
                .ifBlank { "NDStream/1.0 (Android; NewDynamicConstruct)" }
            val safeLang = preferredSubtitleLang.trim().take(20).ifBlank { "fr" }
            if (existing.exists()) {
                val updates = mutableMapOf<String, Any?>(
                    "parentalEnabled" to parentalEnabled,
                    "dataSaverMode" to dataSaverMode,
                    "customUserAgent" to safeUa,
                    "preferredSubtitleLang" to safeLang,
                    "legalAccepted" to legalAccepted,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                pinHash?.take(128)?.takeIf { it.isNotEmpty() }?.let { updates["pinHash"] = it }
                docRef.update(updates.filterValues { it != null }).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "parentalEnabled" to parentalEnabled,
                    "pinHash" to pinHash?.take(128)?.takeIf { it.isNotEmpty() },
                    "dataSaverMode" to dataSaverMode,
                    "customUserAgent" to safeUa,
                    "preferredSubtitleLang" to safeLang,
                    "legalAccepted" to legalAccepted,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private fun logAndRethrow(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String
    ): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val toLog = firestoreError ?: (error as? Exception)
        if (toLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, operationType, path)
        }
        throw error
    }
}
