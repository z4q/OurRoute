package my.ourtech.route

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalContext

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun HandshakeBenchmarkPanel(
    profiles: ProfileCatalog,
    measurements: Map<String, HandshakeResponseSeries>
) {
    val context = LocalContext.current
    val measured = profiles.profiles.mapNotNull { profile ->
        measurements[profile.id]?.medianMs?.let { median ->
            Triple(profile.name, median, measurements[profile.id]?.samplesMs.orEmpty())
        }
    }
    val fastest = measured.minByOrNull { it.second }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.ui_server_response_comparison_a836ad20), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.ui_compare_saved_profiles_by_conn_31fd73be), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (fastest != null && measured.size > 1) {
                Text(stringResource(R.string.ui_fastest_observed_median_1_s_2__84f74b8d, fastest.first, HandshakeResponseTiming.format(context, fastest.second)), fontWeight = FontWeight.SemiBold)
            }
            profiles.profiles.forEach { profile ->
                val series = measurements[profile.id]
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(profile.name, fontWeight = FontWeight.Medium)
                        Text(
                            series?.let { pluralStringResource(R.plurals.benchmark_sample_count, it.samplesMs.size, HandshakeResponseTiming.format(context, it.medianMs), it.samplesMs.size) }
                                ?: stringResource(R.string.ui_no_completed_handshake_measure_2f3075de),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(series?.let { stringResource(R.string.ui_latest_1_s_214b14e7, HandshakeResponseTiming.format(context, it.latestMs)) } ?: stringResource(R.string.ui_text_1b93795b), style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(
                stringResource(R.string.ui_each_sample_is_measured_from_c_0001eebf, HandshakeResponseSeries.MAX_SAMPLES),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
