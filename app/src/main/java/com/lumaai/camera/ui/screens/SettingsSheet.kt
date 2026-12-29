package com.lumaai.camera.ui.screens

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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.lumaai.camera.data.GridType
import com.lumaai.camera.data.ImageOutputFormat
import com.lumaai.camera.data.UserPreferences
import com.lumaai.camera.data.VideoQualityMode
import com.lumaai.camera.ui.theme.LumaColors

@Composable
fun SettingsSheet(
    preferences: UserPreferences,
    capabilities: DeviceCameraCapabilities,
    onUpdatePrefs: (rebindNeeded: Boolean, (UserPreferences) -> UserPreferences) -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF507090D))
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("إعدادات LumaAI Cinema Pro", color = LumaColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("الدقة الأصلية، RAW DNG، التثبيت البصري OIS، وتشخيص العدسة", color = LumaColors.TextSecondary, fontSize = 11.sp)
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = LumaColors.TextPrimary)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsCard("الدقة والجودة الأصلية (RAW / JPEG)") {
                SettingToggleRow(
                    title = "التصوير الخام الحقيقي (RAW / Adobe DNG)",
                    subtitle = if (capabilities.supportsRaw) "مدعوم على هاتفك! يحفظ بيانات الحساس الخام في DCIM/LumaAI RAW" else "غير مدعوم على هذه العدسة",
                    checked = preferences.captureRawDng
                ) { v -> onUpdatePrefs(false) { it.copy(captureRawDng = v && capabilities.supportsRaw) } }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 8.dp))

                if (capabilities.supportedPhotoSizes.isNotEmpty()) {
                    Text("دقة الالتقاط (اختر الأولى لأعلى ميجابيكسل)", color = LumaColors.TextSecondary, fontSize = 11.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    capabilities.supportedPhotoSizes.take(5).forEachIndexed { idx, sz ->
                        val mp = (sz.width.toLong() * sz.height.toLong()) / 1_000_000f
                        val selected = preferences.selectedResolutionIndex == idx
                        SelectionRow(
                            label = "${sz.width} × ${sz.height}  (${String.format("%.1f", mp)} MP)${if (idx == 0) " • أقصى دقة" else ""}",
                            selected = selected
                        ) {
                            onUpdatePrefs(true) { it.copy(selectedResolutionIndex = idx) }
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 8.dp))
                }

                Text("صيغة الحفظ وجودة الضغط", color = LumaColors.TextSecondary, fontSize = 11.sp)
                Spacer(modifier = Modifier.height(6.dp))
                ImageOutputFormat.entries.forEach { fmt ->
                    SelectionRow(
                        label = fmt.titleAr,
                        selected = preferences.outputFormat == fmt
                    ) {
                        onUpdatePrefs(false) { it.copy(outputFormat = fmt) }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 8.dp))
                SettingToggleRow(
                    title = "حفظ النسخة الأصلية مع السينمائية",
                    subtitle = "يحفظ لقطتين للمقارنة (أصلية نقية + محمّضة)",
                    checked = preferences.saveOriginalCopy
                ) { v -> onUpdatePrefs(false) { it.copy(saveOriginalCopy = v) } }
                SettingToggleRow(
                    title = "إضافات الهاردوير (HDR / Night / Bokeh)",
                    subtitle = "يستخدم معالج الكاميرا الأصلي في هاتفك عند توفره",
                    checked = preferences.preferHardwareExtensions
                ) { v -> onUpdatePrefs(true) { it.copy(preferHardwareExtensions = v) } }
            }

            SettingsCard("الفيديو") {
                VideoQualityMode.entries.forEach { vq ->
                    SelectionRow(
                        label = vq.titleAr,
                        selected = preferences.videoQuality == vq
                    ) {
                        onUpdatePrefs(true) { it.copy(videoQuality = vq) }
                    }
                }
                SettingToggleRow(
                    title = "تثبيت الفيديو (Stabilization)",
                    subtitle = "تقليل اهتزاز اليد أثناء التصوير",
                    checked = preferences.videoStabilization
                ) { v -> onUpdatePrefs(true) { it.copy(videoStabilization = v) } }
            }

            SettingsCard("شاشة التصوير") {
                Text("شبكة التكوين", color = LumaColors.TextSecondary, fontSize = 11.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GridType.entries.forEach { grid ->
                        val sel = preferences.gridType == grid
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) LumaColors.GoldAccent else Color.White.copy(alpha = 0.08f))
                                .clickable { onUpdatePrefs(false) { it.copy(gridType = grid) } }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = grid.titleAr,
                                color = if (sel) Color.Black else LumaColors.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                SettingToggleRow("مخطط الإضاءة المباشر (Histogram)", "لمنع حرق الإضاءات العالية", preferences.showHistogram) { v ->
                    onUpdatePrefs(false) { it.copy(showHistogram = v) }
                }
                SettingToggleRow("ميزان الأفق (Leveler)", "يتحول للأخضر عند استقامة الكادر", preferences.showLeveler) { v ->
                    onUpdatePrefs(false) { it.copy(showLeveler = v) }
                }
                SettingToggleRow("مربعات تتبع الوجوه", "إظهار/إخفاء زوايا الوجوه على الشاشة", preferences.showFaceBoxes) { v ->
                    onUpdatePrefs(false) { it.copy(showFaceBoxes = v) }
                }
                SettingToggleRow("شريط نصائح المخرج الذكي", "يقترح أفضل فيلم وضبط تعريض", preferences.showAiTipBanner) { v ->
                    onUpdatePrefs(false) { it.copy(showAiTipBanner = v) }
                }
            }

            SettingsCard("التحكم والتصوير") {
                SettingToggleRow("التصوير بزر الصوت", "استخدم أزرار رفع/خفض الصوت لالتقاط الصور", preferences.volumeKeyShutter) { v ->
                    onUpdatePrefs(false) { it.copy(volumeKeyShutter = v) }
                }
                SettingToggleRow("عكس صورة السيلفي", "حفظ الكاميرا الأمامية كما تراها", preferences.mirrorFrontCamera) { v ->
                    onUpdatePrefs(false) { it.copy(mirrorFrontCamera = v) }
                }
                SettingToggleRow("فلاش الشاشة للسيلفي الليلي", "إضاءة دافئة ناعمة مؤقتة", preferences.frontScreenFlash) { v ->
                    onUpdatePrefs(false) { it.copy(frontScreenFlash = v) }
                }
                SettingToggleRow("صوت الغالق", "تشغيل صوت الالتقاط", preferences.shutterSoundEnabled) { v ->
                    onUpdatePrefs(false) { it.copy(shutterSoundEnabled = v) }
                }
                SettingToggleRow("اهتزاز لمسي (Haptics)", "تأكيد خفيف عند الضغط", preferences.hapticsEnabled) { v ->
                    onUpdatePrefs(false) { it.copy(hapticsEnabled = v) }
                }
            }

            SettingsCard("تشخيص هاردوير الكاميرا (Poco F5 Pro / Android)") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Memory, contentDescription = null, tint = LumaColors.CyanAccent, modifier = Modifier.size(18.dp))
                    Text("Camera ID: ${capabilities.cameraId} • ${capabilities.hardwareLevel}", color = LumaColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.height(6.dp))
                DiagLine("أقصى دقة متاحة لـ CameraX", capabilities.maxPhotoSize?.let { "${it.width}×${it.height} (${String.format("%.1f", capabilities.maxMegapixels)} MP)" } ?: "—")
                DiagLine("التثبيت البصري الحقيقي (OIS)", if (capabilities.supportsOis) "مدعوم ومفعّل ✓" else "غير متوفر")
                DiagLine("التصوير الخام (RAW / DNG)", if (capabilities.supportsRaw) "مدعوم ✓" else "غير مدعوم")
                DiagLine("مدى ISO الفعلي", "${capabilities.isoRange.first} – ${capabilities.isoRange.last}")
                DiagLine("التكبير (Zoom)", "${String.format("%.1f", capabilities.minZoom)}x – ${String.format("%.1f", capabilities.maxZoom)}x")
                DiagLine("إضافات مصنع الهاتف", buildList {
                    if (capabilities.supportsHdrExtension) add("HDR")
                    if (capabilities.supportsNightExtension) add("Night")
                    if (capabilities.supportsBokehExtension) add("Bokeh")
                    if (capabilities.supportsFaceRetouchExtension) add("Retouch")
                    if (capabilities.supportsAutoExtension) add("Auto")
                }.ifEmpty { listOf("Camera2 HQ + Linear Filmic Grade") }.joinToString(" • "))
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(LumaColors.Surface)
            .border(0.75.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Text(title, color = LumaColors.GoldAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun SelectionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) LumaColors.GoldAccent.copy(alpha = 0.14f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = if (selected) LumaColors.GoldAccent else LumaColors.TextPrimary, fontSize = 12.sp)
        if (selected) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = LumaColors.GoldAccent, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SettingToggleRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = LumaColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = LumaColors.TextSecondary, fontSize = 10.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = LumaColors.GoldAccent)
        )
    }
}

@Composable
private fun DiagLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = LumaColors.TextSecondary, fontSize = 11.sp)
        Text(value, color = LumaColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}
