package com.gesturemate.app

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.util.Locale
import kotlin.math.sqrt

/** One sensor registration, as far as the detectors care: which type, wake-up or not, how fast. */
data class RegKey(val type: Int, val wakeUp: Boolean, val rateUs: Int, val latencyUs: Int)

/**
 * The sensor types in [new] that aren't in [old]: only these start from nothing, so only their
 * detectors need a reset. Swapping a type's wake-up and normal sensor, or changing its rate,
 * keeps the readings flowing and the detectors' state with them.
 */
fun typesStarting(old: Set<RegKey>, new: Set<RegKey>): Set<Int> =
    new.mapTo(HashSet()) { it.type } - old.mapTo(HashSet()) { it.type }

/** How a gesture runs with the screen off. */
enum class ScreenOffMode {
    /** Not with the screen off. */
    OFF,
    /** On a wake-up sensor, which wakes the phone only when there's something to read. */
    WAKE_UP_SENSOR,
    /** On the normal sensor, with the phone kept partly awake (awake mode). */
    AWAKE,
}

/**
 * [wanted]: the gesture is on with "Screen off too". [hasWakeSensor]: the phone has the wake-up
 * sensor it needs. [awakeOk]: the user agreed, on this phone, to keep it partly awake.
 */
fun screenOffMode(wanted: Boolean, hasWakeSensor: Boolean, awakeOk: Boolean): ScreenOffMode = when {
    !wanted -> ScreenOffMode.OFF
    hasWakeSensor -> ScreenOffMode.WAKE_UP_SENSOR
    awakeOk -> ScreenOffMode.AWAKE
    else -> ScreenOffMode.OFF
}

/**
 * The gestures ([Feature] names) the user agreed, on this phone, may use awake mode, from the
 * stored [Prefs.KEY_MOTION_AWAKE_OK]. Older versions stored one true for both: it counts for each
 * gesture whose "Screen off too" is on now ([screenOffOn]), not for one turned on later.
 */
fun awakeConsent(stored: Any?, screenOffOn: Set<String>): Set<String> = when (stored) {
    is Set<*> -> stored.filterIsInstance<String>().toSet()
    true -> screenOffOn
    else -> emptySet()
}

/**
 * What awake mode does now. [holdLock]: hold the screen-off lock with the normal sensors on.
 * [watchStill]: feed [StillnessTracker] to let go once the phone lies still. [endStillness]: a
 * stillness release is over (screen on, switched off, or "Also while it lies still" turned on).
 * [watchPocket]: keep proximity on to see whether the phone is in a pocket, or coming out of one.
 */
data class AwakeDecision(
    val holdLock: Boolean,
    val watchStill: Boolean,
    val endStillness: Boolean,
    val watchPocket: Boolean,
)

/**
 * [chopOff], [twistOff]: from [screenOffMode], so they carry the wake-up sensors and this phone's
 * consent. [hasSignificantMotion]: something can wake the phone after a stillness release; without
 * it the lock is never let go for stillness. [stillToo]: the user chose no stillness release.
 * [stillnessReached]: the lock was let go after the phone lay still. [budgetExhausted]: today's
 * [AwakeBudget] is used up. [pocketed]: the phone has been covered long enough ([PocketTimer]).
 */
fun awakeDecision(
    screenOn: Boolean,
    chopOff: ScreenOffMode,
    twistOff: ScreenOffMode,
    hasSignificantMotion: Boolean,
    stillToo: Boolean,
    stillnessReached: Boolean,
    budgetExhausted: Boolean,
    pocketed: Boolean,
): AwakeDecision {
    val wanted = !screenOn && (chopOff == ScreenOffMode.AWAKE || twistOff == ScreenOffMode.AWAKE)
    val releaseWhenStill = wanted && hasSignificantMotion && !stillToo
    val end = stillnessReached && !releaseWhenStill
    val hold = wanted && (!stillnessReached || end) && !budgetExhausted && !pocketed
    return AwakeDecision(
        holdLock = hold,
        watchStill = hold && releaseWhenStill,
        endStillness = end,
        watchPocket = wanted && !budgetExhausted,
    )
}

/**
 * Runs the motion and proximity detectors. Only the sensors that the enabled
 * gestures need are on, at the lowest rate that works:
 *  - screen on: accelerometer (fast only for back tap), gyroscope for twist,
 *    proximity for waves and pocket lock;
 *  - screen off: only for gestures the user allowed with the screen off, using
 *    "wake-up" sensors with batching so the phone isn't kept awake needlessly.
 *    Flip to silence samples a few times a second.
 *  - screen off on a phone without the wake-up sensor (awake mode, [ScreenOffMode.AWAKE]): the
 *    normal sensors at the screen-on rates, with the phone kept partly awake by a wake lock. After
 *    15 minutes lying still ([StillnessTracker]) the lock and sensors go until significant motion
 *    or the screen coming on. Covered for 10 s ([PocketTimer], on a wake-up proximity sensor) they
 *    go until it's uncovered, and once the lock has been held 90 minutes today ([AwakeBudget])
 *    they go for the rest of the day.
 *
 * Switching between these keeps the detectors' state (see [typesStarting]), so a chop that
 * lights the screen, or one made just after it, isn't lost. A gesture detected with the screen
 * off holds a short wake lock ([wakeFor]) until its action has run.
 *
 * Sensor callbacks run on their own thread; results are posted to the main thread.
 */
class MotionHub(
    private val context: Context,
    private val listener: (Gesture) -> Unit,
) : SensorEventListener {

    enum class Gesture(val feature: Feature) {
        CHOP(Feature.CHOP),
        TWIST(Feature.TWIST),
        BACK_TAP_2(Feature.BACK_TAP),
        BACK_TAP_3(Feature.BACK_TAP),
        SHAKE(Feature.SHAKE),
        FLIP_DOWN(Feature.FLIP),
        FLIP_UP(Feature.FLIP),
        PUT_AWAY(Feature.PUT_AWAY),
        WAVE(Feature.WAVE),
        WAVE_TWICE(Feature.WAVE),
        COVER_HOLD(Feature.WAVE),
    }

    private val sensors = context.getSystemService(SensorManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gesturemate:motion").apply {
        setReferenceCounted(false)
    }
    /** Awake mode: held while the screen is off. Never with the screen on. */
    private val screenOffLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gesturemate:screen-off").apply {
        setReferenceCounted(false)
    }
    /**
     * Awake mode's pocket watch, at screen-off: keeps the phone up until the proximity sensor's
     * first reading, or the fallback a moment later. Timed, so it is never left held.
     */
    private val pocketWaitLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gesturemate:pocket-wait").apply {
        setReferenceCounted(false)
    }
    private val accel: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val accelWake: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true)
    private val gyro: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val gyroWake: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE, true)
    private val proximity: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    /** Awake mode's pocket watch. Without a wake-up proximity sensor there's no pocket release. */
    private val proximityWake: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY, true)
    private val significantMotion: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)

    private val thread = HandlerThread("GestureMateSensors").apply { start() }
    private val sensorHandler = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())

    // Detectors (used on the sensor thread).
    private val motion = MotionProcessor()
    private val chop get() = motion.chop
    private val twist get() = motion.twist
    private val backTap get() = motion.backTap
    private val shake get() = motion.shake
    private val flip get() = motion.flip
    private val putAway get() = motion.putAway
    private val wave = WaveDetector()
    private val stillness = StillnessTracker()
    /** Sensor thread: start [stillness] over at the next sample, and whether "still" was posted. */
    private var stillRestart = false
    private var stillPosted = false

    /** What's switched on right now, decided on the main thread in [update]. */
    @Volatile private var active = Active()

    private data class Active(
        val chop: Boolean = false,
        val twist: Boolean = false,
        val backTap: Boolean = false,
        val shake: Boolean = false,
        val flip: Boolean = false,
        val putAwayFaceDown: Boolean = false,
        val putAwayPocket: Boolean = false,
        val putAwayDelayMs: Long = 0,
        val wave: Boolean = false,
        val testing: Feature? = null,
        val screenOn: Boolean = false,
        val chopOff: ScreenOffMode = ScreenOffMode.OFF,
        val twistOff: ScreenOffMode = ScreenOffMode.OFF,
        /** Awake mode is running: the screen-off lock is held and the normal sensors are on. */
        val awake: Boolean = false,
        /** Awake mode lets go after the phone has lain still: feed [stillness]. */
        val watchStill: Boolean = false,
    )

    private data class Registration(val sensor: Sensor, val rateUs: Int, val latencyUs: Int) {
        val key get() = RegKey(sensor.type, sensor.isWakeUpSensor, rateUs, latencyUs)
    }

    private var registered: Set<Registration> = emptySet()
    private var registeredScreenOn: Boolean? = null
    @Volatile private var near: Boolean? = null
    /** The last proximity reading (cm), for debug logs. */
    @Volatile private var nearRaw = 0f
    private var mediaStoppedAt = 0L
    private var recorder: BufferedWriter? = null
    /** The tester's labelled recording (all builds), see [GestureLab.recording]. */
    private var session: FileOutputStream? = null // sensor thread only: opened, written and closed there, in order
    private var sessionOpen = false // main thread: whether an open is queued or done
    private var sessionRows = RowBatch() // sensor thread: rows waiting for their once-a-second write

    private val playback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            if (!audio.isMusicActive) mediaStoppedAt = SystemClock.elapsedRealtime()
            lastScreenOn?.let { update(it) }
        }
    }
    private var playbackRegistered = false
    private var lastScreenOn: Boolean? = null
    private val graceOver = Runnable { lastScreenOn?.let { update(it) } }

    /**
     * Awake mode let go after the phone lay still: the lock and the motion sensors are off until
     * [significantMotionTrigger] fires or the screen turns on. Main thread.
     */
    private var stillnessReached = false

    /** Called on the main thread (trigger sensors report there), while the event keeps the phone awake. */
    private val significantMotionTrigger = object : TriggerEventListener() {
        override fun onTrigger(event: TriggerEvent?) {
            log { "significant motion" }
            if (!stillnessReached) return
            stillnessReached = false
            lastScreenOn?.let { update(it) }
        }
    }

    /** When the awake lock was taken or last counted into the [AwakeBudget] (elapsedRealtime). Main thread. */
    private var heldSince = 0L
    /** While the awake lock is held: count its time, and let go once today's budget is spent. */
    private val countTick = Runnable { onCountTick() }

    // Awake mode's pocket watch ([watchPocket]). Main thread: the wake-up proximity sensor reports there.
    private var pocketWatching = false
    private val pocket = PocketWatch()
    /** Proximity reports only on a change: this looks again once a cover would have lasted long enough. */
    private val pocketCheck = Runnable { checkPocket() }
    private val pocketWaitTimeout = Runnable { onPocketWaitOver() }
    private val pocketListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) = onPocketReading(event.values[0] < event.sensor.maximumRange)
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    val hasGyroscope: Boolean get() = gyro != null
    val hasProximity: Boolean get() = proximity != null

    init {
        if (BuildConfig.DEBUG) chop.onDrop = { why -> log { "chop dropped: $why" } }
    }

    /** Re-reads the settings and switches sensors on or off. Main thread. */
    fun update(screenOn: Boolean) {
        lastScreenOn = screenOn
        val testing = GestureLab.testing.value
        val recording = GestureLab.recording.value != null
        // Paused: every sensor off, except for a gesture page's Try it card.
        val paused = Prefs.paused(context)
        fun userOn(f: Feature) = !paused && GesturePrefs.on(context, f.onKey)
        fun on(f: Feature) = userOn(f) || testing == f || (recording && f in RECORDED)
        val chopOn = on(Feature.CHOP)
        val twistOn = on(Feature.TWIST) && gyro != null
        // Per gesture: agreeing for chop mustn't start twist's restored "Screen off too". Screen-off
        // modes follow the user's own switches only: a Try it card or a recording that runs a gesture
        // that is off mustn't wake its left-over "Screen off too" (awake mode, its lock and budget).
        val awakeOk = Prefs.awakeConsent(context)
        val chopOff = screenOffMode(
            userOn(Feature.CHOP) && GesturePrefs.on(context, GesturePrefs.CHOP_SCREEN_OFF), accelWake != null,
            Feature.CHOP.name in awakeOk,
        )
        val twistOff = screenOffMode(
            userOn(Feature.TWIST) && gyro != null && GesturePrefs.on(context, GesturePrefs.TWIST_SCREEN_OFF),
            gyroWake != null, Feature.TWIST.name in awakeOk,
        )
        // Today's budget, read afresh: the first update after midnight starts a new day.
        val budgetSpent = Prefs.awakeBudget(context).on(dayKey(LocalDate.now())).exhausted
        val stillToo = GesturePrefs.on(context, GesturePrefs.MOTION_STILL_TOO)
        fun decide(pocketed: Boolean) = awakeDecision(
            screenOn, chopOff, twistOff,
            hasSignificantMotion = significantMotion != null,
            stillToo = stillToo,
            stillnessReached = stillnessReached,
            budgetExhausted = budgetSpent,
            pocketed = pocketed,
        )
        // Whether to watch doesn't depend on the pocket; what the watch has seen so far then does.
        watchPocket(decide(pocketed = false).watchPocket)
        val pocketed = pocketed()
        val decision = decide(pocketed)
        if (decision.endStillness) endStillness()
        val a = Active(
            chop = chopOn,
            twist = twistOn,
            backTap = on(Feature.BACK_TAP),
            shake = on(Feature.SHAKE),
            flip = on(Feature.FLIP),
            putAwayFaceDown = !paused && GesturePrefs.on(context, GesturePrefs.PUT_AWAY_ON) &&
                GesturePrefs.on(context, GesturePrefs.PUT_AWAY_FACE_DOWN),
            putAwayPocket = !paused && GesturePrefs.on(context, GesturePrefs.PUT_AWAY_ON) &&
                GesturePrefs.on(context, GesturePrefs.PUT_AWAY_POCKET),
            putAwayDelayMs = GesturePrefs.int(context, GesturePrefs.PUT_AWAY_DELAY_MS).toLong(),
            wave = on(Feature.WAVE) && proximity != null,
            testing = testing,
            screenOn = screenOn,
            chopOff = chopOff,
            twistOff = twistOff,
            awake = decision.holdLock,
            watchStill = decision.watchStill,
        )
        if (a.wave != playbackRegistered) {
            if (a.wave) audio.registerAudioPlaybackCallback(playback, main) else audio.unregisterAudioPlaybackCallback(playback)
            playbackRegistered = a.wave
        }
        applyThresholds(a)
        // Posted before registering, so the clock starts at the first sample of this stretch.
        if (a.watchStill && !active.watchStill) sensorHandler.post { stillRestart = true; stillPosted = false }
        active = a
        // With the screen off, the accelerometer runs fast only for chop (on its own, or in awake
        // mode for twist and flip too): only chop's switch lets a swing count then.
        val swings = a.screenOn || a.chopOff != ScreenOffMode.OFF
        motion.enabled = MotionProcessor.Enabled(
            chop = a.chop && swings,
            twist = a.twist,
            backTap = a.backTap && a.screenOn,
            shake = a.shake && swings,
            flip = a.flip,
            putAwayFaceDown = a.putAwayFaceDown && a.screenOn && a.testing == null,
            putAwayPocket = a.putAwayPocket && a.screenOn,
        )
        register(wanted(a), screenOn)
        val why = when {
            stillnessReached -> "still"
            screenOn -> "screen on"
            budgetSpent -> "budget"
            pocketed && pocketWatching -> "pocket"
            else -> "off"
        }
        if (!screenOn && budgetSpent && (chopOff == ScreenOffMode.AWAKE || twistOff == ScreenOffMode.AWAKE)) {
            log { "awake mode paused: today's budget is spent" }
        }
        holdAwake(a.awake, why)
    }

    /** Takes or lets go of the awake-mode lock; [why] it goes, for the log. Main thread. */
    @SuppressLint("WakelockTimeout") // held while the screen is off; released on screen-on, stillness or stop
    private fun holdAwake(on: Boolean, why: String) {
        if (on == screenOffLock.isHeld) return
        main.removeCallbacks(countTick)
        if (on) {
            screenOffLock.acquire()
            heldSince = SystemClock.elapsedRealtime()
            log { "awake lock on" }
            val left = Prefs.awakeBudget(context).on(dayKey(LocalDate.now())).remainingMs
            main.postDelayed(countTick, minOf(AwakeBudget.PERSIST_MS, left))
        } else {
            countHeld()
            screenOffLock.release()
            log { "awake lock off $why" }
        }
    }

    /** Adds the lock's time since [heldSince] to today's [AwakeBudget] and stores it. Main thread. */
    private fun countHeld(): AwakeCount {
        val now = SystemClock.elapsedRealtime()
        val count = countAwake(Prefs.awakeBudget(context), dayKey(LocalDate.now()), heldSince, now)
        heldSince = now
        Prefs.setAwakeBudget(context, count.budget)
        log { "awake budget ${count.budget.usedMs / 1000}s of ${AwakeBudget.LIMIT_MS / 1000}s on ${count.budget.day}" }
        return count
    }

    /**
     * Every [AwakeBudget.PERSIST_MS] while the lock is held, and the moment the budget runs out:
     * then the lock goes now, not at the next screen event.
     */
    private fun onCountTick() {
        if (!screenOffLock.isHeld) return
        val count = countHeld()
        if (count.release) lastScreenOn?.let { update(it) }
        // Still held only if a new day began just now: keep counting.
        if (screenOffLock.isHeld) {
            main.removeCallbacks(countTick)
            main.postDelayed(countTick, if (count.release) AwakeBudget.PERSIST_MS else count.nextCountMs)
        }
    }

    /**
     * Starts or stops awake mode's pocket watch on the wake-up proximity sensor, which stays on
     * while the lock and the other sensors are let go. Each watch starts afresh. Main thread.
     */
    private fun watchPocket(on: Boolean) {
        val sensor = proximityWake ?: return
        if (on == pocketWatching) return
        main.removeCallbacks(pocketCheck)
        main.removeCallbacks(pocketWaitTimeout)
        pocket.begin()
        pocketWatching = on
        if (!on) {
            sensors.unregisterListener(pocketListener)
            endPocketWait()
            log { "pocket watch off" }
            return
        }
        if (sensors.registerListener(pocketListener, sensor, SensorManager.SENSOR_DELAY_NORMAL, 0, main)) {
            // An on-change sensor reports its state when switched on; until then no awake lock is
            // taken, and this short one keeps the phone up so the fallback runs on time.
            pocketWaitLock.acquire(POCKET_FIRST_READING_MS + POCKET_WAIT_SLACK_MS)
            main.postDelayed(pocketWaitTimeout, POCKET_FIRST_READING_MS)
            log { "pocket watch on" }
        } else {
            pocket.onWaitOver()
            log { "pocket watch can't start: no pocket release" }
        }
    }

    /** No awake lock while [pocket] says pocketed (also while waiting for its first reading). */
    private fun pocketed(): Boolean = proximityWake != null && pocket.pocketed

    /** A reading from the wake-up proximity sensor. Main thread. */
    private fun onPocketReading(isNear: Boolean) {
        if (!pocketWatching) return
        val now = SystemClock.elapsedRealtime()
        main.removeCallbacks(pocketWaitTimeout)
        main.removeCallbacks(pocketCheck)
        val changed = pocket.onReading(now, isNear)
        pocket.recheckInMs(now)?.let { main.postDelayed(pocketCheck, it) }
        log { "pocket ${if (isNear) "near" else "far"}" }
        if (changed) lastScreenOn?.let { update(it) }
        // After update(), which may have taken the awake lock: the phone stays up in between.
        endPocketWait()
    }

    /** Covered since the last reading, with no new one: long enough now? Main thread. */
    private fun checkPocket() {
        if (!pocketWatching) return
        val now = SystemClock.elapsedRealtime()
        if (pocket.onCheck(now)) {
            log { "pocket covered" }
            lastScreenOn?.let { update(it) }
        } else {
            pocket.recheckInMs(now)?.let { main.postDelayed(pocketCheck, it) }
        }
    }

    private fun onPocketWaitOver() {
        if (pocketWatching && pocket.onWaitOver()) {
            log { "pocket watch: no first reading, going on as uncovered" }
            lastScreenOn?.let { update(it) }
        }
        endPocketWait()
    }

    private fun endPocketWait() {
        if (pocketWaitLock.isHeld) pocketWaitLock.release()
    }

    /** The phone has lain still for a while, resting at [rest] m/s² (posted from the sensor thread). */
    private fun onStill(rest: Float) {
        if (!active.watchStill) return
        val trigger = significantMotion ?: return
        // Only let go if something can bring the lock back.
        if (!sensors.requestTriggerSensor(significantMotionTrigger, trigger)) {
            log { "still, but significant motion can't be armed: staying awake" }
            return
        }
        log { "still, resting at ${"%.2f".format(Locale.ROOT, rest)}" }
        stillnessReached = true
        lastScreenOn?.let { update(it) }
    }

    /** Back from stillness: the significant-motion trigger is no longer needed. */
    private fun endStillness() {
        stillnessReached = false
        significantMotion?.let { sensors.cancelTriggerSensor(significantMotionTrigger, it) }
    }

    private fun applyThresholds(a: Active) {
        chop.threshold = ChopDetector.thresholdFor(GesturePrefs.int(context, GesturePrefs.CHOP_SENS))
        twist.threshold = TwistDetector.thresholdFor(GesturePrefs.int(context, GesturePrefs.TWIST_SENS))
        // Gyro samples only arrive with twist on; then a twist mustn't also count as a chop or shake.
        chop.twistRate = twist.threshold
        shake.twistRate = twist.threshold
        backTap.threshold = BackTapDetector.thresholdFor(GesturePrefs.int(context, GesturePrefs.BACK_TAP_SENS))
        backTap.maxTaps = if (a.testing == Feature.BACK_TAP ||
            !GesturePrefs.action(context, GesturePrefs.BACK_TAP_TRIPLE).isNone
        ) 3 else 2
        shake.threshold = ShakeDetector.thresholdFor(GesturePrefs.int(context, GesturePrefs.SHAKE_SENS))
        flip.holdMs = GesturePrefs.int(context, GesturePrefs.FLIP_HOLD_MS).toLong()
        putAway.holdMs = a.putAwayDelayMs
        motion.pocket.delayMs = a.putAwayDelayMs
        wave.doubleEnabled = a.testing == Feature.WAVE ||
            !GesturePrefs.action(context, GesturePrefs.WAVE_TWICE).isNone
    }

    private fun waveListening(a: Active): Boolean {
        if (!a.wave) return false
        if (a.testing == Feature.WAVE) return true
        if (!GesturePrefs.on(context, GesturePrefs.WAVE_MEDIA_ONLY)) return a.screenOn
        if (audio.isMusicActive) return true
        // Keep listening a while after pausing, so a wave can resume playback.
        val left = MEDIA_GRACE_MS - (SystemClock.elapsedRealtime() - mediaStoppedAt)
        if (mediaStoppedAt > 0 && left > 0) {
            main.removeCallbacks(graceOver)
            main.postDelayed(graceOver, left + 100)
            return true
        }
        return false
    }

    /**
     * The sensors to run: the normal ones, but accelerometer and gyroscope at full rate while a step
     * is recorded. Between steps ([Segment.PAUSE]) the file stays open but nothing is written.
     */
    private fun wanted(a: Active): Set<Registration> {
        val segment = GestureLab.recording.value
        if (segment == null) {
            stopSession()
            return wantedBase(a)
        }
        startSession()
        if (!writesRows(segment)) return wantedBase(a)
        val out = wantedBase(a).filterTo(mutableSetOf()) {
            it.sensor.isWakeUpSensor || (it.sensor.type != Sensor.TYPE_ACCELEROMETER && it.sensor.type != Sensor.TYPE_GYROSCOPE)
        }
        accel?.let { out += Registration(it, SensorManager.SENSOR_DELAY_FASTEST, 0) }
        gyro?.let { out += Registration(it, SensorManager.SENSOR_DELAY_FASTEST, 0) }
        return out
    }

    private fun wantedBase(a: Active): Set<Registration> {
        val out = mutableSetOf<Registration>()
        if (BuildConfig.DEBUG && Prefs.of(context).getBoolean(DEBUG_RECORD, false)) {
            accel?.let { out += Registration(it, SensorManager.SENSOR_DELAY_FASTEST, 0) }
            gyro?.let { out += Registration(it, SensorManager.SENSOR_DELAY_FASTEST, 0) }
            startDebugRecording()
            return out
        }
        stopDebugRecording()
        val testingMotion = a.testing != null && a.screenOn
        if (a.screenOn) {
            val accelRate = when {
                a.backTap -> BACK_TAP_RATE_US
                a.chop || a.shake -> MOTION_RATE_US
                a.flip || a.putAwayFaceDown || a.putAwayPocket -> SLOW_RATE_US
                else -> null
            }
            if (accelRate != null) accel?.let { out += Registration(it, accelRate, 0) }
            if (a.twist) gyro?.let { out += Registration(it, MOTION_RATE_US, 0) }
            if (waveListening(a) || a.putAwayPocket) proximity?.let { out += Registration(it, SensorManager.SENSOR_DELAY_NORMAL, 0) }
        } else if (!testingMotion) {
            if (a.awake) {
                // The phone is kept awake anyway: the normal sensors, as with the screen on. The
                // accelerometer also tells when the phone lies still, and carries flip: fast only
                // for chop, slow enough for those alone (twist-only awake mode).
                val accelRate = if (a.chopOff != ScreenOffMode.OFF) MOTION_RATE_US else SLOW_RATE_US
                accel?.let { out += Registration(it, accelRate, 0) }
                if (a.twistOff != ScreenOffMode.OFF) gyro?.let { out += Registration(it, MOTION_RATE_US, 0) }
            } else {
                accelWake?.let {
                    when {
                        a.chopOff == ScreenOffMode.WAKE_UP_SENSOR -> out += Registration(it, SCREEN_OFF_RATE_US, SCREEN_OFF_LATENCY_US)
                        a.flip -> out += Registration(it, SLOW_RATE_US * 4, FLIP_LATENCY_US)
                    }
                }
                if (a.twistOff == ScreenOffMode.WAKE_UP_SENSOR) gyroWake?.let { out += Registration(it, SCREEN_OFF_RATE_US, SCREEN_OFF_LATENCY_US) }
            }
            if (waveListening(a)) proximity?.let { out += Registration(it, SensorManager.SENSOR_DELAY_NORMAL, 0) }
        }
        return out
    }

    /**
     * Switches from the [registered] sensors to [want], touching only those that change. The
     * detectors keep their state unless a sensor type starts after being absent.
     */
    private fun register(want: Set<Registration>, screenOn: Boolean) {
        // The same sensors across a screen change are still logged, so tests see the state kept.
        if (want == registered && screenOn == registeredScreenOn) return
        registeredScreenOn = screenOn
        val oldKeys = registered.mapTo(HashSet()) { it.key }
        val newKeys = want.mapTo(HashSet()) { it.key }
        val starting = typesStarting(oldKeys, newKeys)
        (registered - want).forEach { sensors.unregisterListener(this, it.sensor) }
        // A proximity reading from before it stopped is stale; its first new one is the state, not a wave.
        if (Sensor.TYPE_PROXIMITY in starting || newKeys.none { it.type == Sensor.TYPE_PROXIMITY }) near = null
        // Posted before registering, so it runs before the first new reading.
        if (starting.isNotEmpty()) sensorHandler.post { resetDetectors(starting) }
        (want - registered).forEach { r ->
            sensors.registerListener(this, r.sensor, r.rateUs, r.latencyUs, sensorHandler)
        }
        registered = want
        log {
            val list = want.joinToString { r ->
                "${r.sensor.stringType.substringAfterLast('.')}${if (r.sensor.isWakeUpSensor) "(wake)" else ""}" +
                    "@${r.rateUs}us/${r.latencyUs}us fifo=${r.sensor.fifoMaxEventCount}"
            }.ifEmpty { "none" }
            val state = if (starting.isEmpty()) "kept state" else "reset ${starting.sorted().joinToString(",")}"
            "sensors: $list, screen ${if (screenOn) "on" else "off"}, $state"
        }
    }

    /**
     * Sensor thread. A gyroscope that starts needs no reset: twist starts over by itself after a
     * pause, and the chop's rotation check is cleared at each burst.
     */
    private fun resetDetectors(types: Set<Int>) {
        if (Sensor.TYPE_ACCELEROMETER in types) motion.reset()
        if (Sensor.TYPE_PROXIMITY in types) wave.reset()
    }

    /**
     * Keeps the phone from suspending for up to [ms], so a gesture detected with the screen off
     * gets through the pocket check to its action. [releaseWake] ends it sooner.
     */
    fun wakeFor(ms: Long) {
        wake.acquire(ms)
        log { "wake lock for ${ms}ms" }
    }

    /** The gesture's action has run (or was blocked): let the phone sleep. */
    fun releaseWake() {
        if (!wake.isHeld) return
        wake.release()
        log { "wake lock released" }
    }

    /** A finger touched the screen (back taps must not be confused with screen taps). */
    fun onTouch() {
        val t = SystemClock.elapsedRealtime()
        sensorHandler.post {
            backTap.onTouch(t)
            motion.pocket.onUse(t)
        }
    }

    /**
     * Was the phone swung around (a chop, a shake) in the last [ms]? Taps made
     * while it moves like that are fingers gripping it, not a double tap. Only
     * known while the accelerometer runs (a movement gesture is on).
     */
    fun swungWithin(ms: Long): Boolean {
        val last = motion.lastSwing
        return last != Long.MIN_VALUE && SystemClock.elapsedRealtime() - last <= ms
    }

    /** Something on screen was clicked, scrolled or opened: the phone is in use, not in a pocket. */
    fun onUiActivity() {
        val t = SystemClock.elapsedRealtime()
        sensorHandler.post { motion.pocket.onUse(t) }
    }

    /**
     * Is the proximity sensor covered (pocket, bag)? Uses the live reading if
     * the sensor is on; otherwise switches it on just long enough to ask.
     */
    fun checkCovered(callback: (covered: Boolean, reading: String) -> Unit) {
        near?.let { return callback(it, "$nearRaw") }
        val p = proximity ?: return callback(false, "none")
        var done = false
        val once = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (done) return
                done = true
                sensors.unregisterListener(this)
                val raw = event.values[0]
                main.post { callback(raw < p.maximumRange, "$raw") }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensors.registerListener(once, p, SensorManager.SENSOR_DELAY_FASTEST, sensorHandler)
        main.postDelayed({
            if (!done) {
                done = true
                sensors.unregisterListener(once)
                callback(false, "timeout")
            }
        }, POCKET_CHECK_TIMEOUT_MS)
    }

    // ---- sensor thread ---------------------------------------------------------------

    override fun onSensorChanged(event: SensorEvent) {
        val t = event.timestamp / 1_000_000
        val v = event.values
        recorder?.let { runCatching { it.write("${event.sensor.type},$t,${v[0]},${v[1]},${v.getOrElse(2) { 0f }}\n") } }
        session?.let { out ->
            val segment = GestureLab.recording.value
            val type = event.sensor.type
            if (segment != null && writesRows(segment) && (type == Sensor.TYPE_ACCELEROMETER || type == Sensor.TYPE_GYROSCOPE)) {
                val row = recordingRow(segment, type, event.timestamp, v[0], v[1], v.getOrElse(2) { 0f })
                // Whole rows, one write a second: a killed process loses under a second, not half a row.
                sessionRows.add(row, event.timestamp)?.let { due -> runCatching { out.write(due.toByteArray()) } }
            }
        }
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> onAccel(t, v[0], v[1], v[2])
            Sensor.TYPE_GYROSCOPE -> onGyro(t, v[0], v[1], v[2])
            Sensor.TYPE_PROXIMITY -> {
                nearRaw = v[0]
                onProximity(t, v[0] < event.sensor.maximumRange)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private var reported = FloatArray(4)

    private fun onAccel(t: Long, x: Float, y: Float, z: Float) {
        motion.accel(t, x, y, z, ::fire)
        val a = active
        if (a.watchStill) watchStillness(t, x, y, z)
        if (a.testing == null) return
        if (a.chop) strength(a, Feature.CHOP, 0, chop.lastStrength)
        if (a.shake) strength(a, Feature.SHAKE, 1, shake.lastStrength)
        if (a.backTap && a.screenOn) strength(a, Feature.BACK_TAP, 2, backTap.lastStrength)
    }

    private fun onGyro(t: Long, x: Float, y: Float, z: Float) {
        motion.gyro(t, x, y, z, ::fire)
        val a = active
        if (a.twist && a.testing != null) strength(a, Feature.TWIST, 3, twist.lastStrength)
    }

    private val pocketLock = Runnable {
        if (near == true && active.putAwayPocket && active.screenOn &&
            motion.pocket.shouldLock(SystemClock.elapsedRealtime())
        ) fire(Gesture.PUT_AWAY)
    }

    private val waveTick = Runnable {
        if (wave.tick(SystemClock.elapsedRealtime()) == WaveDetector.Event.WAVE) fire(Gesture.WAVE)
    }

    private fun onProximity(t: Long, isNear: Boolean) {
        val a = active
        val first = near == null
        near = isNear
        motion.pocket.proximity(t, isNear)
        if (a.putAwayPocket && a.screenOn) {
            sensorHandler.removeCallbacks(pocketLock)
            if (isNear) sensorHandler.postDelayed(pocketLock, a.putAwayDelayMs)
        }
        // The first reading after switching on is the current state, not a movement.
        if (!a.wave || first) return
        when (wave.onProximity(t, isNear)) {
            WaveDetector.Event.WAVE -> fire(Gesture.WAVE)
            WaveDetector.Event.WAVE_TWICE -> fire(Gesture.WAVE_TWICE)
            WaveDetector.Event.COVER_HOLD -> fire(Gesture.COVER_HOLD)
            WaveDetector.Event.NONE -> Unit
        }
        sensorHandler.removeCallbacks(waveTick)
        if (wave.isWaiting) sensorHandler.postDelayed(waveTick, WaveDetector.SECOND_WAVE_WAIT_MS + 50)
    }

    /** Awake mode: tell the main thread once the phone has lain still long enough. */
    private fun watchStillness(t: Long, x: Float, y: Float, z: Float) {
        if (stillRestart) {
            stillRestart = false
            stillness.reset(t)
        }
        if (stillPosted) return
        if (stillness.onSample(t, sqrt(x * x + y * y + z * z))) {
            stillPosted = true
            val rest = stillness.restingValue ?: 0f
            main.post { onStill(rest) }
        }
    }

    /** Live tester: report how strong the last movement was, when it changes. */
    private fun strength(a: Active, feature: Feature, slot: Int, value: Float) {
        if (a.testing != feature || value < 0.3f || value == reported[slot]) return
        reported[slot] = value
        main.post { GestureLab.report(feature, hit = false, strength = value) }
    }

    /** Debug builds: as if the detector had fired (the emulator checks), through the same recording guard. */
    fun debugFire(g: Gesture) {
        if (BuildConfig.DEBUG) fire(g)
    }

    private fun fire(g: Gesture) {
        // Screen off: stay awake until the action has run (GestureMateService releases it).
        if (!power.isInteractive) wakeFor(ACTION_WAKE_MS)
        main.post {
            // Recording: only report what was noticed, never run an action.
            if (GestureLab.recording.value != null) {
                if (g != Gesture.FLIP_UP) GestureLab.report(g.feature, hit = true, strength = 1f)
                return@post
            }
            val testing = GestureLab.testing.value
            if (testing == g.feature) {
                if (g != Gesture.FLIP_UP) GestureLab.report(g.feature, hit = true, strength = 1f)
                return@post
            }
            log { "motion $g" }
            listener(g)
        }
    }

    // ---- tester recording (all builds) ----------------------------------------------

    /**
     * Opens the file on the first call of a recording; a segment change keeps writing to it.
     * Open, write and close all run on the sensor thread in posted order, so a restart within the
     * same minute (same file name) only opens after the old writer has closed.
     */
    private fun startSession() {
        if (sessionOpen) return
        sessionOpen = true
        val header = recordingHeader(
            Build.MANUFACTURER, Build.MODEL, Build.VERSION.RELEASE, Build.VERSION.SDK_INT,
            BuildConfig.VERSION_NAME, wakeAccel = accelWake != null, wakeGyro = gyroWake != null,
        )
        val name = recordingFileName(java.time.LocalDateTime.now())
        sensorHandler.post {
            runCatching {
                val dir = File(context.filesDir, "recordings")
                dir.mkdirs()
                dir.listFiles()?.forEach { it.delete() }
                val file = File(dir, name)
                val out = FileOutputStream(file)
                out.write(header.toByteArray())
                sessionRows = RowBatch()
                session = out
                log { "recording to $file" }
            }
        }
    }

    private fun stopSession() {
        if (!sessionOpen) return
        sessionOpen = false
        sensorHandler.post {
            val out = session ?: return@post
            session = null
            runCatching { sessionRows.drain()?.let { out.write(it.toByteArray()) } }
            runCatching { out.close() }
        }
    }

    // ---- debug recording (debug builds only) ----------------------------------------

    private fun startDebugRecording() {
        if (recorder != null) return
        val file = File(context.filesDir, "sensors.csv")
        recorder = runCatching { file.bufferedWriter() }.getOrNull()
        log { "recording sensors to $file" }
    }

    private fun stopDebugRecording() {
        val r = recorder ?: return
        recorder = null
        sensorHandler.post { runCatching { r.close() } }
    }

    fun release() {
        sensors.unregisterListener(this)
        registered = emptySet()
        registeredScreenOn = null
        endStillness()
        watchPocket(false)
        holdAwake(false, why = "stop")
        if (playbackRegistered) audio.unregisterAudioPlaybackCallback(playback)
        playbackRegistered = false
        main.removeCallbacksAndMessages(null)
        stopDebugRecording()
        stopSession()
        releaseWake()
        thread.quitSafely()
    }

    private inline fun log(message: () -> String) {
        if (BuildConfig.DEBUG) Log.d("GestureMate", message())
    }

    companion object {
        const val DEBUG_RECORD = "debug_record_sensors"
        private val RECORDED = setOf(Feature.CHOP, Feature.TWIST, Feature.BACK_TAP, Feature.SHAKE)
        private const val BACK_TAP_RATE_US = 2_500        // 400 Hz: knocks are only a few ms long
        private const val MOTION_RATE_US = 10_000         // 100 Hz
        private const val SLOW_RATE_US = 50_000           // 20 Hz
        private const val SCREEN_OFF_RATE_US = 10_000     // 100 Hz, as chop was tuned
        private const val SCREEN_OFF_LATENCY_US = 100_000 // wake the phone at most 10× a second
        private const val FLIP_LATENCY_US = 1_000_000     // flip needs no hurry: once a second
        private const val MEDIA_GRACE_MS = 5 * 60_000L
        private const val POCKET_CHECK_TIMEOUT_MS = 300L
        /** Awake mode's pocket watch: how long to wait for the proximity sensor's first reading. */
        private const val POCKET_FIRST_READING_MS = 1_000L
        /** The pocket-wait lock outlasts the fallback by this much, then times out on its own. */
        private const val POCKET_WAIT_SLACK_MS = 200L
        private const val ACTION_WAKE_MS = 3_000L

        fun canRunScreenOff(context: Context): Boolean =
            context.getSystemService(SensorManager::class.java)
                .getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true) != null

        fun hasSensor(context: Context, type: Int): Boolean =
            context.getSystemService(SensorManager::class.java).getDefaultSensor(type) != null
    }
}
