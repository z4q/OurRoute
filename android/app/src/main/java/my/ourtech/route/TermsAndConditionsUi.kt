package my.ourtech.route

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun TermsAndConditionsDialog(
    mustAccept: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onClose: () -> Unit
) {
    var checked by remember(TermsAndConditions.CURRENT_VERSION) { mutableStateOf(false) }
    var requestedInitialFocus by remember(mustAccept) { mutableStateOf(false) }
    val dialogFocusRequester = remember { FocusRequester() }
    Dialog(
        onDismissRequest = { if (!mustAccept) onClose() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = !mustAccept,
            dismissOnClickOutside = !mustAccept
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp).padding(horizontal = 16.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.padding(20.dp).heightIn(max = 720.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(stringResource(R.string.ui_terms_and_conditions_894031ed), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.ui_version_1_s_effective_2_s_b4c2335f, TermsAndConditions.CURRENT_VERSION, stringResource(TermsAndConditions.EFFECTIVE_DATE_RES)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.ui_use_at_your_own_risk_1eb3598e), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(TermsAndConditions.USE_AT_OWN_RISK_RES), style = MaterialTheme.typography.bodyMedium)
                    TermsAndConditions.sections.forEach { section ->
                        Text(stringResource(section.headingRes), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(section.bodyRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                if (mustAccept) {
                    Row(
                        modifier = Modifier.fillMaxWidth().focusRequester(dialogFocusRequester)
                            .onGloballyPositioned {
                                if (!requestedInitialFocus) {
                                    requestedInitialFocus = true
                                    runCatching { dialogFocusRequester.requestFocus() }
                                }
                            }.ourRouteDpadFocusRing().toggleable(
                            value = checked,
                            role = Role.Checkbox,
                            onValueChange = { checked = it }
                        ).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Text(stringResource(TermsAndConditions.ACCEPTANCE_TEXT_RES), style = MaterialTheme.typography.bodySmall)
                    }
                }

                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth < 420.dp) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                            if (mustAccept) TextButton(onClick = onDecline, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) { Text(stringResource(R.string.ui_decline_b59cf9ed)) }
                            else TextButton(onClick = onClose, modifier = Modifier.focusRequester(dialogFocusRequester).onGloballyPositioned {
                                if (!requestedInitialFocus) { requestedInitialFocus = true; runCatching { dialogFocusRequester.requestFocus() } }
                            }.ourRouteDpadFocusRing().fillMaxWidth()) { Text(stringResource(R.string.ui_close_bbfa773e)) }
                            if (mustAccept) Button(onClick = onAccept, enabled = checked, modifier = Modifier.ourRouteDpadFocusRing().fillMaxWidth()) {
                                Text(stringResource(R.string.ui_accept_and_continue_e095acf0))
                            }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                            if (mustAccept) {
                                TextButton(onClick = onDecline, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_decline_b59cf9ed)) }
                                Button(onClick = onAccept, enabled = checked, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_accept_and_continue_e095acf0)) }
                            } else {
                                TextButton(onClick = onClose, modifier = Modifier.focusRequester(dialogFocusRequester).onGloballyPositioned {
                                    if (!requestedInitialFocus) { requestedInitialFocus = true; runCatching { dialogFocusRequester.requestFocus() } }
                                }.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_close_bbfa773e)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppInventoryDisclosureDialog(
    onContinue: () -> Unit,
    onNotNow: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onNotNow,
        title = { Text(stringResource(R.string.app_inventory_disclosure_title)) },
        text = {
            Text(
                stringResource(R.string.app_inventory_disclosure_body),
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())
            )
        },
        confirmButton = {
            Button(onClick = onContinue, modifier = Modifier.ourRouteDpadFocusRing()) {
                Text(stringResource(R.string.app_inventory_disclosure_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onNotNow, modifier = Modifier.ourRouteDpadFocusRing()) {
                Text(stringResource(R.string.app_inventory_disclosure_not_now))
            }
        }
    )
}
