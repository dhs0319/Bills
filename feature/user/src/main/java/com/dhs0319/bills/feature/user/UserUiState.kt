package com.dhs0319.bills.feature.user

import androidx.compose.runtime.Immutable
import com.dhs0319.bills.core.auth.MineProfile

@Immutable
data class UserUiState(
    val profile: MineProfile = MineProfile(),
    val showAccountExpiredDialog: Boolean = profile.needsLogin
)
