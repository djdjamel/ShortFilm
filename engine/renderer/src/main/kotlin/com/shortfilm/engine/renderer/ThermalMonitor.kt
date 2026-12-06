package com.shortfilm.engine.renderer

import android.content.Context
import android.os.PowerManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

enum class ThermalLevel(val androidStatus: Int) {
    NONE(0),
    LIGHT(1),
    MODERATE(2),
    SEVERE(3),
    CRITICAL(4),
    EMERGENCY(5),
    SHUTDOWN(6);

    companion object {
        fun fromAndroidStatus(status: Int): ThermalLevel =
            entries.lastOrNull { status >= it.androidStatus } ?: NONE
    }
}

interface ThermalMonitor {
    fun currentThermalLevel(): ThermalLevel
    fun observeThermalLevels(): Flow<ThermalLevel>
}

@Singleton
class AndroidThermalMonitor @Inject constructor(
    @ApplicationContext private val context: Context
) : ThermalMonitor {

    private val powerManager: PowerManager?
        get() = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    override fun currentThermalLevel(): ThermalLevel {
        val status = runCatching { powerManager?.currentThermalStatus ?: 0 }.getOrDefault(0)
        return ThermalLevel.fromAndroidStatus(status)
    }

    override fun observeThermalLevels(): Flow<ThermalLevel> = callbackFlow {
        val pm = powerManager
        trySend(currentThermalLevel())
        if (pm == null) {
            awaitClose {}
            return@callbackFlow
        }
        val listener = PowerManager.OnThermalStatusChangedListener { status ->
            trySend(ThermalLevel.fromAndroidStatus(status))
        }
        runCatching { pm.addThermalStatusListener(listener) }
        awaitClose {
            runCatching { pm.removeThermalStatusListener(listener) }
        }
    }.distinctUntilChanged()
}
