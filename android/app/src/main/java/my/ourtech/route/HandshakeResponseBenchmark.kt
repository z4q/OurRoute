package my.ourtech.route

import org.json.JSONArray
import org.json.JSONObject

data class HandshakeResponseSeries(val samplesMs: List<Long>) {
    val latestMs: Long? get() = samplesMs.lastOrNull()
    val medianMs: Long? get() {
        if (samplesMs.isEmpty()) return null
        val sorted = samplesMs.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle]
        else (sorted[middle - 1] + sorted[middle]) / 2
    }

    fun append(sampleMs: Long): HandshakeResponseSeries {
        require(sampleMs in 1..MAX_SAMPLE_MS) { "Invalid handshake response measurement." }
        return copy(samplesMs = (samplesMs + sampleMs).takeLast(MAX_SAMPLES))
    }

    companion object {
        const val MAX_SAMPLES = 10
        const val MAX_SAMPLE_MS = 600_000L
        val Empty = HandshakeResponseSeries(emptyList())
    }
}

/** Encrypted recent connect-to-first-handshake observations, indexed by profile ID. */
class HandshakeResponseBenchmarkStore(private val vault: ProfileVault) {
    companion object {
        private val lock = Any()
        private const val FORMAT = "ourroute-handshake-response-benchmarks"
        private const val VERSION = 1
        private const val MAX_PROFILES = 20
    }

    fun read(): Map<String, HandshakeResponseSeries> = synchronized(lock) { readLocked() }

    fun record(profileId: String, sampleMs: Long): Map<String, HandshakeResponseSeries> = synchronized(lock) {
        validateProfileId(profileId)
        val values = readLocked().toMutableMap()
        values[profileId] = (values[profileId] ?: HandshakeResponseSeries.Empty).append(sampleMs)
        require(values.size <= MAX_PROFILES) { "Too many profile benchmarks." }
        val profiles = JSONArray()
        values.toSortedMap().forEach { (id, series) ->
            profiles.put(JSONObject().put("profile", id).put("samples", JSONArray(series.samplesMs)))
        }
        vault.save(JSONObject().put("format", FORMAT).put("version", VERSION).put("profiles", profiles).toString())
        values
    }

    fun remove(profileId: String): Map<String, HandshakeResponseSeries> = synchronized(lock) {
        validateProfileId(profileId)
        val values = readLocked().toMutableMap().apply { remove(profileId) }
        val profiles = JSONArray()
        values.toSortedMap().forEach { (id, series) ->
            profiles.put(JSONObject().put("profile", id).put("samples", JSONArray(series.samplesMs)))
        }
        vault.save(JSONObject().put("format", FORMAT).put("version", VERSION).put("profiles", profiles).toString())
        values
    }

    private fun readLocked(): Map<String, HandshakeResponseSeries> {
        val raw = vault.load() ?: return emptyMap()
        val root = JSONObject(raw)
        require(root.getString("format") == FORMAT && root.getInt("version") == VERSION) {
            "Unsupported handshake benchmark store."
        }
        val profiles = root.getJSONArray("profiles")
        require(profiles.length() <= MAX_PROFILES) { "Invalid handshake benchmark store." }
        val values = linkedMapOf<String, HandshakeResponseSeries>()
        for (index in 0 until profiles.length()) {
            val item = profiles.getJSONObject(index)
            val id = item.getString("profile")
            validateProfileId(id)
            val samples = item.getJSONArray("samples")
            require(samples.length() <= HandshakeResponseSeries.MAX_SAMPLES) { "Invalid handshake benchmark store." }
            val series = HandshakeResponseSeries((0 until samples.length()).map { samples.getLong(it) })
            require(series.samplesMs.all { it in 1..HandshakeResponseSeries.MAX_SAMPLE_MS }) {
                "Invalid handshake benchmark store."
            }
            require(values.put(id, series) == null) { "Duplicate profile benchmark." }
        }
        return values
    }

    private fun validateProfileId(profileId: String) {
        require(profileId.matches(Regex("[A-Za-z0-9-]{1,64}"))) { "Invalid profile ID." }
    }
}
