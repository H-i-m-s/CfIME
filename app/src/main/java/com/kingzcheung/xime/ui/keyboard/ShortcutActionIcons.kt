package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import android.util.LruCache
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FirstPage
import androidx.compose.material.icons.outlined.KeyboardHide
import androidx.compose.material.icons.outlined.LastPage
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import com.kingzcheung.xime.keyboard.ToolbarButton
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.settings.SettingsPreferences

/**
 * 快捷功能图标统一映射（供普通按键角标、数字行功能键、可视化设置页预览共用）。
 */
internal object ShortcutActionIcons {
    private val appIconCache = object : LruCache<String, ImageBitmap>(32) {}
    private val pluginIconCache = object : LruCache<String, ImageBitmap>(16) {}

    /** 普通按键快捷动作（LetterSwipeBindings.actions）对应的矢量图标。 */
    fun keyActionIcon(actionId: String?): ImageVector? = when (actionId) {
        "undo" -> Icons.AutoMirrored.Outlined.Undo
        "select_all" -> Icons.Outlined.SelectAll
        "copy" -> Icons.Outlined.ContentCopy
        "cut" -> Icons.Outlined.ContentCut
        "paste" -> Icons.Outlined.ContentPaste
        "clipboard" -> ToolbarButton.CLIPBOARD.icon
        "favorites" -> Icons.AutoMirrored.Outlined.Assignment
        "home" -> Icons.Outlined.FirstPage
        "end" -> Icons.Outlined.LastPage
        "hide_keyboard" -> Icons.Outlined.KeyboardHide
        "expand_candidates" -> Icons.Outlined.UnfoldMore
        "clear_candidates" -> Icons.Outlined.ClearAll
        else -> null
    }

    /** 内置工具栏按钮对应的矢量图标。 */
    fun toolbarActionIcon(buttonId: String?): ImageVector? =
        buttonId?.let { ToolbarButton.fromId(it)?.icon }

    /** 读取并缓存已安装手机应用的原始图标（供启动应用键显示，保留应用原色）。 */
    fun loadAppIcon(context: Context, packageName: String): ImageBitmap? {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return null
        appIconCache.get(pkg)?.let { return it }
        val bmp = runCatching {
            context.packageManager.getApplicationIcon(pkg).toBitmap(64, 64).asImageBitmap()
        }.getOrNull() ?: return null
        appIconCache.put(pkg, bmp)
        return bmp
    }

    /** 读取并缓存已启用插件工具栏按钮的自定义图片图标（文本型图标返回 null，回退按钮名称）。 */
    fun loadPluginToolbarIcon(context: Context, buttonId: String): ImageBitmap? {
        val id = buttonId.trim()
        if (id.isEmpty()) return null
        pluginIconCache.get(id)?.let { return it }
        val bmp = runCatching {
            val path = ExtensionManager.getAllInstalledPlugins()
                .filter { SettingsPreferences.isPluginEnabled(context, it.id) }
                .firstNotNullOfOrNull { info ->
                    val btn = info.toolbarButtons.firstOrNull { it.id == id } ?: return@firstNotNullOfOrNull null
                    val icon = ExtensionManager.extractToolbarButtonIcon(context, info.id, info, btn.icon)
                        ?: ExtensionManager.extractPluginManifestIcon(context, info)
                    icon?.assetName?.takeIf { it.isNotBlank() }
                } ?: return@runCatching null
            android.graphics.BitmapFactory.decodeFile(path)?.asImageBitmap()
        }.getOrNull() ?: return null
        pluginIconCache.put(id, bmp)
        return bmp
    }
}

@Composable
internal fun rememberAppIconBitmap(packageName: String?): ImageBitmap? {
    val pkg = packageName?.takeIf { it.isNotBlank() } ?: return null
    val context = LocalContext.current
    return remember(pkg) { ShortcutActionIcons.loadAppIcon(context, pkg) }
}

@Composable
internal fun rememberPluginToolbarIconBitmap(buttonId: String?): ImageBitmap? {
    val id = buttonId?.takeIf { it.isNotBlank() && ToolbarButton.fromId(it) == null } ?: return null
    val context = LocalContext.current
    return remember(id) { ShortcutActionIcons.loadPluginToolbarIcon(context, id) }
}
