package my.ourtech.route

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun ProfileControls(
    catalog: ProfileCatalog, loading: Boolean, enabled: Boolean,
    favorite: Boolean, onToggleFavorite: () -> Unit,
    onSelect: (String) -> Unit,
    onRename: (String, String) -> Unit, onDelete: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var renameId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }
    val current = catalog.active
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                OutlinedButton(onClick = { expanded = true }, enabled = enabled && catalog.profiles.isNotEmpty(), modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) {
                    Text(if (loading) stringResource(R.string.ui_loading_33ce4174) else current?.name ?: stringResource(R.string.ui_no_profile_selected_15ab3768), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    catalog.profiles.forEach { entry ->
                        DropdownMenuItem(text = { Text(entry.name, maxLines = 1) }, modifier = Modifier.ourRouteDpadFocusRing(), onClick = {
                            expanded = false; if (entry.id != catalog.activeId) onSelect(entry.id)
                        })
                    }
                }
            }
        }
        if (current != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onToggleFavorite, enabled = enabled, modifier = Modifier.ourRouteDpadFocusRing()) { Text(if (favorite) stringResource(R.string.ui_favorite_1999c885) else stringResource(R.string.ui_favorite_0590f347)) }
                TextButton(onClick = { renameId = current.id; renameText = current.name }, enabled = enabled, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_rename_d3f4cb89)) }
                TextButton(onClick = { deleteId = current.id }, enabled = enabled, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_remove_e963907d)) }
            }
        }
    }
    renameId?.let { id ->
        AlertDialog(onDismissRequest = { renameId = null }, title = { Text(stringResource(R.string.ui_rename_profile_2a04c805)) },
            text = { OutlinedTextField(value = renameText, onValueChange = { renameText = it.take(80) }, singleLine = true, label = { Text(stringResource(R.string.ui_profile_name_77574766)) }) },
            confirmButton = { TextButton(enabled = renameText.isNotBlank(), modifier = Modifier.ourRouteDpadFocusRing(), onClick = { onRename(id, renameText); renameId = null }) { Text(stringResource(R.string.ui_save_efc007a3)) } },
            dismissButton = { TextButton(onClick = { renameId = null }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_cancel_77dfd213)) } })
    }
    deleteId?.let { id ->
        val name = catalog.profiles.firstOrNull { it.id == id }?.name ?: stringResource(R.string.profile_name_fallback_selected)
        AlertDialog(onDismissRequest = { deleteId = null }, title = { Text(stringResource(R.string.ui_remove_profile_7b1b093e)) },
            text = { Text(stringResource(R.string.ui_remove_1_s_from_ourroute_this__1056231d, name)) },
            confirmButton = { TextButton(onClick = { onDelete(id); deleteId = null }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_remove_e963907d)) } },
            dismissButton = { TextButton(onClick = { deleteId = null }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_cancel_77dfd213)) } })
    }
}
