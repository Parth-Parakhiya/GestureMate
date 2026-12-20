package com.gesturemate.app

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * What the tester is doing while the recorder runs; each sensor row carries its label. [PAUSE] is the
 * time between steps: the recording stays open (no gesture acts) but no rows are written, so practice
 * between steps can't pass for normal use and the file stays small.
 */
enum class Segment(val seconds: Int) {
    CHOP(30), TWIST(30), BACK_TAP(30), SHAKE(30), NORMAL(60), PAUSE(0),
}

/** The steps the recording page walks through, in order (everything but [Segment.PAUSE]). */
val RECORDING_STEPS: List<Segment> = Segment.entries.filter { it != Segment.PAUSE }

/** Whether sensor rows are written while [segment] is the label (null: not recording). */
fun writesRows(segment: Segment?): Boolean = segment != null && segment != Segment.PAUSE

private val FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.ROOT)

fun recordingFileName(at: LocalDateTime): String = "gesturemate-${at.format(FILE_STAMP)}.csv"

private fun oneLine(s: String) = s.replace('\n', ' ').replace('\r', ' ')

/** `#` comment lines about the phone, then the column line. Ends with a newline. */
fun recordingHeader(
    make: String, model: String, android: String, sdk: Int, version: String,
    wakeAccel: Boolean, wakeGyro: Boolean,
): String = buildString {
    append("# GestureMate gesture recording\n")
    append("# device: ${oneLine(make)} ${oneLine(model)}\n")
    append("# android: ${oneLine(android)} sdk=$sdk\n")
    append("# app: ${oneLine(version)}\n")
    append("# wake_accel=$wakeAccel wake_gyro=$wakeGyro\n")
    append("# rows only while a step runs: the time between steps is left out\n")
    append("segment,type,t_ns,x,y,z\n")
}

/** One sensor reading, no trailing newline. */
fun recordingRow(segment: Segment, type: Int, tNs: Long, x: Float, y: Float, z: Float): String =
    String.format(Locale.ROOT, "%s,%d,%d,%s,%s,%s", segment.name, type, tNs, x, y, z)

private const val FLUSH_EVERY_NS = 1_000_000_000L

/** True when a second of sensor time has passed since the last flush, so a killed process loses at most that. */
fun shouldFlush(lastNs: Long?, nowNs: Long): Boolean = lastNs == null || nowNs - lastNs >= FLUSH_EVERY_NS

/**
 * Collects whole rows and hands them out once per second of sensor time ([shouldFlush]), so the file
 * is written in whole rows only, one write per second: a killed process loses at most the last
 * second and never leaves half a row behind. Sensor thread only.
 */
class RowBatch {
    private val pending = StringBuilder()
    private var lastNs: Long? = null

    /** Adds [row] (no newline); returns the rows now due for the file, each ending in a newline, or null. */
    fun add(row: String, tNs: Long): String? {
        pending.append(row).append('\n')
        if (!shouldFlush(lastNs, tNs)) return null
        lastNs = tNs
        return drain()
    }

    /** Whatever is still waiting (at the end of the recording), or null if nothing is. */
    fun drain(): String? = if (pending.isEmpty()) null else pending.toString().also { pending.setLength(0) }
}
