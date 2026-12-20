package com.gesturemate.app.island

import android.content.Context
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.SystemClock
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashlightOn
import com.gesturemate.app.GesturePrefs
import com.gesturemate.app.R
import com.gesturemate.app.Torch
import kotlin.math.roundToInt

/** The flashlight, as the island drives it: a real camera flash, or a fake in debug tests. */
interface TorchControl {
    /** Brightness steps; 1 means on/off only. */
    val maxLevel: Int

    /** The current brightness step, or null when it can't be read. */
    fun level(): Int?

    /** Turns the flashlight on at [level] (1..[maxLevel]). */
    fun setLevel(level: Int)

    fun off()
}

/** The brightness step for a slider at [fraction] (0..1): the dimmest step at the left end. */
fun torchLevel(fraction: Float, max: Int): Int {
    if (max <= 1) return 1
    return (1 + fraction.coerceIn(0f, 1f) * (max - 1)).roundToInt().coerceIn(1, max)
}

/** Where the slider sits for brightness step [level]. */
fun torchFraction(level: Int, max: Int): Float = if (max <= 1) 1f else ((level - 1).toFloat() / (max - 1)).coerceIn(0f, 1f)

/** Step [level] as a share of full brightness, for people: 1 of 5 is 20%. */
fun torchPercent(level: Int, max: Int): Int = (level.coerceIn(1, max.coerceAtLeast(1)) * 100f / max.coerceAtLeast(1)).roundToInt()

/** The back camera's flash. Setting a level needs Android 13 and a flash that dims. */
class CameraTorch(context: Context) : TorchControl {
    private val cameras = context.getSystemService(CameraManager::class.java)
    val cameraId: String? = Torch.findCamera(cameras)
    override val maxLevel: Int = Torch.maxLevel(cameras, cameraId)

    override fun level(): Int? {
        val id = cameraId ?: return null
        if (maxLevel <= 1 || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching { cameras.getTorchStrengthLevel(id) }.getOrNull()
    }

    override fun setLevel(level: Int) {
        val id = cameraId ?: return
        runCatching {
            if (maxLevel > 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                cameras.turnOnTorchWithStrengthLevel(id, level.coerceIn(1, maxLevel))
            } else {
                cameras.setTorchMode(id, true)
            }
        }
    }

    override fun off() {
        val id = cameraId ?: return
        runCatching { cameras.setTorchMode(id, false) }
    }
}

private const val WARM = 0xFFFFD54FL

/**
 * While the flashlight is on (from anywhere), it is a live activity: a warm flashlight on the pill
 * with its brightness, and a card with a brightness slider and a button to turn it off.
 */
class TorchActivity(private val context: Context, private val sink: IslandController) {
    private val camera by lazy { CameraTorch(context) }
    private var fake: TorchControl? = null
    private val control: TorchControl get() = fake ?: camera
    private var shownSince = 0L
    private val steps = TorchSteps()

    fun enabled() = GesturePrefs.on(context, GesturePrefs.ISLAND_LIVE_TORCH)

    /** Is [cameraId] the flash this activity drives? */
    fun drives(cameraId: String) = fake == null && cameraId == camera.cameraId

    /** The flashlight turned on or off ([level] when the system says, e.g. after a change elsewhere). */
    fun update(on: Boolean, level: Int? = null) {
        if (!on || !enabled()) {
            hide()
            return
        }
        if (shownSince == 0L) shownSince = SystemClock.uptimeMillis()
        val c = control
        val max = c.maxLevel.coerceAtLeast(1)
        val current = (level ?: c.level())?.coerceIn(1, max)
        steps.reported(current)
        val dims = max > 1 && current != null
        val percent = current?.let { torchPercent(it, max) }
        sink.upsert(
            IslandActivity(
                KEY, IslandPriority.TORCH, shownSince,
                IslandContent(
                    Icons.Rounded.FlashlightOn,
                    context.getString(R.string.island_live_torch),
                    accent = WARM,
                    short = if (dims && percent != null) context.getString(R.string.island_torch_level, percent) else context.getString(R.string.island_torch_on_short),
                    live = LiveDetail.Torch(
                        level = if (dims) torchFraction(current!!, max) else null,
                        max = max,
                        set = if (dims) { f -> set(f) } else null,
                        off = ::turnOff,
                    ),
                ),
            ),
        )
    }

    fun hide() {
        if (shownSince == 0L) return
        shownSince = 0L
        steps.reported(null)
        sink.remove(KEY)
    }

    private fun set(fraction: Float) {
        val c = control
        val level = torchLevel(fraction, c.maxLevel)
        if (!steps.take(level)) return
        c.setLevel(level)
        // The real flash reports the change through its callback; a fake doesn't.
        if (fake != null) update(true, level)
    }

    private fun turnOff() {
        control.off()
        if (fake != null) hide()
    }

    /** Debug builds: drive a fake flash (the emulator has none); null goes back to the real one. */
    fun debug(control: TorchControl?) {
        hide()
        fake = control
        if (control != null) update(true)
    }

    companion object {
        const val KEY = "torch"
    }
}

/**
 * Skips a slider step that wouldn't change the flash. Every level the flash reports counts, so a
 * change made elsewhere (Quick Settings) doesn't leave the slider unable to go back.
 */
class TorchSteps {
    private var last = 0

    /** The flash says it's at [level] (null: off). */
    fun reported(level: Int?) {
        last = level ?: 0
    }

    /** Should the flash go to [level]? Yes unless it's already there. */
    fun take(level: Int): Boolean {
        if (level == last) return false
        last = level
        return true
    }
}
