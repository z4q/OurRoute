package my.ourtech.route

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences

internal object AppInventoryConsentPolicy {
    fun isAccepted(acceptedVersion: Int, acceptedAtMillis: Long, currentVersion: Int): Boolean =
        acceptedVersion == currentVersion && acceptedAtMillis > 0L
}

/** Local, versioned consent for reading launcher-visible app inventory. */
@SuppressLint("UseKtx") // These consent gates require the synchronous commit result before proceeding.
class AppInventoryConsentStore(
    private val preferences: SharedPreferences,
    private val currentVersion: Int = CURRENT_VERSION
) {
    fun hasAcceptedCurrentVersion(): Boolean =
        AppInventoryConsentPolicy.isAccepted(
            preferences.getInt(KEY_ACCEPTED_VERSION, 0),
            preferences.getLong(KEY_ACCEPTED_AT, 0L),
            currentVersion
        )

    fun accept(acceptedAtMillis: Long = System.currentTimeMillis()): Boolean {
        require(acceptedAtMillis > 0L)
        return preferences.edit()
            .putInt(KEY_ACCEPTED_VERSION, currentVersion)
            .putLong(KEY_ACCEPTED_AT, acceptedAtMillis)
            .commit()
    }

    fun revoke(): Boolean = preferences.edit()
        .remove(KEY_ACCEPTED_VERSION)
        .remove(KEY_ACCEPTED_AT)
        .commit()

    fun acceptedVersion(): Int = preferences.getInt(KEY_ACCEPTED_VERSION, 0)
    fun acceptedAtMillis(): Long = preferences.getLong(KEY_ACCEPTED_AT, 0L)

    companion object {
        const val CURRENT_VERSION = 1
        private const val PREFERENCES = "ourroute_app_inventory_consent"
        private const val KEY_ACCEPTED_VERSION = "accepted_version"
        private const val KEY_ACCEPTED_AT = "accepted_at_ms"

        fun from(context: Context): AppInventoryConsentStore =
            AppInventoryConsentStore(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE))

        fun from(preferences: SharedPreferences): AppInventoryConsentStore = AppInventoryConsentStore(preferences)
    }
}
