package com.shortfilm.core.database.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UserPreferencesOnboardingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun onboardingFlag_defaultsToFalseAndPersistsTransitionsInRealDataStore() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.root, "user_onboarding.preferences_pb") }
        )
        val dataSource = UserPreferencesDataSource(dataStore)

        val initial = dataSource.userSettings.first()
        assertThat(initial.hasCompletedOnboarding).isFalse()

        dataSource.setHasCompletedOnboarding(true)
        assertThat(dataSource.userSettings.first().hasCompletedOnboarding).isTrue()

        dataSource.setHasCompletedOnboarding(false)
        assertThat(dataSource.userSettings.first().hasCompletedOnboarding).isFalse()
    }
}
