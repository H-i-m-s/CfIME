package com.kingzcheung.xime.ui.settings

import android.content.Context
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.twotone.AutoAwesome
import androidx.compose.material.icons.twotone.CloudDone
import androidx.compose.material.icons.twotone.ContentPaste
import androidx.compose.material.icons.twotone.Extension
import androidx.compose.material.icons.twotone.GraphicEq
import androidx.compose.material.icons.twotone.Image
import androidx.compose.material.icons.twotone.Keyboard
import androidx.compose.material.icons.twotone.Language
import androidx.compose.material.icons.twotone.Mic
import androidx.compose.material.icons.twotone.Palette
import androidx.compose.material.icons.twotone.Security
import androidx.compose.material.icons.twotone.SpaceBar
import androidx.compose.material.icons.twotone.Swipe
import androidx.compose.material.icons.twotone.TouchApp
import androidx.compose.material.icons.twotone.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.keyboard.KeyboardPanelLaunch
import com.kingzcheung.xime.keyboard.VoiceOrbSwitchIcon
import com.kingzcheung.xime.keyboard.VoicePadIcon
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.rime.SchemaChangeApplier
import com.kingzcheung.xime.settings.ChineseSchemas
import com.kingzcheung.xime.settings.DoublePinyinScheme
import com.kingzcheung.xime.settings.ImeSchemaRequests
import com.kingzcheung.xime.settings.InputModes
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.i18n.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 新装引导与功能亮点配置：
 * - [ALWAYS_SHOW_FOR_TESTING] 绑定 [com.kingzcheung.xime.BuildConfig.DEBUG]，仅 Debug 包开放预览入口，Release 彻底关闭。
 */
internal object OnboardingShowcaseConfig {
    val ALWAYS_SHOW_FOR_TESTING: Boolean get() = com.kingzcheung.xime.BuildConfig.DEBUG

    fun markFreshSetupCompleted(@Suppress("UNUSED_PARAMETER") context: Context) = Unit
}

internal enum class QuickLayoutPreset(val id: String, val label: String) {
    FULL_26("rime_ice", "26 键全拼"),
    NINE_KEY("t9_pinyin", "九键"),
    DOUBLE_PINYIN("double_pinyin", "双拼"),
    FOURTEEN_KEY("pinyin_14jian", "14 键"),
    RANDOM_17("random_17", "乱序十七"),
}

internal fun resolvePresetForSchema(schemaId: String, random17Id: String?): QuickLayoutPreset? = when {
    schemaId == "rime_ice" -> QuickLayoutPreset.FULL_26
    schemaId == "t9_pinyin" -> QuickLayoutPreset.NINE_KEY
    schemaId == "pinyin_14jian" -> QuickLayoutPreset.FOURTEEN_KEY
    random17Id != null && schemaId == random17Id -> QuickLayoutPreset.RANDOM_17
    DoublePinyinScheme.BUILTINS.any { it.id == schemaId } -> QuickLayoutPreset.DOUBLE_PINYIN
    else -> null
}

internal fun onboardingTrialHintForSchema(schemaId: String, random17Id: String?): String = when {
    schemaId == "t9_pinyin" ->
        "试试九键打一句长句，或体验左栏符号、拂动选字母与删除键左滑连删"
    schemaId == "pinyin_14jian" || (random17Id != null && schemaId == random17Id) ->
        "试试连续打词，体验左右滑选字母、删除键左滑连删与空格长按移光标"
    else ->
        "试试打一句长句并划选候选局部改词，或体验字母键上下滑角标、删除与回车多向手势"
}

internal suspend fun activateOnboardingSchema(
    context: Context,
    schemaId: String,
    displayName: String,
): String = withContext(Dispatchers.IO) {
    val enabled = SchemaManager.getEnabledSchemas(context)
    val newlyEnabled = schemaId !in enabled
    if (newlyEnabled) {
        SchemaManager.setEnabledSchemas(context, enabled + schemaId)
    }
    SettingsPreferences.setCurrentSchema(context, schemaId)
    val info = SchemaManager.discoverSchemas(context).firstOrNull { it.schemaId == schemaId }
    if (info != null) {
        InputModes.selectProfile(context, info.toSchemaInfo())
    } else {
        InputModes.selectProfile(context, schemaId)
    }
    ImeSchemaRequests.pick(schemaId)
    if (RimeEngine.isInitialized()) {
        val available = RimeEngine.getInstance().getAvailableSchemas()
        if (!newlyEnabled && schemaId in available) {
            val ok = RimeEngine.getInstance().switchSchema(schemaId)
            if (ok) return@withContext "已切换到「$displayName」"
        }
    }
    SchemaChangeApplier.request(context)
    if (newlyEnabled) "已启用并切换到「$displayName」，正在应用词库…"
    else "已切换到「$displayName」"
}

internal fun highlightTrialHintForPage(pageIndex: Int, schemaId: String, random17Id: String?): String = when (pageIndex) {
    0 -> "试试打一句长句，按住首个候选向右划选要改的字，体验就地局部替换"
    1 -> "试试快速连续打词并故意按偏一两个键，体验整句自动纠错与自学习"
    2 -> "试试长按空格或点击语音图标体验流式语音，也可在更多菜单打开悬浮语音"
    3 -> "试试双拼连续整句输入与中英混输，感受全向邻键纠错"
    4 -> "试试在键盘上不抬手指连划拼词，或直接输入英文单词体验自动纠错"
    5 -> "试试点击工具栏剪贴板图标，体验验证码 / 链接自动归类与长文拆字"
    7 -> "试试长按空格或键盘底部留白区左右滑移光标，以及删除键左滑连删"
    9 -> "接上蓝牙或外接键盘打字，体验跟随光标候选窗、悬浮胶囊工具条与右 Alt 按住说话"
    else -> onboardingTrialHintForSchema(schemaId, random17Id)
}

/**
 * 功能亮点的无痕试打浮层：带 1 行贴合当前亮点页的操作提示，不记录个人词库与自学习数据。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OnboardingTrialOverlay(
    hint: String,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val imm = remember(context) { context.getSystemService(InputMethodManager::class.java) }
    var field by remember { mutableStateOf<EditText?>(null) }
    val close: () -> Unit = {
        field?.let {
            it.setText("")
            imm?.hideSoftInputFromWindow(it.windowToken, 0)
            it.clearFocus()
        }
        onClose()
    }
    val currentOnClose by rememberUpdatedState(onClose)
    DisposableEffect(Unit) {
        val dismiss = {
            field?.setText("")
            field?.clearFocus()
            currentOnClose()
        }
        KeyboardPanelLaunch.closeTypingTrial = dismiss
        onDispose { if (KeyboardPanelLaunch.closeTypingTrial === dismiss) KeyboardPanelLaunch.closeTypingTrial = null }
    }
    BackHandler(onBack = close)

    val imeVisible = WindowInsets.isImeVisible
    val density = LocalDensity.current
    val imeSource = WindowInsets.imeAnimationSource.getBottom(density)
    val imeTarget = WindowInsets.imeAnimationTarget.getBottom(density)
    var imeShown by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible, imeSource, imeTarget) {
        if (imeVisible && imeTarget > 0) imeShown = true
        if (imeShown && ((!imeVisible) || (imeSource > 0 && imeTarget == 0))) {
            field?.setText("")
            field?.clearFocus()
            onClose()
        }
    }

    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val hintColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f).toArgb()
    Box(
        Modifier
            .fillMaxSize()
            .testTag("onboarding-typing-trial")
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            event.changes.forEach { it.consume() }
                        }
                    }
                },
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.systemBars))
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.TwoTone.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = close,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Text("完成", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            AndroidView(
                factory = { ctx ->
                    object : EditText(ctx) {
                        override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean {
                            if (keyCode != KeyEvent.KEYCODE_BACK) return super.onKeyPreIme(keyCode, event)
                            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) close()
                            return true
                        }
                    }.apply {
                        tag = "onboarding-trial-field"
                        background = null
                        setPadding(8, 8, 8, 8)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                        setHint("在这里随意打字体验（无痕，不写入学习记录）")
                        setHintTextColor(hintColor)
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or
                            EditorInfo.IME_FLAG_NO_FULLSCREEN or
                            EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                        privateImeOptions = "com.kingzcheung.xime.onboarding_trial=1"
                        gravity = Gravity.CENTER
                        isVerticalScrollBarEnabled = false
                        post {
                            requestFocus()
                            imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
                        }
                    }.also { field = it }
                },
                update = {
                    it.setTextColor(textColor)
                    it.setHintTextColor(hintColor)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        }
    }
}

private data class HighlightBullet(
    val icon: ImageVector,
    val title: String,
    val detail: String,
)

private data class HighlightPillar(
    val category: String,
    val headline: String,
    val bullets: List<HighlightBullet>,
    val actionLabel: String,
    val targetRoute: String,
)

private val FeatureHighlightPillars = listOf(
    HighlightPillar(
        category = "局部改词",
        headline = "长句错一字，一划就地改",
        bullets = listOf(
            HighlightBullet(
                Icons.TwoTone.TouchApp,
                "按住候选拖选改局部",
                "打完一整句发现中间错字，不用全删重打，按住首候选拖选目标词就地替换。",
            ),
            HighlightBullet(
                Icons.TwoTone.AutoAwesome,
                "候选差异字一眼锁定",
                "长句多条相近候选自动高亮不同字，省去逐字核对，更快选中想要的句子。",
            ),
            HighlightBullet(
                Icons.TwoTone.Swipe,
                "划笔画速筛生僻字",
                "遇到不会拼的生僻字，直接在候选区或键盘上划几笔即可精准过滤。",
            ),
        ),
        actionLabel = "查看按键与候选技巧",
        targetRoute = SettingsRoutes.KeyTips,
    ),
    HighlightPillar(
        category = "纠错与自学习",
        headline = "手滑按偏，照样出对的字",
        bullets = listOf(
            HighlightBullet(
                Icons.TwoTone.AutoAwesome,
                "强力离线智能纠错",
                "邻键按偏、漏键、多键与顺位颠倒都能纠偏，整句候选实时重排跟得上。",
            ),
            HighlightBullet(
                Icons.TwoTone.Tune,
                "本地自学习越打越懂你",
                "持续记住你的按键落点与常用词习惯，误打删掉的词不会胡乱记住。",
            ),
            HighlightBullet(
                Icons.TwoTone.Security,
                "打字与学习默认本机完成",
                "核心解码、纠错与习惯学习纯本地运行不上传；在线语音、翻译与云同步需手动开启。",
            ),
        ),
        actionLabel = "去调整纠错与自学习",
        targetRoute = SettingsRoutes.SmartPrediction,
    ),
    HighlightPillar(
        category = "语音与悬浮语音",
        headline = "语音媲美豆包，打游戏不挡屏",
        bullets = listOf(
            HighlightBullet(
                Icons.TwoTone.GraphicEq,
                "识别水准媲美豆包键盘",
                "支持离线与在线流式语音听写，高准度低延迟，自动加智能标点。",
            ),
            HighlightBullet(
                Icons.TwoTone.Tune,
                "语音自定义纠错越说越准",
                "支持自定义同音词、人名与专有名词替换规则，常认错的词一键纠偏。",
            ),
            HighlightBullet(
                VoicePadIcon,
                "双形态游戏悬浮语音键盘",
                "悬浮语音条与单钮语音球一键切换，支持松手即发、上下滑发送/取消与防误触锁定。",
            ),
        ),
        actionLabel = "去设置语音与悬浮语音",
        targetRoute = SettingsRoutes.SpeechToText,
    ),
    HighlightPillar(
        category = "双拼专属优化",
        headline = "双拼专项优化，体验媲美 Gboard",
        bullets = listOf(
            HighlightBullet(
                Icons.TwoTone.AutoAwesome,
                "左右与上下全向物理邻键纠错",
                "按真实按键落点精准识别左右、上下及斜向邻键误触，双拼整串纠错能力与手感媲美 Gboard。",
            ),
            HighlightBullet(
                Icons.TwoTone.Keyboard,
                "主流方案与自定义导入全支持",
                "内置小鹤、自然码、微软等主流方案，支持导入各类自定义双拼、万象/雾凇方案与辅助码。",
            ),
            HighlightBullet(
                Icons.TwoTone.Language,
                "全布局深度调优与中英混输",
                "26 键、九键、14 键、乱序十七均专项适配，双拼打字时中英文自然混输免切盘。",
            ),
        ),
        actionLabel = "去配置语言与双拼方案",
        targetRoute = "languages",
    ),
    HighlightPillar(
        category = "滑行与英文输入",
        headline = "滑行准确度媲美 Gboard，英文同样能打",
        bullets = listOf(
            HighlightBullet(
                Icons.TwoTone.Swipe,
                "高准确度滑行与轨迹纠错",
                "深度打磨中英文滑行纠错与路径识别准确度，跟手体验媲美 Gboard，一笔划出整词更省力。",
            ),
            HighlightBullet(
                Icons.TwoTone.AutoAwesome,
                "高水准英文自动纠错",
                "独立英文拼写自动纠错与智能词组联想，日常输入英文单词与长句同样顺手。",
            ),
            HighlightBullet(
                Icons.TwoTone.Language,
                "中英自然混输免切盘",
                "中文长句里直接夹打英文单词与缩写，不用来回切换中英文键盘。",
            ),
        ),
        actionLabel = "去设置滑行与英文输入",
        targetRoute = SettingsRoutes.EnglishInput,
    ),
    HighlightPillar(
        category = "剪贴板与常用语",
        headline = "自动分类好找，长文一秒拆字",
        bullets = listOf(
            HighlightBullet(
                Icons.TwoTone.ContentPaste,
                "自动分类与全文快搜",
                "验证码、链接、电话与邮箱自动归类筛选，支持关键词全文检索与隐私敏感保护。",
            ),
            HighlightBullet(
                Icons.TwoTone.TouchApp,
                "长文本一键智能拆字",
                "整段消息自动拆成词块，勾选需要的片段精准粘贴，告别反复复制删改。",
            ),
            HighlightBullet(
                Icons.TwoTone.CloudDone,
                "常用语、跨端同步与定时备份",
                "高频常用语分类置顶，支持扫码连电脑、WebDAV 跨端同步与配置定时备份还原。",
            ),
        ),
        actionLabel = "去配置剪贴板与常用语",
        targetRoute = SettingsRoutes.ClipboardPanel,
    ),
    HighlightPillar(
        category = "超高自由度皮肤",
        headline = "超高自由度换肤，细到每颗按键",
        bullets = listOf(
            HighlightBullet(
                Icons.TwoTone.Image,
                "单键贴图与动图自由定制",
                "任意单键均可替换透明 PNG 贴图或 GIF / WebP 动图，缩放裁剪随手定位。",
            ),
            HighlightBullet(
                Icons.TwoTone.Palette,
                "材质、圆角与专属按键音",
                "背景图、毛玻璃与液态玻璃自由组合，每颗按键支持独立圆角、配色与专属音效。",
            ),
            HighlightBullet(
                Icons.TwoTone.Extension,
                "多槽位秒切与皮肤包分享",
                "本地保存多套皮肤随时一键切换，整套配色、贴图与字体打包一键分享或导入。",
            ),
        ),
        actionLabel = "去逛主键盘皮肤工坊",
        targetRoute = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "skin"),
    ),
    HighlightPillar(
        category = "手势与底部留白",
        headline = "移光标、全选复制，手指不离键盘",
        bullets = listOf(
            HighlightBullet(
                Icons.TwoTone.SpaceBar,
                "系统级底部留白与底栏手势",
                "全面屏舒适抬高，左键切输入法、右键开剪贴板/常用语，整条底栏与空格均支持滑移光标。",
            ),
            HighlightBullet(
                Icons.TwoTone.Keyboard,
                "手机键盘上的 Ctrl 键",
                "按住 !@# 或 123 键再点字母，全选、复制、粘贴、撤销与发送一键完成。",
            ),
            HighlightBullet(
                Icons.TwoTone.Swipe,
                "全键盘多向滑动自定义",
                "删除键左滑连删、上下滑清空撤回；字母与回车键均支持多向滑动动作自定义。",
            ),
        ),
        actionLabel = "去配置底部留白与手势",
        targetRoute = SettingsRoutes.zone(SettingsZone.BOTTOM_LIFT.key),
    ),
    HighlightPillar(
        category = "词库、方案与插件",
        headline = "海量词库随心扩，键盘还能装插件",
        bullets = listOf(
            HighlightBullet(
                Icons.TwoTone.CloudDone,
                "丰富词库与多格式自由导入",
                "支持细胞词库在线更新，兼容搜狗 .scel、百度、QQ、Gboard、微软拼音词库及自定义短语。",
            ),
            HighlightBullet(
                Icons.TwoTone.Tune,
                "外部 Rime 方案图形化配置",
                "直接导入万象、雾凇等社区方案，自动识别直接/间接辅助码与自带开关，不用手改 YAML。",
            ),
            HighlightBullet(
                Icons.TwoTone.Extension,
                "实用拓展插件生态",
                "内置并支持扩展实时翻译、AI 改写、AI 回复与通讯录词库，在键盘内一步搞定。",
            ),
        ),
        actionLabel = "去管理词库与拓展",
        targetRoute = SettingsRoutes.Dictionary,
    ),
    HighlightPillar(
        category = "物理键盘体验",
        headline = "接上外接键盘，体验对齐桌面端",
        bullets = listOf(
            HighlightBullet(
                Icons.TwoTone.Keyboard,
                "独立悬浮胶囊工具条",
                "支持 100%–150% 缩放、闲置半透明、贴边竖排停靠与常驻按钮定制，点语音和剪贴板不拉起软键盘。",
            ),
            HighlightBullet(
                Icons.TwoTone.AutoAwesome,
                "光标跟随候选与同源强纠错",
                "候选窗默认跟随光标并支持临时拖动避让，全面共享主键盘离线纠错，按翻页键直接展开候选。",
            ),
            HighlightBullet(
                Icons.TwoTone.Mic,
                "桌面级快捷键与右 Alt 说话",
                "支持 Shift 切中英、Ctrl+回车发送、标点首选上屏与右 Alt 按住说话松手自动上屏。",
            ),
        ),
        actionLabel = "去配置物理键盘",
        targetRoute = SettingsRoutes.HardwareKeyboard,
    ),
)

internal val FeatureHighlightCount: Int
    get() = FeatureHighlightPillars.size

/**
 * 功能亮点速览页：横向可滑的 Material 3 轻交互视觉卡片，支持新手速览、向导内直达单张预览与老用户随时回看。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeatureHighlightsScreen(
    onBack: () -> Unit,
    onNavigateToRoute: ((String) -> Unit)? = null,
    initialPage: Int = 0,
    finishLabel: String = "开始使用",
    readinessBanner: String? = null,
    onReadinessClick: (() -> Unit)? = null,
    showTrialButton: Boolean = true,
) {
    val context = LocalContext.current
    val random17Id = remember { DoublePinyinScheme.ALL_BUILTINS.firstOrNull { it.ownLayout != null }?.id }
    val safeInitialPage = initialPage.coerceIn(0, FeatureHighlightPillars.lastIndex)
    val pagerState = rememberPagerState(
        initialPage = safeInitialPage,
        pageCount = { FeatureHighlightPillars.size },
    )
    val scope = rememberCoroutineScope()
    val isLastPage = pagerState.currentPage == FeatureHighlightPillars.lastIndex
    var trialHint by remember { mutableStateOf<String?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                TopAppBar(
                    title = { Text("功能亮点", modifier = Modifier.settingsSearchAnchor("功能亮点")) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    },
                    actions = {
                        TextButton(onClick = onBack) {
                            Text(
                                when {
                                    onNavigateToRoute == null -> "返回"
                                    isLastPage -> "完成"
                                    else -> "跳过"
                                }
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                )
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding(),
                    ) {
                        if (!readinessBanner.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(top = 4.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { (onReadinessClick ?: onBack).invoke() },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = readinessBanner,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            repeat(FeatureHighlightPillars.size) { index ->
                                val active = pagerState.currentPage == index
                                Box(
                                    modifier = Modifier
                                        .height(6.dp)
                                        .width(if (active) 18.dp else 6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (active) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant,
                                        )
                                        .clickable {
                                            scope.launch { pagerState.animateScrollToPage(index) }
                                        },
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            if (pagerState.currentPage > 0) {
                                TextButton(
                                    onClick = {
                                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                    },
                                    modifier = Modifier.align(Alignment.CenterStart),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                ) {
                                    Text("上一张")
                                }
                            }
                            if (showTrialButton) {
                                FilledTonalButton(
                                    onClick = {
                                        val schema = SettingsPreferences.getCurrentSchema(context)
                                        trialHint = highlightTrialHintForPage(pagerState.currentPage, schema, random17Id)
                                    },
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .testTag("feature-highlights-trial-button"),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.TwoTone.Keyboard,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("试打体验", maxLines = 1)
                                }
                            }
                            Button(
                                onClick = {
                                    if (isLastPage) {
                                        onBack()
                                    } else {
                                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                    }
                                },
                                modifier = Modifier.align(Alignment.CenterEnd),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Text(if (isLastPage) finishLabel else "下一张")
                                if (!isLastPage) {
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
        ) { padding ->
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .testTag("feature-highlights-pager"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                pageSpacing = 12.dp,
            ) { page ->
                val pillar = FeatureHighlightPillars[page]
                FeatureHighlightCard(
                    pageIndex = page,
                    isActivePage = pagerState.currentPage == page,
                    pillar = pillar,
                    onAction = onNavigateToRoute?.let { navigate -> { navigate(pillar.targetRoute) } },
                )
            }
        }
        trialHint?.let { hint ->
            OnboardingTrialOverlay(
                hint = hint,
                onClose = { trialHint = null },
            )
        }
    }
}

@Composable
private fun FeatureHighlightCard(
    pageIndex: Int,
    isActivePage: Boolean,
    pillar: HighlightPillar,
    onAction: (() -> Unit)?,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HighlightVisualBanner(
                pageIndex = pageIndex,
                isActivePage = isActivePage,
            )

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
            ) {
                Text(
                    text = pillar.category,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }

            Text(
                text = pillar.headline,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                pillar.bullets.forEach { bullet ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                        ) {
                            Icon(
                                imageVector = bullet.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .padding(9.dp)
                                    .size(20.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = bullet.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = bullet.detail,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 21.sp,
                            )
                        }
                    }
                }
            }

            if (onAction != null) {
                Spacer(Modifier.weight(1f, fill = false))

                FilledTonalButton(
                    onClick = onAction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp),
                ) {
                    Text(pillar.actionLabel, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

/** 每张亮点卡顶部的轻交互矢量示意图（纯 Compose 组件，零位图体积负担，支持点按体验且不抢翻页手势）。 */
@Composable
private fun HighlightVisualBanner(
    pageIndex: Int,
    isActivePage: Boolean,
) {
    val bg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    val accent = MaterialTheme.colorScheme.primary

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 152.dp),
        shape = RoundedCornerShape(18.dp),
        color = bg,
        border = BorderStroke(0.5.dp, accent.copy(alpha = 0.18f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 152.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (pageIndex) {
                0 -> PartialReplaceDemoVisual()
                1 -> ErrorCorrectionDemoVisual()
                2 -> VoicePadDemoVisual(isActivePage = isActivePage)
                3 -> DoublePinyinDemoVisual()
                4 -> GlideAndEnglishDemoVisual()
                5 -> ClipboardSplitDemoVisual()
                6 -> CustomSkinDemoVisual()
                7 -> GesturesAndLiftDemoVisual()
                8 -> DictAndPluginsDemoVisual()
                else -> PhysicalKeyboardDemoVisual()
            }
        }
    }
}

@Composable
private fun DemoTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = if (selected) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** 01 局部改词：点下方局部候选就地替换句中错词，其余字纹丝不动。 */
@Composable
private fun PartialReplaceDemoVisual() {
    val cardBg = MaterialTheme.colorScheme.surface
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val options = listOf("公园", "公元", "贡院")
    var chosen by remember { mutableStateOf("公元") }
    val fixed = chosen == "公园"

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = cardBg,
            shadowElevation = 1.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text("周六去", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = if (fixed) accent else MaterialTheme.colorScheme.errorContainer,
                ) {
                    Text(
                        text = chosen,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (fixed) onAccent else MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                Text("野餐", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { word ->
                val isSelected = word == chosen
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { chosen = word },
                    shape = RoundedCornerShape(9.dp),
                    color = if (isSelected) accent else cardBg,
                    border = if (isSelected) null else BorderStroke(0.8.dp, accent.copy(alpha = 0.45f)),
                ) {
                    Text(
                        text = word,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) onAccent else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }
        }
        Text(
            text = if (fixed) "已就地替换为「公园」，其余字不动 ✓" else "点一下「公园」体验局部就地替换",
            style = MaterialTheme.typography.labelSmall,
            color = if (fixed) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 02 纠错与自学习：点按切换邻键按偏 / 顺位颠倒 / 漏键三种真实纠错案例。 */
@Composable
private fun ErrorCorrectionDemoVisual() {
    val cardBg = MaterialTheme.colorScheme.surface
    val accent = MaterialTheme.colorScheme.primary
    val cases = remember {
        listOf(
            Triple("邻键按偏", "nihap", "你好"),
            Triple("顺位颠倒", "wmoen", "我们"),
            Triple("漏按一字", "xieie", "谢谢"),
        )
    }
    var idx by remember { mutableIntStateOf(0) }
    val (label, raw, fixed) = cases[idx]

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .clickable { idx = (idx + 1) % cases.size },
            shape = RoundedCornerShape(14.dp),
            color = cardBg,
            shadowElevation = 1.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                ) {
                    Text(
                        text = raw,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = fixed,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                )
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.14f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier
                            .padding(4.dp)
                            .size(13.dp),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            cases.forEachIndexed { i, item ->
                DemoTabChip(label = item.first, selected = idx == i) { idx = i }
            }
        }
        Text(
            text = "点标签切换纠错示例（当前：$label）",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 03 语音与悬浮语音：声波动态出字 + 右侧一键在「悬浮语音条」和「单钮语音球」之间切换。 */
@Composable
private fun VoicePadDemoVisual(isActivePage: Boolean) {
    val cardBg = MaterialTheme.colorScheme.surface
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val subtle = MaterialTheme.colorScheme.surfaceContainerHigh
    var orbMode by remember { mutableStateOf(false) }

    val pulse = if (isActivePage) {
        val transition = rememberInfiniteTransition(label = "voice-demo-wave")
        transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 700),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "wave",
        ).value
    } else {
        0.7f
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 上排：实时流式出字 + 弹出标点
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = cardBg,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(0.55f, 1f, 0.7f, 0.9f).forEachIndexed { idx, base ->
                        val frac = if (idx % 2 == 0) base * pulse else base * (1.35f - pulse).coerceIn(0.35f, 1f)
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height((14f * frac).dp)
                                .clip(CircleShape)
                                .background(accent),
                        )
                    }
                }
                Text("晚上八点", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                Surface(shape = RoundedCornerShape(4.dp), color = accent.copy(alpha = 0.16f)) {
                    Text("，", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.padding(horizontal = 2.dp))
                }
                Text("上线开黑", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                Surface(shape = RoundedCornerShape(4.dp), color = accent.copy(alpha = 0.16f)) {
                    Text("！", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.padding(horizontal = 2.dp))
                }
            }
        }

        // 下排：点击即可在悬浮语音条 ↔ 单钮语音球之间切换
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!orbMode) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { orbMode = true },
                    shape = RoundedCornerShape(14.dp),
                    color = cardBg,
                    shadowElevation = 2.dp,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                modifier = Modifier.height(32.dp),
                                shape = RoundedCornerShape(9.dp),
                                color = accent,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.TwoTone.Mic, contentDescription = null, tint = onAccent, modifier = Modifier.size(15.dp))
                                    Text("按住说话", color = onAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                            Surface(
                                modifier = Modifier
                                    .height(32.dp)
                                    .width(36.dp),
                                shape = RoundedCornerShape(9.dp),
                                color = subtle,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Backspace,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                            Surface(
                                modifier = Modifier
                                    .height(32.dp)
                                    .widthIn(min = 42.dp),
                                shape = RoundedCornerShape(9.dp),
                                color = subtle,
                            ) {
                                Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                                    Text("发送", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                        Box(
                            Modifier
                                .width(36.dp)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outlineVariant),
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { orbMode = false }
                        .padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(68.dp),
                        shape = CircleShape,
                        color = cardBg,
                        shadowElevation = 2.dp,
                        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.55f)),
                    ) {
                        Box(Modifier.fillMaxSize().padding(4.dp)) {
                            Text("清", fontSize = 9.sp, lineHeight = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.TopCenter))
                            Text("删", fontSize = 9.sp, lineHeight = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterStart))
                            Text("展", fontSize = 9.sp, lineHeight = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterEnd))
                            Text("锁", fontSize = 9.sp, lineHeight = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.BottomCenter))
                            Icon(
                                imageVector = VoiceOrbSwitchIcon,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(22.dp).align(Alignment.Center),
                            )
                        }
                    }
                    Box(
                        Modifier
                            .width(22.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )
                }
            }

            DemoTabChip(
                label = if (orbMode) "切回语音条" else "缩成语音球",
                selected = false,
                onClick = { orbMode = !orbMode },
            )
        }
    }
}

/** 04 双拼专属优化：展示左右与上下全向物理邻键纠错、主流/自定义方案与辅助码、以及双拼中英混输。 */
@Composable
private fun DoublePinyinDemoVisual() {
    val cardBg = MaterialTheme.colorScheme.surface
    val accent = MaterialTheme.colorScheme.primary
    val subtle = MaterialTheme.colorScheme.surfaceContainerHigh
    var mode by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            DemoTabChip("全向邻键纠错", mode == 0) { mode = 0 }
            DemoTabChip("方案/辅助码", mode == 1) { mode = 1 }
            DemoTabChip("双拼混输", mode == 2) { mode = 2 }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(0.95f),
            shape = RoundedCornerShape(14.dp),
            color = cardBg,
            shadowElevation = 1.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            when (mode) {
                0 -> {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf("U" to "sh", "T" to "↑偏", "P" to "p", "N" to "←偏").forEachIndexed { i, (k, sub) ->
                                val typo = i == 1 || i == 3
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = if (typo) MaterialTheme.colorScheme.errorContainer else subtle,
                                    border = if (typo) BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)) else null,
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(k, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
                                        Text(
                                            sub,
                                            fontSize = 8.sp,
                                            lineHeight = 10.sp,
                                            color = if (typo) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                            Text("双拼", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = accent)
                        }
                        Text(
                            text = "按真实落点识别左右与上下邻键误触，整串直出对词",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                1 -> {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("小鹤", "自然码", "万象/雾凇", "直接辅助码").forEachIndexed { i, tag ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (i == 3) accent.copy(alpha = 0.16f) else subtle,
                                ) {
                                    Text(
                                        tag,
                                        fontSize = 11.sp,
                                        fontWeight = if (i == 3) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (i == 3) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = "内置主流方案 + 导入自定义双拼与社区码表，26/九/14 键通吃",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(shape = RoundedCornerShape(7.dp), color = subtle) {
                                Text("uj pi + OK", fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                            Text("双拼 OK 没问题", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = accent)
                        }
                        Text(
                            text = "双拼状态下直接输入英文单词，不用来回切盘",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** 05 滑行与英文输入：双标签切换演示高准确度滑行纠错轨迹与英文自动纠错混输。 */
@Composable
private fun GlideAndEnglishDemoVisual() {
    val cardBg = MaterialTheme.colorScheme.surface
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val subtle = MaterialTheme.colorScheme.surfaceContainerHigh
    var mode by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DemoTabChip("滑行轨迹与纠错", mode == 0) { mode = 0 }
            DemoTabChip("英文自动纠错", mode == 1) { mode = 1 }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(0.95f),
            shape = RoundedCornerShape(14.dp),
            color = cardBg,
            shadowElevation = 1.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            if (mode == 0) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf("Q", "W", "E", "R", "T", "Y").forEachIndexed { idx, ch ->
                                val hit = idx == 4
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (hit) accent else subtle,
                                ) {
                                    Text(
                                        ch,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (hit) onAccent else MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth(0.86f)
                                .align(Alignment.BottomCenter),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf("A", "S", "D", "C", "V").forEachIndexed { idx, ch ->
                                val hit = idx == 0 || idx == 3
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (hit) accent else subtle,
                                ) {
                                    Text(
                                        ch,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (hit) onAccent else MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val p = Path().apply {
                                moveTo(size.width * 0.62f, size.height * 0.78f)
                                quadraticTo(size.width * 0.36f, size.height * 0.92f, size.width * 0.16f, size.height * 0.76f)
                                quadraticTo(size.width * 0.44f, size.height * 0.42f, size.width * 0.75f, size.height * 0.22f)
                            }
                            drawPath(
                                path = p,
                                color = accent.copy(alpha = 0.85f),
                                style = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                            drawCircle(accent, radius = 9f, center = Offset(size.width * 0.75f, size.height * 0.22f))
                        }
                    }
                    Text(
                        text = "轨迹稍偏也能精准纠偏，中英文一笔滑出整词",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Medium,
                    )
                }
            } else {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        ) {
                            Text(
                                "meetnig",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                        Text("明天 meeting 见", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = accent)
                    }
                    Text(
                        text = "英文拼错自动纠正，中英混输不用来回切键盘",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 05 剪贴板与常用语：顶部自动分类标签 + 下方可点击勾选的智能拆字词块。 */
@Composable
private fun ClipboardSplitDemoVisual() {
    val cardBg = MaterialTheme.colorScheme.surface
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val subtle = MaterialTheme.colorScheme.surfaceContainerHigh
    val tokens = remember { listOf("驿站", "取件码", "6-218", "凭码取") }
    var selected by remember { mutableStateOf(setOf(2)) }
    val previewText = tokens.filterIndexed { i, _ -> i in selected }.joinToString("")

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("验证码" to true, "链接" to false, "电话" to false, "常用语" to false).forEach { (cat, active) ->
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = if (active) accent.copy(alpha = 0.16f) else subtle,
                ) {
                    Text(
                        text = cat,
                        fontSize = 10.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tokens.forEachIndexed { idx, word ->
                val picked = idx in selected
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable {
                            selected = if (picked) {
                                if (selected.size > 1) selected - idx else selected
                            } else {
                                selected + idx
                            }
                        },
                    shape = RoundedCornerShape(9.dp),
                    color = if (picked) accent else cardBg,
                    border = if (picked) null else BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        if (picked) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = onAccent, modifier = Modifier.size(12.dp))
                        }
                        Text(
                            text = word,
                            fontSize = 12.sp,
                            fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (picked) onAccent else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
        Text(
            text = "点词块勾选拆字，仅粘贴：$previewText",
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 06 超高自由度自定义皮肤：迷你键盘支持现场一键切换「单键贴图动图 / 玻璃圆角 / 原版」。 */
@Composable
private fun CustomSkinDemoVisual() {
    val cardBg = MaterialTheme.colorScheme.surface
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val subtle = MaterialTheme.colorScheme.surfaceContainerHigh
    var styleIdx by remember { mutableIntStateOf(0) } // 0=单键贴图动图, 1=液态玻璃圆角, 2=原版

    val keyCorner = when (styleIdx) {
        0 -> 8.dp
        1 -> 16.dp
        else -> 6.dp
    }
    val normalKeyBg = when (styleIdx) {
        0 -> subtle
        1 -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
        else -> subtle
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(14.dp))
                .clickable { styleIdx = (styleIdx + 1) % 3 },
            shape = RoundedCornerShape(14.dp),
            color = if (styleIdx == 1) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else cardBg,
            shadowElevation = 1.dp,
            border = BorderStroke(
                width = if (styleIdx == 1) 1.dp else 0.5.dp,
                color = if (styleIdx == 1) accent.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
            ),
        ) {
            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    listOf("Q", "W", "E", "R", "T").forEachIndexed { i, ch ->
                        val imageKey = styleIdx == 0 && i == 1
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp),
                            shape = RoundedCornerShape(if (imageKey) 4.dp else keyCorner),
                            color = if (imageKey) MaterialTheme.colorScheme.primaryContainer else normalKeyBg,
                            border = if (imageKey) BorderStroke(1.2.dp, accent) else null,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (imageKey) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Icon(Icons.TwoTone.Image, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
                                        Text("贴图", fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = accent)
                                    }
                                } else {
                                    Text(ch, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp),
                        shape = RoundedCornerShape(keyCorner),
                        color = normalKeyBg,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("123", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(2.6f)
                            .height(30.dp),
                        shape = if (styleIdx == 1) CircleShape else RoundedCornerShape(keyCorner),
                        color = if (styleIdx == 0) accent else normalKeyBg,
                        border = if (styleIdx == 1) BorderStroke(1.dp, accent.copy(alpha = 0.55f)) else null,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (styleIdx == 0) {
                                Icon(Icons.TwoTone.AutoAwesome, contentDescription = null, tint = onAccent, modifier = Modifier.size(13.dp))
                                Text("空格 GIF 动图", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = onAccent)
                            } else if (styleIdx == 1) {
                                Text("液态玻璃大圆角", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = accent)
                            } else {
                                Text("空格", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp),
                        shape = RoundedCornerShape(keyCorner),
                        color = if (styleIdx == 2) normalKeyBg else accent.copy(alpha = 0.2f),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("↵", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (styleIdx == 2) MaterialTheme.colorScheme.onSurface else accent)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DemoTabChip("单键贴图/动图", styleIdx == 0) { styleIdx = 0 }
            DemoTabChip("玻璃圆角", styleIdx == 1) { styleIdx = 1 }
            DemoTabChip("默认样貌", styleIdx == 2) { styleIdx = 2 }
        }
    }
}

/** 07 手势与系统级底部留白：默认展示底部留白（左切输入法、中间滑动移光标、右开剪贴板/常用语），可切换删除三向与手机 Ctrl。 */
@Composable
private fun GesturesAndLiftDemoVisual() {
    val cardBg = MaterialTheme.colorScheme.surface
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val subtle = MaterialTheme.colorScheme.surfaceContainerHigh
    var tab by remember { mutableIntStateOf(0) }
    var cursorPos by remember { mutableIntStateOf(2) }
    val sampleChars = "今天天气真好"

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DemoTabChip("系统级留白", tab == 0) { tab = 0 }
            DemoTabChip("多向手势", tab == 1) { tab = 1 }
            DemoTabChip("手机 Ctrl", tab == 2) { tab = 2 }
        }

        when (tab) {
            0 -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(0.95f),
                    shape = RoundedCornerShape(14.dp),
                    color = cardBg,
                    shadowElevation = 1.dp,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(9.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // 实时光标位置演示
                        val before = sampleChars.substring(0, cursorPos)
                        val after = sampleChars.substring(cursorPos)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(before, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                            Box(
                                Modifier
                                    .width(2.dp)
                                    .height(16.dp)
                                    .background(accent),
                            )
                            Text(after, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                        }
                        // 系统级底部留白条：左切输入法 / 中间移光标 / 右剪贴板与常用语
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { cursorPos = (cursorPos + 1) % (sampleChars.length + 1) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.TwoTone.Language,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text("切输入法", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                                Text(
                                    text = "← 点/滑移光标 →",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text("剪贴板/常用语", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Icon(
                                        imageVector = Icons.TwoTone.ContentPaste,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            1 -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MiniKeyHintChip(top = "↑ 符号", center = "A", bottom = "↓ 快捷", modifier = Modifier.weight(1f))
                    MiniKeyHintChip(top = "↑ 清空", center = "⌫", bottom = "← 连删", modifier = Modifier.weight(1f))
                    MiniKeyHintChip(top = "↑ 发送", center = "↵", bottom = "长按换行", modifier = Modifier.weight(1f))
                    MiniKeyHintChip(top = "↓ 撤回", center = "⌫", bottom = "清空撤回", modifier = Modifier.weight(1f))
                }
            }
            else -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(0.95f),
                    shape = RoundedCornerShape(14.dp),
                    color = cardBg,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(shape = RoundedCornerShape(9.dp), color = accent) {
                            Text(
                                "按住 !@#",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = onAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                            )
                        }
                        Text("+", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent)
                        listOf("A" to "全选", "C" to "复制", "V" to "粘贴", "Z" to "撤销").forEach { (k, act) ->
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                color = subtle,
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(k, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
                                    Text(act, fontSize = 9.sp, lineHeight = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 08 词库、方案与插件：一键切换展示词库导入、外部 Rime 图形化开关与键盘内实时翻译插件。 */
@Composable
private fun DictAndPluginsDemoVisual() {
    val cardBg = MaterialTheme.colorScheme.surface
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val subtle = MaterialTheme.colorScheme.surfaceContainerHigh
    var tab by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DemoTabChip("导入词库", tab == 0) { tab = 0 }
            DemoTabChip("外部方案", tab == 1) { tab = 1 }
            DemoTabChip("键盘插件", tab == 2) { tab = 2 }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(0.95f),
            shape = RoundedCornerShape(14.dp),
            color = cardBg,
            shadowElevation = 1.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            when (tab) {
                0 -> {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(shape = RoundedCornerShape(8.dp), color = subtle) {
                                Text(".scel 专业词库", fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                            }
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                            Surface(shape = RoundedCornerShape(8.dp), color = accent) {
                                Text("星际介质 +新词", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = onAccent, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                            }
                        }
                        Text("支持搜狗、百度、QQ、Gboard、微软拼音与细胞词库", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                1 -> {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("直接辅助码 ✓" to true, "自动繁体" to false, "拆字滤镜 ✓" to true).forEach { (name, on) ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (on) accent.copy(alpha = 0.16f) else subtle,
                                ) {
                                    Text(
                                        name,
                                        fontSize = 11.sp,
                                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (on) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        Text("万象、雾凇等外部 Rime 方案免手改 YAML 点选即生效", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Text("明天见！", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                            Text("See you tomorrow!", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = accent)
                        }
                        Text("实时翻译 / AI 改写 / AI 回复 / 通讯录词库，键盘内直出", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** 09 物理键盘体验：一键切换展示悬浮胶囊工具条、光标跟随候选与桌面级快捷键。 */
@Composable
private fun PhysicalKeyboardDemoVisual() {
    val cardBg = MaterialTheme.colorScheme.surface
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val subtle = MaterialTheme.colorScheme.surfaceContainerHigh
    var tab by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DemoTabChip("悬浮胶囊", tab == 0) { tab = 0 }
            DemoTabChip("光标候选", tab == 1) { tab = 1 }
            DemoTabChip("快捷键", tab == 2) { tab = 2 }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(0.95f),
            shape = RoundedCornerShape(14.dp),
            color = cardBg,
            shadowElevation = 1.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            when (tab) {
                0 -> {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = subtle,
                            border = BorderStroke(0.6.dp, accent.copy(alpha = 0.28f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text("中", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent)
                                Icon(Icons.TwoTone.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(15.dp))
                                Icon(Icons.TwoTone.ContentPaste, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(15.dp))
                                Icon(Icons.TwoTone.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(15.dp))
                                Text("•••", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Text("100%–150% 缩放、贴边竖排停靠，语音/剪贴板免拉软键盘", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                1 -> {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("wom|", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = accent)
                            Surface(shape = RoundedCornerShape(8.dp), color = accent) {
                                Text("1 我们", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = onAccent, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                            Surface(shape = RoundedCornerShape(8.dp), color = subtle) {
                                Text("2 握门  ∨", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }
                        Text("默认跟随光标并支持临时拖动避让，全面接通主键盘纠错", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Shift 切中英" to false, "右 Alt 说话" to true, "Ctrl+回车" to false).forEach { (label, highlight) ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (highlight) accent.copy(alpha = 0.16f) else subtle,
                                ) {
                                    Text(
                                        label,
                                        fontSize = 11.sp,
                                        fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (highlight) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        Text("右 Alt 按住说话松手自动上屏，翻页键直接展开候选", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniKeyHintChip(
    top: String,
    center: String,
    bottom: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = top,
                fontSize = 9.sp,
                lineHeight = 12.sp,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
            Text(
                text = center,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = bottom,
                fontSize = 9.sp,
                lineHeight = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
