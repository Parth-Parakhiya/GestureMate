package com.gestura.app

import java.io.File

/** The segment after this one, or null after the last. */
fun Segment.next(): Segment? = Segment.entries.getOrNull(ordinal + 1)

/** How long the page waits between segments before it ends the session (the recording keeps running meanwhile). */
const val RECORDING_GAP_LIMIT_S = 180

/** Sensor rows in a recording's lines: not blank, not a `#` comment, not the column line. */
fun dataRowCount(lines: Sequence<String>): Int =
    lines.count { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("segment,") }

fun isUsableRecording(lines: Sequence<String>): Boolean = dataRowCount(lines) > 0

/**
 * The newest recording in [dir] if it holds at least one sensor row, else null. The recorder swallows
 * a failed file open, so "no file", "only the header" and "unreadable" all mean nothing to send.
 */
fun usableRecording(dir: File): File? {
    val newest = dir.listFiles { f -> f.isFile && f.name.endsWith(".csv") }
        ?.maxWithOrNull(compareBy<File>({ it.lastModified() }, { it.name }))
        ?: return null
    return newest.takeIf { f -> runCatching { f.useLines { isUsableRecording(it) } }.getOrDefault(false) }
}

/** What the recording page shows: the steps to follow, a running recording, a recording ready to send, or nothing yet. */
enum class RecordingView { LOADING, STEPS, RECORDING, READY }

/**
 * A usable file with nothing recording means READY (the steps would only offer a Start that deletes it).
 * Until the folder has been looked at ([fileChecked]) nothing is offered, so no Start shows by mistake.
 */
fun recordingView(recording: Boolean, fileChecked: Boolean, hasUsableFile: Boolean): RecordingView = when {
    recording -> RecordingView.RECORDING
    !fileChecked -> RecordingView.LOADING
    hasUsableFile -> RecordingView.READY
    else -> RecordingView.STEPS
}
