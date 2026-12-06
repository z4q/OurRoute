package my.ourtech.route

enum class ApplicationRoutingMode(
    @param:androidx.annotation.StringRes
    @get:androidx.annotation.StringRes
    val labelRes: Int,
    @param:androidx.annotation.StringRes
    @get:androidx.annotation.StringRes
    val descriptionRes: Int
) {
    INCLUDE_SELECTED(R.string.routing_mode_include, R.string.routing_mode_include_description),
    EXCLUDE_SELECTED(R.string.routing_mode_exclude, R.string.routing_mode_exclude_description),
    ALL_APPS(R.string.routing_mode_all, R.string.routing_mode_all_description);

    companion object {
        fun fromStored(value: String?): ApplicationRoutingMode = entries.firstOrNull { it.name == value } ?: INCLUDE_SELECTED
    }
}
