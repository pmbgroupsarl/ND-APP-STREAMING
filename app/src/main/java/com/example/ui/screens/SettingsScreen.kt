package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.UserPreferencesDoc
import com.example.ui.components.LegalNoticeDialog
import com.example.ui.components.ParentalPinDialog
import com.example.ui.theme.NdLiveGreen

@Composable
fun SettingsScreen(
    userEmail: String?,
    preferences: UserPreferencesDoc,
    onBack: () -> Unit,
    onUpdateParental: (enabled: Boolean, newPin: String?) -> Unit,
    onToggleDataSaver: (Boolean) -> Unit,
    onUpdateUserAgent: (String) -> Unit,
    onUpdateSubtitleLang: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    var showPinDialog by remember { mutableStateOf(false) }
    var showUaDialog by remember { mutableStateOf(false) }
    var showLangDialog by remember { mutableStateOf(false) }
    var showLegalDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.player_back)
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, NdLiveGreen.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDone,
                            contentDescription = null,
                            tint = NdLiveGreen
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Synchronisation Cloud active",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = userEmail ?: "Compte Google connecté",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                SettingsSwitchRow(
                    icon = Icons.Rounded.Lock,
                    title = stringResource(R.string.settings_parental),
                    subtitle = if (preferences.parentalEnabled) "Catégories sensibles verrouillées" else "Désactivé",
                    checked = preferences.parentalEnabled,
                    onCheckedChange = { enable ->
                        if (enable && preferences.pinHash.isNullOrBlank()) {
                            showPinDialog = true
                        } else {
                            onUpdateParental(enable, null)
                        }
                    }
                )
            }

            item {
                SettingsSwitchRow(
                    icon = Icons.Rounded.DataSaverOn,
                    title = stringResource(R.string.settings_data_saver),
                    subtitle = "Adapte le débit vidéo pour réseaux 4G / 5G",
                    checked = preferences.dataSaverMode,
                    onCheckedChange = onToggleDataSaver
                )
            }

            item {
                SettingsActionRow(
                    icon = Icons.Rounded.Tune,
                    title = stringResource(R.string.settings_user_agent),
                    subtitle = preferences.customUserAgent,
                    onClick = { showUaDialog = true }
                )
            }

            item {
                SettingsActionRow(
                    icon = Icons.Rounded.Translate,
                    title = stringResource(R.string.settings_subtitle_lang),
                    subtitle = "Langue par défaut : ${preferences.preferredSubtitleLang.uppercase()}",
                    onClick = { showLangDialog = true }
                )
            }

            item {
                SettingsActionRow(
                    icon = Icons.Rounded.Cast,
                    title = stringResource(R.string.settings_cast),
                    subtitle = "Ouvrir les paramètres Chromecast / DLNA / Cast écran",
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_CAST_SETTINGS))
                        }
                    }
                )
            }

            item {
                SettingsActionRow(
                    icon = Icons.Rounded.Security,
                    title = stringResource(R.string.settings_legal),
                    subtitle = "Lecteur multimédia neutre sans flux pré-installé",
                    onClick = { showLegalDialog = true }
                )
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onSignOut,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_sign_out))
                }
            }
        }
    }

    if (showPinDialog) {
        ParentalPinDialog(
            title = "Définir un code PIN parental",
            onDismiss = { showPinDialog = false },
            onConfirm = { pin ->
                showPinDialog = false
                onUpdateParental(true, pin)
            }
        )
    }

    if (showUaDialog) {
        var ua by remember { mutableStateOf(preferences.customUserAgent) }
        AlertDialog(
            onDismissRequest = { showUaDialog = false },
            title = { Text(stringResource(R.string.settings_user_agent)) },
            text = {
                OutlinedTextField(
                    value = ua,
                    onValueChange = { ua = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    showUaDialog = false
                    onUpdateUserAgent(ua)
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showUaDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showLangDialog) {
        var lang by remember { mutableStateOf(preferences.preferredSubtitleLang) }
        AlertDialog(
            onDismissRequest = { showLangDialog = false },
            title = { Text(stringResource(R.string.settings_subtitle_lang)) },
            text = {
                OutlinedTextField(
                    value = lang,
                    onValueChange = { lang = it },
                    label = { Text("Code ISO (fr, en, es, ar, pt…)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    showLangDialog = false
                    onUpdateSubtitleLang(lang)
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showLangDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showLegalDialog) {
        LegalNoticeDialog(onDismiss = { showLegalDialog = false })
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}
