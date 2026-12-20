package com.gesturemate.app

/**
 * Runs an action from the lock screen only once the user unlocks, like the notification shade:
 * while [locked], [run] keeps the action (one at a time; a newer one replaces it) and calls [ask]
 * to bring up Android's unlock (fingerprint, face or PIN). [unlocked] runs it; [cancelled] drops it.
 */
class UnlockGate(private val locked: () -> Boolean, private val ask: () -> Unit) {
    private var waiting: (() -> Unit)? = null

    fun run(action: () -> Unit) {
        if (!locked()) {
            waiting = null
            action()
            return
        }
        waiting = action
        ask()
    }

    fun unlocked() {
        val action = waiting ?: return
        waiting = null
        action()
    }

    fun cancelled() {
        waiting = null
    }

    companion object {
        /** The running service's gate; null while the service isn't running. */
        var shared: UnlockGate? = null
    }
}
