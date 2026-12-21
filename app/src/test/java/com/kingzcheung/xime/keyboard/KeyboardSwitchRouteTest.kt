package com.kingzcheung.xime.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 手势 `switch_route` 在 26/14 键与九键/笔画共用的路由映射。 */
class KeyboardSwitchRouteTest {
    @Test fun clipboardOpensClipboardOverlayFrom26And14KeyDispatch() {
        assertEquals(OverlayRoute.Emoji, switchRouteOverlay("emoji"))
        assertEquals(OverlayRoute.Symbol, switchRouteOverlay("symbol"))
        assertEquals(OverlayRoute.Clipboard(0), switchRouteOverlay("clipboard"))
        assertNull(switchRouteOverlay("unknown"))
    }
}
