package com.shortfilm.core.common

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class Dispatcher(val sfDispatcher: SfDispatchers)

enum class SfDispatchers {
    IO,
    Default,
    Main
}
