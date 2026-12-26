package com.kingzcheung.xime.radical

import android.content.Context
import android.os.Looper
import com.kingzcheung.xime.handwriting.HandwritingEngine
import com.kingzcheung.xime.handwriting.HanziPinyin
import com.kingzcheung.xime.keyboard.KeyboardPage
import com.kingzcheung.xime.keyboard.MainType
import com.kingzcheung.xime.rime.RimeCandidate
import com.kingzcheung.xime.rime.commentsFor
import com.kingzcheung.xime.service.CandidateState
import com.kingzcheung.xime.service.TerminalEditor
import com.kingzcheung.xime.service.inputTarget
import com.kingzcheung.xime.service.XimeInputMethodService
import com.kingzcheung.xime.settings.DoublePinyinScheme
import com.kingzcheung.xime.settings.DoublePinyinSchemes
import com.kingzcheung.xime.settings.RadicalReadingPlace
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SpellingPatches
import com.kingzcheung.xime.ui.keyboard.KeyboardDispatchAction
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 前缀查询先拉多少条再排序：一两个字母的前缀底下能挂大半张表，查的时候得给上限；
 * 「有注音优先」会把带读音的字从后面提上来，池子太小会漏掉它们，所以放宽到 180 条。
 */
private const val PREFIX_POOL_LIMIT = 180

/**
 * 排序、去重、字形过滤后最终留给界面多少条。全拼与双拼统一 60 条（双拼原上限 60；
 * 全拼前缀原 30，放大到 60 与双拼一致，仍是一屏加展开页的规模）。
 */
private const val FINAL_QUERY_LIMIT = 60

/**
 * 编码最长这么多键（字母，双拼还有分号）。部件码再长也长不过十几个字母，超出的按键按误触处理：
 * 吞掉（不进 Rime），但不往编码上接。滑行换码的上限也用它（见 [RadicalGlidePath]）。
 */
internal const val MAX_CODE_LENGTH = 24

/**
 * 全拼拆字借用的方案标识：键盘的布局由方案标识推导（InputProfiles → isT9Schema → initialKeyboardLayoutState），
 * 借用全拼的 id，14 键、九键用户进来也换成 26 键，才打得出精确的部件字母。
 * 双拼用户改借用自己那套双拼的 26 键 id（见 [RadicalLookupController.radicalLayoutSchemaId]），
 * 键盘才出双拼键位和键上的韵母提示；自带合并键盘、换不出单字母 26 键的双拼（乱序十七）和导入的无键位表方案退回这个全拼 id。
 * 只改界面认的那一份状态，引擎和设置都不动（见 [RadicalLookupController.switchKeyboard]）。
 */
private const val FULL_PINYIN_LAYOUT_SCHEMA = "rime_ice"

/**
 * 拆字模式期间界面上显示的方案名。键盘已经换成 26 键（双拼用户换的是自己那套双拼的 26 键），名字还挂着用户原来那个方案（14 键、九键）
 * 会显得突兀；退出时按进模式前记下的名字还原。
 */
private const val RADICAL_SCHEMA_NAME = "拆字"

/**
 * 读音表由后台线程读进来，第一次 publish 时大概率还没读完（[commentsFor] 给空列表）。
 * 那一帧先不带读音，过这么久再看一次：表读进来就重排并补注释，最多等 [READING_RETRY_LIMIT] 次
 * （共 3 秒），只等读音表首载，表加载完一次重排即停。
 */
private const val READING_RETRY_DELAY_MS = 300L
private const val READING_RETRY_LIMIT = 10

/**
 * 拆字输入模式的控制器（App 侧，不经 Rime）。
 *
 * 进入方式：工具栏的「拆字」。进入后键盘上打的字母累积成部件码（小写，如 baishao；
 * 也可以按撇号自己分词，如 bai'shao），每变一位就查一次 [RadicalIndex]（查时去掉撇号），
 * 结果写进 [XimeInputMethodService.candidateState]，候选栏、展开页、点选都照常渲染和响应，
 * 与引擎给的候选共用一个口子。编码栏显示串在用户没打撇号时按首选条目的真实部件边界自动补撇号。
 * 编码显示位置设置在输入框时，同一串显示编码也同步写进输入框的组合区（见 [syncInputBoxComposition]），
 * 退出或上屏前先把这段组合区收掉，不往用户正文里留字母。
 *
 * 双拼用户：进模式时界面上的方案换成用户那套双拼的 26 键 id，键盘出自己的双拼键位和键上韵母提示，
 * 部件码按双拼键位打（小鹤 bai'shao 是 bd'uc），查的是按该方案键位另建的 [RadicalDoublePinyinIndex]；
 * 编码显示跟着「双拼编码显示全拼」设置；ing 在分号键上的方案（微软等）分号也是编码键。
 *
 * 为什么按键不进 Rime：拆字的码表是构建期生成的独立索引，Rime 里没有对应方案。
 * 切方案（setSchema）会牵动部署、用户词库、方案标识等一整套状态，为了一个临时查询去切不划算，
 * 切回来还容易留下残留；所以这一整段由 App 侧接管，引擎完全不知道发生过什么。
 *
 * 为什么上屏要另开一条路：候选不是引擎给的，[com.kingzcheung.xime.rime.RimeEngine] 里没有这条候选，
 * 调 selectCandidate 只会选到别的字（甚至越界）。选中的字直接走上屏接口，不进引擎的选词缓冲。
 *
 * 为什么换键盘也不切引擎方案：拆字要的是 26 个字母键，而键盘上的布局是从方案标识推导出来的
 * （InputProfiles.current → isT9Schema → initialKeyboardLayoutState）。所以只把界面认的方案标识临时换成全拼，
 * 键盘自己就重算出 26 键；引擎里还是用户原来那个方案，退出时把标识和键盘一起还原。
 * 走 setSchema 切真方案要牵动部署、用户词库、方案持久化一整套，为一个临时查询不值得，切回来还容易留残留。
 *
 * 状态发布：控制器持有服务，改完自己的编码、候选后直接把 [CandidateState] 写回去。
 * 控制器由 [com.kingzcheung.xime.service.ImeKeyRouter] 持有（路由本身归服务所有），
 * 所以不会出现静态引用把服务挂住的问题。
 */
internal class RadicalLookupController(private val service: XimeInputMethodService) {
    private companion object {
        const val TAG = "RadicalLookup"
    }

    /** 现在是不是在拆字模式里。路由和工具栏都按它决定按键往哪走。 */
    var isActive: Boolean = false
        private set

    /**
     * 当前编码（用户实际按下的原始串）：小写字母，可能夹着用户自己打的撇号（如 bai'sh）
     * 和双拼分号（如 j;），进去是空串。
     * 查索引时去掉撇号（见 [query]），显示编码按首选条目的部件边界补（见 [publish]）。
     */
    var currentCode: String = ""
        private set

    /** 当前候选（已经去重，顺序就是屏上的顺序）。 */
    var currentCandidates: List<String> = emptyList()
        private set

    /** 当前首选候选（屏上第一项）在词典里的带点部件码；没有候选时为空。 */
    private var topDottedCode: String? = null

    /**
     * 进模式前的中文方案标识。进来时界面上的方案被临时换成 [radicalLayoutSchemaId]，
     * 退出时靠它把界面上的方案还原回去（引擎本来就没切，不用还原）。
     */
    var schemaBeforeEnter: String = ""
        private set

    /**
     * 双拼拆字用的键位表；null 是全拼拆字（含自带合并键盘、没有键位表的双拼）。
     * 进模式时按 [schemaBeforeEnter] 定，退出清空；决定按键收不收分号、编码怎么显示。
     */
    private var activeDpScheme: DoublePinyinScheme? = null

    /**
     * 模式期间界面上的方案标识（currentSchemaId）：双拼拆字用那套双拼的 26 键 id（键盘据此出双拼键位和键上提示），
     * 否则用全拼的 [FULL_PINYIN_LAYOUT_SCHEMA]。退出重置回全拼值。
     */
    private var radicalLayoutSchemaId: String = FULL_PINYIN_LAYOUT_SCHEMA

    /**
     * 双拼拆字索引缓存：只留最近一套方案（用户一次只用一套，重进模式不用重建）。
     * 键位表换过（数据类不相等）或换了一整套双拼才重建；不进 [exit] 清，留着下一次直接进。
     */
    private var cachedDpIndex: RadicalDoublePinyinIndex? = null
    private var cachedDpIndexScheme: DoublePinyinScheme? = null

    /** 进模式前是不是英文状态，退出时一并还原（拆字按键不进引擎，引擎的 ascii 状态一直没动）。 */
    var asciiModeBeforeEnter: Boolean = false
        private set

    /** 进模式前的方案名，退出时还原：模式期间界面上挂的是 [RADICAL_SCHEMA_NAME]。 */
    private var schemaNameBeforeEnter: String = ""

    /** 读音补填/重排已经排了几次，最多 [READING_RETRY_LIMIT] 次。 */
    private var readingRetryAttempts: Int = 0

    /** 是否已经有一个读音补填/重排任务挂在主线程 Handler 上；挂着时不重复计数、不重置计时。 */
    private var readingRetryScheduled: Boolean = false

    /** 当前这一帧是在读音表还没读进来时发的，表读进来后要先按「有注音优先」重排一次。 */
    private var pendingReadingTableSort: Boolean = false

    /**
     * 读音补填的回调。挂在服务的主线程 Handler 上（见 [scheduleReadingRetry]），
     * 与 [RadicalIndex] 那个「空闲 60 秒撤映射」的计时器各走各的：一个补注释，一个放内存。
     */
    private val readingRetryRunnable = Runnable { refillReadings() }

    /**
     * 进入模式并刷新候选。索引装不上（资源缺失、版本对不上）时返回 false 且不改任何状态：
     * 宁可按钮点了没反应，也不要留一个查不出候选的空模式。
     */
    fun enter(context: Context): Boolean {
        if (isActive) return true
        if (!RadicalIndex.ensureLoaded(context)) {
            FileLogger.w(TAG, "拆字索引没装上，不进入拆字模式")
            return false
        }
        // 读音表与注音开关/位置无关：候选要按「有注音优先」排，进模式就先在后台读进来。
        HanziPinyin.load(context)
        // 记下进来时的方案、方案名和中英状态，退出时按它还原界面（见 [exit]）。
        val ui = service.uiState.value
        // 界面那份方案标识可能还没写上（引擎未就绪）：依次回退引擎当前方案（非阻塞试锁，拿不到就跳过）
        // 和设置里存的方案，与 Cj 进拼字时的 prevSchema 取法一致，不拿空串去推键位表。
        schemaBeforeEnter = ui.currentSchemaId
            .ifEmpty { service.rimeEngine.getCurrentSchema() }
            .ifEmpty { SettingsPreferences.getCurrentSchema(service) }
        asciiModeBeforeEnter = ui.isAsciiMode
        schemaNameBeforeEnter = ui.schemaName
        // 双拼用户：键盘换用他那套双拼的 26 键方案，出的键位就是自己的双拼键位（带键上韵母提示），
        // 才能用自己的键拼部件码。外部导入的双拼没有内置键位表，由 resolveForSchema 读它的 YAML 特征
        // 推断成对应的内置/自建键位表（见 [findDoublePinyin]）。自带合并键盘的方案（乱序十七）
        // 不是 26 键单字母，退回全拼布局、也不按双拼解析。
        val scheme = findDoublePinyin(schemaBeforeEnter, schemaNameBeforeEnter)?.takeIf { it.ownLayout == null }
        activeDpScheme = scheme
        radicalLayoutSchemaId = scheme?.id ?: FULL_PINYIN_LAYOUT_SCHEMA
        isActive = true
        currentCode = ""
        // 进拆字前，输入框里可能还挂着上一段普通拼音的组合区（编码显示在输入框时）：主线程马上收掉它，
        // 不然拆字自己的编码会接在旧拼音旁边。与 Cj 进拼字时主线程直接调 endComposingInputBox 同一步：
        // 标过组合区就 setComposingText("") 清组合段，没标过只结束组合，两种情况都不删已上屏正文。
        // 命令线程（uU 入口）进模式时由 clearInputBoxComposition 排到主线程做。
        clearInputBoxComposition()
        // 面板、浮层先收掉：挡着的时候下面这次换键盘的派发会被 KeyboardViewModel 当成「面板中」跳过，
        // 键盘留在原来那套布局上，关掉面板后用户看到的还是 14 键/九键。
        dismissTransientSurfaces()
        // 键盘归位到字母主键盘页（手写、笔画、语音页进来时），再换到拆字的布局。
        resetKeyboardToLetterPage()
        // 先换键盘再发候选：换键盘要等主线程真正派发下去才生效，候选那一帧不必等它。
        switchKeyboard(radicalLayoutSchemaId, ascii = false)
        // 方案名跟着换成「拆字」：这一步要在换键盘之后写，否则会被上面那次 copy 覆盖掉。
        service.uiState.value = service.uiState.value.copy(schemaName = RADICAL_SCHEMA_NAME)
        refresh()
        scheduleEngineClearAfterEnter()
        return true
    }

    /**
     * 进模式首帧发布之后，把引擎里进来之前残留的未上屏组合（以及九键的数字缓冲和分段）清掉。
     *
     * 清引擎要等引擎锁，不能卡主线程，所以排进共享输入队列在后台做：排在它前面的旧按键先跑完（它们已是旧的组合），
     * 排在它后面的新按键因为 [isActive] 已经立起来，会在按键分流处被拆字接走、根本不进引擎。
     * 清完回主线程按当前编码重发一帧拆字画面（[refresh] 幂等）：在途旧按键的引擎结果如果曾把引擎候选
     * 写进 candidateState，这一下盖回拆字自己的画面；这期间已经退出（isActive=false）就不重发。
     *
     * 两步引擎清理都是纯清、不提交正文：
     * [com.kingzcheung.xime.rime.RimeEngine.clearQueuedComposition] 只清 RIME 的未上屏组合和左上文；
     * [com.kingzcheung.xime.rime.RimeEngine.clearQueuedT9Composition] 走 T9Processor.ClearComposition(CLEAR_ALL)，
     * 复位数字缓冲、分段撤销模型和状态机后清空 context，没有提交上屏的动作。
     * 只清 RIME 不清九键的话，旧数字缓冲会在下一键被带回（见 RimeEngine.endQueuedComposition 的注释），所以两样一起清。
     * App 侧那份九键分段文字 [XimeInputMethodService.t9PartialSegments] 同样只是未上屏状态（没写进正文，
     * 见 ImeKeyboardCallbacks 里 onT9RightCommitUndone 的注释），一并丢掉，免得退出拆字后被打标点带上屏。
     */
    private fun scheduleEngineClearAfterEnter() {
        service.keyRouter.postRimeJob("radical_enter_clear") {
            service.rimeEngine.clearQueuedComposition()
            service.rimeEngine.clearQueuedT9Composition()
            service.t9PartialSegments.clear()
            service.mainHandler.post {
                // 这期间已经退出，或者又进出过一轮：清场只对还开着的这一次模式负责，退出了就不重发。
                if (!isActive) return@post
                refresh()
            }
        }
    }

    /**
     * 找进拆字前那套双拼的键位表：
     * 内置 / 自建双拼（含九键、14 键、布局版本）直接命中；外部导入的双拼（Rime 的微软、搜狗等，
     * 包括它们的自建布局版本）没有键位表，由 [DoublePinyinSchemes.resolveForSchema] 读它的 YAML 特征
     * 与方案名推断出对应的内置/自建键位表；全拼、推断不出键位的方案返回 null。
     */
    private fun findDoublePinyin(schemaId: String, schemaName: String): DoublePinyinScheme? =
        DoublePinyinSchemes.resolveForSchema(service, schemaId, schemaName)

    /**
     * 进拆字前把键盘归位到字母主键盘页（与 Cj 进拼字时 discardTemporaryHandwriting + asciiStateMachine.reset +
     * switchMain(FULL) 同一顺序）：
     * - 临时手写（笔自动进的手写页）还挂着时先丢掉，否则下面 switchKeyboard 派发的 AsciiModeChanged
     *   会被 KeyboardViewModel 当成「临时手写中」跳过，键盘留在手写页；手写模型也一并释放（同其它离开手写的路径）。
     * - 字母状态机复位，免得上一个上下文的大写/标点状态带到拆字里。
     * - 当前不在字母主键盘页（手写、笔画、语音页，或面板退出后落回的非字母页）时 switchMain(FULL)。
     * 界面状态只能在主线程改：主线程上直接做，命令线程（uU 入口）上排进主线程；与随后 switchKeyboard
     * 排的那次 AsciiModeChanged 在同一个 Handler 上按序执行，先归位再按拆字方案定布局。
     */
    private fun resetKeyboardToLetterPage() {
        val viewModel = service.keyboardViewModel
        val reset = Runnable {
            if (viewModel.hasTemporaryHandwriting) {
                viewModel.discardTemporaryHandwriting()
                HandwritingEngine.release()
            }
            viewModel.asciiStateMachine.reset()
            if (viewModel.page.value != KeyboardPage.Main(MainType.FULL)) {
                viewModel.switchMain(MainType.FULL)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) reset.run() else service.mainHandler.post(reset)
    }

    /**
     * 退出模式，清空编码和候选，把拆字占用的候选状态字段还回去，并把键盘换回进模式前的方案。
     *
     * 索引的映射不在这里撤：它自己有 60 秒空闲回收（见 [RadicalIndex.scheduleReleaseIfIdle]），
     * 提前撤掉的话下一次进来又要重新映射一次，进来出去来回点会反复做这件不便宜的事。
     */
    fun exit() {
        if (!isActive) return
        isActive = false
        // 拆字的未上屏编码可能写在输入框组合区里（见 [syncInputBoxComposition]）：先撤掉它，
        // 再把这一键交回原逻辑（标点、切中英等）。没在输入框写过时 endComposingInputBox 只结束组合、不删正文。
        clearInputBoxComposition()
        currentCode = ""
        currentCandidates = emptyList()
        topDottedCode = null
        // 双拼拆字的键位表、布局方案收回默认：退出后还回来的按键按原方案走。
        activeDpScheme = null
        radicalLayoutSchemaId = FULL_PINYIN_LAYOUT_SCHEMA
        // 读音补填不用再排了：候选都没了，补上去也没地方显示。
        resetReadingRetry()
        pendingReadingTableSort = false
        // 键盘还原：界面上那份方案标识换回去，再派发一次让键盘按旧方案重算布局（同 ImeSchemaController 切完方案的写法）。
        // 进来的方案是空串（引擎没就绪）就不动：宁可留着当前布局，也不要写一个空方案进去。
        if (schemaBeforeEnter.isNotEmpty()) {
            switchKeyboard(schemaBeforeEnter, asciiModeBeforeEnter)
        }
        // 方案名还原成进模式前那个：模式期间挂的是「拆字」，引擎那份名字从来没变过，写回去就对上了。
        // 进来时名字本来就是空的（引擎还没就绪）也照样写回，不留一个「拆字」挂在退出的键盘上。
        service.uiState.value = service.uiState.value.copy(schemaName = schemaNameBeforeEnter)
        schemaNameBeforeEnter = ""
        service.candidateState.value = service.candidateState.value.copy(
            candidates = emptyList(),
            candidateComments = emptyList(),
            candidateActions = emptyList(),
            inputText = "",
            preeditText = "",
            isComposing = false,
            hasNextPage = false,
            hasPrevPage = false,
            // 展开页那份是拆字自己填的（见 [publish]），退出时连同「已装载」标记一起清掉，
            // 否则下一次展开会被当成已就绪，一直显示上一轮的候选。
            expandedCandidates = emptyList(),
            expandedCandidateActions = emptyList(),
            expandedCandidatesLoaded = false,
            isRadicalLookup = false,
        )
    }

    /**
     * 进模式前把挡在打字页上的东西收掉：数字键、符号键面板和覆盖页（菜单、剪贴板、符号…）
     * 开着时，[switchKeyboard] 派发的 [KeyboardDispatchAction.AsciiModeChanged] 会被
     * KeyboardViewModel 当作「面板中」直接跳过（见它的 dispatch 分支），这次换键盘就白派发了。
     *
     * 收法用现成的两个：覆盖页一层层退回打字页（与打开翻译栏前同一写法，最多几层，防止页面不变时死循环）；
     * 面板（不是覆盖页）退回文字键盘。必须先收再派发，收完这一帧的页面已经是打字页，派发才落得下去。
     */
    private fun dismissTransientSurfaces() {
        val viewModel = service.keyboardViewModel
        repeat(4) {
            if (viewModel.page.value is KeyboardPage.Overlay) viewModel.closeOverlay()
        }
        if (viewModel.page.value is KeyboardPage.Panel) viewModel.exitPanel()
    }

    /**
     * 把键盘换到另一个方案标识对应的布局。只改界面认的两样东西：
     * [com.kingzcheung.xime.service.InputUIState.currentSchemaId]（键盘和界面从这里推导布局、标点、语言键）
     * 与中英状态；然后派发 [KeyboardDispatchAction.AsciiModeChanged]，让 KeyboardViewModel 按新标识重算布局。
     * 这条路就是 ImeSchemaController.switchInputMethod 切完方案后走的那一条（同样先写 uiState，
     * 再在主线程 dispatch），不另造一套。
     *
     * 不调引擎的方案切换接口，也不写 [SettingsPreferences]：引擎里还是用户原来那个方案，拆字的按键本来就不进引擎；
     * 写了设置就变成“进去点一下拆字，退出后方案真被换了”。
     */
    private fun switchKeyboard(schemaId: String, ascii: Boolean) {
        service.uiState.value = service.uiState.value.copy(currentSchemaId = schemaId, isAsciiMode = ascii)
        // 派发放主线程：退出可能发生在按键命令线程（退格、标点这些键都会把模式关掉），
        // 而 KeyboardViewModel.dispatch 改的是界面状态、同时要切键盘行缓存和手势缓存，应在主线程做。
        // uiState 已经在上一行同步写好，本次按键后续的判断读到的已经是还原后的方案，不必等这个 post。
        service.mainHandler.post {
            service.keyboardViewModel.dispatch(
                KeyboardDispatchAction.AsciiModeChanged(ascii, schemaId)
            )
        }
    }

    /**
     * 追加一个键并刷新候选：字母接进编码，撇号作为显式分词记号接进编码；
     * 分号只在「ing 在分号键」的双拼拆字里是编码键（微软、搜狗等，jing → j;），其余情况不接。
     * 不接的字符返回 false（交给调用方退出模式、按别的键处理）；
     * 编码已经长到 [MAX_CODE_LENGTH] 时返回 true 但不接：多出来的按键算误触，吞掉就行。
     */
    fun handleCodeChar(ch: Char): Boolean {
        if (!isActive) return false
        if (ch == '\'') return appendSeparator()
        val lower = ch.lowercaseChar()
        if (lower == ';') {
            if (activeDpScheme?.usesSemicolon != true) return false
            if (keyCount() >= MAX_CODE_LENGTH) return true
            currentCode += ';'
            refresh()
            return true
        }
        if (lower !in 'a'..'z') return false
        // 屏幕键盘和实体键盘都可能送大写进来（按住 Shift），编码统一成小写。
        if (keyCount() >= MAX_CODE_LENGTH) return true
        currentCode += lower
        refresh()
        return true
    }

    /** 追加一个字母并刷新候选（滑行结算与按键路由共用的入口，语义同 [handleCodeChar]）。 */
    fun handleLetter(letter: Char): Boolean = handleCodeChar(letter)

    /**
     * 撇号作为显式分词接进编码。防呆：编码为空、或末尾已经是撇号时不重复接（开头的 ' 和连着的 '' 都没有分词意义），
     * 这一键照样吞掉（不进 Rime）返回 true。
     */
    private fun appendSeparator(): Boolean {
        if (currentCode.isEmpty() || currentCode.endsWith("'")) return true
        if (keyCount() >= MAX_CODE_LENGTH) return true
        currentCode += "'"
        refresh()
        return true
    }

    /** 编码里已经按了多少个键（不含撇号）；长度上限按键数算，双拼的分号也算一键。 */
    private fun keyCount(): Int = currentCode.count { it != '\'' }

    /**
     * 删掉编码最后一个字符（末尾是撇号时先删撇号）并刷新。编码本来就空时返回 false：调用方据此退出模式
     * （空编码再按退格，用户要的是普通的删除，不是继续留在拆字里）。
     */
    fun handleBackspace(): Boolean {
        if (!isActive) return false
        if (currentCode.isEmpty()) return false
        currentCode = currentCode.dropLast(1)
        refresh()
        return true
    }

    /** 清空编码，留在模式里：候选栏回到只有前缀、没有候选的样子。 */
    fun handleClear() {
        if (!isActive) return
        currentCode = ""
        refresh()
    }

    /**
     * 选中第 [index] 个候选并上屏。
     *
     * [commit] 负责把字送进编辑框，是挂起函数：[com.kingzcheung.xime.service.ImeKeyRouter.commitSelectedText]
     * 要排进输入队列、等编辑框收下才算上屏。顺序必须是先上屏、再清编码并刷新——
     * 上屏流程会把候选状态清空（编码、候选都置空），先刷新的话刚发布的候选立刻被它抹掉。
     *
     * 返回是否真的上屏了一条：位置越界（编码刚被别的按键改过）时什么都不做。
     */
    suspend fun handleSelect(index: Int, commit: suspend (String) -> Unit): Boolean {
        if (!isActive) return false
        val text = currentCandidates.getOrNull(index) ?: return false
        // 编码显示在输入框时，框里挂的是拆字的编码组合区：上屏前先在主线程把它收掉，
        // 免得旧编码和刚上屏的字挨在一起（也保证上屏的 commitText 面对的不是一段残留的组合区）。
        // 输入框只能主线程碰（同 commitSelectedText 委派的编辑框工作），这里切主线程做、做完才上屏。
        withContext(Dispatchers.Main.immediate) { service.endComposingInputBox() }
        commit(text)
        currentCode = ""
        refresh()
        return true
    }

    /**
     * 编码变了就重查一次。
     *
     * 精确码优先：同一个部件串（baishao）下的字按权重排好了，先给这一整段。
     * 精确查不到才按前缀找（打到一半 baish 也要能出候选），两条路都空就是没有候选，
     * 候选栏只剩这段编码。
     *
     * 去重之后再过一遍字形过滤（[RadicalGlyphFilter]）：拆字候选全从这里出，
     * 扩展区的生僻字系统字体没有字形，画出来是空白格。过滤放在去重后面，同一批字只问系统一次。
     */
    private fun refresh() {
        val result = query(currentCode)
        currentCandidates = result.candidates
        topDottedCode = result.topDottedCode
        publish()
    }

    /** 一次查询的结果：屏上的候选列表，以及首选候选的带点部件码（供显示编码补分隔符）。 */
    private class LookupResult(val candidates: List<String>, val topDottedCode: String?)

    /**
     * 按用户原始编码 [rawCode] 查候选。双拼拆字走双拼索引（按用户那套双拼的键位查），
     * 全拼拆字走 [RadicalIndex]：查索引用去掉撇号的连写串（baishao），
     * 用户显式打了撇号（bai's）时把分段边界吻合的条目排前面，其余照旧去重、过字形过滤。
     */
    private fun query(rawCode: String): LookupResult {
        val scheme = activeDpScheme
        return if (scheme == null) queryFullPinyin(rawCode) else queryDoublePinyin(scheme, rawCode)
    }

    private fun queryFullPinyin(rawCode: String): LookupResult {
        val code = rawCode.replace("'", "")
        if (code.isEmpty()) return LookupResult(emptyList(), null)
        val exact = RadicalIndex.lookup(code)
        val isExact = exact.isNotEmpty()
        val found = if (isExact) exact else RadicalIndex.lookupPrefix(code, PREFIX_POOL_LIMIT)
        if (found.isEmpty()) return LookupResult(emptyList(), null)
        val ranked = sortRadicalHitsByReading(
            found.map { RadicalCodedText(it.text, it.dottedCode, it.weight) },
            rawCode,
            isExact,
            boundaryMatched = { boundaryMatches(rawCode, it.dottedCode) },
            hasReading = { HanziPinyin.readingOfFirstChar(it) != null },
        )
        return pickCandidates(ranked)
    }

    /** 双拼拆字：去掉撇号的连写键串查双拼索引；去掉撇号后与全拼同形，别的规则走向 [pickCandidates]。 */
    private fun queryDoublePinyin(scheme: DoublePinyinScheme, rawCode: String): LookupResult {
        // 刚进模式、清空后的空编码不去碰索引：第一次建双拼索引不便宜，留到真按下第一个键时再建
        // （按键在命令线程跑，不在主线程上建）。
        if (rawCode.all { it == '\'' }) return LookupResult(emptyList(), null)
        val index = doublePinyinIndexFor(scheme)
        val hits = queryDoublePinyinIndex(index, rawCode, PREFIX_POOL_LIMIT)
        if (hits.isEmpty()) return LookupResult(emptyList(), null)
        // 带点码一律取原表里的全拼部件码（不是双拼带点码）：显示编码要按它把首选字读成全拼；
        // 显式撇号边界按双拼带点码 dpDotted 判断，放在 boundaryCode 里参与排序。
        val ranked = sortRadicalHitsByReading(
            hits.map { RadicalCodedText(it.text, it.fullDottedCode, it.weight, it.dpDotted) },
            rawCode,
            isExactDoublePinyinQuery(index, rawCode),
            boundaryMatched = { boundaryMatches(rawCode, it.boundaryCode) },
            hasReading = { HanziPinyin.readingOfFirstChar(it) != null },
        )
        return pickCandidates(ranked)
    }

    /** 某套双拼方案的拆字索引；只缓存最近一套（见 [cachedDpIndex]）。 */
    private fun doublePinyinIndexFor(scheme: DoublePinyinScheme): RadicalDoublePinyinIndex {
        cachedDpIndex?.takeIf { cachedDpIndexScheme == scheme }?.let { return it }
        // 快照整张表是把 mmap 的条目一次性读出来（十几万条，只在首次为某套双拼建索引时做一次）；
        // 之后每个键都是纯内存查。建索引在发起查询的线程上同步做，不另开线程去改界面状态。
        val entries = RadicalIndex.snapshotEntries().map { RadicalCodedText(it.text, it.dottedCode, it.weight) }
        return buildDoublePinyinIndex(entries, scheme).also {
            cachedDpIndex = it
            cachedDpIndexScheme = scheme
        }
    }

    /**
     * 排序后的命中条目 → 屏上候选：先按字去重（同一条文字保留先到那条的带点部件码），
     * 再过一道字形过滤；全被滤掉时退回未过滤的原表；最后截到 [FINAL_QUERY_LIMIT] 条。
     */
    private fun pickCandidates(ranked: List<RadicalCodedText>): LookupResult {
        // 前缀会把更长的码一起带进来，同一个字可能既在精确段又在后面：按先到的位置去重，顺序不变。
        // 同一条文字保留先到那一条的带点部件码，显示编码按它补。
        val seen = HashSet<String>(ranked.size * 2)
        val texts = ArrayList<String>(ranked.size)
        val dottedByText = HashMap<String, String>(ranked.size * 2)
        for (entry in ranked) {
            if (seen.add(entry.text)) {
                texts += entry.text
                dottedByText[entry.text] = entry.dottedCode
            }
        }
        val displayable = RadicalGlyphFilter.filter(texts)
        // 全被滤掉时退回未过滤的原表：这个码底下确实有字，只是当前字体画不出来。
        // 交空列表给界面的话，用户打了一串字母候选栏毫无变化，看不出是码打错了还是根本没收录；
        // 留一排空白格至少说明“这个码有结果，只是这张表里有字显示不了”，比看起来没反应更接近真实。
        val chosen = (if (displayable.isEmpty()) texts else displayable).take(FINAL_QUERY_LIMIT)
        return LookupResult(chosen, chosen.firstOrNull()?.let { dottedByText[it] })
    }

    /**
     * 把这一帧的编码和候选写进候选状态。
     *
     * 编码栏只写用户实际按下的部件码：以前前面挂一段前缀，是为了让读音那几处「看输入串开头」的判断继续生效，
     * 但那些接点全都挂在引擎返回结果之后，拆字不走引擎，根本没执行过；前缀唯一的作用只是让编码栏多出两个字母，
     * 所以去掉了。
     *
     * 读音由这里自己填：拆字注音开着、位置是「候选旁边」时，注释位放 [commentsFor] 给的读音；
     * 开关关着或位置在别处，注释位留空。规则一律用现有函数（单字列全部读音、多音字进词不显示、查不到留空），
     * 这里不重写。位置是候选行上方的那一处，界面自己按拼音那套画，不经注释这条通道。
     *
     * 展开页那一份也在这里填：拆字候选不是引擎给的，引擎那份全量候选里根本没有它们
     * （[XimeInputMethodService.refreshExpandedCandidates] 在拆字模式下直接返回，不去问引擎），
     * 所以把这一屏候选原样写成展开页数据，注释用同一份读音。
     *
     * 从当前状态 copy 而不是新建一个 [CandidateState]：与输入无关的字段（英文回删能力、
     * 引擎修订号、硬件高亮等）照旧，只把这一组候选会用到、不该残留的字段清掉。
     */
    private fun publish() {
        // 模式期间别的地方按输入会话重置过方案标识（换输入框时 onStartInput 按会话重写 currentSchemaId、
        // 从菜单切了方案）：趁这一帧换回来。不换的话键盘会停在用户原来的 14 键/九键上，
        // 打出来的是合并键（qw），不是单个字母，拆字这边接不住。
        ensureRadicalKeyboard()
        val texts = currentCandidates
        val wantCommentsSlot = commentsSlotUsesReading()
        val wantExpanded = expandedUsesReading()
        val wantReadings = (wantCommentsSlot || wantExpanded) && texts.isNotEmpty()
        val readings = readingsFor(texts, wantReadings)
        val readingsReady = readings.size == texts.size
        // 读音表还没读完：无论注音开关和位置如何都排一次延后重排（表读进来后候选要按「有注音优先」重排），
        // 同时兼容原「给当前屏补读音注释」的补填。
        val waitingReadingTable = texts.isNotEmpty() && HanziPinyin.loadedTable() == null
        pendingReadingTableSort = waitingReadingTable
        if (waitingReadingTable || (wantReadings && !readingsReady)) scheduleReadingRetry() else resetReadingRetry()
        // 输入串是用户实际按下的原始编码（含自己打的撇号）；编码栏显示串只是显示的写法：
        // 全拼没打撇号时按首选条目的真实部件边界自动补撇号（baishao → bai'shao）；
        // 双拼按「双拼编码显示全拼」设置，显示两键一组的双拼键或换回全拼（见 [formatDoublePinyinPreedit]）。
        val dpScheme = activeDpScheme
        val displayPreedit = if (dpScheme == null) {
            formatRadicalPreedit(currentCode, topDottedCode)
        } else {
            formatDoublePinyinPreedit(
                currentCode, dpScheme, SpellingPatches.doublePinyinRawPreedit(service), topDottedCode,
            )
        }
        val next: CandidateState = service.candidateState.value.copy(
            candidates = texts,
            candidateComments = if (wantCommentsSlot && readingsReady) readings else emptyList(),
            // 候选不来自引擎，没有可映射的引擎索引，插件候选那一套也就没有位置。
            candidateActions = emptyList(),
            inputText = currentCode,
            preeditText = displayPreedit,
            // 必须为 true：候选栏只在「正在组字」时显示候选区（CandidateBarState.from 的分支条件），
            // 写成 false 会掉到 Idle，拆字候选和编码都不显示。
            isComposing = true,
            hasNextPage = false,
            hasPrevPage = false,
            associationCandidates = emptyList(),
            pendingEnglishText = "",
            // 剪贴板那组候选优先级比这里高（候选栏按 isShowingRecentClipboard 分流），留着会把拆字候选顶掉。
            isShowingRecentClipboard = false,
            clipboardExtractedCount = 0,
            clipboardImage = null,
            // 展开页数据就是这一屏候选；没有候选时不写「已装载」，让展开页保持空（见 CandidatePage 的装载条件）。
            expandedCandidates = expandedCandidatesFor(texts, readings, wantExpanded, readingsReady),
            expandedCandidateActions = emptyList(),
            expandedCandidatesLoaded = texts.isNotEmpty(),
            learnedCandidates = emptySet(),
            correctedCandidates = emptyMap(),
            deletionRecovery = emptyList(),
            digitPhrases = emptyList(),
            digitPhraseText = "",
            calculatorCandidates = emptyList(),
            isRadicalLookup = true,
        )
        service.candidateState.value = next
        // 编码显示位置设在输入框时，把同一串显示编码写进输入框的组合区（或清掉），与编码栏保持一致。
        syncInputBoxComposition(displayPreedit)
    }

    /**
     * 把【显示编码】同步到输入框的组合区（编码显示位置在输入框时）。
     *
     * 非空：走 [com.kingzcheung.xime.service.ImeSessionController.showInputBoxComposition] 写到输入框并把「输入框里挂着我们的组合区」标上，
     * 不能绕开它裸调 setComposingText——不标记的话退出时 endComposingInputBox 不会清掉编码，字母会残留在输入框里。
     * 空：调 [XimeInputMethodService.endComposingInputBox] 清掉本会话写过的组合区（没写过时只结束组合，不删正文）。
     *
     * 输入框只能在主线程碰（InputConnection 跟界面的 Looper，上屏那条路也强制在主线程），
     * 所以统一排到主线程做（主线程上的按键也排，保证先后按调用顺序）。真正执行时再核一次：
     * 这中间已经退出了模式（isActive=false）就把这次写入丢掉，不把编码写回刚退掉的输入框。
     */
    private fun syncInputBoxComposition(displayPreedit: String) {
        if (TerminalEditor.inputTextLocation(service) != SettingsPreferences.INPUT_TEXT_INPUT_BOX) return
        service.mainHandler.post {
            if (!isActive) return@post
            if (service.uiState.value.inputTarget.isInternal) return@post
            if (displayPreedit.isNotEmpty()) {
                service.sessionController.showInputBoxComposition(service.currentInputConnection, displayPreedit)
            } else {
                service.endComposingInputBox()
            }
        }
    }

    /**
     * 收掉输入框里挂着的组合区：退出模式时撤掉拆字写进输入框的未上屏编码，进模式时收掉进来之前的普通拼音组合区。
     * 主线程上直接做；命令线程（标点、切中英这些退出拆字的键，和 uU 进拆字那条路）上排到主线程做。
     * 退出时之前排队的写入会在执行时看到 isActive=false 自己丢掉，所以清空不会抢在写入前面。
     */
    private fun clearInputBoxComposition() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            service.endComposingInputBox()
        } else {
            service.mainHandler.post { service.endComposingInputBox() }
        }
    }

    /**
     * 拆字模式期间把界面上的方案标识保持在 [radicalLayoutSchemaId]（只在被别处改掉时重写一次）。
     * 中英状态不抢：那是引擎侧的权威状态，拆字模式下没人去动它（也不该为了拆字去改引擎）。
     */
    private fun ensureRadicalKeyboard() {
        val ui = service.uiState.value
        if (ui.currentSchemaId == radicalLayoutSchemaId) return
        switchKeyboard(radicalLayoutSchemaId, ui.isAsciiMode)
    }

    /** 注释位（候选旁边）这一帧要不要放读音。 */
    private fun commentsSlotUsesReading(): Boolean =
        SettingsPreferences.radicalReading(service) &&
            SettingsPreferences.radicalReadingPlace(service) == RadicalReadingPlace.ROW

    /**
     * 展开页这一帧要不要放读音：与服务层装载展开页时的判断同一个口子（位置是候选旁边或只在展开页）。
     * 位置在候选行上方时这里给空，读音由候选栏自己画。
     */
    private fun expandedUsesReading(): Boolean {
        if (!SettingsPreferences.radicalReading(service)) return false
        val place = SettingsPreferences.radicalReadingPlace(service)
        return place == RadicalReadingPlace.ROW || place == RadicalReadingPlace.EXPANDED
    }

    /** 读音表还没读完时给空表（长度对不上就是还没就绪），调用方据此决定要不要延后补填。 */
    private fun readingsFor(texts: List<String>, wanted: Boolean): List<String> =
        if (wanted && texts.isNotEmpty()) commentsFor(service, texts) else emptyList()

    private fun expandedCandidatesFor(
        texts: List<String>,
        readings: List<String>,
        withReading: Boolean,
        readingsReady: Boolean,
    ): List<RimeCandidate> = texts.mapIndexed { index, text ->
        RimeCandidate(text, if (withReading && readingsReady) readings[index] else "")
    }

    /**
     * 排一次读音补填/重排。与 [RadicalIndex] 的空闲释放计时器分开：这是主线程 Handler 上的一个任务，
     * 不碰索引映射，也不和那张表的加载/释放共享计数。已经挂着一个任务时不重复排、不重新计时，
     * 保证 [READING_RETRY_LIMIT] 次能盖住完整的等待窗口（只在前 3 秒等读音表首载）。
     */
    private fun scheduleReadingRetry() {
        if (readingRetryScheduled) return
        if (readingRetryAttempts >= READING_RETRY_LIMIT) return
        readingRetryAttempts++
        readingRetryScheduled = true
        service.mainHandler.postDelayed(readingRetryRunnable, READING_RETRY_DELAY_MS)
    }

    private fun resetReadingRetry() {
        readingRetryAttempts = 0
        readingRetryScheduled = false
        service.mainHandler.removeCallbacks(readingRetryRunnable)
    }

    /**
     * 读音表读完了，把那一帧缺的读音补上；若这一帧是表未就绪时发的，先按当前编码重查一次重排候选。
     *
     * 重排分支走 [refresh]：候选、编码栏、注释、展开页一起刷对，publish 会清掉重试任务。
     * 补注释分支只改注释和展开页的注释：编码、候选、编码栏都是当时那一帧的，不重算也不回写。
     * 补填期间编码可能已经变过（用户接着按了键，新的一帧已经 publish 过）：那时候选对不上，
     * 直接放弃——新的那一帧自己会排补填。
     */
    private fun refillReadings() {
        readingRetryScheduled = false
        if (!isActive) return
        val texts = currentCandidates
        if (texts.isEmpty()) return
        val current = service.candidateState.value
        if (!current.isRadicalLookup || current.candidates != texts) return
        // 读音表已经读进来了：这一帧是表未就绪时发的，先按当前编码重查一次，让候选按「有注音优先」重排，
        // 注释和展开页也一起刷对（refresh → publish 会清掉重试任务，不会死循环）。
        if (pendingReadingTableSort && HanziPinyin.loadedTable() != null) {
            pendingReadingTableSort = false
            resetReadingRetry()
            refresh()
            return
        }
        // 表还没读完：不管注音开关和位置，接着排，等表就绪后重排一次。
        if (HanziPinyin.loadedTable() == null) {
            scheduleReadingRetry()
            return
        }
        val wantCommentsSlot = commentsSlotUsesReading()
        val wantExpanded = expandedUsesReading()
        // 这个开关/位置下本来就不放读音：没什么可补的。
        if (!wantCommentsSlot && !wantExpanded) return
        val readings = readingsFor(texts, wantCommentsSlot || wantExpanded)
        if (readings.size != texts.size) {
            // 还没读完：接着排，次数用完就作罢（用户下一次按键会再来一轮）。
            scheduleReadingRetry()
            return
        }
        resetReadingRetry()
        service.candidateState.value = current.copy(
            candidateComments = if (wantCommentsSlot) readings else current.candidateComments,
            // 展开页已经是别的一组（比如用户已经上屏）就不动它。
            expandedCandidates = if (current.expandedCandidates.size == texts.size) {
                expandedCandidatesFor(texts, readings, wantExpanded, readingsReady = true)
            } else current.expandedCandidates,
        )
    }
}
