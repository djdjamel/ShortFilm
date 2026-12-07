package com.shortfilm.app

/**
 * Marks instrumentation qualification tests that require a real physical camera & hardware encoder
 * (such as the Xiaomi 13 Ultra `2304FPN6DG`) rather than a generic headless CI runner or emulator.
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class PhysicalDeviceQualification(
    val device: String = "Xiaomi 13 Ultra (2304FPN6DG)",
    val reason: String = "Requires real multi-camera CameraX hardware pipeline and hardware MediaCodec"
)
