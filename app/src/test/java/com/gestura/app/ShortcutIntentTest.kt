package com.gestura.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutIntentTest {
    private val grants = 0x1 or 0x2 or 0x40 or 0x80 // FLAG_GRANT_READ/WRITE/PERSISTABLE/PREFIX

    @Test fun ownPackageRejected() =
        assertEquals(ShortcutVerdict.Reject, shortcutVerdict(ShortcutFacts("x", "com.gestura.app", false, 0), "com.gestura.app"))

    @Test fun unresolvedRejected() =
        assertEquals(ShortcutVerdict.Reject, shortcutVerdict(ShortcutFacts("x", null, false, 0), "com.gestura.app"))

    @Test fun callBecomesDial() = assertEquals(
        "android.intent.action.DIAL",
        (shortcutVerdict(ShortcutFacts("android.intent.action.CALL", "com.google.android.dialer", false, 0), "com.gestura.app") as ShortcutVerdict.Launch).action,
    )

    @Test fun otherActionsKept() = assertEquals(
        "android.intent.action.VIEW",
        (shortcutVerdict(ShortcutFacts("android.intent.action.VIEW", "com.maps", false, 0), "com.gestura.app") as ShortcutVerdict.Launch).action,
    )

    @Test fun grantFlagsAndSelectorCleared() {
        val v = shortcutVerdict(ShortcutFacts("android.intent.action.VIEW", "com.maps", true, grants or 0x10000000), "com.gestura.app") as ShortcutVerdict.Launch
        assertEquals(grants, v.clearFlags)
        assertTrue(v.clearSelector)
    }

    @Test fun launchFlagsAreAnAllowList() {
        val noisy = grants or 0x10000000 or 0x04000000 or 0x00008000 or 0x00001000 or 0x00001000 or 0x00400000
        assertEquals(0x10000000 or 0x04000000, allowedLaunchFlags(noisy))
        assertEquals(0, allowedLaunchFlags(grants))
    }

    @Test fun unexportedOrProtectedTargetRefused() {
        assertTrue(targetAllowed(exported = true, permission = null))
        assertEquals(false, targetAllowed(exported = false, permission = null))
        assertEquals(false, targetAllowed(exported = true, permission = "android.permission.BLUETOOTH_CONNECT"))
    }

    @Test fun cleanIntentClearsNothing() {
        val v = shortcutVerdict(ShortcutFacts("android.intent.action.VIEW", "com.maps", false, 0x10000000), "com.gestura.app") as ShortcutVerdict.Launch
        assertEquals(0, v.clearFlags)
        assertEquals(false, v.clearSelector)
    }
}
