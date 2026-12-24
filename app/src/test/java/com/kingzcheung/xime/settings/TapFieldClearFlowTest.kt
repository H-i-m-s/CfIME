package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.tapmodel.tapFieldPositions
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * ClearFlow 五排布局的落点校准：根标识 `kb/clearflow` 与槽位数 26 分开算。
 *
 * 1. ClearFlow 预设：26 个槽位、根 `kb/clearflow`、位置号按 5 排行优先 0..25（q=0, w=1, c=2, j=3, y=4, p=22, k=25）；
 * 2. 来源记着 ClearFlow 的自建衍生布局（行 0 合并 qw）：仍归 `kb/clearflow`，位置表跟来源预设一致；
 * 3. 回归：QWERTY、Colemak、Typewise 仍是 `kb/26`（后两者不迁移老数据）；
 * 4. 持久化：save 写第五版 + frame，load 读回来不丢模板、来源与行。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TapFieldClearFlowTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val file get() = File(app.filesDir, "custom-keyboard-layouts.json")
    private val derivedId = "custom_pinyin_" + "0123456789abcdef0123456789abcdef"
    private val clearFlowMergedRows = "qw,c,j/y,o,h,e,v,u/x,r,t,a,l,b/f,s,i,n,d,z/p,m,g,k"

    private fun loadWith(text: String) {
        file.writeText(text)
        CustomKeyboardLayouts.load(app)
    }

    private fun profile(layout: CustomKeyboardLayout) = InputProfile(
        InputLanguage.CHINESE, InputScheme.PINYIN, InputProfiles.customLayout(layout), EngineProfile.Direct,
    )

    private fun layoutJson(layout: CustomKeyboardLayout): JSONObject = JSONObject()
        .put("formatVersion", 5)
        .put("id", layout.id)
        .put("name", layout.name)
        .put("rows", layout.rows.joinToString("/") { it.joinToString(",") })
        .put("redVowels", layout.redVowels)
        .put("redMoved", layout.redMoved)
        .put("source", layout.source)
        .put("frame", layout.frame.storageId)
        .put("widths", JSONObject())

    @Before
    fun resetStore() {
        SettingsPreferences.getPrefsPublic(app).edit().clear().commit()
        file.delete()
        File(app.filesDir, DoublePinyinSchemes.FILE).delete()
        SchemaManager.getRimeDir(app).deleteRecursively()
        CustomKeyboardLayouts.load(app)
    }

    @After
    fun clearStore() {
        SettingsPreferences.getPrefsPublic(app).edit().clear().commit()
        file.delete()
        File(app.filesDir, DoublePinyinSchemes.FILE).delete()
        SchemaManager.getRimeDir(app).deleteRecursively()
        CustomKeyboardLayouts.load(app)
    }

    @Test
    fun clearFlowPresetHasItsOwnRootAndFiveRowPositions() {
        val preset = ClearFlowLayout.preset
        assertSame(preset, CustomKeyboardLayouts.find(ClearFlowLayout.ID))
        val board = profile(preset)
        assertEquals(26, tapFieldSlots(board))
        assertTrue(tapFieldSupported(board))
        assertEquals("tap3|kb/clearflow", tapFieldFingerprint(board))
        // 与普通二十六键的根各算各的，ClearFlow 学到的落点不会混进 kb/26。
        val qwerty = InputProfile(InputLanguage.CHINESE, InputScheme.PINYIN, InputLayout.QWERTY, EngineProfile.Direct)
        assertEquals("tap3|kb/26", tapFieldFingerprint(qwerty))
        assertNotEquals(tapFieldFingerprint(qwerty), tapFieldFingerprint(board))

        val positions = tapFieldSourcePositions(board)
        assertEquals(26, positions.size)
        assertEquals(0, positions.getValue('q'))
        assertEquals(1, positions.getValue('w'))
        assertEquals(2, positions.getValue('c'))
        assertEquals(3, positions.getValue('j'))
        assertEquals(4, positions.getValue('y'))
        assertEquals(22, positions.getValue('p'))
        assertEquals(25, positions.getValue('k'))
    }

    @Test
    fun derivedClearFlowLayoutStaysOnTheClearFlowRoot() {
        val json = JSONArray().put(
            JSONObject()
                .put("formatVersion", 5)
                .put("id", derivedId)
                .put("name", "ClearFlow 衍生")
                .put("rows", clearFlowMergedRows)
                .put("redVowels", false)
                .put("redMoved", false)
                .put("source", ClearFlowLayout.ID)
                .put("frame", "clearflow")
                .put("widths", JSONObject()),
        ).toString()
        loadWith(json)
        val derived = requireNotNull(CustomKeyboardLayouts.find(derivedId))
        assertTrue(derived.valid())
        assertEquals(listOf("qw"), derived.mergedGroups)

        val board = profile(derived)
        assertEquals(26, tapFieldSlots(board))
        assertTrue(tapFieldSupported(board))
        assertEquals("tap3|kb/clearflow", tapFieldFingerprint(board))
        assertEquals(ClearFlowLayout.ID, tapFieldSource(board.layout).id)

        // 位置号按来源（ClearFlow 预设）的标准排布算，与衍生布局合并前的预设一致。
        val positions = tapFieldSourcePositions(board)
        assertEquals(tapFieldSourcePositions(profile(ClearFlowLayout.preset)), positions)
        assertEquals(0, positions.getValue('q'))
        // w 被合并进 qw 键，位置表里仍保留它原来的槽位 1；键表代表字母 qw 取 q 的号 0。
        assertEquals(1, positions.getValue('w'))
        assertEquals(0, positions.getValue(derived.representative('q')))
    }

    @Test
    fun otherLetterLayoutsKeepTheTwentySixRoot() {
        val qwerty = InputProfile(InputLanguage.CHINESE, InputScheme.PINYIN, InputLayout.QWERTY, EngineProfile.Direct)
        assertEquals(26, tapFieldSlots(qwerty))
        assertEquals("tap3|kb/26", tapFieldFingerprint(qwerty))

        val colemak = profile(CustomKeyboardLayouts.find(ColemakLayout.ID)!!)
        assertEquals(26, tapFieldSlots(colemak))
        assertEquals("tap3|kb/26", tapFieldFingerprint(colemak))

        // Typewise 维持现状：根仍是 kb/26，不迁移已经按它学过的数据。
        val typewise = profile(CustomKeyboardLayouts.find(TypewiseLayout.ID)!!)
        assertEquals(26, tapFieldSlots(typewise))
        assertEquals("tap3|kb/26", tapFieldFingerprint(typewise))
    }

    @Test
    fun backupCellParserAcceptsFiveRowMergedLayout() {
        val cells = KeySettingsBackup.parseLayoutCells(clearFlowMergedRows)
        assertEquals(25, cells.size)
        assertTrue("qw" in cells)
        assertTrue("k" in cells)
        assertEquals(('a'..'z').toSet(), cells.joinToString("").toSet())
        assertEquals(26, cells.joinToString("").length)
        assertNotNull(cells.firstOrNull { it.length == 2 })
    }

    @Test
    fun copyingAClearFlowDerivativeKeepsTheSamePositions() {
        val firstId = "custom_pinyin_" + "1".repeat(32)
        val secondId = "custom_pinyin_" + "2".repeat(32)
        // D1：ClearFlow 衍生，跨行交换 q 与 y，来源记着 ClearFlow 预设。
        val d1 = ClearFlowLayout.preset.swap("q", "y").copy(
            id = firstId, name = "ClearFlow 衍生一", source = ClearFlowLayout.ID,
        )
        // D2：从 D1 复制；来源由 rootCopySource 继承根来源 ClearFlow 预设，而不是记 D1 的 id。
        val d2 = d1.copy(id = secondId, name = "ClearFlow 副本", source = rootCopySource(d1))
        loadWith(JSONArray().put(layoutJson(d1)).put(layoutJson(d2)).toString())
        val loaded1 = requireNotNull(CustomKeyboardLayouts.find(firstId))
        val loaded2 = requireNotNull(CustomKeyboardLayouts.find(secondId))
        assertTrue(loaded1.valid())
        assertTrue(loaded2.valid())
        assertEquals(ClearFlowLayout.ID, loaded2.source)

        val board1 = profile(loaded1)
        val board2 = profile(loaded2)
        assertEquals("tap3|kb/clearflow", tapFieldFingerprint(board1))
        assertEquals("tap3|kb/clearflow", tapFieldFingerprint(board2))
        // 两代副本的位置号都以 ClearFlow 预设的标准行快照为准，与预设一致，不因复制而漂移。
        assertEquals(tapFieldSourcePositions(profile(ClearFlowLayout.preset)), tapFieldSourcePositions(board1))
        assertEquals(tapFieldSourcePositions(board1), tapFieldSourcePositions(board2))
    }

    @Test
    fun savedOverrideOfClearFlowPresetKeepsFixedTemplatePositions() {
        val preset = ClearFlowLayout.preset
        // 用预设自己的 ID 存一份覆盖项（合并了 qw），find 会优先返回这份覆盖存档而不是原预设。
        val json = JSONArray().put(
            JSONObject()
                .put("formatVersion", 5)
                .put("id", ClearFlowLayout.ID)
                .put("name", "ClearFlow 覆盖")
                .put("rows", clearFlowMergedRows)
                .put("redVowels", false)
                .put("redMoved", false)
                .put("source", "")
                .put("frame", "clearflow")
                .put("widths", JSONObject()),
        ).toString()
        loadWith(json)
        val override = requireNotNull(CustomKeyboardLayouts.find(ClearFlowLayout.ID))
        assertSame(override, CustomKeyboardLayouts.find(ClearFlowLayout.ID))
        assertNotEquals(preset, override)
        assertTrue(override.valid())
        assertEquals(listOf("qw"), override.mergedGroups)

        val board = profile(override)
        assertEquals("tap3|kb/clearflow", tapFieldFingerprint(board))
        assertEquals(26, tapFieldSlots(board))
        assertTrue(tapFieldSupported(board))
        // 位置号仍锢在模板默认字母行的固定槽位，w 不因 qw 合并或覆盖存档而重编号。
        val positions = tapFieldSourcePositions(board)
        assertEquals(26, positions.size)
        assertEquals(tapFieldPositions(preset.rows), positions)
        assertEquals(1, positions.getValue('w'))
        assertEquals(0, positions.getValue('q'))
    }

    @Test
    fun manuallyPointedSourceStillUsesFixedTemplatePositions() {
        val bId = "custom_pinyin_" + "3".repeat(32)
        val aId = "custom_pinyin_" + "4".repeat(32)
        // B：行序改过的 ClearFlow 自建布局（跨行交换 q 与 y）；A：来源手动写成 B 的 id。
        val b = ClearFlowLayout.preset.swap("q", "y").copy(
            id = bId, name = "重排 ClearFlow", source = "", frameId = "clearflow",
        )
        val a = ClearFlowLayout.preset.copy(
            id = aId, name = "指向重排", source = bId, frameId = "clearflow",
        )
        loadWith(JSONArray().put(layoutJson(b)).put(layoutJson(a)).toString())
        val loadedB = requireNotNull(CustomKeyboardLayouts.find(bId))
        val loadedA = requireNotNull(CustomKeyboardLayouts.find(aId))
        assertTrue(loadedB.valid())
        assertTrue(loadedA.valid())
        assertNotEquals(ClearFlowLayout.preset.rows, loadedB.rows)
        val board = profile(loadedA)
        assertEquals(bId, tapFieldSource(board.layout).id)
        assertEquals("tap3|kb/clearflow", tapFieldFingerprint(board))
        assertEquals(26, tapFieldSlots(board))
        assertTrue(tapFieldSupported(board))
        assertEquals(tapFieldPositions(ClearFlowLayout.preset.rows), tapFieldSourcePositions(board))
    }

    @Test
    fun savingClearFlowDerivativeWritesVersionFiveWithFrame() {
        val rimeDir = SchemaManager.getRimeDir(app).apply { mkdirs() }
        File(rimeDir, "rime_ice.schema.yaml").writeText(
            """
            schema:
              schema_id: rime_ice
              name: 雾凇拼音
            speller:
              alphabet: abcdefghijklmnopqrstuvwxyz
              algebra:
                - abbrev/^(.*[A-Z].*)$/\L$1/
            translator:
              dictionary: rime_ice
            """.trimIndent(),
        )
        val derived = ClearFlowLayout.preset.merge("q").copy(
            id = derivedId,
            name = "ClearFlow 衍生",
            source = ClearFlowLayout.ID,
        )
        assertNotNull(CustomKeyboardLayouts.find(ClearFlowLayout.ID))
        CustomKeyboardLayouts.save(app, derived)

        val raw = file.readText()
        assertTrue(raw.contains("\"formatVersion\":5"))
        assertTrue(raw.contains("\"frame\":\"clearflow\""))
        assertTrue(raw.contains("\"source\":\"pinyin_clearflow\""))

        val reloaded = CustomKeyboardLayouts.load(app).single { it.id == derivedId }
        assertEquals("clearflow", reloaded.frameId)
        assertEquals(LetterFrameTemplate.CLEARFLOW_GRID, reloaded.frame)
        assertEquals(ClearFlowLayout.ID, reloaded.source)
        assertEquals(derived.rows, reloaded.rows)
        assertEquals(listOf("qw"), reloaded.mergedGroups)
        assertTrue(reloaded.valid())
    }
}
