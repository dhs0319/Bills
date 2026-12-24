package com.dhs0319.bills.feature.auth.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val authRepo: AuthRepository
) : ViewModel() {

    val accounts = authRepo.accountProfiles
    val currentMid = authRepo.currentMidFlow
    private val loggingOut = mutableSetOf<Long>()

    init {
        if (accounts.value == null) {
            viewModelScope.launch { authRepo.loadAccountProfiles() }
        }
    }

    fun switchToGuest() {
        authRepo.guestMode = true
    }

    fun switchAccount(mid: Long) {
        authRepo.switchAccount(mid)
    }

    fun removeAccount(mid: Long) {
        authRepo.removeAccount(mid)
    }

    fun logout(mid: Long) {
        if (!loggingOut.add(mid)) return
        viewModelScope.launch {
            try {
                authRepo.logout(mid)
            } finally {
                loggingOut.remove(mid)
            }
        }
    }
}
