package com.kingzcheung.xime.expression

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 表情搜索的纯逻辑与加载/释放：不碰 assets，不碰 android.*，假 initialOf 自己写。
 */
class ExpressionSearchTest {

    /** 假的取首字母：只认这几个字，别的字当取不到（记空格），和真实现取不到时的处理一样。 */
    private val initials = mapOf(
        '开' to 'k', '心' to 'x', '笑' to 'x', '脸' to 'l',
        '大' to 'd', '哭' to 'k', '伤' to 's', '难' to 'n', '过' to 'g',
        '猫' to 'm', '咪' to 'm', '生' to 's', '日' to 'r',
        '不' to 'b', '得' to 'd', '每' to 'm', '天' to 't',
        '一' to 'y', '点' to 'd', '想' to 'x', '果' to 'g', '微' to 'w',
    )
    private val initialOf: (Char) -> Char? = { initials[it] }

    private fun tableOf(vararg emoji: String): ExpressionTable =
        ExpressionIndex.build(emoji.asSequence(), emptySequence(), initialOf)

    // ---- 解析与建表 ----

    @Test fun parseReadsEveryColumnAndSkipsTheBlankOnes() {
        val entries = ExpressionIndex.parseLines(
            sequenceOf(
                "😀\t开心\t笑脸",
                "🀄",
                "",
                "   ",
                "😭\t大哭\t\t伤心\t  ",
            ),
            ExpressionKind.Emoji,
            firstOrder = 0,
            initialOf = initialOf,
        )
        assertEquals(3, entries.size)
        assertEquals("😀", entries[0].text)
        assertEquals(listOf("开心", "笑脸"), entries[0].labels)
        assertEquals(listOf("kx", "xl"), entries[0].initials)
        assertEquals("🀄", entries[1].text)
        assertEquals(emptyList<String>(), entries[1].labels)
        assertEquals(emptyList<String>(), entries[1].initials)
        assertEquals("😭", entries[2].text)
        assertEquals(listOf("大哭", "伤心"), entries[2].labels)
        assertEquals(listOf("dk", "sx"), entries[2].initials)
        assertEquals(listOf(0, 1, 2), entries.map { it.order })
    }

    @Test fun kaomojiComeAfterEveryEmoji() {
        val table = ExpressionIndex.build(
            emoji = sequenceOf("😀\t开心", "😊\t微笑"),
            kaomoji = sequenceOf("(´・ω・`)\t难过"),
            initialOf = initialOf,
        )
        assertEquals(listOf(0, 1, 2), table.entries.map { it.order })
        assertEquals(
            listOf(ExpressionKind.Emoji, ExpressionKind.Emoji, ExpressionKind.Kaomoji),
            table.entries.map { it.kind },
        )
    }

    // ---- 四档匹配 ----

    @Test fun hitsComeInFourTiersFromTightToLoose() {
        val table = tableOf("😀\t开心", "😊\t开心果", "😄\t每天开心一点", "😁\t哭笑不得")

        val hits = ExpressionIndex.search(table, "开心")
        assertEquals(listOf("😀", "😊", "😄"), hits.map { it.text })
        assertEquals(
            listOf(ExpressionTier.Exact, ExpressionTier.Prefix, ExpressionTier.Contains),
            hits.map { it.tier },
        )

        // 第四档只在输入全是字母数字时启用：用标签的首字母串找
        val byInitials = ExpressionIndex.search(table, "kbd")
        assertEquals(listOf("😁"), byInitials.map { it.text })
        assertEquals(ExpressionTier.Initials, byInitials[0].tier)
    }

    @Test fun insideOneTierTheShorterLabelWins() {
        // 同一档里两条标签都命中：短的在前
        val prefix = tableOf("😀\t开开心心", "😊\t开心")
        assertEquals(listOf("😊", "😀"), ExpressionIndex.search(prefix, "开").map { it.text })

        val contains = tableOf("😀\t每天开心一点", "😊\t一点开心")
        val hits = ExpressionIndex.search(contains, "开心")
        assertEquals(listOf("😊", "😀"), hits.map { it.text })
        assertEquals("一点开心", hits[0].label)
    }

    @Test fun oneEntryHitBySeveralLabelsShowsUpOnceWithItsBestTier() {
        val table = tableOf("😢\t伤心\t伤心欲绝")

        val exact = ExpressionIndex.search(table, "伤心欲绝")
        assertEquals(1, exact.size)
        assertEquals("伤心欲绝", exact[0].label)
        assertEquals(ExpressionTier.Exact, exact[0].tier)

        val near = ExpressionIndex.search(table, "伤心")
        assertEquals(1, near.size)
        assertEquals("伤心", near[0].label)
        assertEquals(ExpressionTier.Exact, near[0].tier)
    }

    // ---- 短查询收紧 ----

    @Test fun aSingleLetterLooksAtInitialsFromTheirStart() {
        val table = tableOf("😀\t开心", "😊\t心情")
        // 打一个字母：标签都是汉字，字母不会出现在标签原文里，只能靠首字母；
        // 而且只认「以它开头」，不把含 k 的全捞上来。
        assertEquals(listOf("😀"), ExpressionIndex.search(table, "k").map { it.text })
        assertEquals(listOf("😊"), ExpressionIndex.search(table, "x").map { it.text })
        assertTrue(ExpressionIndex.search(table, "q").isEmpty())
    }

    @Test fun aSingleHanCharStillFindsLabelsThatOnlyContainIt() {
        val table = tableOf("😀\t开心", "😄\t放声大哭")
        // 单汉字不收紧：打「哭」要能搜到「放声大哭」。
        assertEquals(listOf("😄"), ExpressionIndex.search(table, "哭").map { it.text })
    }

    // ---- 归一化与稳定 ----

    @Test fun theQueryIsTrimmedLowercasedAndCollapsed() {
        assertEquals("kx", ExpressionIndex.normalize("  KX  "))
        assertEquals("k x", ExpressionIndex.normalize("k\t\n X"))
    }

    @Test fun anEmptyQueryFindsNothing() {
        assertTrue(ExpressionIndex.search(tableOf("😀\t开心"), "   ").isEmpty())
    }

    @Test fun theSameQueryKeepsTheSameOrder() {
        val table = ExpressionIndex.build(
            emoji = sequenceOf("😀\t猫", "😊\t猫咪", "😄\t猫猫"),
            kaomoji = sequenceOf("(=^･ω･^=)\t猫"),
            initialOf = initialOf,
        )
        // 两条「猫」都是完全命中，按源文件先后（表情表在前）；两条前缀按标签长度、再按先后
        val expected = listOf("😀", "(=^･ω･^=)", "😊", "😄")
        assertEquals(expected, ExpressionIndex.search(table, "猫").map { it.text })
        repeat(5) { assertEquals(expected, ExpressionIndex.search(table, "猫").map { it.text }) }
        assertEquals(
            listOf(ExpressionKind.Emoji, ExpressionKind.Kaomoji, ExpressionKind.Emoji, ExpressionKind.Emoji),
            ExpressionIndex.search(table, "猫").map { it.kind },
        )
    }

    // ---- 加载、释放 ----

    @Test fun releaseDropsTheTableAtOnce() {
        val search = ExpressionSearch(initialOf, schedule = { _, _ -> })
        search.loadUntil { tableOf("😀\t开心") }
        assertEquals(listOf("😀"), search.search("开心").map { it.text })

        search.release()
        assertTrue(search.search("开心").isEmpty())
    }

    @Test fun revisionMovesForwardEveryTimeTheTableIsRead() {
        val search = ExpressionSearch(initialOf, schedule = { _, _ -> })
        assertEquals(0, search.revision)

        search.loadUntil { tableOf("😀\t开心") }
        assertEquals(1, search.revision)

        search.release()
        search.loadUntil { tableOf("😀\t开心") }
        assertEquals(2, search.revision)
    }

    @Test fun aLaterLoadCancelsThePendingRelease() {
        val pending = ArrayList<() -> Unit>()
        val search = ExpressionSearch(initialOf) { _, action -> pending += action }
        search.loadUntil { tableOf("😀\t开心") }

        search.scheduleRelease(5_000)
        search.loadTable { tableOf("😀\t开心") }   // 延迟里又打开面板
        pending.single()()                          // 延迟到点

        assertEquals(listOf("😀"), search.search("开心").map { it.text })
    }

    @Test fun theScheduledReleaseTakesEffectWhenNothingLoadsAgain() {
        val pending = ArrayList<() -> Unit>()
        val search = ExpressionSearch(initialOf) { _, action -> pending += action }
        search.loadUntil { tableOf("😀\t开心") }

        search.scheduleRelease(5_000)
        pending.single()()

        assertTrue(search.search("开心").isEmpty())
    }

    @Test fun theDefaultSchedulerReleasesAfterTheDelay() {
        val search = ExpressionSearch(initialOf)
        search.loadUntil { tableOf("😀\t开心") }

        search.scheduleRelease(20)
        await { !search.isLoaded }

        assertTrue(search.search("开心").isEmpty())
    }

    @Test fun aFailedReadCanBeTriedAgain() {
        val search = ExpressionSearch(initialOf, schedule = { _, _ -> })
        search.loadTable { error("表读不到") }

        search.loadUntil { tableOf("😀\t开心") }
        assertEquals(listOf("😀"), search.search("开心").map { it.text })
    }

    /** 反复要表，直到读进来为止（失败时下一次会重读）。 */
    private fun ExpressionSearch.loadUntil(read: () -> ExpressionTable) {
        val deadline = System.nanoTime() + 3_000_000_000L
        while (!isLoaded) {
            loadTable(read)
            if (isLoaded) return
            if (System.nanoTime() > deadline) fail("表一直没读进来")
            Thread.sleep(5)
        }
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 3_000_000_000L
        while (!condition()) {
            if (System.nanoTime() > deadline) fail("等太久，条件一直没成立")
            Thread.sleep(5)
        }
    }
}
