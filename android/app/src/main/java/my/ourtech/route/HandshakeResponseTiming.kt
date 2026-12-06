package my.ourtech.route

import android.content.Context

/** Elapsed time from a connection attempt until the first authenticated peer handshake. */
object HandshakeResponseTiming {
    fun elapsedMs(startedAtMs: Long, handshakeAtMs: Long): Long? =
        if (startedAtMs <= 0L || handshakeAtMs < startedAtMs) null else handshakeAtMs - startedAtMs

    fun format(context: Context, elapsedMs: Long?): String = when {
        elapsedMs == null -> context.getString(R.string.common_not_measured)
        elapsedMs < 1_000L -> context.getString(R.string.common_milliseconds, elapsedMs)
        else -> context.getString(R.string.common_seconds, elapsedMs / 1_000.0)
    }
}
