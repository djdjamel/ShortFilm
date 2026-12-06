package com.shortfilm.engine.renderer

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Per-job single-shot gate ensuring duplicate cancel / timeout / thermal-abort signals
 * transition the job cleanly once without double side-effects.
 */
class RenderCancellationGate {
    private val claimed = AtomicBoolean(false)

    fun tryClaimCancel(): Boolean = claimed.compareAndSet(false, true)

    fun isCancelled(): Boolean = claimed.get()
}
