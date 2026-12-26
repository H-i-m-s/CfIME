package com.kingzcheung.xime.radical

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 拆字候选「有注音优先」排序纯规则：
 * 前缀命中按注音、单字、权重排；精确命中权重第一、同权重看注音；读音表未就绪时不动原顺序。
 */
class RadicalReadingSortTest {
    @Test fun prefixModePutsReadingHitsBeforeUnreadHitsAndSortsByWeightWithinGroup() {
        val unreadHigh = RadicalCodedText("高", "bai'shao", weight = 100)
        val readLow = RadicalCodedText("白", "bai'shao", weight = 1)
        val readHigh = RadicalCodedText("百", "bai'shao", weight = 5)
        val sorted = sortRadicalHitsByReading(
            listOf(unreadHigh, readLow, readHigh),
            rawCode = "baishao",
            isExact = false,
            boundaryMatched = { false },
            hasReading = { it == "白" || it == "百" },
        )
        assertEquals(listOf("百", "白", "高"), sorted.map { it.text })
    }

    @Test fun explicitBoundaryMatchComesBeforeEverythingElse() {
        val boundary = RadicalCodedText("白", "bai'shao", weight = 1)
        val other = RadicalCodedText("百", "bai'se", weight = 100)
        val sorted = sortRadicalHitsByReading(
            listOf(other, boundary),
            rawCode = "bai'sh",
            isExact = false,
            boundaryMatched = { boundaryMatches("bai'sh", it.dottedCode) },
            hasReading = { true },
        )
        assertEquals(listOf("白", "百"), sorted.map { it.text })

        // 用户没打撇号时边界判断不生效，权重高的仍在前。
        val noApostrophe = sortRadicalHitsByReading(
            listOf(other, boundary),
            rawCode = "bai",
            isExact = false,
            boundaryMatched = { boundaryMatches("bai", it.dottedCode) },
            hasReading = { true },
        )
        assertEquals(listOf("百", "白"), noApostrophe.map { it.text })
    }

    @Test fun exactModeKeepsWeightFirstAndBreaksTiesByReading() {
        val highUnread = RadicalCodedText("高", "bai'shao", weight = 100)
        val tieUnread = RadicalCodedText("甲", "bai'shao", weight = 10)
        val tieRead = RadicalCodedText("白", "bai'shao", weight = 10)
        val lowRead = RadicalCodedText("百", "bai'shao", weight = 1)
        val sorted = sortRadicalHitsByReading(
            listOf(highUnread, tieUnread, lowRead, tieRead),
            rawCode = "baishao",
            isExact = true,
            boundaryMatched = { false },
            hasReading = { it == "白" || it == "百" },
        )
        // 高权重无注音字仍在低权重有注音字前面；同权重时有注音的靠前。
        assertEquals(listOf("高", "白", "甲", "百"), sorted.map { it.text })
    }

    @Test fun noReadingAtAllKeepsInputOrder() {
        val hits = listOf(
            RadicalCodedText("低", "bai'shao", weight = 1),
            RadicalCodedText("高", "bai'shao", weight = 100),
            RadicalCodedText("中", "bai'shao", weight = 50),
        )
        for (isExact in listOf(false, true)) {
            val sorted = sortRadicalHitsByReading(
                hits,
                rawCode = "baishao",
                isExact = isExact,
                boundaryMatched = { false },
                hasReading = { false },
            )
            assertEquals(listOf("低", "高", "中"), sorted.map { it.text })
        }
    }
}
