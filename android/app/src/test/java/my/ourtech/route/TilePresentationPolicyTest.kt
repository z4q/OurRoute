package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TilePresentationPolicyTest {
    @Test fun androidEightAndNineShowStatusInTheTileLabel() {
        assertEquals(
            TileTextResources(R.string.tile_awaiting_handshake, null),
            TilePresentationPolicy.textResources(28, R.string.tile_awaiting_handshake)
        )
    }

    @Test fun androidTenAndNewerKeepBrandLabelAndUseSubtitleForStatus() {
        assertEquals(
            TileTextResources(R.string.app_name, R.string.tile_degraded),
            TilePresentationPolicy.textResources(29, R.string.tile_degraded)
        )
    }
}
