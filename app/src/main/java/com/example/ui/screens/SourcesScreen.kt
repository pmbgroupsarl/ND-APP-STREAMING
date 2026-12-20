package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.PlaylistSourceDoc
import com.example.data.model.SourceType
import com.example.ui.NdUiStatus
import com.example.ui.components.EmptySourcesCard
import com.example.ui.components.NdBrandHeader
import com.example.ui.components.tvFocusHighlight

@Composable
fun SourcesScreen(
    sources: List<PlaylistSourceDoc>,
    status: NdUiStatus,
    onImportLocalFile: (Uri, String) -> Unit,
    onImportRemoteUrl: (name: String, url: String, epgUrl: String, refreshHours: Long) -> Unit,
    onImportXtream: (name: String, serverUrl: String, username: String, password: String) -> Unit,
    onSaveStalker: (name: String, portalUrl: String, mac: String) -> Unit,
    onRefreshSource: (PlaylistSourceDoc) -> Unit,
    onDeleteSource: (String) -> Unit
) {
    val context = LocalContext.current
    var showUrlDialog by remember { mutableStateOf(false) }
    var showXtreamDialog by remember { mutableStateOf(false) }
    var showStalkerDialog by remember { mutableStateOf(false) }

    // Zero-permission Android SAF picker for .m3u, .m3u8, .xspf, .json files
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            var fileName = "playlist.m3u"
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    fileName = cursor.getString(idx) ?: fileName
                }
            }
            onImportLocalFile(uri, fileName)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            NdBrandHeader(subtitle = stringResource(R.string.sources_title))
        }

        if (status is NdUiStatus.Working) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = status.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // 4 Import methods grid
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Ajouter une source multimédia",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ImportMethodCard(
                        icon = Icons.Rounded.FolderOpen,
                        title = stringResource(R.string.source_import_file),
                        subtitle = ".m3u, .m3u8, .xspf, .json",
                        onClick = { filePicker.launch(arrayOf("*/*")) },
                        tag = "import_file_card",
                        modifier = Modifier.weight(1f)
                    )
                    ImportMethodCard(
                        icon = Icons.Rounded.Link,
                        title = stringResource(R.string.source_import_url),
                        subtitle = "Playlist + EPG XMLTV",
                        onClick = { showUrlDialog = true },
                        tag = "import_url_card",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ImportMethodCard(
                        icon = Icons.Rounded.Dns,
                        title = stringResource(R.string.source_import_xtream),
                        subtitle = "Serveur, User & Pass",
                        onClick = { showXtreamDialog = true },
                        tag = "import_xtream_card",
                        modifier = Modifier.weight(1f)
                    )
                    ImportMethodCard(
                        icon = Icons.Rounded.Router,
                        title = stringResource(R.string.source_import_stalker),
                        subtitle = "Portail & adresse MAC",
                        onClick = { showStalkerDialog = true },
                        tag = "import_stalker_card",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            Text(
                text = "Sources synchronisées (${sources.size})",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        if (sources.isEmpty()) {
            item {
                EmptySourcesCard(
                    onAddSource = { showUrlDialog = true }
                )
            }
        } else {
            items(sources, key = { it.id }) { source ->
                SourceRowCard(
                    source = source,
                    onRefresh = { onRefreshSource(source) },
                    onDelete = { onDeleteSource(source.id) }
                )
            }
        }
    }

    if (showUrlDialog) {
        RemoteUrlDialog(
            onDismiss = { showUrlDialog = false },
            onSubmit = { name, url, epg, hours ->
                showUrlDialog = false
                onImportRemoteUrl(name, url, epg, hours)
            }
        )
    }

    if (showXtreamDialog) {
        XtreamDialog(
            onDismiss = { showXtreamDialog = false },
            onSubmit = { name, server, user, pass ->
                showXtreamDialog = false
                onImportXtream(name, server, user, pass)
            }
        )
    }

    if (showStalkerDialog) {
        StalkerDialog(
            onDismiss = { showStalkerDialog = false },
            onSubmit = { name, url, mac ->
                showStalkerDialog = false
                onSaveStalker(name, url, mac)
            }
        )
    }
}

@Composable
private fun ImportMethodCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = modifier
            .tvFocusHighlight(MaterialTheme.shapes.medium)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SourceRowCard(
    source: PlaylistSourceDoc,
    onRefresh: () -> Unit,
    onDelete: () -> Unit
) {
    val type = SourceType.fromRaw(source.sourceType)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (type) {
                        SourceType.XTREAM -> Icons.Rounded.Dns
                        SourceType.STALKER -> Icons.Rounded.Router
                        SourceType.M3U_URL -> Icons.Rounded.Link
                        else -> Icons.Rounded.FolderOpen
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${type.labelFr} • ${source.itemCount} flux",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (!source.macAddress.isNullOrBlank()) {
                    Text(
                        text = "MAC: ${source.macAddress}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onRefresh) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.source_refresh),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.source_delete),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun RemoteUrlDialog(
    onDismiss: () -> Unit,
    onSubmit: (name: String, url: String, epgUrl: String, refreshHours: Long) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var epgUrl by remember { mutableStateOf("") }
    var refreshHoursText by remember { mutableStateOf("12") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Importer une playlist URL") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom de la playlist") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL M3U / M3U8 / XSPF / JSON") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("url_source_input")
                )
                OutlinedTextField(
                    value = epgUrl,
                    onValueChange = { epgUrl = it },
                    label = { Text("Lien XMLTV EPG (optionnel)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = refreshHoursText,
                    onValueChange = { if (it.all(Char::isDigit)) refreshHoursText = it },
                    label = { Text("Mise à jour auto (heures, 0 = off)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val hours = refreshHoursText.toLongOrNull()?.coerceIn(0L, 168L) ?: 12L
                    onSubmit(name.ifBlank { "Playlist M3U" }, url, epgUrl, hours)
                },
                enabled = url.isNotBlank()
            ) {
                Text("Importer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun XtreamDialog(
    onDismiss: () -> Unit,
    onSubmit: (name: String, serverUrl: String, username: String, password: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connexion API Xtream Codes") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom du profil") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = server,
                    onValueChange = { server = it },
                    label = { Text("URL du serveur (http://…)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it },
                    label = { Text("Nom d'utilisateur") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("Mot de passe (stocké localement)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(name.ifBlank { "Xtream Codes" }, server, user, pass) },
                enabled = server.isNotBlank() && user.isNotBlank() && pass.isNotBlank()
            ) {
                Text("Connecter")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun StalkerDialog(
    onDismiss: () -> Unit,
    onSubmit: (name: String, url: String, mac: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var portalUrl by remember { mutableStateOf("") }
    var mac by remember { mutableStateOf("00:1A:79:") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configurer Stalker Portal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom du portail") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = portalUrl,
                    onValueChange = { portalUrl = it },
                    label = { Text("URL du portail Stalker") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = mac,
                    onValueChange = { mac = it },
                    label = { Text("Adresse MAC (00:1A:79:XX:XX:XX)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(name.ifBlank { "Stalker Portal" }, portalUrl, mac) },
                enabled = portalUrl.isNotBlank() && mac.length >= 17
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
