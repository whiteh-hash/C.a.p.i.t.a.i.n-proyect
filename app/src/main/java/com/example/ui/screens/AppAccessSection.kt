package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.apps.AppAccessLevel
import com.example.apps.AppAccessStatus
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface

/** One row of the "Apps del Capitán" list, already joined with its profile. */
data class AppAccessRow(
    val packageName: String,
    val label: String,
    val level: AppAccessLevel,
    val excluded: Boolean
)

private const val MAX_VISIBLE_ROWS = 60

/** Ajustes section where the user, and only the user, assigns a profile to each app. */
@Composable
fun AppAccessSection(
    rows: List<AppAccessRow>,
    status: AppAccessStatus,
    consentAccepted: Boolean,
    onRefresh: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onSetLevel: (String, AppAccessLevel) -> Unit,
    onRevokeAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { onRefresh() }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Apps del Capitán", style = MaterialTheme.typography.titleMedium)
            Text(
                "Cada app tiene un perfil: Ninguno (por defecto), Ver o Controlar. Solo tú cambias los perfiles desde aquí; el Capitán no puede hacerlo.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                if (consentAccepted) "Consentimiento «Acceso a apps del dispositivo»: activo."
                else "Falta el consentimiento «Acceso a apps del dispositivo» en Privilegios.",
                style = MaterialTheme.typography.bodySmall,
                color = if (consentAccepted) MaterialTheme.colorScheme.onSurfaceVariant else CrimsonRisk
            )
            Text(
                when {
                    !status.enabled -> "Servicio de accesibilidad: desactivado. Actívalo con el botón de abajo."
                    !status.connected -> "Servicio de accesibilidad: activado, conectando. Pulsa Actualizar en unos segundos."
                    else -> "Servicio de accesibilidad: conectado."
                },
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onOpenAccessibilitySettings,
                    modifier = Modifier.weight(1f).testTag("app_access_open_settings_button")
                ) { Text("Abrir accesibilidad", maxLines = 1) }
                OutlinedButton(
                    onClick = onRefresh,
                    modifier = Modifier.weight(1f).testTag("app_access_refresh_button")
                ) { Text("Actualizar", maxLines = 1) }
            }
            OutlinedButton(
                onClick = onRevokeAll,
                modifier = Modifier.fillMaxWidth().testTag("app_access_revoke_all_button")
            ) { Text("Revocar todos los perfiles") }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Buscar app") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("app_access_search_input")
            )

            val filtered = rows.filter {
                query.isBlank() || it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
            }
            filtered.take(MAX_VISIBLE_ROWS).forEach { row ->
                AppAccessRowItem(row = row, onSetLevel = onSetLevel)
            }
            if (filtered.size > MAX_VISIBLE_ROWS) {
                Text(
                    "Hay ${filtered.size - MAX_VISIBLE_ROWS} apps más: escribe en el buscador para filtrar.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun AppAccessRowItem(row: AppAccessRow, onSetLevel: (String, AppAccessLevel) -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(row.label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(row.packageName, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            if (row.excluded) {
                Text(
                    "Excluida por seguridad: no se puede leer ni controlar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CrimsonRisk
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppAccessLevel.entries.forEach { level ->
                        val modifier = Modifier.weight(1f).testTag("app_access_${row.packageName}_${level.id}")
                        if (row.level == level) {
                            Button(onClick = { onSetLevel(row.packageName, level) }, modifier = modifier) {
                                Text(level.label, maxLines = 1)
                            }
                        } else {
                            OutlinedButton(onClick = { onSetLevel(row.packageName, level) }, modifier = modifier) {
                                Text(level.label, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
