package com.petika.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.io.File
import java.util.UUID

private enum class RecState { IDLE, RECORDING, PAUSED, DONE }

/**
 * Full voice-recording dialog: Record → Pause/Resume → Stop → preview playback
 * → Save/Discard. Records offline to the app cache as .m4a (AAC); the caller
 * moves the finished file into the vault.
 */
@Composable
fun VoiceRecorderDialog(
    onSaved: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted = it }
    LaunchedEffect(Unit) {
        if (!granted) permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    var state by remember { mutableStateOf(RecState.IDLE) }
    var seconds by remember { mutableIntStateOf(0) }
    val recorder = remember { mutableStateOf<MediaRecorder?>(null) }
    val outFile = remember { File(context.cacheDir, "voice-${UUID.randomUUID()}.m4a") }

    // Elapsed-time ticker while actively recording.
    LaunchedEffect(state) {
        while (state == RecState.RECORDING) {
            delay(1000)
            seconds++
        }
    }

    fun cleanup(discardFile: Boolean) {
        runCatching { recorder.value?.stop() }
        runCatching { recorder.value?.release() }
        recorder.value = null
        if (discardFile) outFile.delete()
    }
    DisposableEffect(Unit) {
        onDispose { runCatching { recorder.value?.release() } }
    }

    AlertDialog(
        onDismissRequest = { cleanup(true); onDismiss() },
        title = { Text("Record voice") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (!granted) {
                    Text(
                        "Microphone permission is needed to record.",
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }) { Text("Grant permission") }
                    return@Column
                }

                Text(
                    "%02d:%02d".format(seconds / 60, seconds % 60),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (state == RecState.RECORDING) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary
                )
                Text(
                    when (state) {
                        RecState.IDLE -> "Ready to record"
                        RecState.RECORDING -> "Recording…"
                        RecState.PAUSED -> "Paused"
                        RecState.DONE -> "Preview your recording"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (state) {
                        RecState.IDLE -> Button(onClick = {
                            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context)
                            else @Suppress("DEPRECATION") MediaRecorder()
                            r.setAudioSource(MediaRecorder.AudioSource.MIC)
                            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                            r.setOutputFile(outFile.absolutePath)
                            // Audio-focus loss (incoming call) or a hardware error ends the take
                            // cleanly at DONE instead of truncating silently (P2-8b).
                            r.setOnErrorListener { _, _, _ ->
                                runCatching { r.reset() }
                                if (state == RecState.RECORDING || state == RecState.PAUSED) state = RecState.DONE
                            }
                            r.prepare()
                            r.start()
                            recorder.value = r
                            state = RecState.RECORDING
                        }) {
                            Icon(Icons.Filled.Mic, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Record")
                        }

                        RecState.RECORDING -> {
                            OutlinedButton(onClick = {
                                recorder.value?.pause()
                                state = RecState.PAUSED
                            }) {
                                Icon(Icons.Filled.Pause, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Pause")
                            }
                            Button(onClick = {
                                cleanup(false)
                                state = RecState.DONE
                            }) {
                                Icon(Icons.Filled.Stop, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Stop")
                            }
                        }

                        RecState.PAUSED -> {
                            OutlinedButton(onClick = {
                                recorder.value?.resume()
                                state = RecState.RECORDING
                            }) {
                                Icon(Icons.Filled.Mic, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Resume")
                            }
                            Button(onClick = {
                                cleanup(false)
                                state = RecState.DONE
                            }) {
                                Icon(Icons.Filled.Stop, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Stop")
                            }
                        }

                        RecState.DONE -> VoicePlayerRow(filePath = outFile.absolutePath)
                    }
                }
            }
        },
        confirmButton = {
            if (state == RecState.DONE) {
                TextButton(onClick = { onSaved(outFile) }) { Text("Save") }
            }
        },
        dismissButton = {
            TextButton(onClick = { cleanup(true); onDismiss() }) {
                Text(if (state == RecState.DONE) "Discard" else "Cancel")
            }
        }
    )
}

/** Inline play/stop control for a local file path OR a vault content URI. */
@Composable
fun VoicePlayerRow(
    filePath: String? = null,
    uri: Uri? = null,
    label: String? = null
) {
    val context = LocalContext.current
    var playing by remember { mutableStateOf(false) }
    val player = remember { mutableStateOf<MediaPlayer?>(null) }
    val focusHolder = remember { mutableStateOf<AudioFocusRequest?>(null) }

    fun stop() {
        runCatching { player.value?.stop() }
        runCatching { player.value?.release() }
        player.value = null
        // Give audio focus back so the user's music resumes (P2-8c).
        focusHolder.value?.let {
            runCatching { context.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        }
        focusHolder.value = null
        playing = false
    }
    DisposableEffect(Unit) { onDispose { stop() } }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = {
            if (playing) {
                stop()
            } else {
                runCatching {
                    // Pause the user's music while the voice note plays.
                    val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        .build()
                    context.getSystemService(AudioManager::class.java).requestAudioFocus(request)
                    focusHolder.value = request

                    val p = MediaPlayer()
                    if (uri != null) p.setDataSource(context, uri)
                    else p.setDataSource(filePath!!)
                    p.prepare()
                    p.setOnCompletionListener { stop() }
                    p.start()
                    player.value = p
                    playing = true
                }
            }
        }) {
            Icon(
                if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Stop" else "Play",
                tint = MaterialTheme.colorScheme.primary
            )
        }
        label?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** Convenience: is a mic present + permission grantable on this device. */
fun canRecordAudio(context: Context): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

/**
 * Delete voice recordings left in the app cache by a kill mid-record before the
 * finished file was moved into the vault (P2-8d). Called once at startup.
 */
fun cleanupVoiceCache(context: Context, olderThanMillis: Long = 60L * 60 * 1000) {
    val now = System.currentTimeMillis()
    context.cacheDir.listFiles()?.forEach { f ->
        if (f.name.startsWith("voice-") && f.name.endsWith(".m4a") &&
            now - f.lastModified() > olderThanMillis
        ) {
            runCatching { f.delete() }
        }
    }
}
