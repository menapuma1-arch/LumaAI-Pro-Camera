package com.lumaai.camera.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RenderEffect
import android.os.Build
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.lumaai.camera.data.CameraMode
import com.lumaai.camera.data.FlashMode
import com.lumaai.camera.data.PanelTab
import com.lumaai.camera.processing.ImageEnhancer
import com.lumaai.camera.ui.CameraViewModel
import com.lumaai.camera.ui.components.CompositionGridOverlay
import com.lumaai.camera.ui.components.FocusReticleOverlay
import com.lumaai.camera.ui.components.HorizonLevelerOverlay
import com.lumaai.camera.ui.components.LiveFaceBoxesOverlay
import com.lumaai.camera.ui.components.LiveHistogramMini
import com.lumaai.camera.ui.components.ProControlsDrawer
import com.lumaai.camera.ui.theme.LumaColors
import kotlinx.coroutines.delay

@Composable
fun CameraScreen(
    viewModel: CameraViewModel
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsState()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasCameraPermission = result[Manifest.permission.CAMERA] == true || hasCameraPermission
        hasAudioPermission = result[Manifest.permission.RECORD_AUDIO] == true || hasAudioPermission
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            )
        }
    }

    DisposableEffect(Unit) {
        viewModel.startSensors()
        onDispose { viewModel.stopSensors() }
    }

    if (!hasCameraPermission) {
        PermissionRequestView(
            onGrantClick = {
                permissionLauncher.launch(
                    arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                )
            }
        )
        return
    }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    LaunchedEffect(hasCameraPermission) {
        if (hasCameraPermission) {
            viewModel.bindCamera(lifecycleOwner, previewView)
        }
    }

    // Apply live hardware-accelerated ColorMatrix preview filter reflecting AI + LUT + Tone tuning
    val activeRecipe = state.activeRecipe
    LaunchedEffect(activeRecipe, state.compareOriginalLive) {
        if (state.compareOriginalLive) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                previewView.setRenderEffect(null)
            } else {
                previewView.setLayerType(View.LAYER_TYPE_NONE, null)
            }
        } else {
            val matrix = ImageEnhancer.buildPreviewColorMatrix(activeRecipe)
            val colorFilter = ColorMatrixColorFilter(matrix)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                previewView.setRenderEffect(RenderEffect.createColorFilterEffect(colorFilter))
            } else {
                val paint = Paint().apply { this.colorFilter = colorFilter }
                previewView.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
            }
        }
    }

    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var showExposureSlider by remember { mutableStateOf(false) }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(3200L)
            focusPoint = null
            showExposureSlider = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LumaColors.Background)
    ) {
        // 1. Live Camera Viewfinder with Pinch-to-Zoom & Tap-to-Focus
        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        if (zoomChange != 1f) {
                            viewModel.setZoom(state.zoomRatio * zoomChange)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        focusPoint = offset
                        showExposureSlider = true
                        viewModel.focusAtPoint(previewView, offset.x, offset.y)
                    }
                }
        )

        // 2. Subtle top & bottom gradient vignettes for crisp HUD readability
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .background(Brush.verticalGradient(listOf(Color(0xAA000000), Color.Transparent)))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
        )

        // 3. Viewfinder Overlays (Grid, Horizon Leveler, Live Face Boxes, Focus Reticle)
        CompositionGridOverlay(gridType = state.preferences.gridType)
        if (state.preferences.showLeveler) {
            HorizonLevelerOverlay(rollAngleDeg = state.rollAngleDeg)
        }
        if (state.preferences.showFaceBoxes) {
            LiveFaceBoxesOverlay(faces = state.aiState.faces)
        }
        FocusReticleOverlay(focusPoint = focusPoint)

        // 4. Shutter flash & Front Selfie Screen Flash
        if (state.isShutterFlashing) {
            Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.7f)))
        }
        if (state.isFrontFlashScreenActive) {
            Box(modifier = Modifier.fillMaxSize().background(Color(0xFFFFF7E6)))
        }

        // 5. Main HUD Container
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // === TOP BAR ===
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TopIconButton(
                        icon = when (state.flashMode) {
                            FlashMode.OFF -> Icons.Rounded.FlashOff
                            FlashMode.AUTO -> Icons.Rounded.FlashAuto
                            FlashMode.ON -> Icons.Rounded.FlashOn
                            FlashMode.TORCH -> Icons.Rounded.FlashlightOn
                        },
                        active = state.flashMode != FlashMode.OFF,
                        contentDescription = "فلاش",
                        onClick = { viewModel.cycleFlashMode() }
                    )

                    TopTextChip(
                        text = state.aspectRatio.ratioLabel,
                        active = false,
                        onClick = { viewModel.cycleAspectRatio(lifecycleOwner, previewView) }
                    )

                    // Live AI Auto Toggle Badge
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (state.enhancements.aiAutoEnabled) LumaColors.AiEmerald.copy(alpha = 0.24f)
                                else Color(0x8810141D)
                            )
                            .border(
                                1.dp,
                                if (state.enhancements.aiAutoEnabled) LumaColors.AiEmerald else Color.White.copy(alpha = 0.22f),
                                RoundedCornerShape(18.dp)
                            )
                            .clickable { viewModel.toggleAiAuto() }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = if (state.enhancements.aiAutoEnabled) LumaColors.AiEmerald else Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (state.enhancements.aiAutoEnabled) "AI نشط" else "AI متوقف",
                            color = if (state.enhancements.aiAutoEnabled) LumaColors.AiEmerald else Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    TopTextChip(
                        text = if (state.timerSeconds == 0) "مؤقت" else "${state.timerSeconds}ث",
                        active = state.timerSeconds > 0,
                        icon = Icons.Rounded.Timer,
                        onClick = { viewModel.cycleTimer() }
                    )

                    TopIconButton(
                        icon = Icons.Rounded.GridOn,
                        active = state.preferences.gridType != com.lumaai.camera.data.GridType.NONE,
                        contentDescription = "شبكة",
                        onClick = { viewModel.cycleGridType() }
                    )

                    TopIconButton(
                        icon = Icons.Rounded.Settings,
                        active = false,
                        contentDescription = "إعدادات",
                        onClick = { viewModel.setSettingsOpen(true) }
                    )
                }

                // Second micro-row: Live AI Scene Coach Banner + Histogram + Resolution badge
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        if (state.isRecordingVideo) {
                            val mins = state.recordingElapsedSeconds / 60
                            val secs = state.recordingElapsedSeconds % 60
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(LumaColors.RecordRed.copy(alpha = 0.88f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color.White))
                                Text(
                                    text = String.format("%02d:%02d • %s", mins, secs, state.preferences.videoQuality.shortLabel),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else if (state.preferences.showAiTipBanner) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0x990A0D14))
                                    .border(0.75.dp, Color(state.aiState.sceneType.badgeColorHex).copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(state.aiState.sceneType.badgeColorHex))
                                )
                                Text(
                                    text = if (state.compareOriginalLive) "عرض الأصل بدون تحسين (قبل)" else state.aiState.tipAr,
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    maxLines = 1
                                )
                            }
                        }

                        // Compact sensor MP badge
                        val mpText = if (state.capabilities.maxMegapixels > 0f) {
                            "${String.format("%.1f", state.capabilities.maxMegapixels)} MP"
                        } else "MAX"
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiniBadge("$mpText • ${state.preferences.outputFormat.extension.uppercase()}", LumaColors.GoldAccent)
                            if (state.enhancements.multiFrameCount > 1 && state.mode != CameraMode.VIDEO) {
                                MiniBadge("${state.enhancements.multiFrameCount}× HDR", LumaColors.CyanAccent)
                            }
                            if (state.aiState.faceCount > 0) {
                                MiniBadge("${state.aiState.faceCount} وجه", Color(0xFFF472B6))
                            }
                        }
                    }

                    if (state.preferences.showHistogram) {
                        LiveHistogramMini(histogram = state.aiState.histogram)
                    }
                }
            }

            // === MIDDLE: Vertical Exposure Slider & Countdown ===
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (state.countdownRemaining > 0) {
                    Text(
                        text = "${state.countdownRemaining}",
                        color = LumaColors.GoldAccent,
                        fontSize = 86.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                // Exposure slider after tapping viewfinder
                androidx.compose.animation.AnimatedVisibility(
                    visible = showExposureSlider,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 52.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xAA0A0D14))
                            .border(0.75.dp, LumaColors.GoldAccent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("EV", color = LumaColors.GoldAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Slider(
                            value = state.exposureCompNormalized,
                            onValueChange = { viewModel.setExposureComp(it) },
                            valueRange = -1f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = LumaColors.GoldAccent,
                                activeTrackColor = LumaColors.GoldAccent
                            ),
                            modifier = Modifier.width(150.dp).height(28.dp)
                        )
                    }
                }

                // Toast feedback pill
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.toastMessage != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xCC0D111A))
                            .border(0.75.dp, LumaColors.GoldAccent.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = state.toastMessage ?: "",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Processing indicator pill
                if (state.captureStatusAr != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xDD0B0E16))
                            .border(1.dp, LumaColors.AiEmerald.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = LumaColors.AiEmerald,
                            strokeWidth = 2.5.dp
                        )
                        Text(state.captureStatusAr ?: "", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // === BOTTOM AREA: Zoom Pills, Expandable Drawer, Modes Carousel, Shutter Row ===
            Column(modifier = Modifier.fillMaxWidth()) {
                // Quick Zoom + Before/After Compare + Pro Drawer Toggle Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Before / After compare toggle
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (state.compareOriginalLive) LumaColors.GoldAccent else Color(0x8810141D))
                            .border(0.75.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                            .clickable { viewModel.setCompareOriginal(!state.compareOriginalLive) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Compare,
                            contentDescription = "مقارنة قبل وبعد",
                            tint = if (state.compareOriginalLive) Color.Black else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Zoom quick pills
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0x880C0F16))
                            .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val zoomOptions = buildList {
                            if (state.minZoom < 0.9f) add(state.minZoom)
                            add(1f)
                            if (state.maxZoom >= 2f) add(2f)
                            if (state.maxZoom >= 3f) add(3f)
                            if (state.maxZoom >= 5f) add(5f)
                        }
                        zoomOptions.forEach { z ->
                            val isSelected = kotlin.math.abs(state.zoomRatio - z) < 0.25f
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (isSelected) LumaColors.GoldAccent else Color.Transparent)
                                    .clickable { viewModel.setZoom(z) }
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (z < 1f) String.format("%.1fx", z) else "${z.toInt()}x",
                                    color = if (isSelected) Color.Black else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Expand Pro Controls / AI Tuning Drawer
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (state.isControlsDrawerOpen) LumaColors.GoldAccent else Color(0x8810141D))
                            .border(0.75.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                            .clickable { viewModel.toggleControlsDrawer() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = "خيارات احترافية",
                            tint = if (state.isControlsDrawerOpen) Color.Black else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Expandable Pro Controls Drawer (LUTs / AI / Tone / Manual Camera2)
                AnimatedVisibility(
                    visible = state.isControlsDrawerOpen,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut()
                ) {
                    ProControlsDrawer(
                        mode = state.mode,
                        activeTab = state.activePanelTab,
                        enhancements = state.enhancements,
                        proSettings = state.proSettings,
                        capabilities = state.capabilities,
                        onSelectTab = { viewModel.selectPanelTab(it) },
                        onUpdateEnhancements = { viewModel.updateEnhancements(it) },
                        onResetTone = { viewModel.resetToneAdjustments() },
                        onUpdatePro = { viewModel.updateProSettings(it) },
                        onClose = { viewModel.toggleControlsDrawer() }
                    )
                }

                // Camera Mode Carousel
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CameraMode.entries.forEach { m ->
                        val selected = state.mode == m
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable { viewModel.setMode(m, lifecycleOwner, previewView) }
                        ) {
                            Text(
                                text = m.titleAr,
                                color = if (selected) LumaColors.GoldAccent else Color.White.copy(alpha = 0.72f),
                                fontSize = if (selected) 13.sp else 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) LumaColors.GoldAccent else Color.Transparent)
                            )
                        }
                    }
                }

                // Main Shutter Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Last Photo Gallery Thumbnail
                    val lastItem = state.recentMedia.firstOrNull()
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x88141820))
                            .border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            .clickable { viewModel.setGalleryOpen(true, lastItem) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (lastItem != null) {
                            AsyncImage(
                                model = lastItem.uri,
                                contentDescription = "المعرض",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = "المعرض", tint = Color.White.copy(alpha = 0.7f))
                        }
                    }

                    // Shutter Button
                    val innerColor by animateColorAsState(
                        targetValue = when {
                            state.mode == CameraMode.VIDEO -> LumaColors.RecordRed
                            state.mode == CameraMode.AI_AUTO && state.enhancements.aiAutoEnabled -> Color.White
                            state.mode == CameraMode.NIGHT -> Color(0xFF818CF8)
                            else -> Color.White
                        },
                        label = "shutterInner"
                    )
                    Box(
                        modifier = Modifier
                            .size(78.dp)
                            .clip(CircleShape)
                            .border(
                                width = 4.dp,
                                color = if (state.mode == CameraMode.VIDEO && state.isRecordingVideo) LumaColors.RecordRed else LumaColors.GoldAccent,
                                shape = CircleShape
                            )
                            .clickable(enabled = !state.isCapturing) {
                                viewModel.triggerCapture(hasAudioPermission)
                            }
                            .padding(6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.mode == CameraMode.VIDEO && state.isRecordingVideo) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(LumaColors.RecordRed)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(innerColor)
                            )
                        }
                    }

                    // Switch Front/Back OR Pause Video
                    if (state.mode == CameraMode.VIDEO && state.isRecordingVideo) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color(0x99141820))
                                .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                                .clickable { viewModel.togglePauseVideo() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (state.isVideoPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = "إيقاف مؤقت",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color(0x99141820))
                                .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                                .clickable { viewModel.toggleFrontBackCamera(lifecycleOwner, previewView) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Cameraswitch,
                                contentDescription = "تبديل الكاميرا",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }
        }

        // 6. Full-screen Settings Modal
        AnimatedVisibility(visible = state.isSettingsOpen, enter = fadeIn(), exit = fadeOut()) {
            SettingsSheet(
                preferences = state.preferences,
                capabilities = state.capabilities,
                onUpdatePrefs = { rebind, transform ->
                    viewModel.updatePreferences(lifecycleOwner, previewView, rebind, transform)
                },
                onClose = { viewModel.setSettingsOpen(false) }
            )
        }

        // 7. Full-screen Gallery Inspector Modal
        AnimatedVisibility(visible = state.isGalleryOpen, enter = fadeIn(), exit = fadeOut()) {
            GalleryInspectorScreen(
                items = state.recentMedia,
                selectedItem = state.selectedGalleryItem,
                onSelectItem = { viewModel.selectGalleryItem(it) },
                onReEnhance = { viewModel.reEnhancePhoto(it) },
                onDelete = { viewModel.deleteGalleryItem(it) },
                onClose = { viewModel.setGalleryOpen(false) }
            )
        }
    }
}

@Composable
private fun TopIconButton(
    icon: ImageVector,
    active: Boolean,
    contentDescription: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (active) LumaColors.GoldAccent.copy(alpha = 0.22f) else Color(0x660A0D14))
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (active) LumaColors.GoldAccent else Color.White,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun TopTextChip(
    text: String,
    active: Boolean,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) LumaColors.GoldAccent.copy(alpha = 0.22f) else Color(0x660A0D14))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (active) LumaColors.GoldAccent else Color.White, modifier = Modifier.size(14.dp))
        }
        Text(
            text = text,
            color = if (active) LumaColors.GoldAccent else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun MiniBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x990A0D14))
            .border(0.6.dp, color.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(text = text, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PermissionRequestView(onGrantClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LumaColors.Background)
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Rounded.CameraAlt,
            contentDescription = null,
            tint = LumaColors.GoldAccent,
            modifier = Modifier.size(64.dp)
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "مرحباً بك في LumaAI كاميرا برو",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "للاستفادة من أقصى دقة للكاميرا والذكاء الاصطناعي المباشر، يرجى السماح بالوصول إلى الكاميرا والميكروفون.",
            color = LumaColors.TextSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onGrantClick,
            colors = ButtonDefaults.buttonColors(containerColor = LumaColors.GoldAccent, contentColor = Color.Black),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text("السماح وتشغيل الكاميرا", fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        }
    }
}
