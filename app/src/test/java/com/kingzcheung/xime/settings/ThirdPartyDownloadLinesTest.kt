package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第三方源的插件包线路：只走原地址与由它换写出来的 jsDelivr，不试魔搭转存（那里没有它们的文件）；
 * 没有 sha256 的包只走原地址。官方包的线路一行没动。
 */
class ThirdPartyDownloadLinesTest {
    private val sha = "a".repeat(64)
    private val ms = StoreMirrors.MODELSCOPE_STORE
    private val thirdPackage =
        "https://raw.githubusercontent.com/someone/cfime-plugins/abc123/packages/demo-1.0.0.xipk"

    @Test
    fun `第三方包不试魔搭转存，走原地址与 jsDelivr`() {
        val china = StoreMirrors.thirdPartyFileCandidates(thirdPackage, sha, preferDomestic = true)

        assertTrue(thirdPackage in china)
        assertEquals(
            "https://cdn.jsdelivr.net/gh/someone/cfime-plugins@abc123/packages/demo-1.0.0.xipk",
            StoreMirrors.jsdelivrOf(thirdPackage),
        )
        assertTrue(StoreMirrors.jsdelivrOf(thirdPackage)!! in china)
        assertTrue("魔搭转存里没有第三方源的包", china.none { it.startsWith(ms) })
        assertFalse(china.any { it.contains("mirror/") })
        assertEquals(2, china.size)
    }

    @Test
    fun `没有 sha256 的第三方包只走原地址，不换线路`() {
        assertEquals(listOf(thirdPackage), StoreMirrors.thirdPartyFileCandidates(thirdPackage, null, preferDomestic = true))
        assertEquals(listOf(thirdPackage), StoreMirrors.thirdPartyFileCandidates(thirdPackage, "", preferDomestic = false))
    }

    @Test
    fun `换不出 jsDelivr 的原地址就只走它自己`() {
        val plain = "https://example.com/packages/demo-1.0.0.xipk"
        assertEquals(listOf(plain), StoreMirrors.thirdPartyFileCandidates(plain, sha, preferDomestic = true))
        assertTrue(StoreMirrors.thirdPartyFileCandidates("", sha, preferDomestic = true).isEmpty())
    }

    @Test
    fun `官方包的线路不受影响，仍然包含魔搭转存`() {
        val official = "https://raw.githubusercontent.com/Cyletix/CyIME/main/store/plugins/packages/translate-0.2.0.xipk"
        val candidates = StoreMirrors.fileCandidates(official, sha, listOf(ms), preferDomestic = true)

        assertTrue(candidates.first().startsWith(ms))
        assertTrue(official in candidates)
    }
}
