package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class MediaType(val labelFr: String) {
    LIVE("TV en Direct"),
    VOD("Films (VOD)"),
    SERIES("Séries");

    companion object {
        fun fromRaw(raw: String?): MediaType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LIVE
    }
}

enum class SourceType(val labelFr: String) {
    M3U_URL("URL M3U / M3U8"),
    M3U_FILE("Fichier M3U / M3U8"),
    XSPF_FILE("Fichier XSPF"),
    JSON_FILE("Fichier JSON"),
    XTREAM("API Xtream Codes"),
    STALKER("Stalker Portal");

    companion object {
        fun fromRaw(raw: String?): SourceType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: M3U_URL
    }
}

@Keep
@IgnoreExtraProperties
data class PlaylistSourceDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val sourceType: String = SourceType.M3U_URL.name,
    val url: String = "",
    val username: String? = null,
    val macAddress: String? = null,
    val epgUrl: String? = null,
    val autoRefreshHours: Long = 12L,
    val itemCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FavoriteDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val streamUrl: String = "",
    val category: String = "",
    val mediaType: String = MediaType.LIVE.name,
    val logoUrl: String? = null,
    val tvgId: String? = null,
    val sourceId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class HistoryDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val streamUrl: String = "",
    val mediaType: String = MediaType.LIVE.name,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val logoUrl: String? = null,
    val category: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserPreferencesDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val parentalEnabled: Boolean = false,
    val pinHash: String? = null,
    val dataSaverMode: Boolean = false,
    val customUserAgent: String = "NDStream/1.0 (Android; NewDynamicConstruct)",
    val preferredSubtitleLang: String = "fr",
    val legalAccepted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class PlaybackRequest(
    val title: String,
    val streamUrl: String,
    val mediaType: MediaType = MediaType.LIVE,
    val logoUrl: String? = null,
    val category: String = "Lecture rapide",
    val tvgId: String? = null,
    val sourceId: String? = null,
    val startPositionMs: Long = 0L
)

data class ParsedMediaItem(
    val title: String,
    val streamUrl: String,
    val category: String,
    val mediaType: MediaType,
    val logoUrl: String? = null,
    val tvgId: String? = null,
    val catchupDays: Int = 0
)

data class ParsedEpgProgram(
    val channelId: String,
    val title: String,
    val description: String,
    val startEpochMs: Long,
    val stopEpochMs: Long
)
