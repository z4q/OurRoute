package my.ourtech.route

/** Uses the saved display name because Android display IDs can change. */
internal object PreferredDisplayPolicy {
    fun shouldMove(
        rememberPreference: Boolean,
        alreadyApplied: Boolean,
        currentDisplayName: String?,
        preferredDisplayName: String?
    ): Boolean = rememberPreference && !alreadyApplied && preferredDisplayName != null && currentDisplayName != preferredDisplayName
}
