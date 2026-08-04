package org.jetbrains.kotlin.mhp.models

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AccessTypeTest {
    @Test
    fun safeAccessCombinationsDoNotRace() {
        assertFalse(AccessType.READ.canRaceWith(AccessType.READ))
        assertFalse(AccessType.READ.canRaceWith(AccessType.THREAD_SAFE))
        assertFalse(AccessType.THREAD_SAFE.canRaceWith(AccessType.READ))
        assertFalse(AccessType.THREAD_SAFE.canRaceWith(AccessType.THREAD_SAFE))
    }

    @Test
    fun threadSafeAccessesRemainConservativeWithWritesAndUnknownEffects() {
        assertTrue(AccessType.THREAD_SAFE.canRaceWith(AccessType.WRITE))
        assertTrue(AccessType.THREAD_SAFE.canRaceWith(AccessType.UNKNOWN))
    }
}
