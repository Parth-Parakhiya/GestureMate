package com.gesturemate.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SUPPORT_EMAIL = "parthparakhiya.dev@gmail.com"
private const val MAIL_SUBJECT = "GestureMate gesture recording"

/** The step's wake lock outlasts its countdown by this much, then times out on its own. */
private const val STEP_LOCK_SLACK_S = 5

private tailrec fun Context.isChangingConfigurations(): Boolean = when (this) {
    is android.app.Activity -> isChangingConfigurations
    is android.content.ContextWrapper -> baseContext.isChangingConfigurations()
    else -> false
}

/** Where the recorder (MotionHub) keeps its file. */
private fun recordingsDir(context: Context) = File(context.filesDir, "recordings")

@StringRes
private fun Segment.title(): Int = when (this) {
    Segment.CHOP -> R.string.chop_title
    Segment.TWIST -> R.string.twist_title
    Segment.BACK_TAP -> R.string.back_tap_title
    Segment.SHAKE -> R.string.shake_title
    Segment.NORMAL, Segment.PAUSE -> R.string.record_normal_title // PAUSE is never listed
}

@StringRes
private fun Segment.instruction(): Int = when (this) {
    Segment.CHOP -> R.string.record_step_chop
    Segment.TWIST -> R.string.record_step_twist
    Segment.BACK_TAP -> R.string.record_step_back_tap
    Segment.SHAKE -> R.string.record_step_shake
    Segment.NORMAL, Segment.PAUSE -> R.string.record_step_normal
}

/**
 * Hidden page for testers (long press on "Report a problem"): walks through the segments, records
 * the motion sensors into one file (labelled per segment), and offers to send or delete it.
 *
 * One recording session: the first Start opens the file; later segments only relabel it (starting
 * a new recording would delete the earlier segments). Between segments the recording stays open as
 * [Segment.PAUSE], which writes no rows. The recording stops when the last segment ends, when the
 * page is left (back, Home, another app), when the service goes off, or after
 * [RECORDING_GAP_LIMIT_S] seconds without a Start.
 *
 * The screen stays on while the session is open, and a step holds a timed `gesturemate:recording` wake
 * lock (its seconds + [STEP_LOCK_SLACK_S]): a tester who presses power or pockets the phone during
 * "Normal use" still gets the whole step. The page going out of sight with the screen off is that
 * case and keeps the step running; out of sight with the screen on means the tester left, which ends
 * the session. A step that ends while the page is out of sight ends the session too: no pause is
 * left running unseen with the phone asleep (and its gestures held back).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecordingPage(status: AppStatus, onBack: () -> Unit) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    // A step keeps the phone up even if the screen goes off (power pressed, pocketed in Normal use).
    // Timed, so it is never left held; released when the step ends, the session ends or the page goes.
    val stepLock = remember(power) {
        power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gesturemate:recording").apply { setReferenceCounted(false) }
    }
    fun releaseStepLock() {
        if (stepLock.isHeld) stepLock.release()
    }
    val scope = rememberCoroutineScope()
    val segments = RECORDING_STEPS
    val serviceUp = status.serviceOn && !status.serviceStopped

    // Saved: a rotation must not lose the session (the recording itself goes on in the service).
    var index by rememberSaveable { mutableIntStateOf(0) }
    var running by rememberSaveable { mutableStateOf(false) }
    var remaining by rememberSaveable { mutableIntStateOf(0) }
    var started by rememberSaveable { mutableStateOf(false) } // a recording file has been opened this visit
    var ended by rememberSaveable { mutableStateOf(false) }
    var resultMarks by rememberSaveable { mutableStateOf("") } // one char per finished segment: d(one) or s(kipped)
    var noticed by remember { mutableStateOf<Feature?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var message by rememberSaveable { mutableStateOf<Int?>(null) }
    val recordingNow by GestureLab.recording.collectAsState()
    val finished = ended || index >= segments.size
    var fileChecked by remember { mutableStateOf(false) } // looked for a recording since nothing was recording
    var wasRecording by remember { mutableStateOf(false) }
    val view = recordingView(recording = recordingNow != null, fileChecked = fileChecked, hasUsableFile = file != null)

    // Leaving the page (back, another page) stops the recording; a rotation only recreates the page
    // (and takes the step's lock again, below).
    DisposableEffect(Unit) {
        onDispose {
            releaseStepLock()
            if (!context.isChangingConfigurations()) GestureLab.stopRecording()
        }
    }

    fun endSession() {
        GestureLab.stopRecording()
        releaseStepLock()
        running = false
        ended = true
    }

    fun resetSession() {
        GestureLab.stopRecording()
        releaseStepLock()
        index = 0
        running = false
        remaining = 0
        started = false
        ended = false
        resultMarks = ""
        noticed = null
        message = null
    }

    fun deleteRecordings() {
        recordingsDir(context).listFiles()?.forEach { it.delete() }
        file = null
    }

    fun finishSegment(done: Boolean) {
        segments.getOrNull(index) ?: return
        resultMarks += if (done) "d" else "s"
        releaseStepLock()
        running = false
        index += 1
        noticed = null
        when {
            index >= segments.size -> endSession()
            !started -> Unit
            // Out of sight (the screen went off mid-step): no lock now, so no pause left running unseen.
            !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) -> endSession()
            else -> GestureLab.startRecording(Segment.PAUSE) // open, but no rows until the next Start
        }
    }

    fun start() {
        val seg = segments.getOrNull(index) ?: return
        started = true
        message = null
        noticed = null
        remaining = seg.seconds
        stepLock.acquire((seg.seconds + STEP_LOCK_SLACK_S) * 1000L)
        GestureLab.startRecording(seg)
        running = true
    }

    // The screen stays on while the session is open, so a screen timeout can't cut a step short.
    val sessionOpen = recordingNow != null
    DisposableEffect(sessionOpen) {
        hostView.keepScreenOn = sessionOpen
        onDispose { hostView.keepScreenOn = false }
    }
    // Out of sight: with the screen on, the tester left (Home, another app): stop. With the screen off
    // mid-step, keep recording under the step's lock. A rotation is neither.
    val onStopped by rememberUpdatedState {
        when {
            context.isChangingConfigurations() -> Unit
            running && !power.isInteractive -> Unit
            started && !finished -> endSession()
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) onStopped() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(running, index) {
        if (!running) return@LaunchedEffect
        while (remaining > 0) {
            delay(1000)
            remaining -= 1
        }
        finishSegment(done = true)
    }
    // Waiting between segments forever would hold every motion gesture back.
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
    // A page that comes back mid-segment after the recording died (process death) has nothing to resume;
    // after a rotation the step goes on, under a new lock for what is left of it.
    LaunchedEffect(Unit) {
        if (running && GestureLab.recording.value == null) endSession()
        else if (running) stepLock.acquire((remaining + STEP_LOCK_SLACK_S) * 1000L)
    }
    // Whenever nothing is recording, look for a recording to send or delete: after the last segment, a
    // gap timeout, a rotation, or a fresh visit. The recorder closes its file on its own thread: wait a moment.
    LaunchedEffect(recordingNow) {
        if (recordingNow != null) {
            wasRecording = true
            file = null
            fileChecked = false
            return@LaunchedEffect
        }
        fileChecked = false
        // Only right after a recording stopped is the file still being closed; a fresh page or a
        // rotation can look at once (an enabled Start must never show while a file exists).
        if (wasRecording) delay(600)
        file = withContext(Dispatchers.IO) { usableRecording(recordingsDir(context)) }
        fileChecked = true
        if (file == null && started) message = R.string.record_empty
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
            if (view == RecordingView.READY) {
                Text(
                    stringResource(R.string.record_ready),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch {
                            // Looked at again (it may have gone), off the main thread: the file is several MB.
                            val f = withContext(Dispatchers.IO) { usableRecording(recordingsDir(context)) }
                            if (f == null) {
                                file = null
                                resetSession()
                                message = R.string.record_empty
                            } else if (!sendRecording(context, f)) {
                                Toast.makeText(context, R.string.record_no_app, Toast.LENGTH_LONG).show()
                            }
                        }
                    }) { Text(stringResource(R.string.record_send)) }
                    FilledTonalButton(onClick = {
                        deleteRecordings()
                        resetSession()
                    }) { Text(stringResource(R.string.record_again)) }
                    OutlinedButton(onClick = {
                        deleteRecordings()
                        resetSession()
                        message = R.string.record_deleted
                    }) { Text(stringResource(R.string.record_delete)) }
                }
            } else if (view != RecordingView.LOADING) {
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
                                resultMarks.getOrNull(i) == 'd' -> Text(stringResource(R.string.record_done))
                                resultMarks.getOrNull(i) == 's' -> Text(stringResource(R.string.record_skipped))
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
                message?.let {
                    Text(
                        stringResource(it),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                // The session ended with nothing usable: start over here instead of leaving the page.
                if (finished && recordingNow == null) {
                    FilledTonalButton(
                        onClick = { resetSession() },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) { Text(stringResource(R.string.record_again)) }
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
