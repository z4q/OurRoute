package my.ourtech.route

internal object ConnectionMessages {
    fun afterVerifiedRecovery(wasInterruptedUnexpectedly: Boolean): Int? =
        if (wasInterruptedUnexpectedly) R.string.connection_recovered else null
}
