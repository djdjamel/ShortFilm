package com.shortfilm.data.entitlement

import com.shortfilm.core.common.AppResult
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.core.database.preferences.UserPreferencesDataSource
import com.shortfilm.domain.model.EntitlementState
import com.shortfilm.domain.model.SubscriptionTier
import com.shortfilm.domain.repository.EntitlementManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implémentation locale de [EntitlementManager] persistée dans DataStore.
 * Point de branchement unique pour connecter Google Play Billing (`BillingClient`)
 * sans modifier les ViewModels ni les écrans.
 */
@Singleton
class LocalBillingEntitlementManager @Inject constructor(
    private val preferencesDataSource: UserPreferencesDataSource,
    @Dispatcher(SfDispatchers.IO) ioDispatcher: CoroutineDispatcher
) : EntitlementManager {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    override val entitlementState: StateFlow<EntitlementState> =
        preferencesDataSource.entitlementState.stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = EntitlementState()
        )

    override suspend fun refreshPurchases(): AppResult<Unit> {
        // Point d'extension : interrogation future des achats actifs Google Play Billing.
        return AppResult.Success(Unit)
    }

    override suspend fun activateProPlan(): AppResult<Unit> {
        preferencesDataSource.setSubscriptionTier(SubscriptionTier.PRO)
        return AppResult.Success(Unit)
    }

    override suspend fun unlockTemplatePack(packId: String): AppResult<Unit> {
        preferencesDataSource.addUnlockedPackId(packId)
        return AppResult.Success(Unit)
    }

    override suspend fun setTierForPreview(tier: SubscriptionTier) {
        preferencesDataSource.setSubscriptionTier(tier)
    }
}
