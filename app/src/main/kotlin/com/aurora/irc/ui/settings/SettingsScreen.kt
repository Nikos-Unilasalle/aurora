package com.aurora.irc.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aurora.irc.data.AuroraPrefs
import com.aurora.irc.data.ThemeMode
import com.aurora.irc.ui.theme.AuroraPinkLight

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    prefs: AuroraPrefs,
    isConnected: Boolean,
    onBack: () -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onImagePreviewsChange: (Boolean) -> Unit,
    onHighlightsChange: (List<String>) -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Réglages") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionTitle("Apparence")

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeChip("Clair", prefs.theme == ThemeMode.LIGHT) {
                    onThemeChange(ThemeMode.LIGHT)
                }
                ThemeChip("Sombre", prefs.theme == ThemeMode.DARK) {
                    onThemeChange(ThemeMode.DARK)
                }
                ThemeChip("Système", prefs.theme == ThemeMode.SYSTEM) {
                    onThemeChange(ThemeMode.SYSTEM)
                }
            }

            SwitchRow(
                title = "Fond AMOLED",
                subtitle = "Noir pur en mode sombre (économise l'écran OLED)",
                checked = prefs.amoled,
                enabled = prefs.theme != ThemeMode.LIGHT,
                onChange = onAmoledChange,
            )

            SwitchRow(
                title = "Material You",
                subtitle = "Couleurs tirées du fond d'écran (Android 12+)",
                checked = prefs.dynamicColor,
                enabled = true,
                onChange = onDynamicColorChange,
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            SectionTitle("Contenu")

            SwitchRow(
                title = "Aperçus d'images",
                subtitle = "Charge les images liées depuis leur hébergeur — " +
                    "révèle ton adresse IP à des sites tiers",
                checked = prefs.imagePreviews,
                enabled = true,
                onChange = onImagePreviewsChange,
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            SectionTitle("Notifications")
            HighlightEditor(prefs.highlightKeywords, onHighlightsChange)

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            SectionTitle("Connexion")
            if (isConnected) {
                Button(
                    onClick = onDisconnect,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AuroraPinkLight),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text("Se déconnecter", fontWeight = FontWeight.SemiBold)
                }
            } else {
                Text(
                    "Hors ligne",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

@OptIn(
    ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)
@Composable
private fun HighlightEditor(keywords: List<String>, onChange: (List<String>) -> Unit) {
    var draft by remember { mutableStateOf("") }

    Text(
        "Mots-clés qui déclenchent une notification (en plus de ton pseudo).",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.outline,
    )
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        keywords.forEach { keyword ->
            androidx.compose.material3.InputChip(
                selected = false,
                onClick = { onChange(keywords - keyword) },
                label = { Text(keyword) },
                trailingIcon = {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Filled.Close,
                        contentDescription = "Retirer",
                        modifier = Modifier.size(16.dp),
                    )
                },
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier.weight(1f),
            placeholder = { Text("Ajouter un mot-clé") },
            singleLine = true,
        )
        androidx.compose.material3.TextButton(onClick = {
            val word = draft.trim()
            if (word.isNotEmpty() && word !in keywords) onChange(keywords + word)
            draft = ""
        }) { Text("Ajouter") }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun ThemeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        shape = RoundedCornerShape(16.dp),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
