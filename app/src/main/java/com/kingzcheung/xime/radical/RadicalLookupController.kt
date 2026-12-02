package com.kingzcheung.xime.radical

import android.content.Context
import com.kingzcheung.xime.rime.commentsFor
import com.kingzcheung.xime.service.CandidateState
import com.kingzcheung.xime.service.XimeInputMethodService
import com.kingzcheung.xime.settings.RadicalReadingPlace
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.util.FileLogger

/**
 * 前缀查询一次取多少条：一两个字母的前缀底下能挂大半张表，查的时候就得给上限，
 * 精确码（lookup）没有上限问题，只在前缀这条路上用得上。
 */
private const val PREFIX_QUERY_LIMIT = 30

/**
 * 编码最长这么多个字母。部件码再长也长不过十几个字母，超出的按键按误触处理：
 * 吞掉（不进 Rime），但不往编码上接。
 */
private const val MAX_CODE_LENGTH = 24

/**
 * 拆字输入模式的控制器（App 侧，不经 Rime）。
 *
 * 进入方式：工具栏的「拆字」。进入后键盘上打的字母累积成部件码（纯小写，如 baishao），
 * 每变一位就查一次 [RadicalIndex]，结果写进 [XimeInputMethodService.candidateState]，
 * 候选栏、展开页、点选都照常渲染和响应，与引擎给的候选共用一个口子。
 *
 * 为什么按键不进 Rime：拆字的码表是构建期生成的独立索引，Rime 里没有对应方案。
 * 切方案（setSchema）会牵动部署、用户词库、方案标识等一整套状态，为了一个临时查询去切不划算，
 * 切回来还容易留下残留；所以这一整段由 App 侧接管，引擎完全不知道发生过什么。
 *
 * 为什么上屏要另开一条路：候选不是引擎给的，[com.kingzcheung.xime.rime.RimeEngine] 里没有这条候选，
 * 调 selectCandidate 只会选到别的字（甚至越界）。选中的字直接走上屏接口，不进引擎的选词缓冲。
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

    /** 当前编码：纯小写字母串，进去是空串。 */
    var currentCode: String = ""
        private set

    /** 当前候选（已经去重，顺序就是屏上的顺序）。 */
    var currentCandidates: List<String> = emptyList()
        private set

    /**
     * 进模式前的中文方案标识。这一单不切方案，退出时不还原，留着给下一单（uU 前缀切方案）切回来。
     */
    var schemaBeforeEnter: String = ""
        private set

    /** 进模式前是不是英文状态，用途同 [schemaBeforeEnter]。 */
    var asciiModeBeforeEnter: Boolean = false
        private set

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
        // 记下进来时的方案和中英状态：这一单不切方案，所以退出时用不上；
        // 下一单做 uU 前缀切方案时，要靠它切回用户原来的方案。
        val ui = service.uiState.value
        schemaBeforeEnter = ui.currentSchemaId
        asciiModeBeforeEnter = ui.isAsciiMode
        isActive = true
        currentCode = ""
        refresh()
        return true
    }

    /**
     * 退出模式，清空编码和候选，把拆字占用的候选状态字段还回去。
     *
     * 索引的映射不在这里撤：它自己有 60 秒空闲回收（见 [RadicalIndex.scheduleReleaseIfIdle]），
     * 提前撤掉的话下一次进来又要重新映射一次，进来出去来回点会反复做这件不便宜的事。
     */
    fun exit() {
        if (!isActive) return
        isActive = false
        currentCode = ""
        currentCandidates = emptyList()
        service.candidateState.value = service.candidateState.value.copy(
            candidates = emptyList(),
            candidateComments = emptyList(),
            candidateActions = emptyList(),
            inputText = "",
            preeditText = "",
            isComposing = false,
            hasNextPage = false,
            hasPrevPage = false,
            isRadicalLookup = false,
        )
    }

    /**
     * 追加一个字母并刷新候选。非字母返回 false（交给调用方按别的键处理），
     * 编码已经长到 [MAX_CODE_LENGTH] 时返回 true 但不接：多出来的按键算误触，吞掉就行。
     */
    fun handleLetter(letter: Char): Boolean {
        if (!isActive) return false
        val lower = letter.lowercaseChar()
        if (lower !in 'a'..'z') return false
        // 屏幕键盘和实体键盘都可能送大写进来（按住 Shift），编码统一成小写。
        if (currentCode.length >= MAX_CODE_LENGTH) return true
        currentCode += lower
        refresh()
        return true
    }

    /**
     * 删掉编码最后一个字母并刷新。编码本来就空时返回 false：调用方据此退出模式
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
     */
    private fun refresh() {
        currentCandidates = if (currentCode.isEmpty()) emptyList() else query(currentCode)
        publish()
    }

    private fun query(code: String): List<String> {
        val exact = RadicalIndex.lookup(code)
        val found = if (exact.isNotEmpty()) exact else RadicalIndex.lookupPrefix(code, PREFIX_QUERY_LIMIT)
        if (found.isEmpty()) return emptyList()
        // 前缀会把更长的码一起带进来，同一个字可能既在精确段又在后面：按先到的位置去重，顺序不变。
        val seen = HashSet<String>(found.size * 2)
        val texts = ArrayList<String>(found.size)
        for (entry in found) {
            if (seen.add(entry.text)) texts += entry.text
        }
        return texts
    }

    /**
     * 把这一帧的编码和候选写进候选状态。
     *
     * 编码栏只写用户实际按下的部件码：以前前面挂一段前缀，是为了让读音那几处「看输入串开头」的判断继续生效，
     * 但那些接点全都挂在引擎返回结果之后，拆字不走引擎，根本没执行过；前缀唯一的作用只是让编码栏多出两个字母，
     * 所以去掉了。
     *
     * 读音由这里自己填：拆字注音开着、位置是「候选旁边」时，注释位放 [commentsFor] 给的读音；
     * 其余位置、开关关着都给空表。位置是候选行上方、展开页的那两处，界面自己按拼音那套画，不经注释这条通道。
     * 规则一律用现有函数（单字列全部读音、多音字进词不显示、查不到留空），这里不重写。
     *
     * 从当前状态 copy 而不是新建一个 [CandidateState]：与输入无关的字段（英文回删能力、
     * 引擎修订号、硬件高亮等）照旧，只把这一组候选会用到、不该残留的字段清掉。
     */
    private fun publish() {
        val next: CandidateState = service.candidateState.value.copy(
            candidates = currentCandidates,
            // 读音只走「候选旁边」这个位置；开关关着或位置在别处时注释位留空（拆字词典本来也没注释）。
            candidateComments = if (
                SettingsPreferences.radicalReading(service) &&
                SettingsPreferences.radicalReadingPlace(service) == RadicalReadingPlace.ROW
            ) commentsFor(service, currentCandidates) else emptyList(),
            // 候选不来自引擎，没有可映射的引擎索引，插件候选那一套也就没有位置。
            candidateActions = emptyList(),
            inputText = currentCode,
            preeditText = currentCode,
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
            expandedCandidates = emptyList(),
            expandedCandidateActions = emptyList(),
            expandedCandidatesLoaded = false,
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
}
