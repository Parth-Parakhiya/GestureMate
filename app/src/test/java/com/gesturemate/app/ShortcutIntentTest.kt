package com.gesturemate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutIntentTest {
    private val grants = 0x1 or 0x2 or 0x40 or 0x80 // FLAG_GRANT_READ/WRITE/PERSISTABLE/PREFIX

    @Test fun ownPackageRejected() =
        assertEquals(ShortcutVerdict.Reject, shortcutVerdict(ShortcutFacts("x", "com.gesturemate.app", false, 0), "com.gesturemate.app"))

    @Test fun unresolvedRejected() =
        assertEquals(ShortcutVerdict.Reject, shortcutVerdict(ShortcutFacts("x", null, false, 0), "com.gesturemate.app"))

    @Test fun callBecomesDial() = assertEquals(
        "android.intent.action.DIAL",
        (shortcutVerdict(ShortcutFacts("android.intent.action.CALL", "com.google.android.dialer", false, 0), "com.gesturemate.app") as ShortcutVerdict.Launch).action,
    )

    @Test fun otherActionsKept() = assertEquals(
        "android.intent.action.VIEW",
        (shortcutVerdict(ShortcutFacts("android.intent.action.VIEW", "com.maps", false, 0), "com.gesturemate.app") as ShortcutVerdict.Launch).action,
    )

    @Test fun grantFlagsAndSelectorCleared() {
        val v = shortcutVerdict(ShortcutFacts("android.intent.action.VIEW", "com.maps", true, grants or 0x10000000), "com.gesturemate.app") as ShortcutVerdict.Launch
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
        val v = shortcutVerdict(ShortcutFacts("android.intent.action.VIEW", "com.maps", false, 0x10000000), "com.gesturemate.app") as ShortcutVerdict.Launch
        assertEquals(0, v.clearFlags)
        assertEquals(false, v.clearSelector)
    }

    // ---- an intent that names no component: every activity that could take it ----

    private val own = "com.gesturemate.app"
    private fun t(pkg: String, exported: Boolean = true, permission: String? = null) = TargetFacts(pkg, exported, permission)

    @Test fun implicitWithNoTakerRefused() = assertEquals(ImplicitTarget.Refuse, implicitTarget(emptyList(), own))

    @Test fun implicitWithOneTakerIsPinned() = assertEquals(ImplicitTarget.Pin("com.maps"), implicitTarget(listOf(t("com.maps")), own))

    /** Several allowed takers: the system chooser may show, and it can offer only these. */
    @Test fun implicitWithSeveralAllowedTakersChooses() =
        assertEquals(ImplicitTarget.Choose, implicitTarget(listOf(t("com.maps"), t("com.other")), own))

    /** The chooser would offer a guarded or unexported one under GestureMate's identity: refuse it all. */
    @Test fun implicitWithAnyGuardedTakerRefused() {
        assertEquals(ImplicitTarget.Refuse, implicitTarget(listOf(t("com.maps"), t("com.secret", permission = "android.permission.CALL_PRIVILEGED")), own))
        assertEquals(ImplicitTarget.Refuse, implicitTarget(listOf(t("com.maps"), t("com.hidden", exported = false)), own))
        assertEquals(ImplicitTarget.Refuse, implicitTarget(listOf(t("com.secret", permission = "x")), own))
    }

    @Test fun implicitReachingGestureMateRefused() =
        assertEquals(ImplicitTarget.Refuse, implicitTarget(listOf(t("com.maps"), t(own)), own))
}
