package com.kingzcheung.xime.service

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asContextElement

/** Ownership travels with the coroutine, including dispatcher switches. */
internal data class InputCommandOwner(
    val admission: Long,
    val editor: Long,
    val panelTarget: LongPressBubbleEditTextHolder.Target? = null,
    val validate: () -> Unit,
) {
    fun context() = current.asContextElement(this) +
        com.kingzcheung.xime.rime.RimeCommandContext.validity.asContextElement(validate)

    fun <T> runInline(block: () -> T): T {
        val previous = current.get()
        val previousValidator = com.kingzcheung.xime.rime.RimeCommandContext.validity.get()
        current.set(this)
        com.kingzcheung.xime.rime.RimeCommandContext.validity.set(validate)
        try { validate(); return block() } finally {
            current.set(previous)
            com.kingzcheung.xime.rime.RimeCommandContext.validity.set(previousValidator)
        }
    }

    fun requireCurrent(readiness: InputReadiness, editor: Long) {
        if (!readiness.accepts(admission) || this.editor != editor) {
            throw CancellationException("Input command belongs to an expired editor session")
        }
    }

    /** 面板输入框在命令发起之后有没有被切走或关掉。 */
    fun isPanelTargetCurrent(): Boolean =
        panelTarget == null || LongPressBubbleEditTextHolder.isCurrent(panelTarget)

    fun requirePanelTargetCurrent() {
        if (!isPanelTargetCurrent()) {
            throw CancellationException("Input command belongs to an expired long-press editor field")
        }
    }

    companion object {
        val current = ThreadLocal<InputCommandOwner?>()
        fun requireOwner(): InputCommandOwner = checkNotNull(current.get()) {
            "Queued input must carry its original command owner"
        }
    }
}
