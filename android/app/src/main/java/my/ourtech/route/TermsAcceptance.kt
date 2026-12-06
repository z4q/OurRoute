package my.ourtech.route

import android.annotation.SuppressLint
import android.content.SharedPreferences

/** Versioned legal copy and the local acceptance record. */
object TermsAndConditions {
    const val CURRENT_VERSION = 2
    val EFFECTIVE_DATE_RES = R.string.legal_effective_date

    data class Section(val headingRes: Int, val bodyRes: Int)
    val sections = listOf(
        Section(R.string.terms_section_about_title, R.string.terms_section_about_body),
        Section(R.string.terms_section_vpn_service_title, R.string.terms_section_vpn_service_body),
        Section(R.string.terms_section_responsibility_title, R.string.terms_section_responsibility_body),
        Section(R.string.terms_section_enforcement_title, R.string.terms_section_enforcement_body),
        Section(R.string.terms_section_warranties_title, R.string.terms_section_warranties_body),
        Section(R.string.terms_section_liability_title, R.string.terms_section_liability_body)
    )

    val USE_AT_OWN_RISK_RES = R.string.terms_use_at_own_risk
    val ACCEPTANCE_TEXT_RES = R.string.terms_acceptance_text
}

class TermsAcceptanceStore(
    private val preferences: SharedPreferences,
    private val currentVersion: Int = TermsAndConditions.CURRENT_VERSION
) {
    fun hasAcceptedCurrentVersion(): Boolean =
        preferences.getInt(KEY_ACCEPTED_VERSION, 0) == currentVersion &&
            preferences.getLong(KEY_ACCEPTED_AT, 0L) > 0L

    fun acceptedVersion(): Int = preferences.getInt(KEY_ACCEPTED_VERSION, 0)

    fun acceptedAtMillis(): Long = preferences.getLong(KEY_ACCEPTED_AT, 0L)

    @SuppressLint("ApplySharedPref", "UseKtx")
    fun accept(acceptedAtMillis: Long = System.currentTimeMillis()): Boolean {
        require(acceptedAtMillis > 0L)
        return preferences.edit()
            .putInt(KEY_ACCEPTED_VERSION, currentVersion)
            .putLong(KEY_ACCEPTED_AT, acceptedAtMillis)
            .commit()
    }

    companion object {
        private const val PREFERENCES = "ourroute_legal"
        private const val KEY_ACCEPTED_VERSION = "terms_accepted_version"
        private const val KEY_ACCEPTED_AT = "terms_accepted_at_ms"

        fun from(preferences: SharedPreferences): TermsAcceptanceStore = TermsAcceptanceStore(preferences)
        fun from(context: android.content.Context): TermsAcceptanceStore =
            TermsAcceptanceStore(context.getSharedPreferences(PREFERENCES, android.content.Context.MODE_PRIVATE))
    }
}
