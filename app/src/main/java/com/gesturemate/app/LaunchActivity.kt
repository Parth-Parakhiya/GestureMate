package com.gesturemate.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast

/**
 * Invisible trampoline for actions that open another app: the camera, the
 * assistant or an app the user chose. It wakes the screen if needed and shows
 * over the lock screen, then:
 *  - camera: opens the lock-screen-safe camera while locked (like double-pressing
 *    the power button), the normal camera otherwise;
 *  - apps, the assistant and an app shortcut's intent: asks Android to unlock first (fingerprint, face or PIN),
 *    then opens them.
 */
@SuppressLint("CustomSplashScreen") // Not a splash screen: it shows nothing and finishes at once.
class LaunchActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val keyguard = getSystemService(KeyguardManager::class.java)
        val locked = keyguard.isKeyguardLocked

        when (intent.getStringExtra(EXTRA_WHAT)) {
            WHAT_CAMERA -> {
                val action = if (locked && keyguard.isDeviceSecure) {
                    MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
                } else {
                    MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
                }
                open(Intent(action))
                finish()
            }
            WHAT_APP, WHAT_ASSISTANT, WHAT_INTENT -> {
                val what = intent.getStringExtra(EXTRA_WHAT)
                val target = target() ?: run {
                    if (what == WHAT_INTENT) GestureMateService.instance?.shortcutFailed()
                    return finish()
                }
                // A shortcut that can't start says so; the others stay quiet as before.
                val opened = {
                    val ok = open(target)
                    if (what == WHAT_INTENT) GestureMateService.instance?.let { if (ok) it.shortcutOpened() else it.shortcutFailed() }
                }
                if (!locked) {
                    opened()
                    finish()
                    return
                }
                askUnlock { ok ->
                    if (ok) opened()
                    finish()
                }
            }
            WHAT_UNLOCK -> {
                // An island action from the lock screen: it runs once the user unlocks.
                if (!locked) {
                    UnlockGate.shared?.unlocked()
                    finish()
                    return
                }
                askUnlock { ok ->
                    if (ok) UnlockGate.shared?.unlocked() else UnlockGate.shared?.cancelled()
                    finish()
                }
            }
            else -> finish()
        }
    }

    private fun target(): Intent? = when (intent.getStringExtra(EXTRA_WHAT)) {
        WHAT_APP -> intent.getStringExtra(EXTRA_PACKAGE)?.let { packageManager.getLaunchIntentForPackage(it) }
            ?: run {
                Toast.makeText(this, R.string.hud_app_missing, Toast.LENGTH_SHORT).show()
                null
            }
        // Already cleaned by ShortcutIntent.sanitize before it got here.
        WHAT_INTENT -> intent.getStringExtra(EXTRA_INTENT_URI)
            ?.let { runCatching { Intent.parseUri(it, Intent.URI_INTENT_SCHEME) }.getOrNull() }
            ?.also { it.flags = allowedLaunchFlags(it.flags) }
        WHAT_ASSISTANT -> listOf(Intent.ACTION_ASSIST, Intent.ACTION_VOICE_COMMAND)
            .map { Intent(it) }
            .firstOrNull { it.resolveActivity(packageManager) != null }
        else -> null
    }

    private fun open(target: Intent): Boolean =
        runCatching { startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    private var pendingUnlock: (() -> Unit)? = null

    /**
     * Asks Android to unlock (fingerprint, face or PIN), then reports whether the user did.
     * The ask waits until this window has finished showing over the lock screen: asked any
     * earlier, the lock screen hides its PIN pad when that transition ends and cancels the ask.
     */
    private fun askUnlock(result: (Boolean) -> Unit) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        pendingUnlock = {
            keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = done(true, "succeeded")
                override fun onDismissCancelled() = done(false, "cancelled")
                override fun onDismissError() = done(false, "error")

                private fun done(ok: Boolean, how: String) {
                    if (BuildConfig.DEBUG) Log.d("GestureMate", "unlock: $how")
                    result(ok)
                }
            })
        }
        // In case the system never reports the window as shown.
        window.decorView.postDelayed({ askNow("fallback") }, UNLOCK_FALLBACK_MS)
    }

    override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        askNow("shown")
    }

    private fun askNow(why: String) {
        val ask = pendingUnlock ?: return
        pendingUnlock = null
        if (BuildConfig.DEBUG) Log.d("GestureMate", "unlock: asking ($why)")
        ask()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val EXTRA_WHAT = "what"
        private const val EXTRA_PACKAGE = "package"
        const val WHAT_CAMERA = "camera"
        const val WHAT_APP = "app"
        const val WHAT_ASSISTANT = "assistant"
        const val WHAT_UNLOCK = "unlock"
        const val WHAT_INTENT = "intent"
        private const val EXTRA_INTENT_URI = "intent_uri"
        private const val UNLOCK_FALLBACK_MS = 1000L

        fun intent(context: Context, what: String, packageName: String? = null, uri: String? = null): Intent =
            Intent(context, LaunchActivity::class.java)
                .putExtra(EXTRA_WHAT, what)
                .putExtra(EXTRA_PACKAGE, packageName)
                .putExtra(EXTRA_INTENT_URI, uri)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                )
    }
}
