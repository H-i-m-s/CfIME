package com.kingzcheung.xime.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 分区结构声明、落点路由与定位请求归属：都是纯 JVM 判断，不依赖界面。 */
class SettingsPlaceTest {
    @Test fun structureDeclaresTabsAndLabelsOnce() {
        assertEquals(listOf("display", "function"), SettingsZoneStructure.tabs(SettingsZone.PREEDIT).map { it.key })
        assertEquals(listOf("display", "smart", "toolbar"), SettingsZoneStructure.tabs(SettingsZone.CANDIDATE).map { it.key })
        assertEquals(listOf("skin", "keys", "size", "function", "sound"), SettingsZoneStructure.tabs(SettingsZone.KEYBOARD).map { it.key })
        assertEquals(listOf("lift"), SettingsZoneStructure.tabs(SettingsZone.BOTTOM_LIFT).map { it.key })
        assertEquals(listOf("color", "theme", "image", "font"), SettingsZoneStructure.subTabs(SettingsZone.KEYBOARD, "skin").map { it.key })
        assertEquals(listOf("gesture", "glide", "qwerty"), SettingsZoneStructure.subTabs(SettingsZone.KEYBOARD, "function").map { it.key })
        assertEquals(listOf("click", "haptic", "visual"), SettingsZoneStructure.subTabs(SettingsZone.KEYBOARD, "sound").map { it.key })
        assertEquals(listOf("自由调色", "主题材质", "贴图配置", "字体显示"),
            SettingsZoneStructure.subTabs(SettingsZone.KEYBOARD, "skin").map { it.label })
        assertTrue(SettingsZoneStructure.primary(SettingsZone.KEYBOARD, "keys")!!.subKeys.contains("zhuyin"))
    }

    @Test fun placeRouteMatchesExistingZoneRoutes() {
        assertEquals(SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "skin:font"),
            SettingsPlace(SettingsZone.KEYBOARD, "skin", "font").route())
        assertEquals(SettingsRoutes.zone(SettingsZone.PREEDIT.key, "function"),
            SettingsPlace(SettingsZone.PREEDIT, "function").route())
        assertEquals(SettingsRoutes.zone(SettingsZone.BOTTOM_LIFT.key, "lift"),
            SettingsPlace(SettingsZone.BOTTOM_LIFT, "lift").route())
        assertEquals(SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "keys:zhuyin"),
            SettingsPlace(SettingsZone.KEYBOARD, "keys", "zhuyin").route())
    }

    @Test fun placeValidationFollowsStructure() {
        for (tab in SettingsZoneStructure.tabs(SettingsZone.KEYBOARD)) {
            assertTrue(SettingsPlace(SettingsZone.KEYBOARD, tab.key).isValid())
            for (sub in tab.subKeys) assertTrue(SettingsPlace(SettingsZone.KEYBOARD, tab.key, sub).isValid())
        }
        for (zone in SettingsZone.entries) {
            for (tab in SettingsZoneStructure.tabs(zone)) assertTrue(SettingsPlace(zone, tab.key).isValid())
        }
        assertFalse(SettingsPlace(SettingsZone.KEYBOARD, "missing").isValid())
        assertFalse(SettingsPlace(SettingsZone.KEYBOARD, "").isValid())
        assertFalse(SettingsPlace(SettingsZone.KEYBOARD, "skin", "missing").isValid())
        assertFalse(SettingsPlace(SettingsZone.KEYBOARD, "skin", "zhuyin").isValid())
        assertFalse(SettingsPlace(SettingsZone.KEYBOARD, "keys", "color").isValid())
        assertFalse(SettingsPlace(SettingsZone.PREEDIT, "function", "gesture").isValid())
        assertFalse(SettingsPlace(SettingsZone.KEYBOARD, "skin", "").isValid())
    }

    @Test fun routeTabResolvesLikeExistingBehavior() {
        assertEquals(SettingsZoneTabSelection("display", null), SettingsZoneStructure.resolve(SettingsZone.PREEDIT, null))
        assertEquals(SettingsZoneTabSelection("skin", "color"), SettingsZoneStructure.resolve(SettingsZone.KEYBOARD, null))
        assertEquals(SettingsZoneTabSelection("skin", "color"), SettingsZoneStructure.resolve(SettingsZone.KEYBOARD, "unknown"))
        assertEquals(SettingsZoneTabSelection("skin", "color"), SettingsZoneStructure.resolve(SettingsZone.KEYBOARD, "skin:unknown"))
        assertEquals(SettingsZoneTabSelection("skin", "font"), SettingsZoneStructure.resolve(SettingsZone.KEYBOARD, "skin:font"))
        assertEquals(SettingsZoneTabSelection("function", "gesture"), SettingsZoneStructure.resolve(SettingsZone.KEYBOARD, "function"))
        assertEquals(SettingsZoneTabSelection("function", "glide"), SettingsZoneStructure.resolve(SettingsZone.KEYBOARD, "function:glide"))
        assertEquals(SettingsZoneTabSelection("sound", "click"), SettingsZoneStructure.resolve(SettingsZone.KEYBOARD, "sound"))
        assertEquals(SettingsZoneTabSelection("sound", "haptic"), SettingsZoneStructure.resolve(SettingsZone.KEYBOARD, "sound:haptic"))
        assertEquals(SettingsZoneTabSelection("keys", "zhuyin"), SettingsZoneStructure.resolve(SettingsZone.KEYBOARD, "keys:zhuyin"))
        assertEquals(SettingsZoneTabSelection("keys", null), SettingsZoneStructure.resolve(SettingsZone.KEYBOARD, "keys"))
        assertEquals(SettingsZoneTabSelection("keys", null), SettingsZoneStructure.resolve(SettingsZone.KEYBOARD, "keys:unknown"))
        assertEquals("keys", SettingsZoneStructure.routePrimary(SettingsZone.KEYBOARD, "keys:zhuyin"))
        assertNull(SettingsZoneStructure.routePrimary(SettingsZone.KEYBOARD, null))
        assertNull(SettingsZoneStructure.routePrimary(SettingsZone.KEYBOARD, "unknown:zhuyin"))
    }

    @Test fun everyZoneIndexEntryDeclaresValidPlaceAndMatchingTarget() {
        val zoneEntries = SettingsSearchIndex.filter { it.target.startsWith("zone/") }
        assertTrue("索引里应该有分区屏条目", zoneEntries.size > 100)
        for (entry in zoneEntries) {
            val place = entry.place
            assertNotNull("${entry.title} 没写落点", place)
            assertTrue("${entry.title} 落点不合法：$place", place!!.isValid())
            assertEquals(entry.title, place.route(), entry.target)
        }
        for (entry in SettingsSearchIndex) {
            if (entry.place != null) assertEquals(entry.title, entry.place!!.route(), entry.target)
        }
    }

    @Test fun correctedEntriesPointAtTheirDeclaredPlaces() {
        val expected = mapOf(
            "显示纠错标记" to SettingsPlace(SettingsZone.PREEDIT, "function"),
            "双拼编码显示全拼" to SettingsPlace(SettingsZone.PREEDIT, "function"),
            "中文 26 键滑行输入" to SettingsPlace(SettingsZone.KEYBOARD, "function", "glide"),
            "英文 26 键滑行输入" to SettingsPlace(SettingsZone.KEYBOARD, "function", "glide"),
            "九键滑行输入" to SettingsPlace(SettingsZone.KEYBOARD, "function", "glide"),
            "滑行实时预览" to SettingsPlace(SettingsZone.KEYBOARD, "function", "glide"),
            "双拼键位提示" to SettingsPlace(SettingsZone.KEYBOARD, "skin", "font"),
            "本地皮肤保存位" to SettingsPlace(SettingsZone.KEYBOARD, "skin", "image"),
            "Emoji 显示大小" to SettingsPlace(SettingsZone.KEYBOARD, "skin", "font"),
            "自由调色板" to SettingsPlace(SettingsZone.KEYBOARD, "skin", "color"),
            "贴图与配置包" to SettingsPlace(SettingsZone.KEYBOARD, "skin", "image"),
            "字体与排版" to SettingsPlace(SettingsZone.KEYBOARD, "skin", "font"),
            "注音键盘对齐排列" to SettingsPlace(SettingsZone.KEYBOARD, "keys", "zhuyin"),
        )
        for ((title, place) in expected) {
            val entry = SettingsSearchIndex.single { it.title == title }
            assertEquals(title, place, entry.place)
            assertEquals(title, place.route(), entry.target)
            assertTrue(title, place.isValid())
        }
    }

    @Test fun requestTargetsOnlyNewPageOfSameZoneAndPrimary() {
        val place = SettingsPlace(SettingsZone.KEYBOARD, "skin", "font")
        val request = SettingsSearchFocus.Request(listOf("按键字号"), at = 1_000L, target = place.route(), place = place)
        assertTrue(request.targetsPage(SettingsZone.KEYBOARD, "skin", 1_000L))
        assertTrue(request.targetsPage(SettingsZone.KEYBOARD, "skin", 1_200L))
        assertFalse("更早创建的旧页不处理", request.targetsPage(SettingsZone.KEYBOARD, "skin", 999L))
        assertFalse("同分区另一主标签不处理", request.targetsPage(SettingsZone.KEYBOARD, "sound", 1_200L))
        assertFalse("跨分区不处理", request.targetsPage(SettingsZone.CANDIDATE, "display", 1_200L))
        assertFalse("路由没写主标签不处理", request.targetsPage(SettingsZone.KEYBOARD, null, 1_200L))
        val plain = SettingsSearchFocus.Request(listOf("按键字号"), at = 1_000L, target = SettingsRoutes.Other, place = null)
        assertFalse("没有落点的普通页面请求不切分区页", plain.targetsPage(SettingsZone.KEYBOARD, "skin", 1_200L))
    }

    @Test fun boundRequestIsClaimedOnlyByOwningPage() {
        val place = SettingsPlace(SettingsZone.KEYBOARD, "skin", "font")
        val request = SettingsSearchFocus.Request(listOf("按键字号"), 1L, place.route(), place)
        assertTrue("未绑定时无归属页可认领", request.claimableBy("page-a"))
        assertTrue("未绑定时不在导航图的页面也可认领", request.claimableBy(null))
        request.bind("page-a")
        assertTrue(request.claimableBy("page-a"))
        assertFalse(request.claimableBy("page-b"))
        assertFalse(request.claimableBy(null))
    }

    @Test fun claimOnceClearsRequestAndRespectsPageId() {
        val entry = SettingsSearchIndex.first { it.title == "按键字号" }
        SettingsSearchFocus.register("按键字号")
        try {
            SettingsSearchFocus.open(entry)
            val bound = SettingsSearchFocus.request!!
            bound.bind("page-a")
            assertFalse("别的页认领不到", SettingsSearchFocus.claim("按键字号", bound, "page-b"))
            assertNotNull("被拒后请求还在", SettingsSearchFocus.request)
            assertTrue("绑定页认领成功", SettingsSearchFocus.claim("按键字号", bound, "page-a"))
            assertNull("认领后请求清空，只亮一次", SettingsSearchFocus.request)
            assertFalse("请求已清空，不能再认领", SettingsSearchFocus.claim("按键字号", bound, "page-a"))

            SettingsSearchFocus.open(entry)
            assertTrue("未绑定请求任何页都可认领", SettingsSearchFocus.claim("按键字号", SettingsSearchFocus.request!!, "page-b"))
            assertNull(SettingsSearchFocus.request)
        } finally {
            SettingsSearchFocus.unregister("按键字号")
        }
    }
}
