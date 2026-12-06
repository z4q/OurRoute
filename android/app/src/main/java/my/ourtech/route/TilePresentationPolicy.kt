package my.ourtech.route

internal data class TileTextResources(val label: Int, val subtitle: Int?)

/** Quick Settings added the dedicated subtitle field in Android 10 (API 29). */
internal object TilePresentationPolicy {
    fun textResources(apiLevel: Int, status: Int): TileTextResources =
        if (apiLevel >= 29) TileTextResources(R.string.app_name, status)
        else TileTextResources(status, null)
}
