package my.ourtech.route

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** All profile contents and names are stored together inside the encrypted vault. */
data class StoredProfile(val id: String, val name: String, val config: String)
data class ProfileCatalog(val activeId: String?, val profiles: List<StoredProfile>) {
    val active: StoredProfile? get() = profiles.firstOrNull { it.id == activeId }
}

class DuplicateProfileException(val existing: StoredProfile) : IllegalArgumentException("A matching profile already exists.")

class ProfileStore(private val vault: ProfileVault) {
    companion object {
        private val lock = Any()
        private const val format = "ourroute-profiles"
        private const val maxProfiles = 20
        fun safeName(name: String): String {
            val clean = name.filterNot { it.isISOControl() }.trim().take(80)
            return clean.ifBlank { "WireGuard profile" }
        }
    }

    fun read(): ProfileCatalog = synchronized(lock) { readLocked() }

    fun add(name: String, config: String): ProfileCatalog = synchronized(lock) {
        require(config.toByteArray(Charsets.UTF_8).size <= 131072) { "Profile is too large." }
        TunnelConfig.validateProfile(config)
        val old = readLocked()
        val normalized = canonicalConfig(config)
        old.profiles.firstOrNull { canonicalConfigOrNull(it.config) == normalized }?.let {
            throw DuplicateProfileException(it)
        }
        require(old.profiles.size < maxProfiles) { "Too many profiles." }
        val entry = StoredProfile(UUID.randomUUID().toString(), safeName(name), config)
        saveLocked(ProfileCatalog(entry.id, old.profiles + entry))
    }

    fun select(id: String): ProfileCatalog = synchronized(lock) {
        val old = readLocked()
        require(old.profiles.any { it.id == id }) { "Profile not found." }
        saveLocked(old.copy(activeId = id))
    }

    fun rename(id: String, name: String): ProfileCatalog = synchronized(lock) {
        val old = readLocked()
        require(old.profiles.any { it.id == id }) { "Profile not found." }
        saveLocked(old.copy(profiles = old.profiles.map { if (it.id == id) it.copy(name = safeName(name)) else it }))
    }

    fun remove(id: String): ProfileCatalog = synchronized(lock) {
        val old = readLocked()
        require(old.profiles.any { it.id == id }) { "Profile not found." }
        val rest = old.profiles.filterNot { it.id == id }
        saveLocked(ProfileCatalog(if (old.activeId == id) rest.firstOrNull()?.id else old.activeId, rest))
    }

    private fun readLocked(): ProfileCatalog {
        val raw = vault.load() ?: return ProfileCatalog(null, emptyList())
        // Earlier releases stored one encrypted WireGuard config directly.
        if (!raw.trimStart().startsWith("{")) {
            // Keep older profiles visible even if new safety checks reject them;
            // the user must still be able to remove or replace such a profile.
            return ProfileCatalog("previous", listOf(StoredProfile("previous", "Imported profile", raw)))
        }
        val json = JSONObject(raw)
        require(json.getString("format") == format && json.getInt("version") == 1) { "Unsupported profile store." }
        val array = json.getJSONArray("profiles")
        require(array.length() <= maxProfiles) { "Invalid profile store." }
        val entries = (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            val id = item.getString("id")
            require(id.matches(Regex("[A-Za-z0-9-]{1,64}"))) { "Invalid profile ID." }
            val name = item.getString("name")
            require(name == safeName(name)) { "Invalid profile name." }
            val config = item.getString("config")
            require(config.toByteArray(Charsets.UTF_8).size <= 131072) { "Invalid profile." }
            StoredProfile(id, name, config)
        }
        require(entries.map { it.id }.toSet().size == entries.size) { "Duplicate profile ID." }
        val active = if (json.isNull("active")) null else json.getString("active")
        require((active == null && entries.isEmpty()) || entries.any { it.id == active }) { "Invalid selected profile." }
        return ProfileCatalog(active, entries)
    }

    private fun saveLocked(catalog: ProfileCatalog): ProfileCatalog {
        val array = JSONArray()
        catalog.profiles.forEach { entry ->
            array.put(JSONObject().put("id", entry.id).put("name", entry.name).put("config", entry.config))
        }
        val json = JSONObject().put("format", format).put("version", 1)
            .put("active", catalog.activeId ?: JSONObject.NULL).put("profiles", array)
        vault.save(json.toString())
        return catalog
    }

    private fun canonicalConfig(config: String): String =
        com.wireguard.config.Config.parse(config.byteInputStream()).toWgQuickString().trim()

    private fun canonicalConfigOrNull(config: String): String? = try { canonicalConfig(config) } catch (_: Exception) { null }
}
