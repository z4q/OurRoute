package my.ourtech.route

import kotlinx.coroutines.CancellationException

/** Ensures saved credentials are erased only after the VPN backend confirms DOWN. */
internal object LocalDataResetCoordinator {
    enum class Result { COMPLETED, DISCONNECT_NOT_CONFIRMED, ERASURE_FAILED }

    suspend fun run(
        disconnectTunnel: suspend () -> Boolean,
        eraseLocalData: suspend () -> Unit
    ): Result {
        if (!disconnectTunnel()) return Result.DISCONNECT_NOT_CONFIRMED
        return try {
            eraseLocalData()
            Result.COMPLETED
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            Result.ERASURE_FAILED
        }
    }
}
