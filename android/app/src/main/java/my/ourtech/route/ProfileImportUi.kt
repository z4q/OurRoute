package my.ourtech.route

import androidx.compose.ui.res.stringResource

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun ProfileImportMethods(
    enabled: Boolean,
    onFile: () -> Unit,
    onScan: () -> Unit,
    onQrImage: () -> Unit,
    onPaste: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.ui_import_a_wireguard_profile_ce00a9d1), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.ui_choose_how_to_add_your_configu_68d95c6a), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onFile, enabled = enabled, modifier = Modifier.ourRouteDpadFocusRing().weight(1f)) { Text(stringResource(R.string.ui_from_file_cd38869a)) }
            OutlinedButton(onClick = onScan, enabled = enabled, modifier = Modifier.ourRouteDpadFocusRing().weight(1f)) { Text(stringResource(R.string.ui_scan_qr_fd35edb7)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onPaste, enabled = enabled, modifier = Modifier.ourRouteDpadFocusRing().weight(1f)) { Text(stringResource(R.string.ui_paste_config_259fb782)) }
            OutlinedButton(onClick = onQrImage, enabled = enabled, modifier = Modifier.ourRouteDpadFocusRing().weight(1f)) { Text(stringResource(R.string.ui_qr_image_ed8bf91b)) }
        }
    }
}

@Composable
fun PasteConfigurationDialog(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var value by remember { mutableStateOf("") }
    ProtectSensitiveWindow()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp).padding(horizontal = 20.dp).imePadding(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.padding(20.dp).heightIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(stringResource(R.string.ui_paste_wireguard_configuration_2b204b49), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.ui_paste_the_complete_interface_a_2caab0b0), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.ui_ourroute_does_not_read_the_cli_0988a64f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it.take(131072) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 360.dp),
                        label = { Text(stringResource(R.string.ui_configuration_75416485)) },
                        placeholder = { Text(stringResource(R.string.ui_interface_privatekey_peer_33198154)) },
                        minLines = 6,
                        maxLines = 14,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                        supportingText = { Text(stringResource(R.string.ui_1_s_131072_characters_f293f835, value.length)) }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_cancel_77dfd213)) }
                    TextButton(onClick = { onSubmit(value) }, enabled = value.isNotBlank(), modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_review_e29a79fe)) }
                }
            }
        }
    }
}

@Composable
fun ProfileImportReviewDialog(
    suggestedName: String,
    missingDns: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (name: String, dns: String) -> Unit
) {
    val enterNameMessage = stringResource(R.string.import_enter_profile_name)
    ProtectSensitiveWindow()
    var name by remember(suggestedName) { mutableStateOf(suggestedName) }
    var dns by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_review_profile_dfa922a2)) },
        text = {
            Column(modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.ui_the_configuration_passed_struc_eb4f6f82))
                OutlinedTextField(value = name, onValueChange = { name = it.take(80); error = null }, singleLine = true, label = { Text(stringResource(R.string.ui_profile_name_77574766)) })
                if (missingDns) {
                    Text(stringResource(R.string.ui_this_profile_does_not_include__abf3a13f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(value = dns, onValueChange = { dns = it.take(128); error = null }, singleLine = true, label = { Text(stringResource(R.string.ui_dns_server_ip_772d7f53)) })
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && name.isNotBlank() && (!missingDns || dns.isNotBlank()), modifier = Modifier.ourRouteDpadFocusRing(), onClick = {
                if (name.isBlank()) error = enterNameMessage
                else onConfirm(name, dns)
            }) { Text(if (busy) stringResource(R.string.ui_saving_56a2285c) else stringResource(R.string.ui_save_encrypted_profile_6c1e3f43)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_cancel_77dfd213)) } }
    )
}

@Composable
private fun ProtectSensitiveWindow() {
    val view = LocalView.current
    DisposableEffect(view) {
        var context = view.context
        while (context is ContextWrapper && context !is Activity) context = context.baseContext
        val activity = context as? Activity
        val wasSecure = activity?.window?.attributes?.flags?.and(android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0
        activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (activity != null && wasSecure != true) activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

@Composable
fun DuplicateProfileDialog(name: String, onUseExisting: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_profile_already_imported_bdb00655)) },
        text = { Text(stringResource(R.string.ui_this_configuration_matches_the_11817481, name)) },
        confirmButton = { TextButton(onClick = onUseExisting, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_use_existing_profile_9b6e3768)) } },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_keep_current_profile_10249d35)) } }
    )
}
