package com.shortfilm.core.camera

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Bail par comptage de références garantissant qu'un `ImageProxy` est fermé
 * exactement une fois, uniquement lorsque tous les détenteurs (synchrone et
 * ML Kit asynchrone) ont libéré leur référence.
 */
class ImageProxyLease(
    private val closeAction: () -> Unit
) {
    private val refCount = AtomicInteger(1)
    private val closedFlag = AtomicBoolean(false)

    val isClosed: Boolean
        get() = closedFlag.get()

    /**
     * Retient un bail supplémentaire pour un traitement asynchrone.
     * Retourne `false` si l'image a déjà été libérée.
     */
    fun retain(): Boolean {
        while (true) {
            val current = refCount.get()
            if (current <= 0) return false
            if (refCount.compareAndSet(current, current + 1)) return true
        }
    }

    /**
     * Libère un bail et exécute [closeAction] une seule fois lorsque le compteur atteint 0.
     */
    fun release() {
        while (true) {
            val current = refCount.get()
            if (current <= 0) return
            val next = current - 1
            if (refCount.compareAndSet(current, next)) {
                if (next == 0 && closedFlag.compareAndSet(false, true)) {
                    closeAction()
                }
                return
            }
        }
    }
}

/**
 * Disjoncteur empêchant l'accumulation de nouvelles analyses ML Kit lorsqu'une tâche
 * précédente reste bloquée au-delà de [stallTimeoutMs], sans jamais fermer
 * arbitrairement l'image en cours de lecture par ML Kit.
 */
class MlKitCircuitBreaker(
    private val stallTimeoutMs: Long = 1_500L,
    private val cooldownMs: Long = 2_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val inFlight = AtomicBoolean(false)
    private val inFlightStartMs = AtomicLong(0L)
    private val isStalledDegraded = AtomicBoolean(false)
    private val cooldownUntilMs = AtomicLong(0L)
    private val closing = AtomicBoolean(false)
    private val onDrainedCallback = AtomicReference<(() -> Unit)?>(null)

    val isDegraded: Boolean
        get() = isStalledDegraded.get()

    val isInFlight: Boolean
        get() = inFlight.get()

    fun tryAcquire(): Boolean {
        val now = clockMs()
        if (closing.get() || now < cooldownUntilMs.get()) {
            return false
        }
        if (inFlight.compareAndSet(false, true)) {
            inFlightStartMs.set(now)
            isStalledDegraded.set(false)
            return true
        }
        if (now - inFlightStartMs.get() >= stallTimeoutMs) {
            isStalledDegraded.set(true)
        }
        return false
    }

    fun onTaskCompleted() {
        if (isStalledDegraded.getAndSet(false)) {
            cooldownUntilMs.set(clockMs() + cooldownMs)
        }
        inFlight.set(false)
        if (closing.get()) {
            onDrainedCallback.getAndSet(null)?.invoke()
        }
    }

    /**
     * Refuse toute nouvelle tâche ML Kit et déclenche [onDrained] dès qu'aucune tâche
     * asynchrone n'est plus active (immédiatement si libre, sinon à la fin de la tâche en vol).
     */
    fun requestClose(onDrained: () -> Unit) {
        onDrainedCallback.set(onDrained)
        closing.set(true)
        if (!inFlight.get()) {
            onDrainedCallback.getAndSet(null)?.invoke()
        }
    }
}
