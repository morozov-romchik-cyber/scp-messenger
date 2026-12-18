package com.scp.messenger

import android.annotation.SuppressLint
import android.view.ScaleGestureDetector
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import java.io.File

@SuppressLint("MissingPermission", "ClickableViewAccessibility")
@Composable
internal fun RoundCameraDialog(onCancel: () -> Unit, onVideo: (File) -> Unit) {
    val context = LocalContext.current
    val owner = context as? LifecycleOwner
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val view = remember(context) { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER } }
    var front by remember { mutableStateOf(true) }
    var capture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var seconds by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf("") }
    var accept by remember { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }
    val latestVideo by rememberUpdatedState(onVideo)
    val latestCancel by rememberUpdatedState(onCancel)
    DisposableEffect(front, owner) {
        var active = true
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (active) runCatching {
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                val video = VideoCapture.withOutput(Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.SD)).build())
                val camera = provider.bindToLifecycle(requireNotNull(owner), if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, preview, video)
                val detector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScale(d: ScaleGestureDetector): Boolean {
                        val z = camera.cameraInfo.zoomState.value ?: return false
                        camera.cameraControl.setZoomRatio((z.zoomRatio * d.scaleFactor).coerceIn(z.minZoomRatio,z.maxZoomRatio))
                        return true
                    }
                })
                view.setOnTouchListener { _, event -> detector.onTouchEvent(event); true }
                capture = video
            }.onFailure { error = "Камера недоступна" }
        }, executor)
        onDispose {
            active = false
            accept = false
            recording?.stop()
            capture = null
            if (future.isDone) runCatching { future.get().unbindAll() }
            view.setOnTouchListener(null)
        }
    }
    fun stop(send: Boolean) {
        accept = send
        finishing = true
        recording?.stop()
    }
    LaunchedEffect(recording) {
        if (recording != null) {
            while (seconds < 60 && !finishing) { delay(1000); seconds++ }
            if (!finishing) stop(true)
        }
    }
    AlertDialog(onDismissRequest = { if (recording != null) stop(false) else latestCancel() },
        title = { Text("Видеосообщение") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                AndroidView(factory = { view }, modifier = Modifier.size(240.dp).clip(CircleShape))
                Text("%02d:%02d / 01:00".format(seconds / 60, seconds % 60))
                if (error.isNotBlank()) Text(error)
                TextButton(enabled = recording == null && !finishing, onClick = { capture = null; front = !front }) { Text("Перевернуть камеру") }
                Text("Масштаб — двумя пальцами")
            }
        },
        confirmButton = {
            TextButton(enabled = capture != null && !finishing, onClick = {
                if (recording != null) stop(true)
                else runCatching {
                    val file = File.createTempFile("round-", ".mp4", context.cacheDir)
                    seconds = 0
                    recording = requireNotNull(capture).output.prepareRecording(context, FileOutputOptions.Builder(file).setFileSizeLimit(32_000_000L).build()).withAudioEnabled().start(executor) { event ->
                        if (event is VideoRecordEvent.Finalize) {
                            recording = null
                            if (accept && !event.hasError()) latestVideo(file)
                            else { file.delete(); latestCancel() }
                        }
                    }
                }.onFailure { error = "Не удалось начать запись" }
            }) { Text(if (recording == null) "Записать" else "Отправить") }
        },
        dismissButton = { TextButton(enabled = !finishing, onClick = { if (recording != null) stop(false) else latestCancel() }) { Text("Отмена") } }
    )
}
