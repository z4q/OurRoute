package my.ourtech.route

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Routing presets are encrypted independently from profiles but share the same Keystore protection. */
data class RoutingPreset(
    val id: String,
    val name: String,
    val profileId: String,
    val packages: Set<String>,
    val launchPackage: String?,
    val routingMode: ApplicationRoutingMode = ApplicationRoutingMode.INCLUDE_SELECTED,
    val autoReconnect: Boolean = false,
    val icon: String? = null
)

data class RoutingPresetDraft(
    val name: String,
    val profileId: String,
    val packages: Set<String>,
    val launchPackage: String?,
    val routingMode: ApplicationRoutingMode,
    val autoReconnect: Boolean,
    val icon: String?
)

class PresetStore(private val vault: ProfileVault) {
    companion object { private val lock = Any(); private const val format = "ourroute-presets"; private const val maxPresets = 30; private const val maxApps = 100 }

    fun read(): List<RoutingPreset> = synchronized(lock) {
        val raw = vault.load() ?: return emptyList()
        val root = JSONObject(raw)
        require(root.getString("format") == format && root.getInt("version") in 1..2) { "Unsupported preset store." }
        val version = root.getInt("version")
        val array = root.getJSONArray("presets")
        require(array.length() <= maxPresets) { "Invalid preset store." }
        val values = (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            val packages = item.getJSONArray("packages").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
            require(packages.size <= maxApps && packages.all { it.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) })
            val launch = if (item.isNull("launch")) null else item.getString("launch")
            val mode = if (version >= 2) ApplicationRoutingMode.fromStored(item.optString("mode")) else ApplicationRoutingMode.INCLUDE_SELECTED
            require(mode != ApplicationRoutingMode.INCLUDE_SELECTED || packages.isNotEmpty())
            require(launch == null || launch.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")))
            val icon = item.optString("icon").takeUnless { it.isBlank() || it == "null" }?.take(8)
            RoutingPreset(item.getString("id"), ProfileStore.safeName(item.getString("name")), item.getString("profile"), packages, launch,
                mode, if (version >= 2) item.optBoolean("autoReconnect", true) else true, icon)
        }
        require(values.map { it.id }.toSet().size == values.size) { "Duplicate preset ID." }
        values
    }

    fun save(
        name: String,
        profileId: String,
        packages: Set<String>,
        launchPackage: String? = null,
        routingMode: ApplicationRoutingMode = ApplicationRoutingMode.INCLUDE_SELECTED,
        autoReconnect: Boolean = false,
        icon: String? = null
    ): List<RoutingPreset> = synchronized(lock) {
        require(profileId.matches(Regex("[A-Za-z0-9-]{1,64}")))
        validatePackages(packages, routingMode)
        require(launchPackage == null || launchPackage.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")))
        require(launchPackage == null || ApplicationRoutingPolicy.isRouted(launchPackage, packages, routingMode))
        val old = read(); require(old.size < maxPresets) { "Too many presets." }
        write(old + RoutingPreset(UUID.randomUUID().toString(), ProfileStore.safeName(name), profileId, packages, launchPackage, routingMode, autoReconnect, cleanIcon(icon)))
    }

    fun remove(id: String): List<RoutingPreset> = synchronized(lock) { write(read().filterNot { it.id == id }) }

    fun rename(id: String, name: String): List<RoutingPreset> = synchronized(lock) {
        val old = read(); require(old.any { it.id == id }) { "Preset not found." }
        write(old.map { if (it.id == id) it.copy(name = ProfileStore.safeName(name)) else it })
    }

    fun edit(preset: RoutingPreset): List<RoutingPreset> = synchronized(lock) {
        val old = read(); require(old.any { it.id == preset.id }) { "Preset not found." }
        require(preset.profileId.matches(Regex("[A-Za-z0-9-]{1,64}")))
        validatePackages(preset.packages, preset.routingMode)
        require(preset.launchPackage == null || preset.launchPackage.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")))
        require(preset.launchPackage == null || ApplicationRoutingPolicy.isRouted(preset.launchPackage, preset.packages, preset.routingMode))
        write(old.map { if (it.id == preset.id) preset.copy(name = ProfileStore.safeName(preset.name), icon = cleanIcon(preset.icon)) else it })
    }

    fun duplicate(id: String, name: String? = null): List<RoutingPreset> = synchronized(lock) {
        val old = read(); val source = old.firstOrNull { it.id == id } ?: error("Preset not found.")
        require(old.size < maxPresets) { "Too many presets." }
        val copy = source.copy(id = UUID.randomUUID().toString(), name = ProfileStore.safeName(name ?: "${source.name} copy"))
        write(old + copy)
    }

    private fun validatePackages(packages: Set<String>, mode: ApplicationRoutingMode) {
        require(packages.size <= maxApps && packages.all { it.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) })
        require(mode != ApplicationRoutingMode.INCLUDE_SELECTED || packages.isNotEmpty()) { "An include-selected preset needs at least one app." }
    }

    private fun cleanIcon(icon: String?): String? = icon?.filterNot { it.isISOControl() }?.trim()?.take(8)?.ifBlank { null }

    private fun write(presets: List<RoutingPreset>): List<RoutingPreset> {
        val array = JSONArray()
        presets.forEach { p -> array.put(JSONObject().put("id", p.id).put("name", p.name).put("profile", p.profileId).put("packages", JSONArray(p.packages.toList())).put("launch", p.launchPackage ?: JSONObject.NULL)
            .put("mode", p.routingMode.name).put("autoReconnect", p.autoReconnect).put("icon", p.icon ?: JSONObject.NULL)) }
        vault.save(JSONObject().put("format", format).put("version", 2).put("presets", array).toString())
        return presets
    }
}
