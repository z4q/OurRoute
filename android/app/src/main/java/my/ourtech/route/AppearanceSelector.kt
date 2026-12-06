package my.ourtech.route

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
fun AppearanceSelector(value: String, onChange: (String) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf(
                "system" to R.string.appearance_system,
                "light" to R.string.appearance_light,
                "dark" to R.string.appearance_dark,
                "amoled" to R.string.appearance_amoled
            ).forEach { (key, titleRes) ->
                Row(Modifier.fillMaxWidth().ourRouteDpadFocusRing().clickable { onChange(key) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = value == key, onClick = null); Text(stringResource(titleRes))
                }
            }
        }
    }
}
