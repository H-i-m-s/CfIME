package com.kingzcheung.xime.ui.menubar

import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.keyboard.SkinShirtIcon
import com.kingzcheung.xime.settings.SavedSkinSlot
import com.kingzcheung.xime.settings.StudioSkinPackageManager
import com.kingzcheung.xime.ui.keyboard.keyboardPanelBackground
import com.kingzcheung.xime.ui.settings.SkinSlotSwatchBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 键盘内皮肤槽位快速切换面板：仅展示已保存的本地皮肤槽位，点击即切并关闭面板。
 * 摘自 Cj ui/menubar/SkinPickerView.kt。
 */
@Composable
fun SkinPickerView(
    backgroundColor: Color,
    accentColor: Color,
    keyTextColor: Color,
    keyBgColor: Color,
    onApplied: () -> Unit,
    onOpenSettings: () -> Unit,
    onHapticFeedback: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    var slots by remember { mutableStateOf<List<SavedSkinSlot>?>(StudioSkinPackageManager.peekCachedSavedSlots()) }
    var activeSlotId by remember { mutableStateOf(StudioSkinPackageManager.getActiveSavedSlotId(context)) }
    var applyingSlotId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        slots = withContext(Dispatchers.IO) { StudioSkinPackageManager.listSavedSlots(context) }
        activeSlotId = StudioSkinPackageManager.getActiveSavedSlotId(context)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .keyboardPanelBackground(backgroundColor)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("skin-picker-panel"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val countSuffix = slots?.takeIf { it.isNotEmpty() }?.let { "（${it.size}）" }.orEmpty()
            Text(
                text = "已保存皮肤$countSuffix",
                color = keyTextColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Surface(
                modifier = Modifier.clickable(enabled = applyingSlotId == null) {
                    onHapticFeedback?.invoke()
                    onOpenSettings()
                },
                shape = RoundedCornerShape(8.dp),
                color = keyBgColor.copy(alpha = (keyBgColor.alpha * 0.9f).coerceIn(0.18f, 1f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = keyTextColor.copy(alpha = 0.85f),
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "管理皮肤",
                        color = keyTextColor.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                    )
                }
            }
        }

        val loaded = slots
        when {
            loaded == null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = accentColor,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            loaded.isEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = SkinShirtIcon,
                        contentDescription = null,
                        tint = keyTextColor.copy(alpha = 0.45f),
                        modifier = Modifier.size(30.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "还没有已保存的皮肤槽位",
                        color = keyTextColor.copy(alpha = 0.72f),
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier.clickable {
                            onHapticFeedback?.invoke()
                            onOpenSettings()
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = accentColor,
                    ) {
                        Text(
                            text = "去外观设置保存皮肤",
                            color = if (accentColor.luminanceCompat() > 0.45f) Color.Black else Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (isLandscape) 3 else 2),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 4.dp),
                ) {
                    items(loaded, key = { it.id }) { slot ->
                        val isActive = slot.id == activeSlotId
                        val isApplying = slot.id == applyingSlotId
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = applyingSlotId == null) {
                                    onHapticFeedback?.invoke()
                                    applyingSlotId = slot.id
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            StudioSkinPackageManager.applySavedSlot(context, slot.id)
                                        }
                                        applyingSlotId = null
                                        res.onSuccess {
                                            activeSlotId = slot.id
                                            Toast.makeText(context, "已切换到「${slot.name}」", Toast.LENGTH_SHORT).show()
                                            onApplied()
                                        }.onFailure { err ->
                                            Toast.makeText(context, err.message ?: "切换皮肤失败", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = keyBgColor,
                            border = if (isActive) {
                                BorderStroke(1.5.dp, accentColor)
                            } else {
                                BorderStroke(0.5.dp, keyTextColor.copy(alpha = 0.14f))
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SkinSlotSwatchBadge(slot)
                                Text(
                                    text = slot.name,
                                    color = keyTextColor,
                                    fontSize = 13.sp,
                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                when {
                                    isApplying -> CircularProgressIndicator(
                                        color = accentColor,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    isActive -> Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "当前皮肤",
                                        tint = accentColor,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Color.luminanceCompat(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue
