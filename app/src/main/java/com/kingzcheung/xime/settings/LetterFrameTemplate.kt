package com.kingzcheung.xime.settings

/** 键盘左右两侧的功能栏。 */
enum class RailSide { LEFT, RIGHT }

/** 侧栏槽位承担的角色；图标、颜色与文案留给渲染层和主题决定。 */
enum class RailKeyRole { SHIFT, LANGUAGE, SPACE, SYMBOL_PANEL, BACKSPACE, ENTER }

/**
 * 侧栏里的一个槽位：[rowSpan] 是它沿竖直方向占的排数。
 * [letterSurface] 表示键帽按字母键的表面样式处理：ClearFlow 的两个 SPACE 是竖向拇指键，键帽上显示「拼音」，
 * 具体颜色由主题层决定。
 */
data class RailSlot(val role: RailKeyRole, val rowSpan: Int, val letterSurface: Boolean = false)

/** 外框里固定的非字母锚点键帽：第 [rowIndex] 排、从中央区第 [startColumn] 格起占一格，显示 [text]。 */
data class FrameAnchor(val rowIndex: Int, val startColumn: Int, val text: String)

/** 把若干行字母串拆成每格一个字符的行。 */
private fun rowsOf(vararg rows: String): List<List<String>> = rows.map { row -> row.map(Char::toString) }

/** 标准三排的编辑器基准行：带备用空位 `_`（10/10/7），和旧的「恢复原位」结果一致。 */
private val STANDARD_EDITOR_RESET_ROWS = rowsOf("qwertyuiop", "asdfghjkl_", "zxcvbnm")

/**
 * 键盘字母区的外框模板：字母排数、备用空位与侧键调宽等能力、默认字母排布、落点校准根，
 * 以及渲染与默认高度共用的几何描述都在这里，取代原来散落在调用点上的形状猜测。
 *
 * 模板只描述「框」；字母怎么排、合不合并由 [CustomKeyboardLayout] 的行决定。
 */
enum class LetterFrameTemplate(
    /** 存进布局 JSON 与皮肤包里的稳定标识；改它等于换一套模板，旧数据认不回来。 */
    val storageId: String,
    /** 能否在字母排里放一个备用空位 `_` 或分号 `;`（只有标准三排有这一格）。 */
    val supportsSpareSlot: Boolean,
    /** Shift / 退格能否按行宽单独调宽（只有标准三排的 10 格框有它们的位置）。 */
    val supportsRowSideKeyWidths: Boolean,
    /** 角标与上滑是否按 QWERTY 的物理位置查参考行；不按时角标跟字母自己走。 */
    val usesPhysicalPositionHints: Boolean,
    /** 模板默认的字母排布，每格一个字符；供「恢复原位」、改位判定与落点位置表当基准。 */
    val defaultLetterRows: List<List<String>>,
    /** 落点校准的根标识，与槽位数解耦（见 [tapSlotCount]）。 */
    val tapRootId: String,
    /** 单字母 ALPHABETIC 形态的槽位数，按来源那套的标准排布算。 */
    val tapSlotCount: Int,
    /** 中央字母区的列数（按单位键宽计）。 */
    val centralColumns: Int,
    /** 左侧功能栏宽度（单位键宽）；没有侧栏为 0。 */
    val leftRailWidthUnits: Float,
    /** 右侧功能栏宽度（单位键宽）；没有侧栏为 0。 */
    val rightRailWidthUnits: Float,
    /** 是否带底部控制行；ClearFlow 的空格在两侧栏里，没有独立的底部控制行。 */
    val hasBottomControlRow: Boolean,
    /** 两侧功能栏的槽位表，按侧别给；没有侧栏的模板为空表。 */
    private val railSlotTable: Map<RailSide, List<RailSlot>> = emptyMap(),
    /** 四角固定的非字母锚点键帽；只有带锚点的模板非空。 */
    val anchors: List<FrameAnchor> = emptyList(),
) {
    /** 标准三排 QWERTY 底板：支持备用空位与分号、侧键调宽，角标按 QWERTY 物理位置查。 */
    STANDARD_ROWS(
        "standard", true, true, true,
        rowsOf("qwertyuiop", "asdfghjkl", "zxcvbnm"), "kb/26", 26, 10, 0f, 0f, true,
    ),

    /**
     * Typewise 四排蜂窝：不支持备用空位、侧键调宽，角标跟字母自己走。
     *
     * 落点根**刻意**保持 `kb/26`、暂不改 `kb/honeycomb`：Typewise 已经按 `kb/26` 学过一段数据，
     * 换根等于把用户已有的落点丢掉。它的字母位置与标准 26 键不同，但这是先前就存在的混用，不在本单迁移。
     */
    HONEYCOMB(
        "honeycomb", false, false, false,
        rowsOf("wetyio", "qsrgukp", "adfhjl", "zxcvbnm"), "kb/26", 26, 7, 0f, 0f, true,
    ),

    /**
     * ClearFlow 五排 4-6-6-6-4：中央 6 列，左右各 1 列功能栏，四角 `! ? , .` 四个锚点。
     * 字母行不能有 `_` 与 `;`，所以没有备用空位与分号开关；空格在两侧栏里，没有底部控制行。
     * 落点根与 `kb/26` 分家：ClearFlow 的字母位置和 QWERTY 不同，学到的落点不能混进 26 键那一节。
     */
    CLEARFLOW_GRID(
        "clearflow", false, false, false,
        rowsOf("qwcj", "yohevu", "xrtalb", "fsindz", "pmgk"), "kb/clearflow", 26, 6, 1f, 1f, false,
        mapOf(
            RailSide.LEFT to listOf(
                RailSlot(RailKeyRole.SHIFT, 1),
                RailSlot(RailKeyRole.LANGUAGE, 1),
                RailSlot(RailKeyRole.SPACE, 2, letterSurface = true),
                RailSlot(RailKeyRole.SYMBOL_PANEL, 1),
            ),
            RailSide.RIGHT to listOf(
                RailSlot(RailKeyRole.BACKSPACE, 2),
                RailSlot(RailKeyRole.SPACE, 2, letterSurface = true),
                RailSlot(RailKeyRole.ENTER, 1),
            ),
        ),
        listOf(
            FrameAnchor(0, 0, "!"),
            FrameAnchor(0, 5, "?"),
            FrameAnchor(4, 0, ","),
            FrameAnchor(4, 5, "."),
        ),
    );

    init {
        for ((side, slots) in railSlotTable) {
            require(slots.sumOf { it.rowSpan } == letterRowCount) {
                "侧栏 $side 的槽位排数合计必须等于字母排数 $letterRowCount"
            }
        }
    }

    /** 字母区排数（三、四、五）；底部控制行不算在字母排里。 */
    val letterRowCount: Int get() = defaultLetterRows.size

    /** 键区总宽度（单位键宽）：左侧栏 + 中央字母区 + 右侧栏。 */
    val bodyColumns: Float get() = leftRailWidthUnits + centralColumns + rightRailWidthUnits

    /** 键区总高度（排）：字母排加上底部控制行（若有）。 */
    val bodyRowUnits: Float get() = letterRowCount + if (hasBottomControlRow) 1f else 0f

    /** 左右两侧是否带功能栏；ClearFlow 五排这类外框模板为 true，标准三排、蜂窝等无侧栏模板为 false。 */
    val hasSideRails: Boolean get() = railSlotTable.isNotEmpty()

    /** 某一侧的功能栏槽位，自上而下；没有侧栏的模板为空表。 */
    fun railSlots(side: RailSide): List<RailSlot> = railSlotTable[side].orEmpty()

    /**
     * 「恢复原位」用的编辑器基准行：标准三排含备用空位 `_`（与旧恢复结果一致，编辑时 `withSpareSlot` 也不会临时补位），
     * 其余模板用各自的默认字母行。
     */
    val editorResetRows: List<List<String>>
        get() = when (this) {
            STANDARD_ROWS -> STANDARD_EDITOR_RESET_ROWS
            HONEYCOMB, CLEARFLOW_GRID -> defaultLetterRows
        }

    /**
     * 这套模板能否接受这样一组字母行：[idAllowed] 由调用方判断（内置排列或自建布局 id），
     * 模板把它与自己的行预算、格内字符与 26 字母全集规则合并判定。
     */
    fun isValidRows(rows: List<List<String>>, idAllowed: Boolean): Boolean {
        if (!idAllowed) return false
        return when (this) {
            STANDARD_ROWS -> {
                val cells = rows.flatten()
                val hasExtraSlot = cells.any { it == EMPTY_SLOT || it == ";" }
                val hasSemicolon = rows.any { ";" in it }
                rows.map { row -> row.sumOf { it.length } } == (if (hasExtraSlot) listOf(10, 10, 7) else listOf(10, 9, 7)) &&
                    cells.count { it == EMPTY_SLOT || it == ";" } <= 1 &&
                    cells.all { it == EMPTY_SLOT || it == ";" || it.length in 1..2 && it.all { c -> c in 'a'..'z' } } &&
                    cells.joinToString("").toSet() == (('a'..'z').toSet() +
                        (if (hasSemicolon) setOf(';') else emptySet()) +
                        (if (EMPTY_SLOT in cells) setOf('_') else emptySet()))
            }
            HONEYCOMB -> rows.map { it.size } == HONEYCOMB_ROW_SHAPES &&
                rows.flatten().all { it.length == 1 && it[0] in 'a'..'z' } &&
                rows.flatten().joinToString("").toSet() == ('a'..'z').toSet()
            CLEARFLOW_GRID -> {
                if (rows.size != CLEARFLOW_ROW_BUDGET.size || rows.any { it.isEmpty() }) return false
                val cells = rows.flatten()
                val allowedCell = cells.all { it.length in 1..2 && it.all { c -> c in 'a'..'z' } }
                val letters = cells.joinToString("")
                allowedCell &&
                    rows.map { row -> row.sumOf { it.length } } == CLEARFLOW_ROW_BUDGET &&
                    letters.length == 26 && letters.toSet() == ('a'..'z').toSet()
            }
        }
    }

    companion object {
        /** 标准三排与蜂窝等模板不允许进字母行的备用空位占位符。 */
        private const val EMPTY_SLOT = "_"
        /** ClearFlow 五排每排的字母占位预算（合并键按字母数占位）。 */
        private val CLEARFLOW_ROW_BUDGET = listOf(4, 6, 6, 6, 4)
        /** Typewise 蜂窝各行格数（6/7/6/7）；与 [CustomKeyboardLayout.HONEYCOMB_ROWS] 同值。 */
        val HONEYCOMB_ROW_SHAPES = listOf(6, 7, 6, 7)

        /** 按存储标识找模板；认不出来返回 null，由调用方决定退回行形状推断。 */
        fun fromStorageIdOrNull(id: String): LetterFrameTemplate? = entries.firstOrNull { it.storageId == id }

        /**
         * 旧布局没有模板标识时按行形状推断：四排 6/7/6/7 认作蜂窝，其余都是标准三排。
         * 这里不引用 [CustomKeyboardLayout] 的常量，避免两个伴生对象互相初始化。
         */
        fun inferLegacy(rows: List<List<String>>): LetterFrameTemplate =
            if (rows.map { it.size } == HONEYCOMB_ROW_SHAPES) HONEYCOMB else STANDARD_ROWS
    }
}
