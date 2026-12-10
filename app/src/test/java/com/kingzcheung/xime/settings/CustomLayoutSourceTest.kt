package com.kingzcheung.xime.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 自建布局的「来源」字段：存进 JSON、读回来，以及它对落点校准的影响。
 *
 * 三件事要钉住：
 * 1. 旧文件（第三版）没有这个字段，读出来是空串——「来源是自己」，与改之前的行为一致；
 * 2. 新文件记着的那一套读得回来；
 * 3. 二十六键合并两颗键的自建布局，来源记着二十六键，于是仍然归 `kb/26` 那一套，位置号按二十六键的标准排布算：
 *    合并后的那颗键还是它第一个字母的位置，被合并掉的字母的位置空着，后面的键一位都不动。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CustomLayoutSourceTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val file get() = File(app.filesDir, "custom-keyboard-layouts.json")

    /** 一个合法 id：custom_pinyin_ 加 32 位十六进制。 */
    private val id = "custom_pinyin_" + "0123456789abcdef0123456789abcdef"

    /** 标准二十六键排列把 a 与 s 合成一颗（二十五颗键，行仍是 10 / 9 / 7 格）：读得进来，也满足 valid()。 */
    private val mergedRows = "q,w,e,r,t,y,u,i,o,p/as,d,f,g,h,j,k,l/z,x,c,v,b,n,m"

    private fun json(version: Int, source: String?): String {
        val layout = JSONObject()
            .put("formatVersion", version)
            .put("id", id)
            .put("name", "合并两颗的二十六键")
            .put("rows", mergedRows)
            .put("redVowels", false)
            .put("redMoved", true)
            .put("widths", JSONObject())
        if (source != null) layout.put("source", source)
        return JSONArray().put(layout).toString()
    }

    private fun loadWith(text: String) {
        file.writeText(text)
        CustomKeyboardLayouts.load(app)
    }

    /** 这套自建布局按它自己那套形态算出来的 profile。 */
    private fun profile(): InputProfile {
        val layout = InputProfiles.customLayout(requireNotNull(CustomKeyboardLayouts.find(id)))
        return InputProfile(InputLanguage.CHINESE, InputScheme.PINYIN, layout, EngineProfile.Direct)
    }

    @Before
    fun resetStore() {
        file.delete()
        CustomKeyboardLayouts.load(app)
    }

    @After
    fun clearStore() {
        file.delete()
        CustomKeyboardLayouts.load(app)
    }

    /** 旧文件没有来源这一项：读出来是空串，也就是「来源是自己」。 */
    @Test
    fun anOldFileHasNoSource() {
        loadWith(json(version = 3, source = null))
        assertEquals("", CustomKeyboardLayouts.find(id)?.source)
        // 来源是自己、自己又是合并布局：不是三种形态之一，不接——与改之前一模一样。
        assertEquals(0, tapFieldSlots(profile()))
    }

    /** 新文件把来源读回来。 */
    @Test
    fun aNewFileKeepsItsSource() {
        loadWith(json(version = 4, source = InputLayout.QWERTY.id))
        assertEquals("qwerty", CustomKeyboardLayouts.find(id)?.source)
        assertEquals(InputLayout.QWERTY.id, tapFieldSource(profile().layout).id)
    }

    /**
     * 验收里的主角：二十六键合并两颗键的自建布局，来源记着二十六键，仍然归 `kb/26`，位置号按二十六键的标准排布算。
     */
    @Test
    fun aMergedTwentySixKeyVariantStaysInTheTwentySixRoot() {
        loadWith(json(version = 4, source = InputLayout.QWERTY.id))
        val profile = profile()
        assertEquals(26, tapFieldSlots(profile))
        assertEquals("tap3|kb/26", tapFieldFingerprint(profile))

        val positions = tapFieldSourcePositions(profile)
        assertEquals(26, positions.size)
        // 合并后的那颗键（a 与 s）仍是 a 的位置；s 的位置空着；紧跟着的 d 一位都没动。
        assertEquals(10, positions.getValue('a'))
        assertEquals(12, positions.getValue('d'))
        assertEquals(25, positions.getValue('m'))
        // 当前布局里没有以 s 开头的键：s 那一格留着零，谁也不用它。
        assertEquals(listOf("as"), CustomKeyboardLayouts.find(profile.layout.id)?.mergedGroups)
        // 每颗键都查得到位置：keys 是这颗布局的行，合并组取组里第一个字母。
        val keys = listOf("as") + "dfghjkl".map { it.toString() } + "qwertyuiop".map { it.toString() } +
            "zxcvbnm".map { it.toString() }
        assertEquals(keys.size, keys.mapNotNull { positions[it.first()] }.size)
        assertEquals(25, keys.size)
    }

    /** 来源写的是另一套自建布局：按那一套解析，不一路追到根。 */
    @Test
    fun aSourcePointingAtAnotherCustomLayoutIsFollowedOneStep() {
        val otherId = "custom_pinyin_" + "fedcba9876543210fedcba9876543210"
        val other = JSONObject()
            .put("formatVersion", 4)
            .put("id", otherId)
            .put("name", "另一套")
            .put("rows", mergedRows)
            .put("redVowels", false)
            .put("redMoved", true)
            .put("widths", JSONObject())
            .put("source", "")
        val mine = JSONObject()
            .put("formatVersion", 4)
            .put("id", id)
            .put("name", "复制来的")
            .put("rows", mergedRows)
            .put("redVowels", false)
            .put("redMoved", true)
            .put("widths", JSONObject())
            .put("source", otherId)
        file.writeText(JSONArray().put(other).put(mine).toString())
        CustomKeyboardLayouts.load(app)
        // 来源是另一套自建布局：解析到它自己（它没记来源，也就是它自己是基础）。
        assertEquals(otherId, tapFieldSource(profile().layout).id)
    }
}
