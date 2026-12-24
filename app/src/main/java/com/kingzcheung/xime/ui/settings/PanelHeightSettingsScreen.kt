package com.kingzcheung.xime.ui.settings

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.keyboard.KeyboardPanel
import com.kingzcheung.xime.settings.KeyboardHeightProfiles
import com.kingzcheung.xime.settings.PanelHeightPreferences
import com.kingzcheung.xime.ui.i18n.Text
import kotlin.math.roundToInt

/**
 * 「面板高度」：手写、剪贴板、表情这些页面打开时比主体键盘高多少。每一页记的是相对键盘高度的百分比，
 * 存的、算的都在 [KeyboardPanel] 和 [PanelHeightPreferences] 里，这里只负责摆出来改。
 *
 * 键盘那边读的是 [PanelHeightPreferences.percent]，总控开着时它自己就会返回总控值，所以这页只按同一个规则显示，
 * 不额外告诉服务层「现在是总控」。改完靠 [PanelHeightPreferences.revision] 让键盘当场重算，不用等换页。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PanelHeightSettingsContent(onBack: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("面板高度") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
            )
        }
    ) { padding ->
        val context = LocalContext.current
        // 「约多少 dp」按当前方向的固定键盘高度折算，不用眼前真实弹出的键盘：那一个还带着底部留白、悬浮偏移，
        // 设置页里也没有键盘在显示。取的是「键盘尺寸与位置」里存的那个高度（没调过就是默认高度）。
        val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val baseHeightDp = remember(context, landscape) { KeyboardHeightProfiles.fixed(context, landscape) }
        var unified by remember { mutableStateOf(PanelHeightPreferences.unifiedAll(context)) }
        var unifiedPercent by remember { mutableIntStateOf(PanelHeightPreferences.unifiedPercent(context)) }
        // 单项值一次读出全部，之后由这一页自己维护；用 storedPercent 而不是 percent，总控开着时也读得到各自的值，
        // 关掉总控后不会把总控值当成自己调过的值。
        var perPanel by remember {
            mutableStateOf(KeyboardPanel.entries.associateWith { PanelHeightPreferences.storedPercent(context, it) })
        }

        // 一行看到的值：总控开着按总控值（各面板按自己的上限夹一次，表情只能到 150），关着按这一项自己的。
        fun shownPercent(panel: KeyboardPanel): Int =
            if (unified) panel.clampPercent(unifiedPercent) else perPanel.getValue(panel)

        fun savePercent(panel: KeyboardPanel, percent: Int) {
            PanelHeightPreferences.setPercent(context, panel, percent)
            perPanel = perPanel + (panel to panel.clampPercent(percent))
        }

        fun resetPanel(panel: KeyboardPanel) {
            PanelHeightPreferences.reset(context, panel)
            // 存的值删了，页面上这一行也要立刻回到默认，不然得退出再进才看得出。
            perPanel = perPanel + (panel to panel.defaultPercent)
        }

        val common = listOf(KeyboardPanel.handwriting, KeyboardPanel.clipboard, KeyboardPanel.emoji)
        val others = KeyboardPanel.entries.filterNot { it in common }

        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).settingsVerticalScroll()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "面板打开时比键盘高多少。没调过的面板和键盘一样高；键盘高度变了，这里会跟着变。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            SettingsSection(title = "统一高度", content = {
                Row(
                    modifier = Modifier.settingsSearchAnchor("所有面板统一高度").fillMaxWidth()
                        .toggleable(value = unified, role = Role.Switch, onValueChange = {
                            unified = it
                            PanelHeightPreferences.setUnifiedAll(context, it)
                        })
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("所有面板统一高度", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text("打开后下面每一项都跟随同一个值，想单独调某个面板再关掉它",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = unified, onCheckedChange = null, colors = settingsSwitchColors())
                }
                // 总控的滑条只在开着时出现：关着时下面每一项各用各的滑条。
                if (unified) {
                    SettingsRowDivider()
                    var unifiedSlider by remember(unifiedPercent) { mutableFloatStateOf(unifiedPercent.toFloat()) }
                    Column(Modifier.padding(16.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("高度", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.weight(1f))
                            Text(panelHeightText(unifiedSlider.roundToInt(), baseHeightDp),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.height(8.dp))
                        Slider(
                            value = unifiedSlider,
                            onValueChange = { unifiedSlider = it },
                            onValueChangeFinished = {
                                val next = unifiedSlider.roundToInt()
                                unifiedPercent = next
                                PanelHeightPreferences.setUnifiedPercent(context, next)
                            },
                            valueRange = PanelHeightPreferences.unifiedRange.first.toFloat()..
                                PanelHeightPreferences.unifiedRange.last.toFloat(),
                            steps = sliderSteps(PanelHeightPreferences.unifiedRange, PanelHeightPreferences.unifiedStep),
                            modifier = Modifier.testTag("panel-height-unified-slider"),
                        )
                    }
                }
            })

            SettingsSection(title = "常用", content = {
                common.forEachIndexed { index, panel ->
                    if (index > 0) SettingsRowDivider()
                    PanelHeightRow(
                        panel = panel,
                        percent = shownPercent(panel),
                        baseHeightDp = baseHeightDp,
                        // 总控开着时滑条只读、跟着总控走；「恢复默认」也收起来，这时点它看不出变化。
                        editable = !unified,
                        onPercentChange = { savePercent(panel, it) },
                        onReset = { resetPanel(panel) },
                    )
                }
            })

            var othersOpen by rememberSaveable { mutableStateOf(false) }
            SettingsSection(title = "其他面板", content = {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { othersOpen = !othersOpen }
                        .padding(16.dp)
                        .testTag("panel-height-others"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (othersOpen) "收起" else "${others.size} 个面板",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Icon(
                        if (othersOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (othersOpen) "收起其他面板" else "展开其他面板",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (othersOpen) {
                    others.forEach { panel ->
                        SettingsRowDivider()
                        PanelHeightRow(
                            panel = panel,
                            percent = shownPercent(panel),
                            baseHeightDp = baseHeightDp,
                            editable = !unified,
                            onPercentChange = { savePercent(panel, it) },
                            onReset = { resetPanel(panel) },
                        )
                    }
                }
            })

            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * 一项面板：名字和当前值一行，[KeyboardPanel.effect] 一句小字，下面一条滑条。
 * 值等于 100 时说「和键盘一样」，否则说比键盘高多少、折成 dp 大约多高；偏离默认值时行尾给「恢复默认」。
 */
@Composable
private fun PanelHeightRow(
    panel: KeyboardPanel,
    percent: Int,
    baseHeightDp: Int,
    /** 总控开着时为 false：滑条拨不动，只显示总控给的值。 */
    editable: Boolean,
    onPercentChange: (Int) -> Unit,
    onReset: () -> Unit,
) {
    var slider by remember(percent) { mutableFloatStateOf(percent.toFloat()) }
    val shown = slider.roundToInt()
    Column(Modifier.settingsSearchAnchor(panel.label).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(panel.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f))
            Text(panelHeightText(shown, baseHeightDp), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary)
            // 偏离默认值就给「恢复默认」。总控开着时点了页面不变（值还是总控那个），但这一项自己存的值回到了默认，
            // 关掉总控就能看到。
            if (shown != panel.defaultPercent) {
                TextButton(onClick = onReset, modifier = Modifier.testTag("panel-height-reset:${panel.name}")) {
                    Text("恢复默认")
                }
            }
        }
        Text(panel.effect, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = slider,
            onValueChange = { slider = it },
            onValueChangeFinished = {
                val next = slider.roundToInt()
                if (next != percent) onPercentChange(next)
            },
            valueRange = panel.percentRange.first.toFloat()..panel.percentRange.last.toFloat(),
            steps = sliderSteps(panel.percentRange, panel.stepPercent),
            enabled = editable,
            modifier = Modifier.testTag("panel-height-slider:${panel.name}"),
        )
    }
}

/** 滑条中间有几个刻度：去掉两头，按步长均分。[Slider] 的 steps 是不含两端的格数。 */
private fun sliderSteps(range: IntRange, step: Int): Int =
    if (step <= 0) 0 else ((range.last - range.first) / step - 1).coerceAtLeast(0)

/**
 * 面板高度的说法。100% 就是和主体键盘一样高（手写默认 115%，所以它显示「比键盘高 15%」而不是「和键盘一样」）。
 * 约多少 dp 是键盘高度乘百分比、四舍五入到整 dp：不给「面板比键盘高出多少」，因为想知道的往往是面板自己有多高。
 */
private fun panelHeightText(percent: Int, baseHeightDp: Int): String {
    if (percent == 100) return "和键盘一样"
    // 和 panelHeightDp 同一种四舍五入（加一半再整除），但这里没有「这一屏能放多高」的上限，不压顶。
    val heightDp = (baseHeightDp.toLong() * percent + 50L) / 100L
    return "比键盘高 ${percent - 100}%（约 ${heightDp}dp）"
}
