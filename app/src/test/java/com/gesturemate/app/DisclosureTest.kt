package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DisclosureTest {
    @Test fun advancedProtectionIsSaidPlainly() {
        assertEquals(OffReason.ADVANCED_PROTECTION, offReason(serviceOn = false, stopped = true, advancedProtection = true))
        assertEquals(OffReason.STOPPED, offReason(serviceOn = false, stopped = true, advancedProtection = false))
        assertEquals(OffReason.OFF, offReason(serviceOn = false, stopped = false, advancedProtection = false))
        assertNull(offReason(serviceOn = true, stopped = false, advancedProtection = true))
    }

    @Test fun restrictedGuideOnlyForSideloadsOnNewAndroid() {
        assertTrue(needsRestrictedGuide(33, 4, everEnabled = false))
        assertTrue(needsRestrictedGuide(37, 3, everEnabled = false))
        assertFalse(needsRestrictedGuide(32, 4, everEnabled = false))
        assertFalse(needsRestrictedGuide(33, 2, everEnabled = false)) // the store
        assertFalse(needsRestrictedGuide(33, 0, everEnabled = false)) // unspecified (adb)
        assertFalse(needsRestrictedGuide(33, 4, everEnabled = true))
    }

    // Android 16 has Advanced Protection but doesn't turn accessibility services off for it; 17 does.
    @Test fun advancedProtectionOnlyBlocksFromAndroid17() {
        assertFalse(advancedProtectionBlocks(sdk = 36, enabled = true))
        assertTrue(advancedProtectionBlocks(sdk = 37, enabled = true))
        assertFalse(advancedProtectionBlocks(sdk = 37, enabled = false))
    }

    // Only a tap on Agree skips the disclosure later: having the service on once doesn't prove it.
    @Test fun disclosureAgreementIsKeptOnThisPhone() {
        assertTrue(Prefs.isStateKey(Prefs.KEY_DISCLOSURE_AGREED))
    }
}
