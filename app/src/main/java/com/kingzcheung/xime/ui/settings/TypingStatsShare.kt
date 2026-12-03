package com.kingzcheung.xime.ui.settings

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.kingzcheung.xime.stats.SPEED_BAR_MIN_RATIO
import com.kingzcheung.xime.stats.TypingStatsData
import com.kingzcheung.xime.stats.TypingStatsMode
import com.kingzcheung.xime.stats.TypingStatsText
import com.kingzcheung.xime.stats.speedRows
import com.kingzcheung.xime.stats.speedRowsCaption
import com.kingzcheung.xime.stats.speedRowsEmpty
import com.kingzcheung.xime.stats.speedRowsTitle
import java.io.File

/**
 * 打字统计的分享：一张图（发 B站、QQ群）或一段文字。内容只有内置名称和数字，
 * 用户在系统分享面板里看得到、自己决定发不发；App 不联网、不上传。
 */
internal object TypingStatsShare {
    private const val DIR = "stats_share"
    private const val FILE = "typing-speed.png"

    /** 不允许出现在行首的标点：遇到时断点前移，让上一行末尾的字跟到下一行。 */
    private const val NO_LINE_START = "，。、；：？！）》」』】…·%,.;:?!"

    data class CardColors(val background: Int, val onBackground: Int, val muted: Int, val accent: Int)

    fun deviceName(context: Context): String =
        if (context.resources.configuration.smallestScreenWidthDp >= 600) "平板" else "手机"

    fun shareText(context: Context, stats: TypingStatsData, version: String, mode: TypingStatsMode) {
        val text = TypingStatsText.shareText(stats, deviceName(context), version, mode)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, "分享打字速度").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** 在后台线程调用：画图、写到缓存目录，返回给分享面板用的 Uri。 */
    fun writeCard(context: Context, stats: TypingStatsData, version: String, colors: CardColors,
                  mode: TypingStatsMode): android.net.Uri {
        val bitmap = render(stats, deviceName(context), version, colors, mode)
        val dir = File(context.cacheDir, DIR).apply { mkdirs() }
        val file = File(dir, FILE)
        try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun shareCard(context: Context, uri: android.net.Uri, stats: TypingStatsData, version: String,
                  mode: TypingStatsMode) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            // 有的 App 只收图，有的图文都收：文字和图里写的一样。
            putExtra(Intent.EXTRA_TEXT, TypingStatsText.shareText(stats, deviceName(context), version, mode))
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "分享打字速度").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** 1080 宽的卡片：标题、区块标题、每种来源一行（名字、速度、小字、字数比例条）、口径说明、页脚。 */
    private fun render(stats: TypingStatsData, device: String, version: String, colors: CardColors,
                       mode: TypingStatsMode): Bitmap {
        val rows = speedRows(stats, mode)
        val width = 1080
        val pad = 64f
        val rowHeight = 168f
        val headerHeight = 200f
        val sectionHeight = 56f
        val emptyHeight = 84f
        val footerHeight = 110f
        val captionLineHeight = 46f
        val captionTopGap = 18f

        val title = paint(colors.onBackground, 60f, bold = true)
        val sub = paint(colors.muted, 34f)
        val label = paint(colors.onBackground, 42f, bold = true)
        val detail = paint(colors.muted, 32f)
        val speed = paint(colors.accent, 54f, bold = true)
        val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.accent }
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.muted; alpha = 40 }

        // 口径说明按行宽折行，行数决定它在图上占的高度。
        val captionLines = wrapLines(speedRowsCaption(mode), detail, width - pad * 2)
        val captionHeight = captionTopGap + captionLineHeight * captionLines.size
        val bodyHeight = if (rows.isEmpty()) emptyHeight else sectionHeight + rowHeight * rows.size + captionHeight
        val height = (pad * 2 + headerHeight + bodyHeight + footerHeight).toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // 玻璃、图片主题的 surface 可能是半透明的；分享出去的图必须是实底，按文字深浅补一个底色。
        val textIsLight = android.graphics.Color.luminance(colors.onBackground) > 0.5f
        canvas.drawColor(if (textIsLight) 0xFF1C1B1F.toInt() else 0xFFFFFFFF.toInt())
        canvas.drawColor(colors.background)

        var y = pad + 64f
        canvas.drawText("我的 CfIME 打字速度", pad, y, title)
        y += 64f
        canvas.drawText("$device · 各输入方式累计", pad, y, sub)
        y = pad + headerHeight

        val right = width - pad
        canvas.drawText(ellipsize(speedRowsTitle(mode), label, right - pad), pad, y + 34f, label)
        y += sectionHeight
        if (rows.isEmpty()) {
            canvas.drawText(ellipsize(speedRowsEmpty(mode), detail, right - pad), pad, y + 34f, detail)
        } else {
            for (r in rows) {
                val speedWidth = speed.measureText(r.speedText)
                canvas.drawText(r.speedText, right - speedWidth, y + 52f, speed)
                canvas.drawText(ellipsize(r.label, label, right - pad - speedWidth - 32f), pad, y + 50f, label)
                canvas.drawText(ellipsize(r.detail, detail, right - pad), pad, y + 100f, detail)
                val barTop = y + 124f
                canvas.drawRoundRect(RectF(pad, barTop, right, barTop + 12f), 6f, 6f, track)
                val w = ((right - pad) * r.ratio.coerceIn(SPEED_BAR_MIN_RATIO, 1.0)).toFloat()
                canvas.drawRoundRect(RectF(pad, barTop, pad + w, barTop + 12f), 6f, 6f, bar)
                y += rowHeight
            }
            captionLines.forEachIndexed { i, line ->
                canvas.drawText(line, pad, y + captionTopGap + 32f + i * captionLineHeight, detail)
            }
        }
        canvas.drawText("仅含统计数字，不含输入内容 · CfIME $version", pad, height - pad - 10f, sub)
        return bitmap
    }

    private fun paint(color: Int, size: Float, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 0 && paint.measureText(text, 0, end) + paint.measureText("…") > maxWidth) end--
        return text.substring(0, end) + "…"
    }

    /** 按宽度折行。中文没有空格可断，逐字累积；标点不当行首，断点前移一个字。 */
    private fun wrapLines(text: String, paint: Paint, maxWidth: Float): List<String> {
        val lines = ArrayList<String>()
        var start = 0
        var end = 0
        while (end < text.length) {
            end++
            if (paint.measureText(text, start, end) <= maxWidth) continue
            var cut = end - 1
            while (cut > start + 1 && NO_LINE_START.indexOf(text[cut]) >= 0) cut--
            // 单个字符就超宽时让它独占一行，不留下空行也不停在原地。
            if (cut <= start) cut = end
            lines += text.substring(start, cut)
            start = cut
        }
        if (start < text.length) lines += text.substring(start)
        return lines
    }
}
