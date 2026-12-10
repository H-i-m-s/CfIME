package com.kingzcheung.xime.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 学习情况页那张键盘图的行与格：行从键盘配置来（这里是三套键盘在 xime.yaml 里的真实行，合并键的 ID 是组内
 * 字母拼接），每颗键按它有几个字母占份，短的那排两端平分缩进。
 *
 * 期望值是三套键盘各自的样子：二十六键十、九、七排满，十四键五、五、四，十七键六、六、五。
 */
class TapFieldPanelRowTest {

    private fun insets(rows: List<List<String>>): List<Float> = rows.map(::panelRowInset)

    @Test
    fun twentySixKeysKeepTheUsualInsets() {
        val rows = listOf(
            "qwertyuiop".map { it.toString() },
            "asdfghjkl".map { it.toString() },
            "zxcvbnm".map { it.toString() },
        )
        assertEquals(listOf(10, 9, 7), rows.map { it.size })
        assertEquals(listOf(0f, 0.5f, 1.5f), insets(rows))
    }

    @Test
    fun fourteenKeyRowsAreFiveFiveFour() {
        val rows = listOf(
            listOf("qw", "er", "ty", "ui", "op"),
            listOf("as", "df", "gh", "jk", "l"),
            listOf("zx", "cv", "bn", "m"),
        )
        assertEquals(listOf(5, 5, 4), rows.map { it.size })
        assertEquals(listOf(0f, 0.5f, 1.5f), insets(rows))
        // 图上每颗键标的是代表字母，合并键占两份宽。
        assertEquals('q', panelKeyLetter("qw"))
        assertEquals('m', panelKeyLetter("m"))
        assertEquals(2f, panelKeySpan("qw"), 0f)
        assertEquals(1f, panelKeySpan("m"), 0f)
        assertNull(panelKeyLetter("，"))
    }

    @Test
    fun seventeenKeyRowsAreSixSixFive() {
        val rows = listOf(
            listOf("q", "we", "rt", "yu", "i", "op"),
            listOf("a", "sd", "fg", "h", "jk", "l"),
            listOf("z", "xc", "v", "bn", "m"),
        )
        assertEquals(listOf(6, 6, 5), rows.map { it.size })
        assertEquals(listOf(0f, 0.5f, 1.5f), insets(rows))
        // 代表字母是合并键里的第一个。
        assertEquals('w', panelKeyLetter("we"))
        assertEquals('i', panelKeyLetter("i"))
    }
}
