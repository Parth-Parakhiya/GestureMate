package com.gesturemate.app

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.security.advancedprotection.AdvancedProtectionManager
import android.provider.Settings

/** Reads which accessibility services are switched on. */
object AccessibilityStatus {

    /** Apps that also act on double-tap; running both makes taps fire twice. */
    private val OTHER_DOUBLE_TAP_APPS = setOf(
        "com.jamworks.doubletaptosleepscreenoff",
        "com.jamworks.hyper.doubletaptosleepscreenoff",
        "com.ah.taplock",
    )

    private fun enabledServices(context: Context): List<ComponentName> =
        Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        )
            ?.split(':')
            ?.mapNotNull { ComponentName.unflattenFromString(it) }
            .orEmpty()

    fun isGestureMateEnabled(context: Context): Boolean =
        ComponentName(context, GestureMateService::class.java) in enabledServices(context)

    /**
     * Android 17's Advanced Protection turns off accessibility services that aren't accessibility
     * tools, GestureMate's included. Needs QUERY_ADVANCED_PROTECTION_MODE (a normal permission).
     */
    fun advancedProtectionOn(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        val enabled = runCatching {
            context.getSystemService(AdvancedProtectionManager::class.java)?.isAdvancedProtectionEnabled == true
        }.getOrDefault(false)
        return advancedProtectionBlocks(Build.VERSION.SDK_INT, enabled)
    }

    fun hasConflict(context: Context): Boolean =
        enabledServices(context).any { it.packageName in OTHER_DOUBLE_TAP_APPS }
}
