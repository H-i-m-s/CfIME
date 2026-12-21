package com.kingzcheung.xime.settings

import com.kingzcheung.xime.service.FeedbackManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomKeySoundManagerTest {

    @Test
    fun validateAudioFileAcceptsSupportedFormatsAndRejectsBadInputs() {
        assertEquals(
            CustomKeySoundValidation.Valid("wav"),
            CustomKeySoundManager.validateAudioFile(
                fileName = "standard.wav",
                sizeBytes = 24_000L,
                durationMs = 120L,
            )
        )
        assertEquals(
            CustomKeySoundValidation.Valid("ogg"),
            CustomKeySoundManager.validateAudioFile(
                fileName = "space.ogg",
                sizeBytes = 64_000L,
                durationMs = null,
            )
        )
        val badExt = CustomKeySoundManager.validateAudioFile(
            fileName = "clip.flac",
            sizeBytes = 10_000L,
            durationMs = 100L,
        ) as CustomKeySoundValidation.Invalid
        assertTrue(badExt.reason.contains("仅支持"))

        val badSize = CustomKeySoundManager.validateAudioFile(
            fileName = "huge.wav",
            sizeBytes = CustomKeySoundManager.MAX_FILE_BYTES + 1L,
            durationMs = 100L,
        ) as CustomKeySoundValidation.Invalid
        assertTrue(badSize.reason.contains("超过"))

        val badDuration = CustomKeySoundManager.validateAudioFile(
            fileName = "long.mp3",
            sizeBytes = 10_000L,
            durationMs = CustomKeySoundManager.MAX_DURATION_MS + 1L,
        ) as CustomKeySoundValidation.Invalid
        assertTrue(badDuration.reason.contains("超过"))
    }

    @Test
    fun hasPlausibleAudioHeaderDetectsWavOggMp3M4a() {
        val wav = "RIFF\u0024\u0000\u0000\u0000WAVEfmt ".toByteArray(Charsets.ISO_8859_1)
        val ogg = "OggS\u0000\u0002\u0000\u0000\u0000\u0000\u0000\u0000".toByteArray(Charsets.ISO_8859_1)
        val mp3Id3 = "ID3\u0003\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000".toByteArray(Charsets.ISO_8859_1)
        val m4a = byteArrayOf(0, 0, 0, 0x18, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(), 'M'.code.toByte(), '4'.code.toByte(), 'A'.code.toByte(), ' '.code.toByte())
        val bogus = "hello world!!".toByteArray(Charsets.UTF_8)

        assertTrue(CustomKeySoundManager.hasPlausibleAudioHeader(wav, "wav"))
        assertTrue(CustomKeySoundManager.hasPlausibleAudioHeader(ogg, "ogg"))
        assertTrue(CustomKeySoundManager.hasPlausibleAudioHeader(ogg, "wav")) // 伪 WAV（实际 OGG）应放行
        assertEquals("ogg", CustomKeySoundManager.detectAudioExtension(ogg))
        assertEquals("wav", CustomKeySoundManager.detectAudioExtension(wav))
        assertEquals("mp3", CustomKeySoundManager.detectAudioExtension(mp3Id3))
        assertEquals("m4a", CustomKeySoundManager.detectAudioExtension(m4a))
        assertNull(CustomKeySoundManager.detectAudioExtension(bogus))
        assertTrue(CustomKeySoundManager.hasPlausibleAudioHeader(mp3Id3, "mp3"))
        assertTrue(CustomKeySoundManager.hasPlausibleAudioHeader(m4a, "m4a"))
        assertFalse(CustomKeySoundManager.hasPlausibleAudioHeader(bogus, "wav"))
        assertFalse(CustomKeySoundManager.hasPlausibleAudioHeader(bogus, "ogg"))
    }

    @Test
    fun zipBaseNameMatchesExpectedSlots() {
        assertEquals(CustomKeySoundSlot.STANDARD, CustomKeySoundSlot.matchZipBaseName("standard"))
        assertEquals(CustomKeySoundSlot.STANDARD, CustomKeySoundSlot.matchZipBaseName("key"))
        assertEquals(CustomKeySoundSlot.STANDARD, CustomKeySoundSlot.matchZipBaseName("kbsdefault"))
        assertEquals(CustomKeySoundSlot.SPACE, CustomKeySoundSlot.matchZipBaseName("spacebar"))
        assertEquals(CustomKeySoundSlot.SPACE, CustomKeySoundSlot.matchZipBaseName("kbs32"))
        assertEquals(CustomKeySoundSlot.DELETE, CustomKeySoundSlot.matchZipBaseName("backspace"))
        assertEquals(CustomKeySoundSlot.DELETE, CustomKeySoundSlot.matchZipBaseName("kbs8"))
        assertEquals(CustomKeySoundSlot.ENTER, CustomKeySoundSlot.matchZipBaseName("return"))
        assertEquals(CustomKeySoundSlot.ENTER, CustomKeySoundSlot.matchZipBaseName("kbs13"))
        assertNull(CustomKeySoundSlot.matchZipBaseName("readme"))
    }

    @Test
    fun readZipAudioEntriesHandlesGbkChineseFolderNames() {
        val gbk = java.nio.charset.Charset.forName("GBK")
        val ogg = "OggS\u0000\u0002\u0000\u0000\u0000\u0000\u0000\u0000".toByteArray(Charsets.ISO_8859_1)
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out, gbk).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("按键音钢琴/kbsdefault.wav"))
            zos.write(ogg)
            zos.closeEntry()
        }
        val entries = CustomKeySoundManager.readZipAudioEntries(out.toByteArray())
        assertEquals(1, entries.size)
        assertEquals("kbsdefault.wav", entries.first().first)
        assertEquals("ogg", CustomKeySoundManager.detectAudioExtension(entries.first().second))
    }

    @Test
    fun feedbackManagerResolvesCustomSoundStyle() {
        assertEquals("custom", FeedbackManager.resolveKeySoundStyle("custom", hardware = false))
        assertEquals("custom", FeedbackManager.resolveKeySoundStyle("custom", hardware = true))
        assertEquals("mahjong", FeedbackManager.resolveKeySoundStyle("mahjong", hardware = false))
        assertEquals("default", FeedbackManager.resolveKeySoundStyle("default", hardware = false))
    }

    @Test
    fun customSoundPackNamingHelpersDeduplicateAndSanitize() {
        assertEquals("rain75_custom", CustomKeySoundManager.defaultPackNameFromZip("rain75_custom.zip"))
        assertEquals("导入音效包", CustomKeySoundManager.defaultPackNameFromZip(null))
        assertEquals("青轴", CustomKeySoundManager.uniquePackName("青轴", listOf("红轴", "茶轴")))
        assertEquals("青轴 2", CustomKeySoundManager.uniquePackName("青轴", listOf("青轴")))
        assertEquals("青轴 3", CustomKeySoundManager.uniquePackName("青轴", listOf("青轴", "青轴 2")))
        assertEquals("pack_a__b", CustomKeySoundManager.sanitizePackId("pack/a..b"))
    }

    @Test
    fun normalizeSoundKeyIdMapsCommonAliasesAndCustomKeys() {
        assertEquals("a", CustomKeySoundManager.normalizeSoundKeyId("A"))
        assertEquals("delete", CustomKeySoundManager.normalizeSoundKeyId("backspace"))
        assertEquals("enter", CustomKeySoundManager.normalizeSoundKeyId("return"))
        assertEquals("language", CustomKeySoundManager.normalizeSoundKeyId("ime_switch"))
        assertEquals("comma", CustomKeySoundManager.normalizeSoundKeyId("，"))
        assertEquals("period", CustomKeySoundManager.normalizeSoundKeyId("。"))
        assertEquals("stroke_h", CustomKeySoundManager.normalizeSoundKeyId("一"))
        assertEquals("qw", CustomKeySoundManager.normalizeSoundKeyId("QW"))
        assertEquals("numrow_1", CustomKeySoundManager.normalizeSoundKeyId("numrow_1"))
    }

    @Test
    fun normalizeSoundKeyIdGivesPunctuationAndSymbolCellsLegalKeys() {
        // 常见标点不再归一成空串：按码位生成稳定的 sym_<hex> 键。
        assertEquals("sym_3f", CustomKeySoundManager.normalizeSoundKeyId("?"))
        assertEquals("sym_21", CustomKeySoundManager.normalizeSoundKeyId("!"))
        assertEquals("sym_ff1f", CustomKeySoundManager.normalizeSoundKeyId("？"))
        assertEquals("sym_ff01", CustomKeySoundManager.normalizeSoundKeyId("！"))
        assertEquals("sym_2103", CustomKeySoundManager.normalizeSoundKeyId("℃"))
        assertEquals("sym_ff08_ff09", CustomKeySoundManager.normalizeSoundKeyId("（）"))
        // 汉字是字母，不当符号键。
        assertEquals("", CustomKeySoundManager.normalizeSoundKeyId("好"))
        // 符号页面板的伪键与按下时传入的键归一后相遇：符号格整体归到 symbol 角色，分类栏/锁定键保留自己的键。
        assertEquals("symbol", CustomKeySoundManager.normalizeSoundKeyId("_symbol_cell"))
        assertEquals("symbol", CustomKeySoundManager.normalizeSoundKeyId("!@#"))
        assertEquals("symbol", CustomKeySoundManager.normalizeSoundKeyId("mode_change"))
        assertEquals("_symbol_category", CustomKeySoundManager.normalizeSoundKeyId("_symbol_category"))
        assertEquals("symbol_lock", CustomKeySoundManager.normalizeSoundKeyId("symbol_lock"))
        // 符号页模式键按下时传的动作与面板 keyId 对得上：返回键 = back，数字键 = number。
        assertEquals("back", CustomKeySoundManager.normalizeSoundKeyId("abc"))
        assertEquals("number", CustomKeySoundManager.normalizeSoundKeyId("number"))
        assertEquals("at", CustomKeySoundManager.normalizeSoundKeyId("@"))
        assertEquals("stroke_star", CustomKeySoundManager.normalizeSoundKeyId("*"))
    }

    @Test
    fun symbolSoundKeysFallBackToSymbolRole() {
        for (key in listOf("sym_3f", "sym_ff01", "comma", "period", "at", "stroke_star")) {
            assertTrue(key, CustomKeySoundManager.isSymbolSoundKey(key))
        }
        for (key in listOf("a", "2", "delete", "enter", "space", "back", "number", "symbol", "_symbol_category", "symbol_lock")) {
            assertFalse(key, CustomKeySoundManager.isSymbolSoundKey(key))
        }
    }

    @Test
    fun buildPackZipBytesAndReadZipPackageContentsRoundTripManifestAndDedupAudio() {
        val tempRoot = java.nio.file.Files.createTempDirectory("cjime_sound_pkg_test_").toFile()
        try {
            val wav = "RIFF\u0024\u0000\u0000\u0000WAVEfmt ".toByteArray(Charsets.ISO_8859_1)
            val audioName = CustomKeySoundManager.contentAudioFileName(wav, "wav")
            val audioFile = java.io.File(tempRoot, audioName).apply { writeBytes(wav) }
            val slots = mapOf(
                CustomKeySoundSlot.STANDARD to CustomKeySoundSlotInfo(
                    slot = CustomKeySoundSlot.STANDARD,
                    fileName = audioName,
                    displayName = "default.wav",
                    sizeBytes = wav.size.toLong(),
                    durationMs = 80L,
                ),
            )
            val keySounds = mapOf(
                "a" to CustomKeySoundEntry(audioName, "key_a.wav", wav.size.toLong(), 80L),
                "enter" to CustomKeySoundEntry(audioName, "key_enter.wav", wav.size.toLong(), 80L),
            )
            val zipBytes = CustomKeySoundManager.buildPackZipBytes(
                packName = "测试全键音效包",
                slots = slots,
                keySounds = keySounds,
                resolveFile = { if (it == audioName) audioFile else null },
            )
            val parsed = CustomKeySoundManager.readZipPackageContents(zipBytes)
            assertTrue(!parsed.manifestJson.isNullOrBlank())
            assertEquals(1, parsed.audioEntries.size) // 同一音频去重只打包一份
            assertEquals(audioName, parsed.audioEntries.first().first)
            val manifest = org.json.JSONObject(parsed.manifestJson!!)
            assertEquals("测试全键音效包", manifest.getString("name"))
            assertEquals(audioName, manifest.getJSONObject("keySounds").getJSONObject("a").getString("file"))
            assertEquals(audioName, manifest.getJSONObject("keySounds").getJSONObject("enter").getString("file"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
