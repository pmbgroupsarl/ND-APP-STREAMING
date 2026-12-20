package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.NdAiRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "NdAiViewModel"

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val text: String) : AiUiState
    data class Success(val text: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

class NdAiViewModel(
    private val aiRepository: NdAiRepository = NdAiRepository()
) : ViewModel() {

    private val _assistantState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val assistantState: StateFlow<AiUiState> = _assistantState.asStateFlow()

    private val _subtitleState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val subtitleState: StateFlow<AiUiState> = _subtitleState.asStateFlow()

    fun askAssistant(prompt: String, catalogSample: String) {
        if (prompt.isBlank()) return
        viewModelScope.launch {
            _assistantState.value = AiUiState.Loading
            try {
                val result = aiRepository.streamAssistantReply(
                    userPrompt = prompt.trim(),
                    catalogContext = catalogSample
                ) { partial ->
                    _assistantState.value = AiUiState.Streaming(partial)
                }
                if (result.isNotBlank()) {
                    _assistantState.value = AiUiState.Success(result)
                } else {
                    _assistantState.value = AiUiState.Error("L'assistant IA a renvoyé une réponse vide.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Assistant timed out", e)
                _assistantState.value = AiUiState.Error("Délai dépassé. Veuillez réessayer.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Assistant failed", e)
                _assistantState.value = AiUiState.Error(
                    e.localizedMessage ?: "Erreur de l'assistant IA."
                )
            }
        }
    }

    fun translateSubtitles(rawText: String, targetLang: String) {
        if (rawText.isBlank()) return
        viewModelScope.launch {
            _subtitleState.value = AiUiState.Loading
            try {
                val result = aiRepository.streamSubtitleTranslation(
                    rawSubtitleText = rawText.trim(),
                    targetLanguageCode = targetLang.ifBlank { "fr" }
                ) { partial ->
                    _subtitleState.value = AiUiState.Streaming(partial)
                }
                if (result.isNotBlank()) {
                    _subtitleState.value = AiUiState.Success(result)
                } else {
                    _subtitleState.value = AiUiState.Error("Traduction vide renvoyée par le modèle.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Subtitle translation timed out", e)
                _subtitleState.value = AiUiState.Error("Délai dépassé. Veuillez réessayer.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Subtitle translation failed", e)
                _subtitleState.value = AiUiState.Error(
                    e.localizedMessage ?: "Erreur lors de la traduction des sous-titres."
                )
            }
        }
    }
}
