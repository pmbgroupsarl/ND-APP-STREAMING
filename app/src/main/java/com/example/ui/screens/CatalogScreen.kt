package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.CachedMediaEntity
import com.example.data.model.MediaType
import com.example.data.model.PlaybackRequest
import com.example.ui.components.EmptySourcesCard
import com.example.ui.components.NdBrandHeader
import com.example.ui.components.ParentalPinDialog
import com.example.ui.components.rememberVoiceSearchLauncher
import com.example.ui.components.tvFocusHighlight
import com.example.ui.theme.NdLiveGreen

@Composable
fun LiveCatalogScreen(
    items: List<CachedMediaEntity>,
    categories: List<String>,
    selectedCategory: String,
    searchQuery: String,
    favoriteUrls: Set<String>,
    isCategoryLocked: (String) -> Boolean,
    onVerifyPin: (String) -> Boolean,
    onCategoryChange: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onToggleFavorite: (CachedMediaEntity) -> Unit,
    onAddMultiView: (PlaybackRequest) -> Unit,
    onOpenSources: () -> Unit
) {
    var pendingLockedAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }

    val startVoiceSearch = rememberVoiceSearchLauncher(
        onResult = { onSearchChange(it) }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        NdBrandHeader(subtitle = "TV en Direct • Flux HLS / TS / RTSP")

        SearchBarRow(
            query = searchQuery,
            onQueryChange = onSearchChange,
            onVoiceClick = startVoiceSearch,
            tagPrefix = "live"
        )

        if (categories.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedCategory.isEmpty(),
                        onClick = { onCategoryChange("") },
                        label = { Text(stringResource(R.string.category_all)) },
                        colors = ndChipColors(),
                        modifier = Modifier.height(48.dp)
                    )
                }
                items(categories) { category ->
                    val locked = isCategoryLocked(category)
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = {
                            if (locked) {
                                pendingLockedAction = { onCategoryChange(category) }
                            } else {
                                onCategoryChange(category)
                            }
                        },
                        leadingIcon = if (locked) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Verrouillé",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        label = { Text(category, maxLines = 1) },
                        colors = ndChipColors(),
                        modifier = Modifier.height(48.dp)
                    )
                }
            }
        }

        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                EmptySourcesCard(
                    title = if (searchQuery.isNotBlank()) "Aucune chaîne trouvée" else stringResource(R.string.empty_catalog_title),
                    body = if (searchQuery.isNotBlank()) "Essayez un autre mot-clé ou réinitialisez les filtres." else stringResource(R.string.empty_catalog_body),
                    onAddSource = onOpenSources
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items, key = { it.localId }) { channel ->
                    val locked = isCategoryLocked(channel.category)
                    val request = PlaybackRequest(
                        title = channel.title,
                        streamUrl = channel.streamUrl,
                        mediaType = MediaType.LIVE,
                        logoUrl = channel.logoUrl,
                        category = channel.category,
                        tvgId = channel.tvgId,
                        sourceId = channel.sourceId
                    )
                    LiveChannelRow(
                        channel = channel,
                        isFavorite = favoriteUrls.contains(channel.streamUrl),
                        locked = locked,
                        onClick = {
                            if (locked) {
                                pendingLockedAction = { onPlay(request) }
                            } else {
                                onPlay(request)
                            }
                        },
                        onToggleFavorite = { onToggleFavorite(channel) },
                        onAddMultiView = { onAddMultiView(request) }
                    )
                }
            }
        }
    }

    if (pendingLockedAction != null) {
        ParentalPinDialog(
            errorText = pinError,
            onDismiss = {
                pendingLockedAction = null
                pinError = null
            },
            onConfirm = { pin ->
                if (onVerifyPin(pin)) {
                    pendingLockedAction?.invoke()
                    pendingLockedAction = null
                    pinError = null
                } else {
                    pinError = "Code PIN incorrect."
                }
            }
        )
    }
}

@Composable
fun VodCatalogScreen(
    mode: MediaType,
    onModeChange: (MediaType) -> Unit,
    items: List<CachedMediaEntity>,
    categories: List<String>,
    selectedCategory: String,
    searchQuery: String,
    favoriteUrls: Set<String>,
    isCategoryLocked: (String) -> Boolean,
    onVerifyPin: (String) -> Boolean,
    onCategoryChange: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onToggleFavorite: (CachedMediaEntity) -> Unit,
    onOpenSources: () -> Unit
) {
    var pendingLockedAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }
    val startVoiceSearch = rememberVoiceSearchLauncher(onResult = { onSearchChange(it) })

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        NdBrandHeader(subtitle = "Catalogue Cinéma & Séries")

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            SegmentedButton(
                selected = mode == MediaType.VOD,
                onClick = { onModeChange(MediaType.VOD) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primary,
                    activeContentColor = Color.White
                ),
                modifier = Modifier.testTag("vod_tab_movies")
            ) {
                Text(stringResource(R.string.tab_movies))
            }
            SegmentedButton(
                selected = mode == MediaType.SERIES,
                onClick = { onModeChange(MediaType.SERIES) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primary,
                    activeContentColor = Color.White
                ),
                modifier = Modifier.testTag("vod_tab_series")
            ) {
                Text(stringResource(R.string.tab_series))
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        SearchBarRow(
            query = searchQuery,
            onQueryChange = onSearchChange,
            onVoiceClick = startVoiceSearch,
            tagPrefix = "vod"
        )

        if (categories.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedCategory.isEmpty(),
                        onClick = { onCategoryChange("") },
                        label = { Text(stringResource(R.string.category_all)) },
                        colors = ndChipColors(),
                        modifier = Modifier.height(48.dp)
                    )
                }
                items(categories) { category ->
                    val locked = isCategoryLocked(category)
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = {
                            if (locked) {
                                pendingLockedAction = { onCategoryChange(category) }
                            } else {
                                onCategoryChange(category)
                            }
                        },
                        label = { Text(category, maxLines = 1) },
                        colors = ndChipColors(),
                        modifier = Modifier.height(48.dp)
                    )
                }
            }
        }

        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                EmptySourcesCard(
                    title = if (mode == MediaType.VOD) "Aucun film VOD" else "Aucune série",
                    body = stringResource(R.string.empty_catalog_body),
                    onAddSource = onOpenSources
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 152.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(items, key = { it.localId }) { media ->
                    val locked = isCategoryLocked(media.category)
                    val request = PlaybackRequest(
                        title = media.title,
                        streamUrl = media.streamUrl,
                        mediaType = mode,
                        logoUrl = media.logoUrl,
                        category = media.category,
                        sourceId = media.sourceId
                    )
                    VodPosterCard(
                        item = media,
                        isFavorite = favoriteUrls.contains(media.streamUrl),
                        locked = locked,
                        onClick = {
                            if (locked) {
                                pendingLockedAction = { onPlay(request) }
                            } else {
                                onPlay(request)
                            }
                        },
                        onToggleFavorite = { onToggleFavorite(media) }
                    )
                }
            }
        }
    }

    if (pendingLockedAction != null) {
        ParentalPinDialog(
            errorText = pinError,
            onDismiss = {
                pendingLockedAction = null
                pinError = null
            },
            onConfirm = { pin ->
                if (onVerifyPin(pin)) {
                    pendingLockedAction?.invoke()
                    pendingLockedAction = null
                    pinError = null
                } else {
                    pinError = "Code PIN incorrect."
                }
            }
        )
    }
}

@Composable
private fun SearchBarRow(
    query: String,
    onQueryChange: (String) -> Unit,
    onVoiceClick: () -> Unit,
    tagPrefix: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Effacer")
                    }
                }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
            ),
            modifier = Modifier
                .weight(1f)
                .testTag("${tagPrefix}_search_input")
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        ) {
            IconButton(
                onClick = onVoiceClick,
                modifier = Modifier
                    .size(52.dp)
                    .testTag("${tagPrefix}_voice_search_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = stringResource(R.string.voice_search_desc),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun LiveChannelRow(
    channel: CachedMediaEntity,
    isFavorite: Boolean,
    locked: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddMultiView: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusHighlight(MaterialTheme.shapes.medium)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 68.dp, height = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                if (!channel.logoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = channel.logoUrl,
                        contentDescription = channel.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.img_live_placeholder),
                        contentDescription = channel.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (locked) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.65f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Verrouillé",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(NdLiveGreen)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = channel.category,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (channel.catchupDays > 0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "REPLAY ${channel.catchupDays}j",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            IconButton(onClick = onAddMultiView) {
                Icon(
                    imageVector = Icons.Rounded.GridView,
                    contentDescription = stringResource(R.string.cd_multiview_add),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = stringResource(R.string.cd_favorite),
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun VodPosterCard(
    item: CachedMediaEntity,
    isFavorite: Boolean,
    locked: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusHighlight(MaterialTheme.shapes.medium)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.76f)
            ) {
                if (!item.logoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.logoUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.img_vod_placeholder),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = stringResource(R.string.cd_favorite),
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                if (locked) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.65f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Verrouillé",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier
                                .padding(4.dp)
                                .size(18.dp)
                        )
                    }
                }
            }
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.category,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ndChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primary,
    selectedLabelColor = Color.White,
    selectedLeadingIconColor = Color.White,
    containerColor = MaterialTheme.colorScheme.surfaceVariant,
    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
)
