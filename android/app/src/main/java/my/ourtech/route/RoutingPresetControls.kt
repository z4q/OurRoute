package my.ourtech.route

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun RoutingPresetControls(
    presets: List<RoutingPreset>,
    profileName: (String) -> String,
    selectedApps: List<Pair<String, String>>,
    allApps: List<Pair<String, String>>,
    profiles: List<Pair<String, String>>,
    currentProfileId: String?,
    currentMode: ApplicationRoutingMode,
    enabled: Boolean,
    connectEnabled: Boolean = enabled,
    connected: Boolean = false,
    onSave: (RoutingPresetDraft) -> Unit,
    onUse: (RoutingPreset) -> Unit,
    onRemove: (RoutingPreset) -> Unit,
    onRename: (RoutingPreset, String) -> Unit,
    onDuplicate: (RoutingPreset) -> Unit,
    onEdit: (RoutingPreset, RoutingPresetDraft) -> Unit
) {
    var editing by remember { mutableStateOf<RoutingPreset?>(null) }
    var creating by remember { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.ui_routing_presets_9a6470d7), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.ui_save_a_profile_app_list_and_ro_d852a1e8), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { creating = true }, enabled = enabled && currentProfileId != null && (selectedApps.isNotEmpty() || currentMode != ApplicationRoutingMode.INCLUDE_SELECTED), modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) {
                Text(stringResource(R.string.ui_save_current_setup_as_preset_96d0628d))
            }
            presets.forEach { preset ->
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(listOfNotNull(preset.icon, preset.name).joinToString(" "), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.ui_1_s_2_s_3_s_selected_84289cf4, profileName(preset.profileId), stringResource(preset.routingMode.labelRes), preset.packages.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(preset.launchPackage?.let { stringResource(R.string.ui_launches_1_s_after_handshake_6a7f8975, allApps.firstOrNull { app -> app.first == it }?.second ?: it) } ?: stringResource(R.string.ui_no_app_launches_automatically_7ade9227), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (preset.autoReconnect) Text(stringResource(R.string.ui_automatic_recovery_enabled_dd72c48b), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(onClick = { onUse(preset) }, enabled = connectEnabled, modifier = Modifier.ourRouteDpadFocusRing()) {
                                Text(when {
                                    connected && preset.launchPackage != null -> stringResource(R.string.preset_switch_and_launch)
                                    connected -> stringResource(R.string.preset_switch)
                                    preset.launchPackage != null -> stringResource(R.string.ui_connect_launch_7c32af24)
                                    else -> stringResource(R.string.ui_connect_b65463cb)
                                })
                            }
                            TextButton(onClick = { editing = preset }, enabled = enabled, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_edit_5301648d)) }
                            TextButton(onClick = { onDuplicate(preset) }, enabled = enabled, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_duplicate_972d5737)) }
                            TextButton(onClick = { onRemove(preset) }, enabled = enabled, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_delete_f6fdbe48)) }
                        }
                    }
                }
            }
            if (presets.isEmpty()) Text(stringResource(R.string.ui_no_presets_saved_yet_0f9cd453), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (creating) {
        PresetEditorDialog(
            title = stringResource(R.string.common_new_routing_preset),
            initial = RoutingPresetDraft("", currentProfileId.orEmpty(), selectedApps.map { it.first }.toSet(), null, currentMode, true, null),
            allApps = allApps, profiles = profiles,
            onDismiss = { creating = false },
            onSave = { onSave(it); creating = false }
        )
    }
    editing?.let { preset ->
        PresetEditorDialog(
            title = stringResource(R.string.common_edit_routing_preset),
            initial = RoutingPresetDraft(preset.name, preset.profileId, preset.packages, preset.launchPackage, preset.routingMode, preset.autoReconnect, preset.icon),
            allApps = allApps, profiles = profiles,
            onDismiss = { editing = null },
            onSave = { draft -> onEdit(preset, draft); editing = null },
            onRename = { name -> onRename(preset, name) }
        )
    }
}

@Composable
fun HomePresetQuickConnect(presets: List<RoutingPreset>, enabled: Boolean, connected: Boolean, onConnect: (RoutingPreset) -> Unit) {
    if (presets.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(if (connected) R.string.preset_switch_title else R.string.ui_quick_connect_961b8123), style = MaterialTheme.typography.titleMedium)
        presets.forEach { preset ->
            OutlinedButton(onClick = { onConnect(preset) }, enabled = enabled, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) {
                Text(stringResource(R.string.ui_1_s_2_s_3_s_255300ab, preset.icon?.let { "$it · " } ?: "", preset.name, stringResource(preset.routingMode.labelRes)))
            }
        }
    }
}

@Composable
private fun PresetEditorDialog(
    title: String,
    initial: RoutingPresetDraft,
    allApps: List<Pair<String, String>>,
    profiles: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSave: (RoutingPresetDraft) -> Unit,
    onRename: ((String) -> Unit)? = null
) {
    var name by remember(initial) { mutableStateOf(initial.name) }
    var profileId by remember(initial) { mutableStateOf(initial.profileId) }
    var packages by remember(initial) { mutableStateOf(initial.packages) }
    var launch by remember(initial) { mutableStateOf(initial.launchPackage) }
    var mode by remember(initial) { mutableStateOf(initial.routingMode) }
    var autoReconnect by remember(initial) { mutableStateOf(initial.autoReconnect) }
    var icon by remember(initial) { mutableStateOf(initial.icon.orEmpty()) }
    val routedPackages = remember(allApps, packages, mode) {
        ApplicationRoutingPolicy.routedPackages(
            allPackages = allApps.map { it.first }.toSet(),
            configuredPackages = packages,
            mode = mode
        )
    }
    LaunchedEffect(routedPackages) {
        if (launch != null && launch !in routedPackages) launch = null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(80) }, singleLine = true, label = { Text(stringResource(R.string.ui_preset_name_eb39e1d7)) })
                OutlinedTextField(value = icon, onValueChange = { icon = it.take(8) }, singleLine = true, label = { Text(stringResource(R.string.ui_optional_icon_or_emoji_ee3fc9a1)) })
                Text(stringResource(R.string.ui_vpn_profile_a863ec39), style = MaterialTheme.typography.titleSmall)
                profiles.forEach { (id, label) ->
                    Row(Modifier.fillMaxWidth().ourRouteDpadFocusRing().clickable { profileId = id }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = profileId == id, onClick = null); Text(label)
                    }
                }
                Text(stringResource(R.string.ui_application_routing_bb984719), style = MaterialTheme.typography.titleSmall)
                ApplicationRoutingMode.entries.forEach { candidate ->
                    Row(Modifier.fillMaxWidth().ourRouteDpadFocusRing().clickable { mode = candidate; if (candidate == ApplicationRoutingMode.ALL_APPS) packages = emptySet() }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == candidate, onClick = null)
                        Column { Text(stringResource(candidate.labelRes)); Text(stringResource(candidate.descriptionRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                Text(stringResource(R.string.ui_applications_to_include_or_exc_5099a906), style = MaterialTheme.typography.titleSmall)
                allApps.forEach { (pkg, label) ->
                    Row(Modifier.fillMaxWidth().ourRouteDpadFocusRing().toggleable(value = pkg in packages, onValueChange = { checked -> packages = if (checked) packages + pkg else packages - pkg }, role = androidx.compose.ui.semantics.Role.Checkbox), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = pkg in packages, onCheckedChange = null); Text(label)
                    }
                }
                Text(stringResource(R.string.ui_optional_app_to_open_after_con_6ff727f2), style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth().ourRouteDpadFocusRing().clickable { launch = null }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = launch == null, onClick = null); Text(stringResource(R.string.ui_none_6eef6648))
                }
                allApps.filter { it.first in routedPackages }.forEach { (pkg, label) ->
                    Row(Modifier.fillMaxWidth().ourRouteDpadFocusRing().clickable { launch = pkg }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = launch == pkg, onClick = null); Text(label)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = autoReconnect, onCheckedChange = { autoReconnect = it }, modifier = Modifier.ourRouteDpadFocusRing())
                    Text(stringResource(R.string.ui_try_automatic_reconnection_0eaec9b6))
                }
                Text(stringResource(R.string.ui_android_can_allow_apps_to_use__eb6153ac), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && profileId.isNotBlank() && (packages.isNotEmpty() || mode != ApplicationRoutingMode.INCLUDE_SELECTED) && (launch == null || launch in routedPackages),
                modifier = Modifier.ourRouteDpadFocusRing(),
                onClick = { onSave(RoutingPresetDraft(name, profileId, if (mode == ApplicationRoutingMode.ALL_APPS) emptySet() else packages, launch, mode, autoReconnect, icon.ifBlank { null })) }
            ) { Text(stringResource(R.string.ui_save_efc007a3)) }
        },
        dismissButton = {
            Row {
                onRename?.let { action -> TextButton(onClick = { action(name); onDismiss() }, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_rename_only_07495a30)) } }
                TextButton(onClick = onDismiss, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_cancel_77dfd213)) }
            }
        }
    )
}

@Composable
fun ApplicationRoutingModeSelector(mode: ApplicationRoutingMode, enabled: Boolean, onChange: (ApplicationRoutingMode) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.ui_application_routing_bb984719), style = MaterialTheme.typography.titleSmall)
            ApplicationRoutingMode.entries.forEach { candidate ->
                Row(Modifier.fillMaxWidth().ourRouteDpadFocusRing().clickable(enabled = enabled) { onChange(candidate) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = mode == candidate, enabled = enabled, onClick = null)
                    Column { Text(stringResource(candidate.labelRes)); Text(stringResource(candidate.descriptionRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}
