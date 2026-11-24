package com.kingzcheung.xime.handwriting

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 手写笔迹淡出：每笔的浓度由它落笔时的进度决定，书写期间进度冻结（见 HandwritingKeyboardLayout 的 ticker）。
 * 对应讯飞的做法：落笔停掉削淡、抬手重新开始，新笔实绘，所以老笔浓淡不一。
 */
class InkFadeTest {

    @Test
    fun freshInkIsFullyOpaque() {
        assertEquals(1f, inkFadeAlpha(progress = 0f, born = 0f), 0.0001f)
    }

    /** 第一笔抬手后走了 0.45：第一笔剩 0.55；这时落第二笔，它 born=0.45，仍是满浓度。 */
    @Test
    fun olderStrokeFadesWhileNewOneStartsFull() {
        assertEquals(0.55f, inkFadeAlpha(progress = 0.45f, born = 0f), 0.0001f)
        assertEquals(1f, inkFadeAlpha(progress = 0.45f, born = 0.45f), 0.0001f)
    }

    /** 停笔够久也不会低于下限，笔迹不会彻底消失。 */
    @Test
    fun inkStopsAtFloor() {
        assertEquals(0.25f, inkFadeAlpha(progress = 0.9f, born = 0f), 0.0001f)
        assertEquals(0.25f, inkFadeAlpha(progress = 5f, born = 0f), 0.0001f)
    }
}
