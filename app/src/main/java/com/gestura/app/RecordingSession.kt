package com.gestura.app

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the tester is doing while the recorder runs; each sensor row carries its label. */
enum class Segment(val seconds: Int) {
    CHOP(30), TWIST(30), BACK_TAP(30), SHAKE(30), NORMAL(60),
}

private val FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.ROOT)

fun recordingFileName(at: LocalDateTime): String = "gestura-${at.format(FILE_STAMP)}.csv"

private fun oneLine(s: String) = s.replace('\n', ' ').replace('\r', ' ')

/** `#` comment lines about the phone, then the column line. Ends with a newline. */
fun recordingHeader(
    make: String, model: String, android: String, sdk: Int, version: String,
    wakeAccel: Boolean, wakeGyro: Boolean,
): String = buildString {
    append("# Gestura gesture recording\n")
    append("# device: ${oneLine(make)} ${oneLine(model)}\n")
    append("# android: ${oneLine(android)} sdk=$sdk\n")
    append("# app: ${oneLine(version)}\n")
    append("# wake_accel=$wakeAccel wake_gyro=$wakeGyro\n")
    append("segment,type,t_ns,x,y,z\n")
}

/** One sensor reading, no trailing newline. */
fun recordingRow(segment: Segment, type: Int, tNs: Long, x: Float, y: Float, z: Float): String =
    String.format(Locale.ROOT, "%s,%d,%d,%s,%s,%s", segment.name, type, tNs, x, y, z)

private const val FLUSH_EVERY_NS = 1_000_000_000L

/** True when a second of sensor time has passed since the last flush, so a killed process loses at most that. */
fun shouldFlush(lastNs: Long?, nowNs: Long): Boolean = lastNs == null || nowNs - lastNs >= FLUSH_EVERY_NS
