package com.lumaai.camera.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumaai.camera.data.CapturedMediaItem
import com.lumaai.camera.data.LutPresets
import com.lumaai.camera.data.formatFileSize
import com.lumaai.camera.ui.theme.LumaColors

@Composable
fun GalleryInspectorScreen(
    items: List<CapturedMediaItem>,
    selectedItem: CapturedMediaItem?,
    onSelectItem: (CapturedMediaItem) -> Unit,
    onReGradePreset: (CapturedMediaItem, String) -> Unit,
    onDelete: (CapturedMediaItem) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val current = selectedItem ?: items.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .safeDrawingPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("معرض LumaAI Cinema", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (current != null && current.width > 0) {
                    Text(
                        "${current.width}×${current.height} • ${String.format("%.1f", current.megapixels)} MP • ${formatFileSize(current.fileSizeBytes)}",
                        color = LumaColors.GoldAccent,
                        fontSize = 11.sp
                    )
                }
            }
            if (current != null) {
                Row {
                    IconButton(onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = if (current.isRawDng) "image/x-adobe-dng" else "image/*"
                            putExtra(Intent.EXTRA_STREAM, current.uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "مشاركة الصورة"))
                    }) {
                        Icon(Icons.Rounded.Share, contentDescription = "مشاركة", tint = Color.White)
                    }
                    IconButton(onClick = { onDelete(current) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف", tint = LumaColors.RecordRed)
                    }
                }
            } else {
                Spacer(modifier = Modifier.size(48.dp))
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            if (current != null && !current.isRawDng) {
                AsyncImage(
                    model = current.uri,
                    contentDescription = "الصورة الملتقطة",
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(16.dp)),
                    contentScale = ContentScale.Fit
                )
            } else if (current?.isRawDng == true) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("RAW DNG", color = LumaColors.GoldAccent, fontSize = 32.sp, fontWeight = FontWeight.Black)
                    Text("ملف حساس خام 100% محفوظ في DCIM/LumaAI RAW", color = LumaColors.TextSecondary, fontSize = 12.sp)
                    Text("افتحه في Lightroom أو Snapseed للتحميض الاحترافي", color = LumaColors.TextMuted, fontSize = 11.sp)
                }
            } else {
                Text("لا توجد صور ملتقطة بعد", color = LumaColors.TextSecondary, fontSize = 14.sp)
            }
        }

        // One-tap film re-grade strip
        if (current != null && !current.isRawDng) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (current.appliedSummaryAr.isNotBlank()) {
                    Text("الحالة: ${current.appliedSummaryAr}", color = LumaColors.AiEmerald, fontSize = 11.sp)
                }
                Text("تحميض فوري بنمط فيلم آخر (يحفظ نسخة جديدة):", color = LumaColors.TextSecondary, fontSize = 11.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LutPresets.ALL.filterNot { it.isPurePassthrough }.forEach { preset ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(preset.accentHex).copy(alpha = 0.16f))
                                .border(0.75.dp, Color(preset.accentHex).copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                .clickable { onReGradePreset(current, preset.id) }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color(preset.accentHex))
                            )
                            Text(preset.nameAr, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (items.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items.forEach { item ->
                    val sel = item.uri == current?.uri
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1A1D24))
                            .border(
                                width = if (sel) 2.dp else 0.75.dp,
                                color = if (sel) LumaColors.GoldAccent else Color.White.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectItem(item) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (item.isRawDng) {
                            Text("DNG", color = LumaColors.GoldAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        } else {
                            AsyncImage(
                                model = item.uri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}
