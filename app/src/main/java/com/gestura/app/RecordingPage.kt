package com.gestura.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val SUPPORT_EMAIL = "parthparakhiya.dev@gmail.com"
private const val MAIL_SUBJECT = "Gestura gesture recording"

/** Where the recorder (MotionHub) keeps its file. */
private fun recordingsDir(context: Context) = File(context.filesDir, "recordings")

@StringRes
private fun Segment.title(): Int = when (this) {
    Segment.CHOP -> R.string.chop_title
    Segment.TWIST -> R.string.twist_title
    Segment.BACK_TAP -> R.string.back_tap_title
    Segment.SHAKE -> R.string.shake_title
    Segment.NORMAL -> R.string.record_normal_title
}

@StringRes
private fun Segment.instruction(): Int = when (this) {
    Segment.CHOP -> R.string.record_step_chop
    Segment.TWIST -> R.string.record_step_twist
    Segment.BACK_TAP -> R.string.record_step_back_tap
    Segment.SHAKE -> R.string.record_step_shake
    Segment.NORMAL -> R.string.record_step_normal
}

/**
 * Hidden page for testers (long press on "Report a problem"): walks through the segments, records
 * the motion sensors into one file (labelled per segment), and offers to send or delete it.
 *
 * One recording session: the first Start opens the file; later segments only relabel it (starting
 * a new recording would delete the earlier segments). The time between segments is labelled
 * NORMAL. The recording stops when the last segment ends, when the page is left, when the service
 * goes off, or after [RECORDING_GAP_LIMIT_S] seconds without a Start.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecordingPage(status: AppStatus, onBack: () -> Unit) {
    val context = LocalContext.current
    val segments = Segment.entries
    val serviceUp = status.serviceOn && !status.serviceStopped

    var index by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    var remaining by remember { mutableIntStateOf(0) }
    var started by remember { mutableStateOf(false) } // a recording file has been opened this visit
    var ended by remember { mutableStateOf(false) }
    var noticed by remember { mutableStateOf<Feature?>(null) }
    val results: SnapshotStateMap<Segment, Boolean> = remember { mutableStateMapOf() }
    var file by remember { mutableStateOf<File?>(null) }
    var message by remember { mutableStateOf<Int?>(null) }
    val finished = ended || index >= segments.size

    // Leaving the page (back, rotation, another page) always stops the recording.
    DisposableEffect(Unit) { onDispose { GestureLab.stopRecording() } }

    fun endSession() {
        GestureLab.stopRecording()
        running = false
        ended = true
    }

    fun finishSegment(done: Boolean) {
        val seg = segments.getOrNull(index) ?: return
        if (done) results[seg] = true else results[seg] = false
        running = false
        index += 1
        noticed = null
        if (index >= segments.size) endSession()
        else if (started) GestureLab.startRecording(Segment.NORMAL) // the pause is normal handling
    }

    fun start() {
        val seg = segments.getOrNull(index) ?: return
        started = true
        message = null
        noticed = null
        remaining = seg.seconds
        GestureLab.startRecording(seg)
        running = true
    }

    LaunchedEffect(running, index) {
        if (!running) return@LaunchedEffect
        while (remaining > 0) {
            delay(1000)
            remaining -= 1
        }
        finishSegment(done = true)
    }
    // Waiting between segments forever would keep the recorder (and its file) growing.
    LaunchedEffect(started, running, index) {
        if (started && !running && !finished) {
            delay(RECORDING_GAP_LIMIT_S * 1000L)
            endSession()
        }
    }
    LaunchedEffect(serviceUp) {
        if (!serviceUp && started && !finished) endSession()
    }
    LaunchedEffect(Unit) {
        GestureLab.events.collect { if (it.hit && GestureLab.recording.value != null) noticed = it.feature }
    }
    // Once the recorder has closed its file (it does so on its own thread), see whether it holds data.
    LaunchedEffect(finished) {
        if (!finished) return@LaunchedEffect
        if (!started) return@LaunchedEffect
        delay(600)
        file = withContext(Dispatchers.IO) { usableRecording(recordingsDir(context)) }
        if (file == null) message = R.string.record_empty
    }

    val pageState = LocalPageState.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(pageState?.bar ?: rememberTopAppBarState())
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.record_title)) },
                navigationIcon = { BackButton(onBack) },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(pageState?.scroll ?: rememberScrollState())
                .padding(insets)
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.record_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (!serviceUp) {
                Text(
                    stringResource(R.string.record_need_service),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            segments.forEachIndexed { i, seg ->
                val current = i == index && !finished
                ListItem(
                    content = { Text(stringResource(seg.title())) },
                    supportingContent = {
                        Column {
                            Text(stringResource(seg.instruction()))
                            if (current) {
                                Text(
                                    if (running) {
                                        stringResource(R.string.record_recording) + " " +
                                            stringResource(R.string.record_seconds, remaining)
                                    } else {
                                        stringResource(R.string.record_seconds, seg.seconds)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                if (running) {
                                    val f = noticed
                                    Text(
                                        if (f == null) {
                                            stringResource(R.string.record_noticed_none)
                                        } else {
                                            stringResource(R.string.record_noticed, stringResource(f.title))
                                        },
                                    )
                                }
                            }
                        }
                    },
                    trailingContent = {
                        when {
                            current -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (!running) {
                                    FilledTonalButton(onClick = { start() }, enabled = serviceUp) {
                                        Text(stringResource(R.string.record_start))
                                    }
                                }
                                TextButton(onClick = { finishSegment(done = running) }) {
                                    Text(stringResource(R.string.record_skip))
                                }
                            }
                            results[seg] == true -> Text(stringResource(R.string.record_done))
                            results[seg] == false -> Text(stringResource(R.string.record_skipped))
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
            if (finished) {
                message?.let {
                    Text(
                        stringResource(it),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                if (file != null) {
                    Text(
                        stringResource(R.string.record_finished),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    Row(
                        Modifier.padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(onClick = {
                            val f = usableRecording(recordingsDir(context))
                            if (f == null) {
                                file = null
                                message = R.string.record_empty
                            } else if (!sendRecording(context, f)) {
                                Toast.makeText(context, R.string.record_no_app, Toast.LENGTH_LONG).show()
                            }
                        }) { Text(stringResource(R.string.record_send)) }
                        OutlinedButton(onClick = {
                            recordingsDir(context).listFiles()?.forEach { it.delete() }
                            file = null
                            message = R.string.record_deleted
                        }) { Text(stringResource(R.string.record_delete)) }
                    }
                }
            }
        }
    }
}

/** Opens the share sheet for [file], addressed to the developer. False when no app can take it. */
private fun sendRecording(context: Context, file: File): Boolean = try {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.recordings", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/csv")
        .putExtra(Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
        .putExtra(Intent.EXTRA_SUBJECT, MAIL_SUBJECT)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: IllegalArgumentException) {
    false
}
