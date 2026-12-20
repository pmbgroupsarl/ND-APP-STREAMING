package com.example.ui.screens

import android.app.PictureInPictureParams
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.model.PlaybackRequest
import com.example.ui.AiUiState
import com.example.ui.auth.findActivity

private val ASPECT_MODES = listOf(
    AspectRatioFrameLayout.RESIZE_MODE_FIT to "Ajuster",
    AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH to "16:9",
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom",
    AspectRatioFrameLayout.RESIZE_MODE_FILL to "4:3"
)

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    request: PlaybackRequest,
    userAgent: String,
    dataSaverMode: Boolean,
    isFavorite: Boolean,
    subtitleAiState: AiUiState,
    preferredSubtitleLang: String,
    onToggleFavorite: () -> Unit,
    onTranslateCue: (rawText: String, targetLang: String) -> Unit,
    onSaveProgress: (positionMs: Long, durationMs: Long) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var aspectIndex by remember { mutableIntStateOf(0) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var isBuffering by remember { mutableStateOf(true) }
    var showAiSubtitleDialog by remember { mutableStateOf(false) }
    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var gestureBrightness by remember {
        mutableFloatStateOf(activity?.window?.attributes?.screenBrightness?.takeIf { it > 0f } ?: 0.6f)
    }

    val trackSelector = remember {
        DefaultTrackSelector(context).apply {
            if (dataSaverMode) {
                setParameters(
                    buildUponParameters()
                        .setMaxVideoSize(1280, 720)
                        .setMaxVideoBitrate(2_500_000)
                )
            }
        }
    }

    val player = remember(request.streamUrl) {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent.ifBlank { "NDStream/1.0 (Android)" })
            .setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(context)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(request.streamUrl))
                if (request.startPositionMs > 0L) seekTo(request.startPositionMs)
                prepare()
                playWhenReady = true
            }
    }

    // External .srt / .ass subtitle picker via SAF
    val subtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val mime = if (uri.toString().endsWith(".ass", true)) MimeTypes.TEXT_SSA else MimeTypes.APPLICATION_SUBRIP
            val subConfig = MediaItem.SubtitleConfiguration.Builder(uri)
                .setMimeType(mime)
                .setLanguage(preferredSubtitleLang)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            val pos = player.currentPosition
            player.setMediaItem(
                MediaItem.Builder()
                    .setUri(request.streamUrl)
                    .setSubtitleConfigurations(listOf(subConfig))
                    .build()
            )
            player.seekTo(pos)
            player.prepare()
            player.playWhenReady = true
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playerError = error.localizedMessage ?: "Flux indisponible ou codec non supporté."
            }
        }
        player.addListener(listener)
        onDispose {
            val pos = player.currentPosition.coerceAtLeast(0L)
            val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
            onSaveProgress(pos, dur)
            player.removeListener(listener)
            player.release()
        }
    }

    BackHandler {
        if (!isLocked) onBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(isLocked) {
                detectTapGestures(onTap = { showControls = !showControls })
            }
            .pointerInput(isLocked) {
                if (!isLocked) {
                    detectVerticalDragGestures(
                        onDragEnd = { gestureHudText = null },
                        onVerticalDrag = { change, dragAmount ->
                            val isLeft = change.position.x < size.width / 2f
                            val delta = -dragAmount / 400f
                            if (isLeft && activity != null) {
                                gestureBrightness = (gestureBrightness + delta).coerceIn(0.05f, 1f)
                                val attrs = activity.window.attributes
                                attrs.screenBrightness = gestureBrightness
                                activity.window.attributes = attrs
                                gestureHudText = "Luminosité ${(gestureBrightness * 100).toInt()}%"
                            } else {
                                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                val target = (curVol + if (delta > 0f) 1 else -1).coerceIn(0, maxVol)
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                                val pct = if (maxVol > 0) (target * 100 / maxVol) else 0
                                gestureHudText = "Volume $pct%"
                            }
                        }
                    )
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = !isLocked
                    resizeMode = ASPECT_MODES[aspectIndex].first
                }
            },
            update = { view ->
                view.resizeMode = ASPECT_MODES[aspectIndex].first
                view.useController = !isLocked && showControls
            },
            modifier = Modifier.fillMaxSize()
        )

        if (isBuffering && playerError == null) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(48.dp)
            )
        }

        // Swipe HUD pill
        if (gestureHudText != null) {
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = Color.Black.copy(alpha = 0.78f),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (gestureHudText!!.startsWith("Lum")) Icons.Rounded.BrightnessHigh else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(gestureHudText.orEmpty(), color = Color.White, style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        if (playerError != null) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.94f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Erreur de lecture",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = playerError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(onClick = {
                        playerError = null
                        isBuffering = true
                        player.prepare()
                        player.playWhenReady = true
                    }) {
                        Text(stringResource(R.string.player_retry))
                    }
                }
            }
        }

        // Top overlay controls
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isLocked) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("player_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.player_back), tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = request.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${request.category} • ${ASPECT_MODES[aspectIndex].second}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = stringResource(R.string.cd_favorite),
                            tint = if (isFavorite) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }
                    IconButton(onClick = { aspectIndex = (aspectIndex + 1) % ASPECT_MODES.size }) {
                        Icon(Icons.Rounded.AspectRatio, contentDescription = "Format d'image", tint = Color.White)
                    }
                    IconButton(onClick = { subtitlePicker.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Rounded.Subtitles, contentDescription = stringResource(R.string.player_tracks), tint = Color.White)
                    }
                    IconButton(onClick = { showAiSubtitleDialog = true }) {
                        Icon(Icons.Rounded.Translate, contentDescription = stringResource(R.string.player_ai_subtitles), tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                            runCatching {
                                activity.enterPictureInPictureMode(
                                    PictureInPictureParams.Builder()
                                        .setAspectRatio(Rational(16, 9))
                                        .build()
                                )
                            }
                        }
                    }) {
                        Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = stringResource(R.string.player_pip), tint = Color.White)
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                IconButton(
                    onClick = { isLocked = !isLocked },
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.4f), CircleShape)
                ) {
                    Icon(
                        imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = stringResource(if (isLocked) R.string.player_unlock else R.string.player_lock),
                        tint = if (isLocked) MaterialTheme.colorScheme.primary else Color.White
                    )
                }
            }
        }
    }

    if (showAiSubtitleDialog) {
        var cueText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAiSubtitleDialog = false },
            title = { Text("Traduction Sous-titres IA (${preferredSubtitleLang.uppercase()})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = cueText,
                        onValueChange = { cueText = it },
                        label = { Text("Collez une réplique ou extrait .srt") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    when (subtitleAiState) {
                        AiUiState.Loading -> CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        is AiUiState.Streaming -> Text(subtitleAiState.text, style = MaterialTheme.typography.bodyMedium)
                        is AiUiState.Success -> Text(subtitleAiState.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        is AiUiState.Error -> Text(subtitleAiState.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        AiUiState.Idle -> {}
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onTranslateCue(cueText, preferredSubtitleLang) },
                    enabled = cueText.isNotBlank()
                ) {
                    Text("Traduire")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAiSubtitleDialog = false }) { Text(stringResource(R.string.action_close)) }
            }
        )
    }
}
