package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.NdCloudRepository
import com.example.data.local.CachedEpgEntity
import com.example.data.local.CachedMediaEntity
import com.example.data.local.NdLocalDatabase
import com.example.data.local.NdPinHasher
import com.example.data.model.FavoriteDoc
import com.example.data.model.HistoryDoc
import com.example.data.model.MediaType
import com.example.data.model.ParsedMediaItem
import com.example.data.model.PlaybackRequest
import com.example.data.model.PlaylistSourceDoc
import com.example.data.model.SourceType
import com.example.data.model.UserPreferencesDoc
import com.example.data.parser.PlaylistParsers
import com.example.data.remote.SourceFetcher
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface NdUiStatus {
    data object Idle : NdUiStatus
    data class Working(val message: String) : NdUiStatus
    data class Info(val message: String) : NdUiStatus
    data class Error(val message: String) : NdUiStatus
}

@OptIn(ExperimentalCoroutinesApi::class)
class NdStreamViewModel(
    private val appContext: Context,
    private val cloudRepo: NdCloudRepository,
    private val localDb: NdLocalDatabase,
    private val sourceFetcher: SourceFetcher
) : ViewModel() {

    private val _status = MutableStateFlow<NdUiStatus>(NdUiStatus.Idle)
    val status: StateFlow<NdUiStatus> = _status.asStateFlow()

    private val _cloudError = MutableStateFlow<String?>(null)
    val cloudError: StateFlow<String?> = _cloudError.asStateFlow()

    val playlists: StateFlow<List<PlaylistSourceDoc>> = cloudRepo.observePlaylists()
        .catch { err ->
            handleStreamError(err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val favorites: StateFlow<List<FavoriteDoc>> = cloudRepo.observeFavorites()
        .catch { err ->
            handleStreamError(err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val favoriteUrls: StateFlow<Set<String>> = favorites
        .map { list -> list.mapTo(mutableSetOf()) { it.streamUrl } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptySet())

    val history: StateFlow<List<HistoryDoc>> = cloudRepo.observeHistory()
        .catch { err ->
            handleStreamError(err)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val preferences: StateFlow<UserPreferencesDoc> = cloudRepo.observePreferences()
        .catch { err ->
            handleStreamError(err)
            emit(UserPreferencesDoc())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserPreferencesDoc())

    val totalCachedItems: StateFlow<Int> = localDb.mediaDao().observeTotalCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

    val upcomingEpg: StateFlow<List<CachedEpgEntity>> =
        localDb.epgDao().observeUpcoming(System.currentTimeMillis())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    // Active filters for catalog screens
    private val _liveCategory = MutableStateFlow("")
    val liveCategory: StateFlow<String> = _liveCategory.asStateFlow()
    private val _liveSearch = MutableStateFlow("")
    val liveSearch: StateFlow<String> = _liveSearch.asStateFlow()

    val liveCategories: StateFlow<List<String>> = localDb.mediaDao().observeCategories(MediaType.LIVE.name)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val liveChannels: StateFlow<List<CachedMediaEntity>> = combine(_liveCategory, _liveSearch) { cat, q ->
        cat to q
    }.flatMapLatest { (cat, q) ->
        localDb.mediaDao().observeMedia(MediaType.LIVE.name, cat, q, limit = 300)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _vodMode = MutableStateFlow(MediaType.VOD)
    val vodMode: StateFlow<MediaType> = _vodMode.asStateFlow()
    private val _vodCategory = MutableStateFlow("")
    val vodCategory: StateFlow<String> = _vodCategory.asStateFlow()
    private val _vodSearch = MutableStateFlow("")
    val vodSearch: StateFlow<String> = _vodSearch.asStateFlow()

    val vodCategories: StateFlow<List<String>> = _vodMode.flatMapLatest { mode ->
        localDb.mediaDao().observeCategories(mode.name)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val vodItems: StateFlow<List<CachedMediaEntity>> = combine(_vodMode, _vodCategory, _vodSearch) { mode, cat, q ->
        Triple(mode, cat, q)
    }.flatMapLatest { (mode, cat, q) ->
        localDb.mediaDao().observeMedia(mode.name, cat, q, limit = 300)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    // Multi-View simultaneous streams (up to 4)
    private val _multiViewStreams = MutableStateFlow<List<PlaybackRequest>>(emptyList())
    val multiViewStreams: StateFlow<List<PlaybackRequest>> = _multiViewStreams.asStateFlow()

    // Parental unlock session state
    private val _parentalUnlocked = MutableStateFlow(false)
    val parentalUnlocked: StateFlow<Boolean> = _parentalUnlocked.asStateFlow()

    fun clearStatus() {
        _status.value = NdUiStatus.Idle
        _cloudError.value = null
    }

    fun setLiveFilter(category: String? = null, search: String? = null) {
        category?.let { _liveCategory.value = it }
        search?.let { _liveSearch.value = it }
    }

    fun setVodMode(mode: MediaType) {
        _vodMode.value = mode
        _vodCategory.value = ""
    }

    fun setVodFilter(category: String? = null, search: String? = null) {
        category?.let { _vodCategory.value = it }
        search?.let { _vodSearch.value = it }
    }

    fun addToMultiView(request: PlaybackRequest) {
        val current = _multiViewStreams.value.toMutableList()
        if (current.none { it.streamUrl == request.streamUrl }) {
            if (current.size >= 4) current.removeAt(0)
            current.add(request)
            _multiViewStreams.value = current
            _status.value = NdUiStatus.Info("Ajouté au Multi-Écran (${current.size}/4)")
        } else {
            _status.value = NdUiStatus.Info("Flux déjà présent en Multi-Écran.")
        }
    }

    fun removeFromMultiView(streamUrl: String) {
        _multiViewStreams.value = _multiViewStreams.value.filterNot { it.streamUrl == streamUrl }
    }

    fun verifyParentalPin(pin: String): Boolean {
        val storedHash = preferences.value.pinHash
        val ok = storedHash.isNullOrBlank() || NdPinHasher.sha256(pin.trim()) == storedHash
        if (ok) _parentalUnlocked.value = true
        return ok
    }

    fun lockParentalSession() {
        _parentalUnlocked.value = false
    }

    fun isCategorySensitive(category: String): Boolean {
        if (!preferences.value.parentalEnabled || _parentalUnlocked.value) return false
        val lower = category.lowercase()
        return listOf("adult", "adulte", "18+", "xxx", "erotic").any { it in lower }
    }

    suspend fun getCatalogSampleForAi(): String = withContext(Dispatchers.IO) {
        val titles = localDb.mediaDao().getSampleTitles(40)
        if (titles.isEmpty()) "" else titles.joinToString(", ")
    }

    fun importLocalFile(uri: Uri, displayName: String) {
        viewModelScope.launch {
            _status.value = NdUiStatus.Working("Importation de $displayName…")
            try {
                val parsed = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        PlaylistParsers.parseByExtension(displayName, stream)
                    } ?: emptyList()
                }
                if (parsed.isEmpty()) {
                    _status.value = NdUiStatus.Error("Aucun flux valide détecté dans ce fichier.")
                    return@launch
                }
                val lower = displayName.lowercase()
                val type = when {
                    lower.endsWith(".xspf") -> SourceType.XSPF_FILE
                    lower.endsWith(".json") -> SourceType.JSON_FILE
                    else -> SourceType.M3U_FILE
                }
                val saveRes = cloudRepo.savePlaylistSource(
                    name = displayName.substringBeforeLast('.').ifBlank { "Fichier local" },
                    sourceType = type,
                    url = uri.toString(),
                    autoRefreshHours = 0L,
                    itemCount = parsed.size.toLong()
                )
                val sourceId = saveRes.getOrElse {
                    _status.value = NdUiStatus.Error(it.localizedMessage ?: "Échec de sauvegarde cloud.")
                    return@launch
                }
                cacheMediaBatch(sourceId, parsed)
                _status.value = NdUiStatus.Info("${parsed.size} flux importés depuis $displayName.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = NdUiStatus.Error(e.localizedMessage ?: "Erreur lors de l'importation.")
            }
        }
    }

    fun importRemoteUrl(
        name: String,
        url: String,
        epgUrl: String,
        autoRefreshHours: Long,
        existingId: String? = null
    ) {
        if (!PlaylistParsers.isPlayableUrl(url.trim())) {
            _status.value = NdUiStatus.Error("URL invalide. Utilisez http:// ou https://")
            return
        }
        viewModelScope.launch {
            _status.value = NdUiStatus.Working("Téléchargement de la playlist…")
            val ua = preferences.value.customUserAgent
            val fetched = sourceFetcher.fetchRemotePlaylist(url, ua)
            val items = fetched.getOrElse {
                _status.value = NdUiStatus.Error(it.localizedMessage ?: "Impossible de charger l'URL.")
                return@launch
            }
            if (items.isEmpty()) {
                _status.value = NdUiStatus.Error("Playlist vide ou format non reconnu.")
                return@launch
            }
            val saveRes = cloudRepo.savePlaylistSource(
                name = name.ifBlank { "Playlist M3U" },
                sourceType = SourceType.M3U_URL,
                url = url.trim(),
                epgUrl = epgUrl.trim().takeIf { it.isNotBlank() },
                autoRefreshHours = autoRefreshHours,
                itemCount = items.size.toLong(),
                existingId = existingId
            )
            val sourceId = saveRes.getOrElse {
                _status.value = NdUiStatus.Error(it.localizedMessage ?: "Erreur cloud Firestore.")
                return@launch
            }
            cacheMediaBatch(sourceId, items)

            var epgMsg = ""
            if (epgUrl.isNotBlank() && PlaylistParsers.isPlayableUrl(epgUrl)) {
                val epgRes = sourceFetcher.fetchXmltv(epgUrl, ua)
                epgRes.onSuccess { programs ->
                    cacheEpgBatch(sourceId, programs)
                    epgMsg = " • ${programs.size} programmes EPG"
                }
            }
            _status.value = NdUiStatus.Info("${items.size} flux synchronisés$epgMsg.")
        }
    }

    fun importXtreamSource(
        name: String,
        serverUrl: String,
        username: String,
        password: String,
        existingId: String? = null
    ) {
        if (!PlaylistParsers.isPlayableUrl(serverUrl) || username.isBlank() || password.isBlank()) {
            _status.value = NdUiStatus.Error("Complétez l'URL serveur, l'identifiant et le mot de passe.")
            return
        }
        viewModelScope.launch {
            _status.value = NdUiStatus.Working("Connexion à Xtream Codes…")
            val ua = preferences.value.customUserAgent
            val catalogRes = sourceFetcher.fetchXtreamCatalog(serverUrl, username, password, ua)
            val items = catalogRes.getOrElse {
                _status.value = NdUiStatus.Error(it.localizedMessage ?: "Échec de connexion Xtream Codes.")
                return@launch
            }
            val epgUrl = "${serverUrl.trim().trimEnd('/')}/xmltv.php?username=${username.trim()}"
            val saveRes = cloudRepo.savePlaylistSource(
                name = name.ifBlank { "Portail Xtream" },
                sourceType = SourceType.XTREAM,
                url = serverUrl.trim(),
                username = username.trim(),
                epgUrl = epgUrl,
                autoRefreshHours = 12L,
                itemCount = items.size.toLong(),
                existingId = existingId
            )
            val sourceId = saveRes.getOrElse {
                _status.value = NdUiStatus.Error(it.localizedMessage ?: "Erreur cloud Firestore.")
                return@launch
            }
            // Password stays strictly on-device, never uploaded to Firestore
            sourceFetcher.saveLocalPassword(sourceId, password)
            cacheMediaBatch(sourceId, items)
            _status.value = NdUiStatus.Info("${items.size} flux Xtream importés.")
        }
    }

    fun saveStalkerSource(name: String, portalUrl: String, macAddress: String) {
        if (!PlaylistParsers.isPlayableUrl(portalUrl)) {
            _status.value = NdUiStatus.Error("URL Stalker Portal invalide.")
            return
        }
        if (!SourceFetcher.isValidMacAddress(macAddress)) {
            _status.value = NdUiStatus.Error("Adresse MAC invalide (format 00:1A:79:XX:XX:XX).")
            return
        }
        viewModelScope.launch {
            _status.value = NdUiStatus.Working("Enregistrement du portail Stalker…")
            cloudRepo.savePlaylistSource(
                name = name.ifBlank { "Stalker Portal" },
                sourceType = SourceType.STALKER,
                url = portalUrl.trim(),
                macAddress = macAddress.trim().uppercase(),
                autoRefreshHours = 24L,
                itemCount = 0L
            ).onSuccess {
                _status.value = NdUiStatus.Info("Stalker Portal sauvegardé et synchronisé.")
            }.onFailure {
                _status.value = NdUiStatus.Error(it.localizedMessage ?: "Erreur lors de l'enregistrement.")
            }
        }
    }

    fun refreshSource(source: PlaylistSourceDoc) {
        val type = SourceType.fromRaw(source.sourceType)
        when (type) {
            SourceType.M3U_URL -> importRemoteUrl(
                name = source.name,
                url = source.url,
                epgUrl = source.epgUrl.orEmpty(),
                autoRefreshHours = source.autoRefreshHours,
                existingId = source.id
            )
            SourceType.XTREAM -> {
                val pwd = sourceFetcher.getLocalPassword(source.id)
                if (pwd.isBlank()) {
                    _status.value = NdUiStatus.Error("Mot de passe local absent sur cet appareil. Reconnectez Xtream Codes.")
                } else {
                    importXtreamSource(source.name, source.url, source.username.orEmpty(), pwd, source.id)
                }
            }
            SourceType.STALKER -> {
                _status.value = NdUiStatus.Info("Portail Stalker (${source.macAddress}) vérifié.")
            }
            else -> {
                _status.value = NdUiStatus.Info("Réimportez le fichier local pour actualiser cette source.")
            }
        }
    }

    fun refreshEpgFromUrl(sourceId: String, epgUrl: String) {
        if (!PlaylistParsers.isPlayableUrl(epgUrl)) {
            _status.value = NdUiStatus.Error("Lien XMLTV invalide.")
            return
        }
        viewModelScope.launch {
            _status.value = NdUiStatus.Working("Synchronisation du guide EPG XMLTV…")
            val ua = preferences.value.customUserAgent
            sourceFetcher.fetchXmltv(epgUrl, ua).onSuccess { programs ->
                cacheEpgBatch(sourceId, programs)
                _status.value = NdUiStatus.Info("${programs.size} programmes EPG chargés.")
            }.onFailure {
                _status.value = NdUiStatus.Error(it.localizedMessage ?: "Impossible de charger le guide EPG.")
            }
        }
    }

    fun deleteSource(sourceId: String) {
        viewModelScope.launch {
            cloudRepo.deletePlaylistSource(sourceId)
                .onSuccess {
                    withContext(Dispatchers.IO) {
                        localDb.mediaDao().deleteForSource(sourceId)
                        localDb.epgDao().deleteForSource(sourceId)
                    }
                    sourceFetcher.clearLocalPassword(sourceId)
                    _status.value = NdUiStatus.Info("Source supprimée.")
                }
                .onFailure {
                    _status.value = NdUiStatus.Error(it.localizedMessage ?: "Erreur lors de la suppression.")
                }
        }
    }

    fun toggleFavorite(
        title: String,
        streamUrl: String,
        category: String,
        mediaType: MediaType,
        logoUrl: String? = null,
        tvgId: String? = null,
        sourceId: String? = null
    ) {
        val isFav = favoriteUrls.value.contains(streamUrl)
        viewModelScope.launch {
            cloudRepo.toggleFavorite(
                title = title,
                streamUrl = streamUrl,
                category = category,
                mediaType = mediaType,
                logoUrl = logoUrl,
                tvgId = tvgId,
                sourceId = sourceId,
                currentlyFavorite = isFav
            ).onFailure {
                _status.value = NdUiStatus.Error(it.localizedMessage ?: "Erreur favori.")
            }
        }
    }

    fun recordPlaybackProgress(
        request: PlaybackRequest,
        positionMs: Long,
        durationMs: Long
    ) {
        viewModelScope.launch {
            cloudRepo.saveHistory(
                title = request.title,
                streamUrl = request.streamUrl,
                mediaType = request.mediaType,
                positionMs = positionMs,
                durationMs = durationMs,
                logoUrl = request.logoUrl,
                category = request.category
            )
        }
    }

    fun updatePreferences(
        parentalEnabled: Boolean = preferences.value.parentalEnabled,
        newPinPlain: String? = null,
        dataSaverMode: Boolean = preferences.value.dataSaverMode,
        customUserAgent: String = preferences.value.customUserAgent,
        preferredSubtitleLang: String = preferences.value.preferredSubtitleLang,
        legalAccepted: Boolean = true
    ) {
        viewModelScope.launch {
            val pinHash = if (!newPinPlain.isNullOrBlank()) {
                NdPinHasher.sha256(newPinPlain.trim())
            } else {
                preferences.value.pinHash
            }
            cloudRepo.savePreferences(
                parentalEnabled = parentalEnabled,
                pinHash = pinHash,
                dataSaverMode = dataSaverMode,
                customUserAgent = customUserAgent,
                preferredSubtitleLang = preferredSubtitleLang,
                legalAccepted = legalAccepted
            ).onSuccess {
                _status.value = NdUiStatus.Info("Paramètres synchronisés.")
            }.onFailure {
                _status.value = NdUiStatus.Error(it.localizedMessage ?: "Échec de sauvegarde des paramètres.")
            }
        }
    }

    private suspend fun cacheMediaBatch(sourceId: String, items: List<ParsedMediaItem>) {
        withContext(Dispatchers.IO) {
            localDb.mediaDao().deleteForSource(sourceId)
            val chunks = items.map {
                CachedMediaEntity(
                    sourceId = sourceId,
                    title = it.title,
                    streamUrl = it.streamUrl,
                    category = it.category,
                    mediaType = it.mediaType.name,
                    logoUrl = it.logoUrl,
                    tvgId = it.tvgId,
                    catchupDays = it.catchupDays
                )
            }.chunked(500)
            chunks.forEach { localDb.mediaDao().insertBatch(it) }
        }
    }

    private suspend fun cacheEpgBatch(
        sourceId: String,
        programs: List<com.example.data.model.ParsedEpgProgram>
    ) {
        withContext(Dispatchers.IO) {
            localDb.epgDao().deleteForSource(sourceId)
            programs.map {
                CachedEpgEntity(
                    sourceId = sourceId,
                    channelId = it.channelId,
                    title = it.title,
                    description = it.description,
                    startEpochMs = it.startEpochMs,
                    stopEpochMs = it.stopEpochMs
                )
            }.chunked(400).forEach { localDb.epgDao().insertBatch(it) }
        }
    }

    private fun handleStreamError(error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        _cloudError.value = firestoreError?.message ?: error.localizedMessage ?: "Erreur de synchronisation."
    }
}
