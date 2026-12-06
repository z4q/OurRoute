package my.ourtech.route

import android.content.Context

/** Maps profile-import failures to messages that cannot echo untrusted config text. */
internal object ProfileImportErrors {
    @Suppress("UNUSED_PARAMETER")
    fun safeMessage(error: Throwable, fallback: String): String =
        fallback

    fun safeMessage(error: Throwable, fallback: String, context: Context): String =
        if (error is TunnelConfig.UnsupportedProfile) context.getString(error.messageResId) else fallback
}
