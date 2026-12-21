package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.LetterSwipeBindings
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutActionIconsTest {
    @Test fun everyBuiltinLetterSwipeActionHasAnIcon() {
        for (id in LetterSwipeBindings.actions.keys) {
            assertNotNull("缺少图标：$id", ShortcutActionIcons.keyActionIcon(id))
        }
    }

    @Test fun customTextAndUnknownActionsHaveNoIcon() {
        assertNull(ShortcutActionIcons.keyActionIcon(null))
        assertNull(ShortcutActionIcons.keyActionIcon(""))
        assertNull(ShortcutActionIcons.keyActionIcon("text:@"))
        assertNull(ShortcutActionIcons.keyActionIcon("unknown"))
    }
}
