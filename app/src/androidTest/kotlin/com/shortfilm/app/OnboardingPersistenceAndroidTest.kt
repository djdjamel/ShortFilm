package com.shortfilm.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingPersistenceAndroidTest {

    @Test
    fun settingsRepository_persistsAndResetsOnboardingFlagOnDevice() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val entryPoint = EntryPointAccessors.fromApplication(context, AppQualificationEntryPoint::class.java)
        val settingsRepo = entryPoint.settingsRepository()

        val original = settingsRepo.userSettings.first().hasCompletedOnboarding
        try {
            settingsRepo.setHasCompletedOnboarding(false)
            assertThat(settingsRepo.userSettings.first().hasCompletedOnboarding).isFalse()

            settingsRepo.setHasCompletedOnboarding(true)
            assertThat(settingsRepo.userSettings.first().hasCompletedOnboarding).isTrue()
        } finally {
            settingsRepo.setHasCompletedOnboarding(original)
        }
    }
}
