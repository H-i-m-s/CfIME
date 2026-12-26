package com.kingzcheung.xime.radical

import android.content.Context
import com.kingzcheung.xime.keyboard.KeyboardPage
import com.kingzcheung.xime.rime.RimeCandidate
import com.kingzcheung.xime.rime.commentsFor
import com.kingzcheung.xime.service.CandidateState
import com.kingzcheung.xime.service.XimeInputMethodService
import com.kingzcheung.xime.settings.RadicalReadingPlace
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.KeyboardDispatchAction
import com.kingzcheung.xime.util.FileLogger

/**
 * 前缀查询一次取多少条：一两个字母的前缀底下能挂大半张表，查的时候就得给上限，
 * 精确码（lookup）没有上限问题，只在前缀这条路上用得上。
 */
private const val PREFIX_QUERY_LIMIT = 30

/**
 * 编码最长这么多个字母。部件码再长也长不过十几个字母，超出的按键按误触处理：
 * 吞掉（不进 Rime），但不往编码上接。滑行换码的上限也用它（见 [RadicalGlidePath]）。
 */
internal const val MAX_CODE_LENGTH = 24

/**
 * 拆字模式借用的方案标识：键盘的布局由方案标识推导（InputProfiles → isT9Schema → initialKeyboardLayoutState），
 * 借用全拼的 id，14 键、九键用户进来也换成 26 键，才打得出精确的部件字母。
 * 只改界面认的那一份状态，引擎和设置都不动（见 [RadicalLookupController.switchKeyboard]）。
 */
private const val RADICAL_LAYOUT_SCHEMA = "rime_ice"

/**
 * 拆字模式期间界面上显示的方案名。键盘已经按全拼出了 26 键，名字还挂着用户原来那个方案（14 键、九键）
 * 会显得突兀；退出时按进模式前记下的名字还原。
 */
private const val RADICAL_SCHEMA_NAME = "拆字"

/**
 * 读音表由后台线程读进来，第一次 publish 时大概率还没读完（[commentsFor] 给空列表）。
 * 那一帧先不带读音，过这么久再补一次，最多补 [READING_RETRY_LIMIT] 次。
 */
private const val READING_RETRY_DELAY_MS = 300L
private const val READING_RETRY_LIMIT = 3

/**
 * 拆字输入模式的控制器（App 侧，不经 Rime）。
 *
 * 进入方式：工具栏的「拆字」。进入后键盘上打的字母累积成部件码（小写，如 baishao；
 * 也可以按撇号自己分词，如 bai'shao），每变一位就查一次 [RadicalIndex]（查时去掉撇号），
 * 结果写进 [XimeInputMethodService.candidateState]，候选栏、展开页、点选都照常渲染和响应，
 * 与引擎给的候选共用一个口子。编码栏显示串在用户没打撇号时按首选条目的真实部件边界自动补撇号。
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
     * 当前编码（用户实际按下的原始串）：小写字母，可能夹着用户自己打的撇号（如 bai'sh），进去是空串。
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
     * 进模式前的中文方案标识。进来时界面上的方案被临时换成 [RADICAL_LAYOUT_SCHEMA] 让键盘出 26 键，
     * 退出时靠它把界面上的方案还原回去（引擎本来就没切，不用还原）。
     */
    var schemaBeforeEnter: String = ""
        private set

    /** 进模式前是不是英文状态，退出时一并还原（拆字按键不进引擎，引擎的 ascii 状态一直没动）。 */
    var asciiModeBeforeEnter: Boolean = false
        private set

    /** 进模式前的方案名，退出时还原：模式期间界面上挂的是 [RADICAL_SCHEMA_NAME]。 */
    private var schemaNameBeforeEnter: String = ""

    /** 读音补填已经排了几次。一次 publish 发现读音没就绪算一次，最多 [READING_RETRY_LIMIT] 次。 */
    private var readingRetryAttempts: Int = 0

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
        // 记下进来时的方案、方案名和中英状态，退出时按它还原界面（见 [exit]）。
        val ui = service.uiState.value
        schemaBeforeEnter = ui.currentSchemaId
        asciiModeBeforeEnter = ui.isAsciiMode
        schemaNameBeforeEnter = ui.schemaName
        isActive = true
        currentCode = ""
        // 面板、浮层先收掉：挡着的时候下面这次换键盘的派发会被 KeyboardViewModel 当成「面板中」跳过，
        // 键盘留在原来那套布局上，关掉面板后用户看到的还是 14 键/九键。
        dismissTransientSurfaces()
        // 先换键盘再发候选：换键盘要等主线程真正派发下去才生效，候选那一帧不必等它。
        switchKeyboard(RADICAL_LAYOUT_SCHEMA, ascii = false)
        // 方案名跟着换成「拆字」：这一步要在换键盘之后写，否则会被上面那次 copy 覆盖掉。
        service.uiState.value = service.uiState.value.copy(schemaName = RADICAL_SCHEMA_NAME)
        refresh()
        return true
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
        currentCode = ""
        currentCandidates = emptyList()
        topDottedCode = null
        // 读音补填不用再排了：候选都没了，补上去也没地方显示。
        resetReadingRetry()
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
     * 追加一个字符并刷新候选：字母接进编码，撇号作为显式分词记号接进编码。
     * 非字母且不是撇号返回 false（交给调用方按别的键处理）；
     * 字母已经长到 [MAX_CODE_LENGTH] 时返回 true 但不接：多出来的按键算误触，吞掉就行。
     */
    fun handleCodeChar(ch: Char): Boolean {
        if (!isActive) return false
        if (ch == '\'') return appendSeparator()
        val lower = ch.lowercaseChar()
        if (lower !in 'a'..'z') return false
        // 屏幕键盘和实体键盘都可能送大写进来（按住 Shift），编码统一成小写。
        if (letterCount() >= MAX_CODE_LENGTH) return true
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
        if (letterCount() >= MAX_CODE_LENGTH) return true
        currentCode += "'"
        refresh()
        return true
    }

    /** 编码里已经打了多少个字母（不含撇号）；长度上限按字母数算。 */
    private fun letterCount(): Int = currentCode.count { it != '\'' }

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
     * 按用户原始编码 [rawCode] 查候选：查索引用去掉撇号的连写串（baishao），
     * 用户显式打了撇号（bai's）时把分段边界吻合的条目排前面，其余照旧去重、过字形过滤。
     */
    private fun query(rawCode: String): LookupResult {
        val code = rawCode.replace("'", "")
        if (code.isEmpty()) return LookupResult(emptyList(), null)
        val exact = RadicalIndex.lookup(code)
        val found = if (exact.isNotEmpty()) exact else RadicalIndex.lookupPrefix(code, PREFIX_QUERY_LIMIT)
        if (found.isEmpty()) return LookupResult(emptyList(), null)
        val ranked = rankRadicalEntries(
            found.map { RadicalCodedText(it.text, it.dottedCode) },
            rawCode,
        )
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
        val chosen = if (displayable.isEmpty()) texts else displayable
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
        // 读音表还没读完就别急：排一次延后补填（只补注释，不动编码和候选）。没要读音时什么都不排。
        if (wantReadings && !readingsReady) scheduleReadingRetry() else resetReadingRetry()
        // 输入串是用户实际按下的原始编码（含自己打的撇号）；编码栏显示串在用户没打撇号时
        // 按首选条目的真实部件边界自动补撇号（baishao → bai'shao），只用于显示、不参与查询。
        val displayPreedit = formatRadicalPreedit(currentCode, topDottedCode)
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
    }

    /**
     * 拆字模式期间把界面上的方案标识保持在 [RADICAL_LAYOUT_SCHEMA]（只在被别处改掉时重写一次）。
     * 中英状态不抢：那是引擎侧的权威状态，拆字模式下没人去动它（也不该为了拆字去改引擎）。
     */
    private fun ensureRadicalKeyboard() {
        val ui = service.uiState.value
        if (ui.currentSchemaId == RADICAL_LAYOUT_SCHEMA) return
        switchKeyboard(RADICAL_LAYOUT_SCHEMA, ui.isAsciiMode)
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
     * 排一次读音补填。与 [RadicalIndex] 的空闲释放计时器分开：这是主线程 Handler 上的一个补注释任务，
     * 不碰索引映射，也不和那张表的加载/释放共享计数。
     */
    private fun scheduleReadingRetry() {
        if (readingRetryAttempts >= READING_RETRY_LIMIT) return
        readingRetryAttempts++
        service.mainHandler.removeCallbacks(readingRetryRunnable)
        service.mainHandler.postDelayed(readingRetryRunnable, READING_RETRY_DELAY_MS)
    }

    private fun resetReadingRetry() {
        readingRetryAttempts = 0
        service.mainHandler.removeCallbacks(readingRetryRunnable)
    }

    /**
     * 读音表读完了，把那一帧缺的读音补上。
     *
     * 只改注释和展开页的注释：编码、候选、编码栏都是当时那一帧的，不重算也不回写。
     * 补填期间编码可能已经变过（用户接着按了键，新的一帧已经 publish 过）：那时候选对不上，
     * 直接放弃——新的那一帧自己会排补填。
     */
    private fun refillReadings() {
        if (!isActive) return
        val texts = currentCandidates
        if (texts.isEmpty()) return
        val current = service.candidateState.value
        if (!current.isRadicalLookup || current.candidates != texts) return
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
