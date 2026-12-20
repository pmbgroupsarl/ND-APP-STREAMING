package com.example.data.parser

import com.example.data.model.MediaType
import com.example.data.model.ParsedEpgProgram
import com.example.data.model.ParsedMediaItem
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

object PlaylistParsers {

    private val ATTR_REGEX = Regex("""([a-zA-Z0-9_-]+)="([^"]*)"""")

    private val SERIES_HINTS = listOf("serie", "série", "series", "season", "saison", "episode", "épisode", "s0", "s1", "s2")
    private val VOD_HINTS = listOf("vod", "movie", "film", "cinema", "cinéma", "4k movies", "bluray")
    private val VOD_EXT_REGEX = Regex("""\.(mp4|mkv|avi|mov|wmv|flv|webm)(\?.*)?$""", RegexOption.IGNORE_CASE)

    fun parseByExtension(fileName: String, inputStream: InputStream): List<ParsedMediaItem> {
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".xspf") -> parseXspf(inputStream)
            lower.endsWith(".json") -> parseJson(inputStream.bufferedReader().use { it.readText() })
            else -> parseM3u(inputStream)
        }
    }

    fun parseM3u(inputStream: InputStream): List<ParsedMediaItem> {
        val items = mutableListOf<ParsedMediaItem>()
        var pendingTitle: String? = null
        var pendingLogo: String? = null
        var pendingGroup = "Général"
        var pendingTvgId: String? = null
        var pendingCatchup = 0

        inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty()) return@forEach

                when {
                    line.startsWith("#EXTINF:", ignoreCase = true) -> {
                        val attrs = mutableMapOf<String, String>()
                        ATTR_REGEX.findAll(line).forEach { match ->
                            attrs[match.groupValues[1].lowercase(Locale.ROOT)] = match.groupValues[2].trim()
                        }
                        val commaIdx = line.lastIndexOf(',')
                        pendingTitle = if (commaIdx in 0 until line.length - 1) {
                            line.substring(commaIdx + 1).trim()
                        } else {
                            attrs["tvg-name"] ?: "Flux sans titre"
                        }
                        pendingLogo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() }
                        pendingGroup = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: "Général"
                        pendingTvgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() }
                        pendingCatchup = attrs["catchup-days"]?.toIntOrNull() ?: 0
                    }

                    line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                        val grp = line.substringAfter(':').trim()
                        if (grp.isNotBlank()) pendingGroup = grp
                    }

                    line.startsWith("#") -> {
                        // Ignore other directives
                    }

                    isPlayableUrl(line) -> {
                        val title = pendingTitle?.takeIf { it.isNotBlank() }
                            ?: line.substringAfterLast('/').substringBefore('?').ifBlank { "Flux IPTV" }
                        val mediaType = classifyMedia(title, pendingGroup, line)
                        items.add(
                            ParsedMediaItem(
                                title = title.take(200),
                                streamUrl = line.take(2000),
                                category = pendingGroup.take(100),
                                mediaType = mediaType,
                                logoUrl = pendingLogo,
                                tvgId = pendingTvgId,
                                catchupDays = pendingCatchup
                            )
                        )
                        pendingTitle = null
                        pendingLogo = null
                        pendingGroup = "Général"
                        pendingTvgId = null
                        pendingCatchup = 0
                    }
                }
            }
        }
        return items
    }

    fun parseXspf(inputStream: InputStream): List<ParsedMediaItem> {
        val items = mutableListOf<ParsedMediaItem>()
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(InputStreamReader(inputStream, Charsets.UTF_8))

        var inTrack = false
        var currentTag = ""
        var title = ""
        var location = ""
        var image: String? = null
        var category = "XSPF"

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.lowercase(Locale.ROOT)
                    if (tag == "track") {
                        inTrack = true
                        title = ""
                        location = ""
                        image = null
                        category = "XSPF"
                    } else if (inTrack) {
                        currentTag = tag
                    }
                }

                XmlPullParser.TEXT -> {
                    if (inTrack) {
                        val text = parser.text?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            when (currentTag) {
                                "title" -> title = text
                                "location" -> location = text
                                "image" -> image = text
                                "album", "annotation" -> category = text.take(100)
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val tag = parser.name.lowercase(Locale.ROOT)
                    if (tag == "track" && inTrack) {
                        if (isPlayableUrl(location)) {
                            val resolvedTitle = title.ifBlank { location.substringAfterLast('/').ifBlank { "Flux XSPF" } }
                            items.add(
                                ParsedMediaItem(
                                    title = resolvedTitle.take(200),
                                    streamUrl = location.take(2000),
                                    category = category.ifBlank { "XSPF" },
                                    mediaType = classifyMedia(resolvedTitle, category, location),
                                    logoUrl = image
                                )
                            )
                        }
                        inTrack = false
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }
        return items
    }

    fun parseJson(rawJson: String): List<ParsedMediaItem> {
        val trimmed = rawJson.trim()
        val array = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("channels")
                    ?: obj.optJSONArray("items")
                    ?: obj.optJSONArray("playlist")
                    ?: JSONArray()
            }
            else -> JSONArray()
        }

        val items = mutableListOf<ParsedMediaItem>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val url = obj.optString("url")
                .ifBlank { obj.optString("streamUrl") }
                .ifBlank { obj.optString("stream_url") }
                .trim()
            if (!isPlayableUrl(url)) continue
            val title = obj.optString("title")
                .ifBlank { obj.optString("name") }
                .ifBlank { "Flux ${i + 1}" }
                .trim()
            val category = obj.optString("category")
                .ifBlank { obj.optString("group") }
                .ifBlank { "JSON" }
                .trim()
            val explicitType = obj.optString("type").ifBlank { obj.optString("mediaType") }
            val mediaType = if (explicitType.isNotBlank()) {
                MediaType.fromRaw(explicitType)
            } else {
                classifyMedia(title, category, url)
            }
            val logo = obj.optString("logo")
                .ifBlank { obj.optString("logoUrl") }
                .ifBlank { obj.optString("icon") }
                .takeIf { it.isNotBlank() }
            val tvgId = obj.optString("tvgId").ifBlank { obj.optString("epgId") }.takeIf { it.isNotBlank() }

            items.add(
                ParsedMediaItem(
                    title = title.take(200),
                    streamUrl = url.take(2000),
                    category = category.take(100),
                    mediaType = mediaType,
                    logoUrl = logo,
                    tvgId = tvgId
                )
            )
        }
        return items
    }

    fun parseXmltv(inputStream: InputStream, maxEntries: Int = 2000): List<ParsedEpgProgram> {
        val programs = mutableListOf<ParsedEpgProgram>()
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(InputStreamReader(inputStream, Charsets.UTF_8))

        var inProgramme = false
        var channelId = ""
        var startMs = 0L
        var stopMs = 0L
        var title = ""
        var desc = ""
        var currentTag = ""

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && programs.size < maxEntries) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.lowercase(Locale.ROOT)
                    if (tag == "programme") {
                        inProgramme = true
                        channelId = parser.getAttributeValue(null, "channel").orEmpty()
                        startMs = parseXmltvDate(parser.getAttributeValue(null, "start"))
                        stopMs = parseXmltvDate(parser.getAttributeValue(null, "stop"))
                        title = ""
                        desc = ""
                    } else if (inProgramme) {
                        currentTag = tag
                    }
                }

                XmlPullParser.TEXT -> {
                    if (inProgramme) {
                        val txt = parser.text?.trim().orEmpty()
                        if (txt.isNotEmpty()) {
                            when (currentTag) {
                                "title" -> if (title.isEmpty()) title = txt
                                "desc" -> if (desc.isEmpty()) desc = txt
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val tag = parser.name.lowercase(Locale.ROOT)
                    if (tag == "programme" && inProgramme) {
                        if (channelId.isNotBlank() && title.isNotBlank() && stopMs > startMs) {
                            programs.add(
                                ParsedEpgProgram(
                                    channelId = channelId,
                                    title = title.take(160),
                                    description = desc.take(400),
                                    startEpochMs = startMs,
                                    stopEpochMs = stopMs
                                )
                            )
                        }
                        inProgramme = false
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }
        return programs
    }

    private fun parseXmltvDate(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val cleaned = raw.trim().replace(" ", "")
        return try {
            val fmt = if (cleaned.length >= 19) {
                SimpleDateFormat("yyyyMMddHHmmssZ", Locale.US)
            } else {
                SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
            }
            fmt.parse(cleaned)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    private fun classifyMedia(title: String, group: String, url: String): MediaType {
        val hay = "$group $title".lowercase(Locale.ROOT)
        if (SERIES_HINTS.any { it in hay } || url.contains("/series/", ignoreCase = true)) {
            return MediaType.SERIES
        }
        if (VOD_HINTS.any { it in hay } || url.contains("/movie/", ignoreCase = true) || VOD_EXT_REGEX.containsMatchIn(url)) {
            return MediaType.VOD
        }
        return MediaType.LIVE
    }

    fun isPlayableUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("rtsp://") ||
            lower.startsWith("rtmp://") ||
            lower.startsWith("udp://") ||
            lower.startsWith("content://")
    }
}
