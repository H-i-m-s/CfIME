package com.kingzcheung.xime.settings

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 外框模板与 ClearFlow 五排预设的纯 JVM 契约：
 * 1. 模板自带的几何描述、侧栏槽位与四角锚点；
 * 2. ClearFlow 的行预算 4-6-6-6-4、合并/拆分/交换、角标手势与旧模板兼容；
 * 3. 布局 JSON 第五版与皮肤包导出/导入对模板标识与来源的保留。
 */
class LetterFrameTemplateTest {

    private val customId = "custom_pinyin_" + "0123456789abcdef0123456789abcdef"

    private fun layoutJson(
        version: Int,
        id: String,
        name: String,
        rows: String,
        extra: JSONObject.() -> Unit = {},
    ): String = JSONArray().put(
        JSONObject()
            .put("formatVersion", version)
            .put("id", id)
            .put("name", name)
            .put("rows", rows)
            .apply(extra),
    ).toString()

    private fun rowsSpec(rows: List<List<String>>) = rows.joinToString("/") { it.joinToString(",") }

    @Test
    fun clearFlowPresetCarriesItsFrameGeometryAndAnchors() {
        val preset = ClearFlowLayout.preset
        assertTrue(preset.valid())
        assertEquals(ClearFlowLayout.ID, preset.id)
        assertEquals("ClearFlow", preset.name)
        assertEquals("clearflow", preset.frameId)
        assertEquals(LetterFrameTemplate.CLEARFLOW_GRID, preset.frame)
        assertFalse(preset.honeycomb)
        assertFalse(preset.redMoved)
        assertEquals(
            listOf("qwcj", "yohevu", "xrtalb", "fsindz", "pmgk"),
            preset.rows.map { it.joinToString("") },
        )
        assertEquals(listOf(4, 6, 6, 6, 4), preset.rows.map { row -> row.sumOf { it.length } })
        assertEquals(26, preset.rows.flatten().joinToString("").length)
        assertEquals(('a'..'z').toSet(), preset.rows.flatten().joinToString("").toSet())
        assertTrue(preset.mergedGroups.isEmpty())
        assertTrue(preset.movedLetters().isEmpty())
        // ClearFlow 的编辑器基准行就是五排默认字母行，包成带合法 id 的布局仍合法。
        assertEquals(preset.frame.editorResetRows, preset.frame.defaultLetterRows)
        assertTrue(preset.copy(rows = preset.frame.editorResetRows).valid())

        val frame = preset.frame
        assertEquals(5, frame.letterRowCount)
        assertEquals(6, frame.centralColumns)
        assertEquals(1f, frame.leftRailWidthUnits, 0f)
        assertEquals(1f, frame.rightRailWidthUnits, 0f)
        assertEquals(8f, frame.bodyColumns, 0f)
        assertFalse(frame.hasBottomControlRow)
        assertEquals(5f, frame.bodyRowUnits, 0f)
        assertEquals("kb/clearflow", frame.tapRootId)
        assertEquals(26, frame.tapSlotCount)
        assertFalse(frame.supportsSpareSlot)
        assertFalse(frame.supportsRowSideKeyWidths)
        assertFalse(frame.usesPhysicalPositionHints)

        assertEquals(
            listOf(
                FrameAnchor(0, 0, "!"),
                FrameAnchor(0, 5, "?"),
                FrameAnchor(4, 0, ","),
                FrameAnchor(4, 5, "."),
            ),
            frame.anchors,
        )

        val left = frame.railSlots(RailSide.LEFT)
        val right = frame.railSlots(RailSide.RIGHT)
        assertEquals(
            listOf(RailKeyRole.SHIFT, RailKeyRole.LANGUAGE, RailKeyRole.SPACE, RailKeyRole.SYMBOL_PANEL),
            left.map { it.role },
        )
        assertEquals(listOf(1, 1, 2, 1), left.map { it.rowSpan })
        assertEquals(5, left.sumOf { it.rowSpan })
        assertEquals(listOf(RailKeyRole.BACKSPACE, RailKeyRole.SPACE, RailKeyRole.ENTER), right.map { it.role })
        assertEquals(listOf(2, 2, 1), right.map { it.rowSpan })
        assertEquals(5, right.sumOf { it.rowSpan })
        // 双空格是两条竖向拇指键：两枚 SPACE 都在，且按字母键的表面样式画。
        assertEquals(2, (left + right).count { it.role == RailKeyRole.SPACE })
        assertTrue((left + right).filter { it.role == RailKeyRole.SPACE }.all { it.letterSurface })
        assertEquals(1, left.count { it.letterSurface })
        assertEquals(1, right.count { it.letterSurface })
    }

    @Test
    fun standardAndHoneycombKeepTheirOldCapabilities() {
        val standard = LetterFrameTemplate.STANDARD_ROWS
        assertEquals("standard", standard.storageId)
        assertEquals(3, standard.letterRowCount)
        assertTrue(standard.supportsSpareSlot)
        assertTrue(standard.supportsRowSideKeyWidths)
        assertTrue(standard.usesPhysicalPositionHints)
        assertTrue(standard.hasBottomControlRow)
        assertEquals(10, standard.centralColumns)
        assertEquals(10f, standard.bodyColumns, 0f)
        assertEquals(4f, standard.bodyRowUnits, 0f)
        assertEquals("kb/26", standard.tapRootId)
        assertEquals(26, standard.tapSlotCount)
        assertTrue(standard.railSlots(RailSide.LEFT).isEmpty())
        assertTrue(standard.railSlots(RailSide.RIGHT).isEmpty())
        assertTrue(standard.anchors.isEmpty())
        assertEquals(
            listOf("qwertyuiop", "asdfghjkl", "zxcvbnm"),
            standard.defaultLetterRows.map { it.joinToString("") },
        )
        // 恢复原位仍回到带备用空位的标准三排（与旧按钮字面一致，10/10/7）。
        val reset = standard.editorResetRows
        assertEquals(listOf("qwertyuiop", "asdfghjkl_", "zxcvbnm"), reset.map { it.joinToString("") })
        assertTrue(reset.any { "_" in it })
        assertEquals(listOf(10, 10, 7), reset.map { row -> row.sumOf { it.length } })
        assertTrue(CustomKeyboardLayout.fresh().copy(rows = reset).valid())

        val honeycomb = LetterFrameTemplate.HONEYCOMB
        assertEquals("honeycomb", honeycomb.storageId)
        assertEquals(4, honeycomb.letterRowCount)
        assertFalse(honeycomb.supportsSpareSlot)
        assertFalse(honeycomb.supportsRowSideKeyWidths)
        assertFalse(honeycomb.usesPhysicalPositionHints)
        assertTrue(honeycomb.hasBottomControlRow)
        assertEquals(7, honeycomb.centralColumns)
        assertEquals(7f, honeycomb.bodyColumns, 0f)
        assertEquals(5f, honeycomb.bodyRowUnits, 0f)
        // 蜂窝刻意沿用 kb/26 根，不迁移已有落点数据。
        assertEquals("kb/26", honeycomb.tapRootId)
        assertEquals(26, honeycomb.tapSlotCount)
        assertTrue(honeycomb.railSlots(RailSide.LEFT).isEmpty())
        assertTrue(honeycomb.anchors.isEmpty())
        assertEquals(
            listOf("wetyio", "qsrgukp", "adfhjl", "zxcvbnm"),
            honeycomb.defaultLetterRows.map { it.joinToString("") },
        )
        assertEquals(honeycomb.defaultLetterRows, honeycomb.editorResetRows)

        assertEquals(standard, LetterFrameTemplate.fromStorageIdOrNull("standard"))
        assertEquals(honeycomb, LetterFrameTemplate.fromStorageIdOrNull("honeycomb"))
        assertEquals(LetterFrameTemplate.CLEARFLOW_GRID, LetterFrameTemplate.fromStorageIdOrNull("clearflow"))
        assertNull(LetterFrameTemplate.fromStorageIdOrNull("unknown"))
        assertEquals(honeycomb, LetterFrameTemplate.inferLegacy(TypewiseLayout.rows))
        assertEquals(standard, LetterFrameTemplate.inferLegacy(CustomKeyboardLayout.BASE.map { it.map(Char::toString) }))
    }

    @Test
    fun existingBuiltinLayoutsKeepTheirFrameIdentityAndBehaviour() {
        val qwjrtk = QwjrtkLayout.preset
        assertEquals("standard", qwjrtk.frameId)
        assertFalse(qwjrtk.honeycomb)
        assertTrue(qwjrtk.valid())
        assertTrue(qwjrtk.movedLetters().isNotEmpty())

        val colemak = ColemakLayout.preset
        assertEquals("standard", colemak.frameId)
        assertFalse(colemak.honeycomb)
        assertTrue(colemak.valid())

        val cyletix = Cyletix10Layout.preset
        assertEquals("standard", cyletix.frameId)
        assertFalse(cyletix.honeycomb)
        assertTrue(cyletix.valid())

        val typewise = TypewiseLayout.preset
        assertEquals("honeycomb", typewise.frameId)
        assertEquals(LetterFrameTemplate.HONEYCOMB, typewise.frame)
        assertTrue(typewise.honeycomb)
        assertTrue(typewise.valid())
        assertTrue(honeycomb.movedLetters().isEmpty())

        assertEquals("standard", CustomKeyboardLayout.fresh().frameId)
        assertEquals("standard", CustomKeyboardLayout.fresh().frame.storageId)
    }

    @Test
    fun rootCopySourceKeepsTheOriginalRootAcrossGenerations() {
        val preset = ClearFlowLayout.preset
        // 预设本身没有来源：复制时记它自己的 id。
        assertEquals(ClearFlowLayout.ID, rootCopySource(preset))
        // 第一代副本记着预设；再次复制时仍继承预设，而不是记第一代副本的 id。
        val first = preset.merge("q").copy(id = customId, source = rootCopySource(preset))
        assertEquals(ClearFlowLayout.ID, first.source)
        assertEquals(ClearFlowLayout.ID, rootCopySource(first))
        val second = first.copy(id = "custom_pinyin_" + "f".repeat(32))
        assertEquals(ClearFlowLayout.ID, rootCopySource(second))
        // 自建布局来源为空或只有空白时回退自己的 id；手动指定的来源经 trim 后保留。
        val standalone = CustomKeyboardLayout.fresh()
        assertEquals(standalone.id, rootCopySource(standalone))
        assertEquals(standalone.id, rootCopySource(standalone.copy(source = "   ")))
        assertEquals(second.id, rootCopySource(first.copy(source = "  ${second.id}  ")))
    }

    @Test
    fun newCopyDraftOfCopiesClearFlowWithRootTemplateAndUniqueName() {
        val preset = ClearFlowLayout.preset
        val copy = newCopyDraftOf(preset)
        assertNotEquals(preset.id, copy.id)
        assertTrue(copy.id.matches(Regex("custom_pinyin_[a-f0-9]{32}")))
        assertEquals("clearflow", copy.frameId)
        assertEquals(LetterFrameTemplate.CLEARFLOW_GRID, copy.frame)
        assertEquals(ClearFlowLayout.ID, copy.source)
        assertEquals(preset.rows, copy.rows)
        assertEquals(preset.widths, copy.widths)
        assertTrue(copy.valid())
        assertEquals("ClearFlow 副本", copy.name)

        // 已经是衍生的布局再复制，来源仍指向 ClearFlow 根而不是衍生布局自己。
        val derived = preset.merge("q").copy(id = customId, name = "ClearFlow 衍生", source = ClearFlowLayout.ID)
        val secondCopy = newCopyDraftOf(derived)
        assertNotEquals(derived.id, secondCopy.id)
        assertEquals("clearflow", secondCopy.frameId)
        assertEquals(ClearFlowLayout.ID, secondCopy.source)
        assertEquals(derived.rows, secondCopy.rows)
        assertTrue(secondCopy.valid())

        // 重名时递增后缀，长度不超过 32。
        val secondName = newCopyDraftOf(preset, usedNames = setOf("ClearFlow 副本"))
        assertEquals("ClearFlow 副本 2", secondName.name)
        val thirdName = newCopyDraftOf(preset, usedNames = setOf("ClearFlow 副本", "ClearFlow 副本 2"))
        assertEquals("ClearFlow 副本 3", thirdName.name)
        assertTrue(thirdName.name.length <= 32)

        val long = preset.copy(name = "很长的布局名称".repeat(6))
        val longBase = long.name.take(27) + " 副本"
        val longCopy = newCopyDraftOf(long, usedNames = setOf(longBase, long.name.take(25) + " 副本 2"))
        assertTrue(longCopy.name.length <= 32)
        assertTrue(longCopy.name.endsWith(" 副本 3"))
        assertEquals("clearflow", longCopy.frameId)
        assertEquals(ClearFlowLayout.ID, longCopy.source)
    }

    @Test
    fun clearFlowGesturesKeepSwipesWithTheirOwnLetters() {
        val preset = ClearFlowLayout.preset
        val plain = preset.gestures(emptyMap())
        assertEquals(26, plain.size)
        for (key in preset.rows.flatten()) {
            assertEquals(key, plain.getValue(key).tap?.value)
            assertNull(plain.getValue(key).swipeUp)
        }

        val qLongPress = LongPressConfig("bubble", listOf(GestureDef(label = "Q", value = "Q")))
        val base = mapOf(
            "q" to KeyGestureConfig(
                swipeUp = GestureDef(label = "1", value = "1"),
                longPress = qLongPress,
            ),
            "j" to KeyGestureConfig(swipeUp = GestureDef(label = "7", value = "7")),
        )
        val gestures = preset.gestures(base)
        assertEquals(26, preset.rows.flatten().count { it in gestures })
        // 角标跟字母自身走：ClearFlow 没有 QWERTY 物理位置可查，不碰任何参考行。
        assertEquals("1", gestures.getValue("q").swipeUp?.label)
        assertEquals("7", gestures.getValue("j").swipeUp?.label)
        assertEquals("q", gestures.getValue("q").tap?.value)
        assertEquals(qLongPress, gestures.getValue("q").longPress)
        assertNull(gestures.getValue("c").swipeUp)
    }

    @Test
    fun clearFlowMergedKeysKeepRowBudgetsAndAllowOnlyEqualWidthCrossRowSwaps() {
        val preset = ClearFlowLayout.preset
        val merged = preset.merge("q")
        assertEquals("qw", merged.rows[0][0])
        assertEquals(listOf("qw"), merged.mergedGroups)
        assertEquals(listOf(4, 6, 6, 6, 4), merged.rows.map { row -> row.sumOf { it.length } })
        assertTrue(merged.valid())
        assertTrue(merged.movedLetters().isEmpty())
        assertEquals(4, merged.rows[0].size)
        assertEquals(preset, merged.split("qw"))

        // 同排内合并键与单字母交换：行预算不变。
        val withinRow = merged.swap("qw", "c")
        assertTrue(withinRow.valid())
        assertEquals(listOf(4, 6, 6, 6, 4), withinRow.rows.map { row -> row.sumOf { it.length } })

        // 跨行交换两个单字母：行长不变；相对默认排布挪了位置的两个字母都被标出。
        val swapped = preset.swap("q", "y")
        assertTrue(swapped.valid())
        assertEquals("ywcj", swapped.rows[0].joinToString(""))
        assertEquals("qohevu", swapped.rows[1].joinToString(""))
        assertEquals(listOf(4, 6, 6, 6, 4), swapped.rows.map { row -> row.sumOf { it.length } })
        assertEquals(setOf('q', 'y'), swapped.movedLetters())

        // 跨行交换 2 字母合并格与 1 字母单格：拒绝，保护每排预算。
        val rejected = merged.swap("qw", "y")
        assertSame(merged, rejected)

        // 不支持备用空位模板：空位与分号开关都不动行。
        assertSame(preset, preset.withSpareSlot())
        assertSame(preset, preset.setSemicolonEnabled(true))
        assertSame(preset, preset.setSemicolonEnabled(false))
        assertSame(merged, merged.withSpareSlot())
        assertSame(merged, merged.setSemicolonEnabled(true))
    }

    @Test
    fun standardShapeRulesRemainEquivalent() {
        val base = CustomKeyboardLayout.fresh()
        assertTrue(base.valid())
        assertTrue(base.withSpareSlot().valid())
        assertTrue(base.setSemicolonEnabled(true).valid())
        // 名称为空或超长、id 不合法都拒绝。
        assertFalse(base.copy(name = " ").valid())
        assertFalse(base.copy(name = "x".repeat(33)).valid())
        assertFalse(base.copy(id = "../bad").valid())
        // 三排预算必须是 10/9/7 或带空位/分号的 10/10/7。
        assertFalse(base.copy(rows = base.rows.mapIndexed { i, r -> if (i == 1) r.dropLast(1) else r }).valid())
        // 蜂窝形状保持 6/7/6/7 且每格单小写字母。
        val honeycomb = TypewiseLayout.preset
        assertTrue(honeycomb.valid())
        assertFalse(honeycomb.copy(rows = honeycomb.rows.mapIndexed { i, r -> if (i == 3) r.dropLast(1) else r }).valid())
        assertFalse(honeycomb.copy(rows = honeycomb.rows.mapIndexed { i, r -> if (i == 0) r.drop(1) + "_" else r }).valid())
    }

    @Test
    fun versionFourJsonInfersFrameFromRows() {
        val mergedRows = "q,w,e,r,t,y,u,i,o,p/as,d,f,g,h,j,k,l/z,x,c,v,b,n,m"
        val standard = CustomKeyboardLayouts.parseJson(layoutJson(4, customId, "旧版三排", mergedRows) {
            put("redVowels", false)
            put("redMoved", true)
            put("source", "qwerty")
            put("widths", JSONObject().put("l", 1.4).put("@shift", 1.8).put("bogus", 9.0))
        }).single()
        assertEquals("standard", standard.frameId)
        assertEquals(LetterFrameTemplate.STANDARD_ROWS, standard.frame)
        assertEquals("qwerty", standard.source)
        assertEquals(1.4f, standard.widths["l"]!!, 0.001f)
        assertEquals(1.8f, standard.sideWidth("@shift")!!, 0.001f)
        assertFalse("bogus" in standard.widths)

        val typewise = CustomKeyboardLayouts.parseJson(
            layoutJson(4, customId, "旧版四排", rowsSpec(TypewiseLayout.rows)) {
                put("redMoved", false)
                put("widths", JSONObject())
            },
        ).single()
        assertEquals("honeycomb", typewise.frameId)
        assertTrue(typewise.honeycomb)
        assertTrue(typewise.valid())
    }

    @Test
    fun versionFiveJsonKeepsClearFlowFrameSourceAndWidths() {
        val mergedRows = "qw,c,j/y,o,h,e,v,u/x,r,t,a,l,b/f,s,i,n,d,z/p,m,g,k"
        val loaded = CustomKeyboardLayouts.parseJson(layoutJson(5, customId, "ClearFlow 衍生", mergedRows) {
            put("redVowels", false)
            put("redMoved", false)
            put("source", "pinyin_clearflow")
            put("frame", "clearflow")
            put("widths", JSONObject().put("qw", 2.5).put("q", 2.0).put("@shift", 1.2))
        }).single()
        assertEquals("clearflow", loaded.frameId)
        assertEquals(LetterFrameTemplate.CLEARFLOW_GRID, loaded.frame)
        assertEquals("pinyin_clearflow", loaded.source)
        assertEquals(listOf("qw"), loaded.mergedGroups)
        assertEquals(2.5f, loaded.widths["qw"]!!, 0.001f)
        // 合并后格表里没有单字母 q；ClearFlow 不支持侧键调宽，@shift 一并丢弃。
        assertFalse("q" in loaded.widths)
        assertFalse("@shift" in loaded.widths)
        assertTrue(loaded.valid())

        // 第五版标着蜂窝的布局原样认回蜂窝模板。
        val honeycomb = CustomKeyboardLayouts.parseJson(
            layoutJson(5, customId, "蜂窝", rowsSpec(TypewiseLayout.rows)) {
                put("redMoved", false)
                put("frame", "honeycomb")
                put("widths", JSONObject())
            },
        ).single()
        assertEquals("honeycomb", honeycomb.frameId)
        assertTrue(honeycomb.honeycomb)
        assertTrue(honeycomb.valid())
    }

    @Test
    fun versionFiveJsonFallsBackSafelyForUnknownFrameId() {
        val rows = "q,w,e,r,t,y,u,i,o,p/a,s,d,f,g,h,j,k,l/z,x,c,v,b,n,m"
        val fallback = CustomKeyboardLayouts.parseJson(layoutJson(5, customId, "未来模板", rows) {
            put("redMoved", true)
            put("frame", "future-grid")
            put("source", "")
            put("widths", JSONObject())
        }).single()
        assertEquals("standard", fallback.frameId)
        assertEquals(LetterFrameTemplate.STANDARD_ROWS, fallback.frame)
        assertTrue(fallback.valid())
    }

    @Test
    fun exportedLayoutRoundTripKeepsFrameAndSource() {
        val derived = ClearFlowLayout.preset.merge("q").copy(
            id = customId,
            name = "ClearFlow 衍生",
            source = ClearFlowLayout.ID,
            widths = mapOf("qw" to 2.5f),
        )
        assertTrue(derived.valid())
        val json = ExportedCustomLayout(derived).toJson()
        assertEquals(3, json.getInt("formatVersion"))
        assertEquals("clearflow", json.getString("frame"))
        assertEquals(ClearFlowLayout.ID, json.getString("source"))

        val restored = requireNotNull(ExportedCustomLayout.fromJson(json))
        assertEquals("clearflow", restored.layout.frameId)
        assertEquals(LetterFrameTemplate.CLEARFLOW_GRID, restored.layout.frame)
        assertEquals(ClearFlowLayout.ID, restored.layout.source)
        assertEquals(derived.rows, restored.layout.rows)
        assertEquals(listOf("qw"), restored.layout.mergedGroups)
        assertEquals(2.5f, restored.layout.widths["qw"]!!, 0.001f)
        assertTrue(restored.layout.valid())

        // 旧皮肤包没有 source/frame 两个键：仍按行形状推断，来源回落到空串。
        val oldStandard = JSONObject()
            .put("formatVersion", 3)
            .put("name", "旧布局")
            .put("rows", "q,w,e,r,t,y,u,i,o,p/as,d,f,g,h,j,k,l/z,x,c,v,b,n,m")
            .put("redVowels", false)
            .put("redMoved", true)
        val imported = requireNotNull(ExportedCustomLayout.fromJson(oldStandard))
        assertEquals("standard", imported.layout.frameId)
        assertEquals("", imported.layout.source)
        assertTrue(imported.layout.valid())

        val oldHoneycomb = JSONObject()
            .put("formatVersion", 3)
            .put("name", "旧蜂窝")
            .put("rows", rowsSpec(TypewiseLayout.rows))
            .put("redVowels", false)
            .put("redMoved", false)
        val importedHoneycomb = requireNotNull(ExportedCustomLayout.fromJson(oldHoneycomb))
        assertEquals("honeycomb", importedHoneycomb.layout.frameId)
        assertTrue(importedHoneycomb.layout.honeycomb)
        assertTrue(importedHoneycomb.layout.valid())
    }
}
