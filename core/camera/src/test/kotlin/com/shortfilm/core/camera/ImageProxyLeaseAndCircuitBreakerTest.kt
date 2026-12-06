package com.shortfilm.core.camera

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ImageProxyLeaseAndCircuitBreakerTest {

    @Test
    fun `lease closes image once when only synchronous holder releases`() {
        val closeCount = AtomicInteger(0)
        val lease = ImageProxyLease { closeCount.incrementAndGet() }

        assertThat(lease.isClosed).isFalse()
        lease.release()
        assertThat(closeCount.get()).isEqualTo(1)
        assertThat(lease.isClosed).isTrue()

        // Extra releases and retain attempts after close are no-ops
        lease.release()
        assertThat(lease.retain()).isFalse()
        assertThat(closeCount.get()).isEqualTo(1)
    }

    @Test
    fun `retained lease stays open across sync finally until async release completes`() {
        val closeCount = AtomicInteger(0)
        val lease = ImageProxyLease { closeCount.incrementAndGet() }

        assertThat(lease.retain()).isTrue()
        // Sync analyzer finally releases first
        lease.release()
        assertThat(closeCount.get()).isEqualTo(0)
        assertThat(lease.isClosed).isFalse()

        // Async ML Kit task finishes later
        lease.release()
        assertThat(closeCount.get()).isEqualTo(1)
        assertThat(lease.isClosed).isTrue()
    }

    @Test
    fun `circuit breaker marks stalled task degraded without closing in-flight lease and cools down`() {
        var nowMs = 1_000L
        val breaker = MlKitCircuitBreaker(
            stallTimeoutMs = 1_500L,
            cooldownMs = 2_000L,
            clockMs = { nowMs }
        )

        val closeCount = AtomicInteger(0)
        val inFlightLease = ImageProxyLease { closeCount.incrementAndGet() }
        assertThat(breaker.tryAcquire()).isTrue()
        assertThat(inFlightLease.retain()).isTrue()
        inFlightLease.release() // sync end

        // Next frame arrives at 2600 ms (> 1500 ms stalled) -> degraded, no acquire, lease untouched
        nowMs = 2_600L
        assertThat(breaker.tryAcquire()).isFalse()
        assertThat(breaker.isDegraded).isTrue()
        assertThat(closeCount.get()).isEqualTo(0)

        // Late task completion releases its own lease and starts cooldown until 4600 ms
        inFlightLease.release()
        breaker.onTaskCompleted()
        assertThat(closeCount.get()).isEqualTo(1)
        assertThat(breaker.isDegraded).isFalse()
        assertThat(breaker.isInFlight).isFalse()

        nowMs = 3_500L
        assertThat(breaker.tryAcquire()).isFalse()

        nowMs = 4_601L
        assertThat(breaker.tryAcquire()).isTrue()
    }

    @Test
    fun `circuit breaker defers close callback until in-flight task finishes`() {
        val breaker = MlKitCircuitBreaker()
        val drainedCount = AtomicInteger(0)

        assertThat(breaker.tryAcquire()).isTrue()
        breaker.requestClose { drainedCount.incrementAndGet() }

        assertThat(drainedCount.get()).isEqualTo(0)
        assertThat(breaker.tryAcquire()).isFalse()

        breaker.onTaskCompleted()
        assertThat(drainedCount.get()).isEqualTo(1)
    }

    @Test
    fun `circuit breaker runs close callback immediately when idle`() {
        val breaker = MlKitCircuitBreaker()
        val drainedCount = AtomicInteger(0)

        breaker.requestClose { drainedCount.incrementAndGet() }
        assertThat(drainedCount.get()).isEqualTo(1)
        assertThat(breaker.tryAcquire()).isFalse()
    }
}
