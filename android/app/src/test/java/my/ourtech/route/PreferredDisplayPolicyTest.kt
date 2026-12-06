package my.ourtech.route

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreferredDisplayPolicyTest {
    @Test fun doesNotMoveWhenPreferenceIsDisabledOrAlreadyApplied() {
        assertFalse(PreferredDisplayPolicy.shouldMove(false, false, "Main", "Bottom"))
        assertFalse(PreferredDisplayPolicy.shouldMove(true, true, "Main", "Bottom"))
    }

    @Test fun avoidsMoveWhenAlreadyOnPreferredDisplay() {
        assertFalse(PreferredDisplayPolicy.shouldMove(true, false, "Bottom", "Bottom"))
    }

    @Test fun movesToRememberedDisplayWhenItIsDifferent() {
        assertTrue(PreferredDisplayPolicy.shouldMove(true, false, "Main", "Bottom"))
    }

    @Test fun missingDisplayPreferenceFallsBackToCurrentScreen() {
        assertFalse(PreferredDisplayPolicy.shouldMove(true, false, "Main", null))
    }
}
