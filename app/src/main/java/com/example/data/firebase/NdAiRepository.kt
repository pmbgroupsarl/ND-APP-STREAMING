package com.example.data.firebase

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "NdAiRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class NdAiRepository {

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content { text(systemPrompt) }
    )

    private val assistantSystemPrompt = """
        Tu es l'assistant multimédia intelligent de l'application ND Stream éditée par NEW DYNAMIC CONSTRUCT.
        Réponds toujours en français de manière claire, concise, élégante et utile.
        Aide l'utilisateur à trouver des chaînes, films ou séries selon son catalogue importé et ses préférences,
        à configurer ses playlists M3U/M3U8/XSPF/JSON, Xtream Codes, Stalker Portal, l'EPG XMLTV ou le lecteur Media3.
        Ne fournis jamais de liens IPTV piratés ou illégaux. Rappelle que ND Stream est un lecteur neutre.
    """.trimIndent()

    private val subtitleSystemPrompt = """
        Tu es un moteur de traduction et d'adaptation de sous-titres en temps réel intégré à ND Stream.
        Traduis fidèlement le texte ou les blocs SRT fournis vers la langue cible demandée.
        Si des timecodes SRT sont présents, conserve-les exactement à l'identique.
        Renvoie uniquement la traduction prête à l'affichage sans commentaire superflu.
    """.trimIndent()

    private val primaryAssistantModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW, assistantSystemPrompt)
    }

    private val fallbackAssistantModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, assistantSystemPrompt)
    }

    private val primarySubtitleModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW, subtitleSystemPrompt)
    }

    private val fallbackSubtitleModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, subtitleSystemPrompt)
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamAssistantReply(
        userPrompt: String,
        catalogContext: String,
        onChunk: (String) -> Unit
    ): String {
        val enrichedPrompt = buildString {
            if (catalogContext.isNotBlank()) {
                appendLine("Échantillon du catalogue importé par l'utilisateur :")
                appendLine(catalogContext)
                appendLine()
            }
            appendLine("Demande de l'utilisateur : $userPrompt")
        }
        return runWithFallback(primaryAssistantModel, fallbackAssistantModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(enrichedPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun streamSubtitleTranslation(
        rawSubtitleText: String,
        targetLanguageCode: String,
        onChunk: (String) -> Unit
    ): String {
        val prompt = "Langue cible : $targetLanguageCode\n\nTexte / sous-titres à traduire :\n$rawSubtitleText"
        return runWithFallback(primarySubtitleModel, fallbackSubtitleModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString()
        }
    }
}
