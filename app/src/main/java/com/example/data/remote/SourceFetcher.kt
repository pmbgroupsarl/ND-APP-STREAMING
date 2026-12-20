package com.example.data.remote

import android.content.Context
import com.example.data.model.MediaType
import com.example.data.model.ParsedEpgProgram
import com.example.data.model.ParsedMediaItem
import com.example.data.parser.PlaylistParsers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class SourceFetcher(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val secretsPrefs by lazy {
        context.getSharedPreferences("nd_stream_local_credentials", Context.MODE_PRIVATE)
    }

    fun saveLocalPassword(sourceId: String, password: String) {
        secretsPrefs.edit().putString("pwd_$sourceId", password).apply()
    }

    fun getLocalPassword(sourceId: String): String =
        secretsPrefs.getString("pwd_$sourceId", "").orEmpty()

    fun clearLocalPassword(sourceId: String) {
        secretsPrefs.edit().remove("pwd_$sourceId").apply()
    }

    suspend fun fetchRemotePlaylist(
        url: String,
        userAgent: String
    ): Result<List<ParsedMediaItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url.trim())
                .header("User-Agent", userAgent.ifBlank { DEFAULT_USER_AGENT })
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Erreur serveur HTTP ${resp.code}")
                }
                val body = resp.body ?: throw IllegalStateException("Réponse vide du serveur")
                val hintName = url.substringBefore('?')
                body.byteStream().use { stream ->
                    PlaylistParsers.parseByExtension(hintName, stream)
                }
            }
        }
    }

    suspend fun fetchXmltv(
        epgUrl: String,
        userAgent: String
    ): Result<List<ParsedEpgProgram>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(epgUrl.trim())
                .header("User-Agent", userAgent.ifBlank { DEFAULT_USER_AGENT })
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Erreur EPG HTTP ${resp.code}")
                }
                val body = resp.body ?: throw IllegalStateException("Flux EPG vide")
                body.byteStream().use { stream ->
                    PlaylistParsers.parseXmltv(stream)
                }
            }
        }
    }

    suspend fun fetchXtreamCatalog(
        serverUrl: String,
        username: String,
        password: String,
        userAgent: String
    ): Result<List<ParsedMediaItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = serverUrl.trim().trimEnd('/')
            val encUser = URLEncoder.encode(username.trim(), "UTF-8")
            val encPass = URLEncoder.encode(password.trim(), "UTF-8")
            val results = mutableListOf<ParsedMediaItem>()

            // Live categories & streams
            val liveCatMap = fetchCategoryMap("$base/player_api.php?username=$encUser&password=$encPass&action=get_live_categories", userAgent)
            val liveJson = fetchJsonText("$base/player_api.php?username=$encUser&password=$encPass&action=get_live_streams", userAgent)
            val liveArray = JSONArray(liveJson)
            for (i in 0 until liveArray.length()) {
                val obj = liveArray.optJSONObject(i) ?: continue
                val id = obj.optString("stream_id")
                if (id.isBlank()) continue
                val name = obj.optString("name", "Chaîne $id")
                val catId = obj.optString("category_id")
                val logo = obj.optString("stream_icon").takeIf { it.isNotBlank() }
                val tvgId = obj.optString("epg_channel_id").takeIf { it.isNotBlank() }
                val catchup = obj.optInt("tv_archive_duration", 0)
                results.add(
                    ParsedMediaItem(
                        title = name.take(200),
                        streamUrl = "$base/live/$encUser/$encPass/$id.m3u8",
                        category = liveCatMap[catId] ?: "TV en Direct",
                        mediaType = MediaType.LIVE,
                        logoUrl = logo,
                        tvgId = tvgId,
                        catchupDays = catchup
                    )
                )
            }

            // VOD streams (optional — ignore if provider disables)
            runCatching {
                val vodCatMap = fetchCategoryMap("$base/player_api.php?username=$encUser&password=$encPass&action=get_vod_categories", userAgent)
                val vodArray = JSONArray(fetchJsonText("$base/player_api.php?username=$encUser&password=$encPass&action=get_vod_streams", userAgent))
                for (i in 0 until vodArray.length()) {
                    val obj = vodArray.optJSONObject(i) ?: continue
                    val id = obj.optString("stream_id")
                    if (id.isBlank()) continue
                    val ext = obj.optString("container_extension", "mp4").ifBlank { "mp4" }
                    results.add(
                        ParsedMediaItem(
                            title = obj.optString("name", "Film $id").take(200),
                            streamUrl = "$base/movie/$encUser/$encPass/$id.$ext",
                            category = vodCatMap[obj.optString("category_id")] ?: "Films",
                            mediaType = MediaType.VOD,
                            logoUrl = obj.optString("stream_icon").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }

            // Series (optional entry metadata)
            runCatching {
                val seriesCatMap = fetchCategoryMap("$base/player_api.php?username=$encUser&password=$encPass&action=get_series_categories", userAgent)
                val seriesArray = JSONArray(fetchJsonText("$base/player_api.php?username=$encUser&password=$encPass&action=get_series", userAgent))
                for (i in 0 until seriesArray.length()) {
                    val obj = seriesArray.optJSONObject(i) ?: continue
                    val id = obj.optString("series_id")
                    if (id.isBlank()) continue
                    results.add(
                        ParsedMediaItem(
                            title = obj.optString("name", "Série $id").take(200),
                            streamUrl = "$base/player_api.php?username=$encUser&password=$encPass&action=get_series_info&series_id=$id",
                            category = seriesCatMap[obj.optString("category_id")] ?: "Séries",
                            mediaType = MediaType.SERIES,
                            logoUrl = obj.optString("cover").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }

            results
        }
    }

    private fun fetchCategoryMap(url: String, userAgent: String): Map<String, String> = runCatching {
        val array = JSONArray(fetchJsonText(url, userAgent))
        buildMap {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("category_id")
                val name = obj.optString("category_name")
                if (id.isNotBlank() && name.isNotBlank()) put(id, name)
            }
        }
    }.getOrDefault(emptyMap())

    private fun fetchJsonText(url: String, userAgent: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent.ifBlank { DEFAULT_USER_AGENT })
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    companion object {
        const val DEFAULT_USER_AGENT = "NDStream/1.0 (Android; NewDynamicConstruct)"
        private val MAC_REGEX = Regex("^([0-9A-Fa-f]{2}[:\\-]){5}([0-9A-Fa-f]{2})$")

        fun isValidMacAddress(mac: String): Boolean = MAC_REGEX.matches(mac.trim())
    }
}
