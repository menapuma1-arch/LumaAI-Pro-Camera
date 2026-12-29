package com.lumaai.camera.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumaai.camera.data.DeviceCameraCapabilities
import com.lumaai.camera.data.EnhancementSettings
import com.lumaai.camera.data.LutPresets
import com.lumaai.camera.data.PanelTab
import com.lumaai.camera.data.ProManualSettings
import com.lumaai.camera.data.WhiteBalancePreset
import com.lumaai.camera.data.formatShutterSpeed
import com.lumaai.camera.ui.theme.LumaColors

@Composable
fun ProControlsDrawer(
    activeTab: PanelTab,
    enhancements: EnhancementSettings,
    proSettings: ProManualSettings,
    capabilities: DeviceCameraCapabilities,
    onSelectTab: (PanelTab) -> Unit,
    onUpdateEnhancements: ((EnhancementSettings) -> EnhancementSettings) -> Unit,
    onResetTone: () -> Unit,
    onUpdatePro: ((ProManualSettings) -> ProManualSettings) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(LumaColors.SurfaceGlass)
            .border(1.dp, LumaColors.SurfaceBorder, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PanelTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) LumaColors.GoldAccent else Color.White.copy(alpha = 0.08f))
                            .clickable { onSelectTab(tab) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = tab.titleAr,
                            color = if (selected) Color.Black else LumaColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = LumaColors.TextSecondary)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(215.dp)
                .verticalScroll(rememberScrollState())
        ) {
            when (activeTab) {
                PanelTab.FILTERS -> CinemaFilmsTabContent(enhancements, onUpdateEnhancements)
                PanelTab.CINEMA_FX -> CinemaTextureTabContent(enhancements, onUpdateEnhancements)
                PanelTab.TONE -> ToneTabContent(enhancements, onUpdateEnhancements, onResetTone)
                PanelTab.MANUAL -> ManualProTabContent(proSettings, capabilities, onUpdatePro)
            }
        }
    }
}

@Composable
private fun CinemaFilmsTabContent(
    enh: EnhancementSettings,
    onUpdate: ((EnhancementSettings) -> EnhancementSettings) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.MovieFilter, contentDescription = null, tint = LumaColors.GoldAccent, modifier = Modifier.size(16.dp))
            Text("محاكاة أفلام لايكا وكوداك وسينما 35mm", color = LumaColors.TextSecondary, fontSize = 12.sp)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LutPresets.ALL.forEach { preset ->
                val selected = enh.presetId == preset.id
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) Color(preset.accentHex).copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                        .border(
                            width = if (selected) 1.6.dp else 0.75.dp,
                            color = if (selected) Color(preset.accentHex) else Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { onUpdate { it.copy(presetId = preset.id) } }
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .width(96.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(preset.accentHex))
                            .border(1.5.dp, Color.White.copy(alpha = 0.8f), CircleShape)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = preset.nameAr,
                        color = LumaColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = preset.subtitleAr,
                        color = LumaColors.TextSecondary,
                        fontSize = 9.sp,
                        maxLines = 1
                    )
                }
            }
        }
        ProSliderRow(
            label = "قوة التحميض السينمائي",
            value = enh.presetIntensity,
            valueLabel = "${(enh.presetIntensity * 100).toInt()}%",
            range = 0f..1f,
            accentColor = LumaColors.GoldAccent
        ) { v -> onUpdate { it.copy(presetIntensity = v) } }
    }
}

@Composable
private fun CinemaTextureTabContent(
    enh: EnhancementSettings,
    onUpdate: ((EnhancementSettings) -> EnhancementSettings) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("أدوات التحميض السينمائي الحقيقي (بدون تشويه التفاصيل)", color = LumaColors.TextSecondary, fontSize = 11.sp)
        ProSliderRow(
            label = "قياس إضاءة الكاميرا (Meter Bias)",
            value = enh.cinemaMeterBiasEv,
            valueLabel = String.format("%+.1f EV", enh.cinemaMeterBiasEv),
            range = -1.0f..0.5f,
            accentColor = LumaColors.GoldAccent
        ) { v -> onUpdate { it.copy(cinemaMeterBiasEv = v) } }
        ProSliderRow(
            label = "حماية الإضاءات العالية (Highlight Roll-off)",
            value = enh.highlightProtection,
            valueLabel = "${(enh.highlightProtection * 100).toInt()}%",
            range = 0f..1f,
            accentColor = LumaColors.CyanAccent
        ) { v -> onUpdate { it.copy(highlightProtection = v) } }
        ProSliderRow(
            label = "التباين الفيلمي (ACES S-Curve)",
            value = enh.filmContrast,
            valueLabel = signedPct(enh.filmContrast),
            range = -0.3f..0.6f,
            accentColor = LumaColors.GoldAccent
        ) { v -> onUpdate { it.copy(filmContrast = v) } }
        ProSliderRow(
            label = "عمق السواد (يسار = أعمق / يمين = Matte)",
            value = enh.blackPoint,
            valueLabel = String.format("%+.2f", enh.blackPoint),
            range = -0.06f..0.06f,
            accentColor = LumaColors.TextPrimary
        ) { v -> onUpdate { it.copy(blackPoint = v) } }
        ProSliderRow(
            label = "توهج النيون والإضاءة (Halation 800T)",
            value = enh.halation,
            valueLabel = "${(enh.halation * 100).toInt()}%",
            range = 0f..1f,
            accentColor = Color(0xFFFB7185)
        ) { v -> onUpdate { it.copy(halation = v) } }
        ProSliderRow(
            label = "حبيبات فيلم 35mm (Organic Grain)",
            value = enh.filmGrain,
            valueLabel = "${(enh.filmGrain * 100).toInt()}%",
            range = 0f..0.8f,
            accentColor = LumaColors.TextSecondary
        ) { v -> onUpdate { it.copy(filmGrain = v) } }
        ProSliderRow(
            label = "وضوح الملمس (Luminance Clarity)",
            value = enh.luminanceClarity,
            valueLabel = "${(enh.luminanceClarity * 100).toInt()}%",
            range = 0f..0.7f,
            accentColor = LumaColors.AiEmerald
        ) { v -> onUpdate { it.copy(luminanceClarity = v) } }
    }
}

@Composable
private fun ToneTabContent(
    enh: EnhancementSettings,
    onUpdate: ((EnhancementSettings) -> EnhancementSettings) -> Unit,
    onReset: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("معالجة الإضاءة والألوان (Linear Light)", color = LumaColors.TextSecondary, fontSize = 11.sp)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable { onReset() }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = LumaColors.GoldAccent, modifier = Modifier.size(14.dp))
                Text("إعادة للنقي", color = LumaColors.GoldAccent, fontSize = 11.sp)
            }
        }

        ProSliderRow("التعريض (EV Grade)", enh.exposure, signedPct(enh.exposure), -1f..1f, LumaColors.GoldAccent) { v -> onUpdate { it.copy(exposure = v) } }
        ProSliderRow("الدفء (Temperature)", enh.warmth, signedPct(enh.warmth), -0.6f..0.6f, Color(0xFFFB923C)) { v -> onUpdate { it.copy(warmth = v) } }
        ProSliderRow("الصبغة (Tint)", enh.tint, signedPct(enh.tint), -0.4f..0.4f, Color(0xFFF472B6)) { v -> onUpdate { it.copy(tint = v) } }
        ProSliderRow("التشبع (Saturation)", enh.saturation, signedPct(enh.saturation), -0.8f..0.6f, LumaColors.CyanAccent) { v -> onUpdate { it.copy(saturation = v) } }
        ProSliderRow("الحيوية الذكية (Vibrance)", enh.vibrance, signedPct(enh.vibrance), -0.4f..0.6f, LumaColors.AiEmerald) { v -> onUpdate { it.copy(vibrance = v) } }
        ProSliderRow("تعتيم عدسة سينمائية (Vignette)", enh.vignette, "${(enh.vignette * 100).toInt()}%", 0f..0.75f, LumaColors.TextSecondary) { v -> onUpdate { it.copy(vignette = v) } }
    }
}

@Composable
private fun ManualProTabContent(
    pro: ProManualSettings,
    caps: DeviceCameraCapabilities,
    onUpdatePro: ((ProManualSettings) -> ProManualSettings) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("توازن البياض (White Balance)", color = LumaColors.TextSecondary, fontSize = 12.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            WhiteBalancePreset.entries.forEach { wb ->
                val sel = pro.whiteBalancePreset == wb
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) LumaColors.GoldAccent else Color.White.copy(alpha = 0.08f))
                        .clickable { onUpdatePro { it.copy(whiteBalancePreset = wb) } }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = wb.titleAr,
                        color = if (sel) Color.Black else LumaColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("ISO (${if (pro.isoAuto) "تلقائي" else pro.isoValue})", color = LumaColors.TextPrimary, fontSize = 12.sp)
            ToggleAutoChip(isAuto = pro.isoAuto) { onUpdatePro { it.copy(isoAuto = !it.isoAuto) } }
        }
        if (!pro.isoAuto) {
            val minIso = caps.isoRange.first.toFloat()
            val maxIso = caps.isoRange.last.toFloat().coerceAtLeast(minIso + 100f)
            ProSliderRow("ISO يدوي", pro.isoValue.toFloat(), "${pro.isoValue}", minIso..maxIso, LumaColors.GoldAccent) { v ->
                onUpdatePro { it.copy(isoValue = v.toInt()) }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "سرعة الغالق (${if (pro.shutterAuto) "تلقائي" else formatShutterSpeed(pro.shutterNanos)})",
                color = LumaColors.TextPrimary,
                fontSize = 12.sp
            )
            ToggleAutoChip(isAuto = pro.shutterAuto) { onUpdatePro { it.copy(shutterAuto = !it.shutterAuto) } }
        }
        if (!pro.shutterAuto) {
            val shutterOptions = listOf(
                250_000L, 500_000L, 1_000_000L, 2_000_000L, 4_000_000L,
                8_000_000L, 16_000_000L, 33_000_000L, 66_000_000L,
                125_000_000L, 250_000_000L, 500_000_000L, 1_000_000_000L
            ).filter { it in caps.exposureTimeRangeNanos }.ifEmpty { listOf(8_000_000L, 33_000_000L) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                shutterOptions.forEach { ns ->
                    val sel = pro.shutterNanos == ns
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) LumaColors.CyanAccent else Color.White.copy(alpha = 0.08f))
                            .clickable { onUpdatePro { it.copy(shutterNanos = ns) } }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = formatShutterSpeed(ns),
                            color = if (sel) Color.Black else LumaColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (caps.minFocusDistance > 0f) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("التركيز (Focus): ${if (pro.focusAuto) "تلقائي" else String.format("%.1fD", pro.focusDistance)}", color = LumaColors.TextPrimary, fontSize = 12.sp)
                ToggleAutoChip(isAuto = pro.focusAuto) { onUpdatePro { it.copy(focusAuto = !it.focusAuto) } }
            }
            if (!pro.focusAuto) {
                ProSliderRow("بعيد (∞) ← قريب", pro.focusDistance, String.format("%.1f", pro.focusDistance), 0f..caps.minFocusDistance, LumaColors.GoldAccent) { v ->
                    onUpdatePro { it.copy(focusDistance = v) }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ToggleFeatureChip("تثبيت بصري OIS", pro.opticalStabilizationOn, Modifier.weight(1f)) {
                onUpdatePro { it.copy(opticalStabilizationOn = !it.opticalStabilizationOn) }
            }
            ToggleFeatureChip("قفل AE", pro.aeLocked, Modifier.weight(1f)) {
                onUpdatePro { it.copy(aeLocked = !it.aeLocked) }
            }
            ToggleFeatureChip("حدة الهاردوير", pro.hardwareEdgeHighQuality, Modifier.weight(1f)) {
                onUpdatePro { it.copy(hardwareEdgeHighQuality = !it.hardwareEdgeHighQuality) }
            }
        }
    }
}

@Composable
private fun ToggleAutoChip(isAuto: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (isAuto) LumaColors.AiEmerald else Color.White.copy(alpha = 0.12f))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(
            text = if (isAuto) "AUTO" else "يدوي",
            color = if (isAuto) Color.Black else LumaColors.TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ToggleFeatureChip(label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) LumaColors.GoldAccent.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f))
            .border(0.75.dp, if (active) LumaColors.GoldAccent else Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) LumaColors.GoldAccent else LumaColors.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun ProSliderRow(
    label: String,
    value: Float,
    valueLabel: String,
    range: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = LumaColors.TextPrimary, fontSize = 11.sp)
            Text(valueLabel, color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
            ),
            modifier = Modifier.height(28.dp)
        )
    }
}

private fun signedPct(v: Float): String {
    val pct = (v * 100).toInt()
    return if (pct > 0) "+$pct%" else "$pct%"
}
