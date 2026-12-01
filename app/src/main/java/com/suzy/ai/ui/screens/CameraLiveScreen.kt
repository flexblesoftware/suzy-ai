package com.suzy.ai.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.os.HandlerThread
import android.util.Base64
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.StopScreenShare
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.suzy.ai.data.SuzySettings
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.components.LiveVoiceWaveform
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary
import com.suzy.ai.viewmodel.SuzyState
import com.suzy.ai.viewmodel.SuzyUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

private class LiveCamera2Holder(private val context: Context) {
    private var bgThread: HandlerThread? = null
    private var bgHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewBuilder: CaptureRequest.Builder? = null
    private var previewSize: Size = Size(1280, 720)
    private var currentLensBack: Boolean = true
    private var currentTorchOn: Boolean = false

    @SuppressLint("MissingPermission")
    fun openCamera(
        textureView: TextureView,
        useBackCamera: Boolean,
        torchOn: Boolean,
        onError: (String) -> Unit
    ) {
        closeCamera()
        currentLensBack = useBackCamera
        currentTorchOn = torchOn && useBackCamera

        val surfaceTex = textureView.surfaceTexture ?: return
        val thread = HandlerThread("SuzyCamera2Thread").apply { start() }
        bgThread = thread
        val handler = Handler(thread.looper)
        bgHandler = handler

        try {
            val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val targetFacing = if (useBackCamera) CameraCharacteristics.LENS_FACING_BACK else CameraCharacteristics.LENS_FACING_FRONT
            var chosenId: String? = null
            for (id in camMgr.cameraIdList) {
                val chars = camMgr.getCameraCharacteristics(id)
                if (chars.get(CameraCharacteristics.LENS_FACING) == targetFacing) {
                    chosenId = id
                    val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    val choices = map?.getOutputSizes(SurfaceTexture::class.java)
                    if (!choices.isNullOrEmpty()) {
                        previewSize = choices
                            .filter { it.width <= 1280 && it.height <= 960 }
                            .maxByOrNull { it.width * it.height }
                            ?: choices.first()
                    }
                    break
                }
            }
            val camId = chosenId ?: camMgr.cameraIdList.firstOrNull() ?: run {
                onError("No camera found on this device")
                return
            }

            textureView.post {
                configurePreviewTransform(textureView, previewSize)
            }

            camMgr.openCamera(camId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    startPreviewSession(camera, surfaceTex, handler)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    try { camera.close() } catch (_: Exception) {}
                    if (cameraDevice === camera) cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    try { camera.close() } catch (_: Exception) {}
                    if (cameraDevice === camera) cameraDevice = null
                    onError("Camera error ($error)")
                }
            }, handler)
        } catch (e: Exception) {
            onError(e.message ?: "Unable to open camera")
        }
    }

    private fun startPreviewSession(camera: CameraDevice, surfaceTex: SurfaceTexture, handler: Handler) {
        try {
            surfaceTex.setDefaultBufferSize(previewSize.width, previewSize.height)
            val surface = Surface(surfaceTex)
            val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(surface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                if (currentLensBack) {
                    set(
                        CaptureRequest.FLASH_MODE,
                        if (currentTorchOn) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
                    )
                }
            }
            previewBuilder = builder

            @Suppress("DEPRECATION")
            camera.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    if (cameraDevice == null) return
                    captureSession = session
                    try {
                        session.setRepeatingRequest(builder.build(), null, handler)
                    } catch (_: Exception) {
                    }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {}
            }, handler)
        } catch (_: Exception) {
        }
    }

    fun updateTorch(enable: Boolean) {
        currentTorchOn = enable && currentLensBack
        val session = captureSession ?: return
        val builder = previewBuilder ?: return
        val handler = bgHandler ?: return
        if (!currentLensBack) return
        try {
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (currentTorchOn) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
            )
            session.setRepeatingRequest(builder.build(), null, handler)
        } catch (_: Exception) {
        }
    }

    private fun configurePreviewTransform(tv: TextureView, camSize: Size) {
        val viewW = tv.width.toFloat()
        val viewH = tv.height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return
        val matrix = Matrix()
        val viewRect = RectF(0f, 0f, viewW, viewH)
        val bufW = camSize.height.toFloat()
        val bufH = camSize.width.toFloat()
        val scale = max(viewW / bufW, viewH / bufH)
        val scaledW = bufW * scale
        val scaledH = bufH * scale
        matrix.setScale(scaledW / viewW, scaledH / viewH, viewRect.centerX(), viewRect.centerY())
        tv.setTransform(matrix)
    }

    fun closeCamera() {
        try { captureSession?.close() } catch (_: Exception) {}
        captureSession = null
        previewBuilder = null
        try { cameraDevice?.close() } catch (_: Exception) {}
        cameraDevice = null
        try { bgThread?.quitSafely() } catch (_: Exception) {}
        bgThread = null
        bgHandler = null
    }
}

@Composable
fun CameraLiveScreen(
    uiState: SuzyUiState,
    settings: SuzySettings,
    onStartCall: () -> Unit,
    onStopCall: () -> Unit,
    onToggleMute: () -> Unit,
    onInterruptClick: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onCameraActiveChanged: (Boolean) -> Unit,
    onCameraFrameCaptured: (String) -> Unit,
    onAskAboutCameraNow: (String) -> Unit
) {
    val context = LocalContext.current
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var isCameraOn by remember { mutableStateOf(uiState.isCameraVisionActive) }
    var useBackCamera by remember { mutableStateOf(true) }
    var cameraTorchOn by remember { mutableStateOf(false) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var isSurfaceReady by remember { mutableStateOf(false) }
    var framesSentCount by remember { mutableIntStateOf(0) }
    var cameraError by remember { mutableStateOf("") }

    val cameraHolder = remember { LiveCamera2Holder(context) }

    val isCallLive = uiState.state == SuzyState.CONNECTING ||
        uiState.state == SuzyState.RECONNECTING ||
        uiState.state == SuzyState.LISTENING ||
        uiState.state == SuzyState.THINKING ||
        uiState.state == SuzyState.SPEAKING

    val camPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
        if (granted) {
            isCameraOn = true
            onCameraActiveChanged(true)
        } else {
            Toast.makeText(context, "Camera permission zaroori hai Gemini ko dikhane ke liye", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(isCameraOn, hasCameraPerm, isSurfaceReady, useBackCamera) {
        val tv = textureViewRef
        if (isCameraOn && hasCameraPerm && isSurfaceReady && tv != null) {
            cameraError = ""
            cameraHolder.openCamera(tv, useBackCamera, cameraTorchOn) { err ->
                cameraError = err
            }
        } else {
            cameraHolder.closeCamera()
        }
    }

    LaunchedEffect(cameraTorchOn, isCameraOn) {
        if (isCameraOn) {
            cameraHolder.updateTorch(cameraTorchOn)
        }
    }

    LaunchedEffect(isCameraOn, hasCameraPerm, isSurfaceReady) {
        if (!isCameraOn || !hasCameraPerm || !isSurfaceReady) return@LaunchedEffect
        delay(550L)
        while (isActive && isCameraOn) {
            val tv = textureViewRef
            if (tv != null && tv.isAvailable && tv.width > 0 && tv.height > 0) {
                val maxDim = 640
                val scale = minOf(maxDim.toFloat() / tv.width, maxDim.toFloat() / tv.height, 1f)
                val targetW = (tv.width * scale).toInt().coerceAtLeast(240)
                val targetH = (tv.height * scale).toInt().coerceAtLeast(240)
                val bmp: Bitmap? = try { tv.getBitmap(targetW, targetH) } catch (_: Exception) { null }
                if (bmp != null) {
                    val b64 = withContext(Dispatchers.IO) {
                        val baos = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 72, baos)
                        bmp.recycle()
                        Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                    }
                    onCameraFrameCaptured(b64)
                    framesSentCount++
                }
            }
            delay(950L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraHolder.closeCamera()
            onCameraActiveChanged(false)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "LIVE CAMERA VISION",
                    color = NeonCyan,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Text(
                    text = when {
                        isCameraOn && isCallLive -> "LIVE STREAMING TO ${settings.activePersonaName.uppercase()} • 1 FPS ($framesSentCount frames)"
                        isCameraOn -> "Camera ON — Tap START CALL to talk live with Gemini"
                        else -> "Camera OFF — Turn ON to show anything to ${settings.activePersonaName}"
                    },
                    color = if (isCameraOn && isCallLive) Color(0xFF34D399) else TextSecondary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            GlassCard(
                shape = RoundedCornerShape(50),
                accentBorder = if (uiState.isScreenVisionActive) NeonPink else NeonPurple,
                modifier = Modifier.clickable { onToggleScreenShare() }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = if (uiState.isScreenVisionActive) Icons.Rounded.StopScreenShare else Icons.Rounded.ScreenShare,
                        contentDescription = "Share Screen",
                        tint = if (uiState.isScreenVisionActive) NeonPink else NeonCyan,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (uiState.isScreenVisionActive) "STOP SCREEN" else "SHARE SCREEN",
                        color = TextPrimary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF090C1C))
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(
                        if (isCameraOn && isCallLive) listOf(Color(0xFF34D399), NeonCyan, NeonPink)
                        else listOf(NeonPurple.copy(alpha = 0.65f), NeonCyan.copy(alpha = 0.45f))
                    ),
                    shape = RoundedCornerShape(24.dp)
                )
        ) {
            if (isCameraOn && hasCameraPerm) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                                    isSurfaceReady = true
                                }
                                override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
                                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                    isSurfaceReady = false
                                    cameraHolder.closeCamera()
                                    return true
                                }
                                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
                            }
                            textureViewRef = this
                            if (isAvailable) isSurfaceReady = true
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xCC0A0F24))
                        .border(1.dp, if (isCallLive) Color(0xFF34D399) else NeonCyan, RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isCallLive) Color(0xFF34D399) else NeonPink)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isCallLive) "GEMINI SEES LIVE" else "CAMERA READY",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (useBackCamera) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(0xBB0A0F24))
                                .clickable { cameraTorchOn = !cameraTorchOn },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (cameraTorchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                                contentDescription = "Camera Flash",
                                tint = if (cameraTorchOn) Color(0xFFF59E0B) else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0xBB0A0F24))
                            .clickable {
                                cameraTorchOn = false
                                useBackCamera = !useBackCamera
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FlipCameraAndroid,
                            contentDescription = "Flip Camera",
                            tint = NeonCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD070A18)))
                        )
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isCallLive) {
                        LiveVoiceWaveform(
                            state = uiState.state,
                            amplitude = uiState.amplitude,
                            isMuted = uiState.isMuted,
                            lowEffectsMode = settings.lowEffectsMode
                        )
                    }

                    val caption = uiState.liveCaption.ifBlank { uiState.lastCaption }
                    if (isCallLive && caption.isNotBlank()) {
                        Text(
                            text = caption,
                            color = Color.White,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                val tv = textureViewRef
                                val bmp = if (tv != null && tv.isAvailable && tv.width > 0) {
                                    try {
                                        val s = minOf(768f / tv.width, 768f / tv.height, 1f)
                                        tv.getBitmap((tv.width * s).toInt().coerceAtLeast(240), (tv.height * s).toInt().coerceAtLeast(240))
                                    } catch (_: Exception) { null }
                                } else null
                                if (bmp != null) {
                                    val baos = ByteArrayOutputStream()
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 78, baos)
                                    bmp.recycle()
                                    val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                                    onAskAboutCameraNow(b64)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34D399)),
                            shape = RoundedCornerShape(50)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (isCallLive) "ASK WHAT YOU SEE" else "ANALYZE PHOTO",
                                color = Color.Black,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(82.dp)
                            .clip(CircleShape)
                            .background(NeonPurple.copy(alpha = 0.20f))
                            .border(1.5.dp, NeonCyan.copy(alpha = 0.7f), CircleShape)
                            .clickable {
                                if (hasCameraPerm) {
                                    isCameraOn = true
                                    onCameraActiveChanged(true)
                                } else {
                                    camPermLauncher.launch(Manifest.permission.CAMERA)
                                }
                            }
                    ) {
                        Icon(
                            Icons.Rounded.Videocam,
                            contentDescription = "Turn Camera On",
                            tint = NeonCyan,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Show Anything Live to ${settings.activePersonaName}",
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Camera ON karein aur Live Call par kuch bhi dikhakar turant poochhein — bilkul Gemini Live Camera ki tarah.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 17.sp
                    )
                    if (cameraError.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(cameraError, color = Color(0xFFEF4444), fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            if (hasCameraPerm) {
                                isCameraOn = true
                                onCameraActiveChanged(true)
                            } else {
                                camPermLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                        shape = RoundedCornerShape(50)
                    ) {
                        Icon(Icons.Rounded.Videocam, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("TURN CAMERA ON", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassCard(
                shape = CircleShape,
                accentBorder = if (isCameraOn) Color(0xFF34D399) else NeonPurple
            ) {
                IconButton(
                    onClick = {
                        if (isCameraOn) {
                            isCameraOn = false
                            cameraTorchOn = false
                            onCameraActiveChanged(false)
                        } else if (hasCameraPerm) {
                            isCameraOn = true
                            onCameraActiveChanged(true)
                        } else {
                            camPermLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (isCameraOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                        contentDescription = "Toggle Camera",
                        tint = if (isCameraOn) Color(0xFF34D399) else TextSecondary
                    )
                }
            }

            Spacer(Modifier.width(10.dp))

            if (isCallLive) {
                GlassCard(
                    shape = CircleShape,
                    accentBorder = if (uiState.isMuted) Color(0xFFEF4444) else NeonCyan
                ) {
                    IconButton(onClick = onToggleMute, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = if (uiState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = "Mute",
                            tint = if (uiState.isMuted) Color(0xFFEF4444) else TextPrimary
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(48.dp)
                    .width(166.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(
                        if (isCallLive) Brush.horizontalGradient(listOf(Color(0xFFDC2626), Color(0xFFEC4899)))
                        else Brush.horizontalGradient(listOf(NeonPurple, NeonCyan))
                    )
                    .clickable {
                        if (isCallLive) {
                            onStopCall()
                        } else {
                            if (!isCameraOn && hasCameraPerm) {
                                isCameraOn = true
                                onCameraActiveChanged(true)
                            }
                            onStartCall()
                        }
                    }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (isCallLive) Icons.Rounded.Stop else Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isCallLive) "END CALL" else "START LIVE CALL",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 1.sp
                    )
                }
            }

            if (isCallLive) {
                Spacer(Modifier.width(10.dp))
                GlassCard(shape = CircleShape, accentBorder = NeonPink) {
                    IconButton(onClick = onInterruptClick, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = "Interrupt", tint = NeonPink)
                    }
                }
            }
        }
    }
}
