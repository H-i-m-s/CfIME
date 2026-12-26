package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 门禁（第 5 单）：设置界面层不写死布尔默认值，直写偏好只减不增。
 * 只看源码文本，不编译、不跑界面（同 [SettingsEffectGateTest]）。
 */
class SettingsDefaultGovernanceTest {
    private val settingsUiDir = File("src/main/java/com/kingzcheung/xime/ui/settings")
    private val uiFiles: List<File> = settingsUiDir.listFiles { file -> file.isFile && file.extension == "kt" }
        ?.sortedBy { it.name } ?: emptyList()

    /** getBoolean 的第二个参数仍是 true/false 字面量（跨行、带尾逗号也算；含花括号的跨函数片段不算）。 */
    private val literalBooleanDefault = Regex("""\bgetBoolean\s*\((?:[^(){};]|\([^(){};]*\)){0,120}?,\s*(true|false)\s*,?\s*\)""")

    /** 界面直接调 edit().put*( 写偏好。 */
    private val directWrite = Regex("""\.\s*put(?:Boolean|String|Int|Float)\s*\(""")

    @Test fun settingsUiHasNoLiteralBooleanDefaults() {
        // 自检：单行、多行、带尾逗号的多行真实写法都要命中；只有一个参数的 getBoolean("detailed") 不能被误当成默认值。
        assertEquals(1, literalBooleanDefault.findAll("prefs.getBoolean(KEY, true)").count())
        assertEquals(1, literalBooleanDefault.findAll("prefs.getBoolean(\n  KEY,\n  false\n)").count())
        assertEquals(1, literalBooleanDefault.findAll("prefs.getBoolean(\n  KEY,\n  true,\n)").count())
        assertEquals(0, literalBooleanDefault.findAll("entry.arguments?.getBoolean(\"detailed\") == true").count())
        // 自检：上一个函数里的 getBoolean 不能跨函数配到下一个函数里的 putBoolean 字面量。
        assertEquals(
            0,
            literalBooleanDefault.findAll("fun a() = prefs.getBoolean(KEY, DEFAULT_KEY)\nfun b() { prefs.putBoolean(KEY, true) }").count(),
        )
        assertEquals(
            0,
            literalBooleanDefault.findAll(
                "fun a() {\n    val x = prefs.getBoolean(KEY, DEFAULT)\n}\nfun b() {\n    prefs.edit().putBoolean(KEY, true).apply()\n}",
            ).count(),
        )

        assertEquals(0, literalBooleanDefault.findAll("if (prefs.getBoolean(KEY, DEFAULT_KEY)) return\n        val editor = prefs.edit().putBoolean(KEY, true)").count())
        assertEquals(1, literalBooleanDefault.findAll("prefs.getBoolean(if (landscape) KEY_A else KEY_B, false)").count())
        assertTrue("找不到设置界面目录：${settingsUiDir.absolutePath}", uiFiles.isNotEmpty())
        val hits = uiFiles.flatMap { file ->
            val text = file.readText()
            literalBooleanDefault.findAll(text).map { match ->
                val line = text.substring(0, match.range.first).count { it == '\n' } + 1
                "${file.name}:$line  ${match.value.replace('\n', ' ')}"
            }.toList()
        }
        assertEquals(
            "设置界面层不写 getBoolean 的布尔默认值，改用统一默认常量：\n" + hits.joinToString("\n"),
            emptyList<String>(),
            hits,
        )
    }

    @Test fun settingsPreferencesHasNoLiteralBooleanDefaults() {
        val file = File("src/main/java/com/kingzcheung/xime/settings/SettingsPreferences.kt")
        assertTrue("找不到主设置封装：$file", file.isFile)
        val text = file.readText()
        val hits = literalBooleanDefault.findAll(text).map { m ->
            val line = text.substring(0, m.range.first).count { it == '\n' } + 1
            "SettingsPreferences.kt:$line  ${m.value.replace('\n', ' ')}"
        }.toList()
        assertEquals(
            "主设置封装的 getBoolean 默认值必须引用 DEFAULT_ 常量或 SettingCatalog，不写 true/false 字面量：\n" + hits.joinToString("\n"),
            emptyList<String>(),
            hits,
        )
    }

    /** 清理后的界面直写配额：只许往下调，不许新增文件或加次数（收紧后要同步改这张表）。 */
    private val allowedDirectWrites: Map<String, Int> = mapOf(
        "BackupSettingsScreen.kt" to 2,
        "ClipboardPanelSettingsScreen.kt" to 9,
        "DoublePinyinAuxCodeSetting.kt" to 2,
        "GlidePractice.kt" to 4,
        "KeyboardWorkspaceParts.kt" to 1,
        "KeyEffectSettingsScreen.kt" to 2,
        "LanguageInputPages.kt" to 1,
        "LayoutDisplaySettingsScreen.kt" to 9,
        "SetupWizardScreen.kt" to 1,
        "SideSymbolEditor.kt" to 3,
        "SmartPredictionSettingsScreen.kt" to 2,
        "SpatialZoneSettingsScreen.kt" to 1,
    )

    @Test fun settingsUiDirectPreferenceWritesDoNotGrow() {
        assertTrue("找不到设置界面目录：${settingsUiDir.absolutePath}", uiFiles.isNotEmpty())
        val actual: Map<String, Int> = uiFiles.mapNotNull { file ->
            val count = directWrite.findAll(file.readText()).count()
            if (count > 0) file.name to count else null
        }.toMap()

        val unregistered = actual.keys - allowedDirectWrites.keys
        assertTrue(
            "这些界面文件新直接写了偏好：不要直接 put，改走封装函数；确实必须留的补进配额表并写明理由：\n" +
                unregistered.sorted().joinToString("\n"),
            unregistered.isEmpty(),
        )

        val grown = actual.filter { (file, count) -> count > allowedDirectWrites.getValue(file) }
        assertTrue(
            "界面直写偏好次数只许减少、不许增加：\n" +
                grown.entries.joinToString("\n") { (file, count) ->
                    "$file 实际 $count 次 > 配额 ${allowedDirectWrites.getValue(file)} 次"
                },
            grown.isEmpty(),
        )

        val stale = allowedDirectWrites.keys.filter { file -> (actual[file] ?: 0) == 0 }
        assertTrue(
            "这些文件已经不再直接写偏好，把占着的配额删掉：\n" + stale.sorted().joinToString("\n"),
            stale.isEmpty(),
        )
    }
}
