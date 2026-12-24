package com.kingzcheung.xime.settings

import com.kingzcheung.xime.tapmodel.tapFieldPositions
import com.kingzcheung.xime.tapmodel.tapLayoutFingerprint

/**
 * 这套布局的**来源**：[CustomKeyboardLayout.source] 里记着的那一套。
 *
 * 内置排列、旧版本存下的布局、从空白新建却没记来源的，来源都是它自己——空串就是「我就是基础」。来源那一套
 * 被删掉、或者认不出来时也退回它自己，否则一套布局会因为别人消失而彻底不参与学习。
 *
 * 为什么不一路追到根：来源只需要回答「按哪套的标准排布算位置」，而那一套自己记的是谁并不影响这次查询。
 * 追下去只在链条很深时多绕几步，还会把「来源记错了」这种问题藏起来。复制入口通过 [rootCopySource] 把根来源
 * 一路传下去（预设或基础布局的副本仍记着那份根来源），常规链条只有一层；若用户在「学习来源」里手动指到
 * 某个中间自建布局，位置表就以那一次查询的来源行快照为准，仍只查一层。
 */
fun tapFieldSource(layout: InputLayout): InputLayout {
    val stored = CustomKeyboardLayouts.find(layout.id)?.source.orEmpty().trim()
    if (stored.isEmpty() || stored == layout.id) return layout
    // 自建布局、内置字母排列：拿它自己那份布局对象去解析，合并与否决定它的形态。
    CustomKeyboardLayouts.find(stored)?.let { return InputProfiles.resolveLayout(stored, it) }
    val resolved = InputProfiles.resolveLayout(stored)
    // 认不出的 id 会被解析成「名字就是 id 的合并布局」；内置的合并键盘都有中文名（14 键、18 键这类的），
    // 所以那种形状只可能是那一套已经不在了。这时退回它自己，不让一套布局因为别人被删而彻底不参加学习。
    val unknown = resolved.kind == LayoutKind.MERGED && resolved.displayName == stored
    return if (unknown) layout else resolved
}

/**
 * 复制布局时新布局该记的来源：继承被复制布局的根来源；它自己本来就是根（内置排列、预设、旧布局）时记它自己的 id。
 *
 * 位置号是「来源标准行里字母的行优先序号」，所以来源必须是排布不变的那一份基准。如果每次复制都记被复制的那一套自己，
 * 第二代复制会拿第一代已经改过序或合并过的行去编位置号，同一份排布换个副本就会漂到别的号上。复制入口统一走这里，
 * 第 2 代、第 3 代副本永远指着同一份根来源。
 */
fun rootCopySource(layout: CustomKeyboardLayout): String = layout.source.trim().ifBlank { layout.id }

/**
 * 这套键盘的位置号表：代表字母 → 位置号（一颗键一个位置）。
 *
 * 位置号是这颗键的**第一个字母在来源那套的标准排布里是第几颗**，从 0 起（见 [tapFieldPositions]）。字母只
 * 用来查位置，不是身份：同一个字母在两种排列里落在不同的物理键上时，各按各的来源算，位置号指向的仍是
 * 手指实际按的那一颗。
 *
 * 于是改字母排列、合并两颗键，位置号都不会跟着当前键数移位：二十六键合并两颗之后，合并后的那颗键仍是它
 * 第一个字母在标准排布里的位置，被合并掉的那个字母的位置就空着，后面的键一位都不动。
 *
 * 来源那套自己可能是合并布局——十四键的来源是十四键时，标准排布就是它合并后的样子，按它的键数算位置，
 * 合并键取组里第一个字母去查。所以位置数的上限是来源那套的键数（二十六、十四、十七），不是当前布局的。
 *
 * 查不到的字母（当前布局有、来源里没有）就没有位置，那颗键既不判也不记：宁可少一颗，也不拿一个猜出来的
 * 号把数据记到别的键上。
 *
 * 普通自建布局按来源那套的标准行字母查号：来源是内置排列、合并键盘或另一套自建布局时，各按那一套当前的行
 * 快照算。带侧栏模板的布局（ClearFlow 这类五排外框）不同：位置号直接锚到模板默认字母行的固定槽号（
 * [LetterFrameTemplate.defaultLetterRows]），同一个 `kb/clearflow` 根下位置表恒为这 26 个固定槽位号。
 * 合并格的代表字母在模板默认行里对应它自己的槽号，未出现的字母槽留空，与 QWERTY 合并布局「位置空着不缩号」
 * 的原则一致；即使按原预设 ID 覆盖存档把字母顺序改掉、合并了字母，或手动把来源指到某个改过字母序的侧栏
 * 布局，位置号也不会重新编号。
 *
 * **取舍**：只存一句来源，不存每颗键的编号，靠字母去查，换来的是编辑器不用维护一份编号表、方案与语言换了
 * 也不用跟着改。代价是来源记错了，学到的数据就会挂到另一套上——这是设计上换来的简单，不是遗漏。
 *
 * 键盘侧（[com.kingzcheung.xime.ui.keyboard.LetterGeometry] 的键表）与学习情况页读的是同一个函数，
 * 两边的号才不会差一位。
 */
fun tapFieldSourcePositions(profile: InputProfile): Map<Char, Int> {
    val source = tapFieldSource(profile.layout)
    val sourceCustom = CustomKeyboardLayouts.find(source.id)
    if (sourceCustom?.frame?.hasSideRails == true) return tapFieldPositions(sourceCustom.frame.defaultLetterRows)
    return tapFieldPositions(KeysConfigHelper.previewKeyRows(source, profile.language))
}

/** 来源那套对应的落点根与槽位数；两者由同一个判断给出，保证有根就有槽、没槽就没根。 */
private data class TapFieldShape(val rootId: String?, val slots: Int)

private fun tapFieldShape(profile: InputProfile): TapFieldShape {
    val source = tapFieldSource(profile.layout)
    val sourceCustom = CustomKeyboardLayouts.find(source.id)
    val frame = sourceCustom?.frame
    return when {
        source.id == InputLayout.MERGED14.id -> TapFieldShape("kb/14", 14)
        source.id == InputLayout.MERGED17.id -> TapFieldShape("kb/17", 17)
        // 带侧栏模板的布局即使被合并键或按预设 ID 覆盖存档、形态算成合并键，根与槽位仍由模板决定。
        frame?.hasSideRails == true -> TapFieldShape(frame.tapRootId, frame.tapSlotCount)
        source.kind == LayoutKind.ALPHABETIC -> TapFieldShape(
            frame?.tapRootId ?: LetterFrameTemplate.STANDARD_ROWS.tapRootId,
            frame?.tapSlotCount ?: LetterFrameTemplate.STANDARD_ROWS.tapSlotCount,
        )
        else -> TapFieldShape(null, 0)
    }
}

/**
 * 这套键盘的落点根标识：与槽位数分开，根由来源选哪套模板决定。
 *
 * 二十六键与蜂窝共 `kb/26`（Typewise 早就按这个根学过数据，暂不迁移）；十四键 `kb/14`、十七键 `kb/17`；
 * ClearFlow 用自己的 `kb/clearflow`——它的字母位置和 QWERTY 不同，学到的落点不能混进 26 键那一节。
 * 同一形态的任何语言、任何方案都是同一个根：它只回答「这一下按的是哪颗键」，方案这一层不该是门槛。
 * 不接的形态（九键、手写、笔画、假名、数字键盘、非侧栏模板的合并键布局等）没有根。
 */
internal fun tapFieldRootId(profile: InputProfile): String? = tapFieldShape(profile).rootId

/**
 * 这套键盘有几个位置（26 / 14 / 17），按**来源**那套的形态算，与当前布局自己合并了几颗无关。
 *
 * 槽位数等于来源那套的键数（字母模板的槽位数见 [LetterFrameTemplate.tapSlotCount]，单字母形态均为 26），
 * 当前布局合并掉几颗之后，空出来的位置留着零，绝不让槽位跟着当前键数缩。
 *
 * 带侧栏模板的布局在形态判断之前按模板返回槽位数（ClearFlow 为 26），所以即使它合并了字母或被同名
 * 覆盖存档、形态会算成合并键，槽位数与 [tapFieldRootId] 的根仍配套。每条分支的槽位数都大于零时才有根，
 * 没有根时为 0，保证「[tapFieldFingerprint] 非空」与「[tapFieldSlots] 大于零」始终等价。
 *
 * 不接的形态——九键、手写、笔画、日文假名、数字键盘、十八键、乱序十七，以及来源不是这三种形态的自建布局
 * ——给 0：没有这一套位置可言。
 */
fun tapFieldSlots(profile: InputProfile): Int = tapFieldShape(profile).slots

/**
 * 这套键盘的落点数据存在哪一节：根标识来自 [tapFieldRootId]（`kb/26`、`kb/14`、`kb/17`、`kb/clearflow`），
 * 没有根就没有节——与 [tapFieldSlots] 判的是同一批形态，两个判断不可能互相打架。
 *
 * 键盘侧（决定接不接按键、读写哪一节）与设置里的学习情况页（决定这一页能不能用、看哪一节）读的都是这里。
 */
fun tapFieldFingerprint(profile: InputProfile): String? =
    tapFieldRootId(profile)?.let(::tapLayoutFingerprint)

/** 这套键盘算不算这三类：位置数大于零就算，与 [tapFieldFingerprint] 判的是同一件事。 */
fun tapFieldSupported(profile: InputProfile): Boolean = tapFieldSlots(profile) > 0
