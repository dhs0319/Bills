package com.dhs0319.bills.feature.auth.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.model.LoginCredential
import com.dhs0319.bills.core.model.User
import com.dhs0319.bills.core.auth.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val authRepo: AuthRepository
) : ViewModel() {

    private val _accounts = MutableStateFlow<List<LoginCredential>>(emptyList())
    val accounts: StateFlow<List<LoginCredential>> = _accounts.asStateFlow()

    val currentMid = authRepo.currentMidFlow

    private val _userInfoMap = MutableStateFlow<Map<Long, User>>(emptyMap())
    val userInfoMap: StateFlow<Map<Long, User>> = _userInfoMap.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _accounts.value = authRepo.getAllAccounts()
        _userInfoMap.value = authRepo.getAllUserInfos()
    }

    fun switchToGuest() {
        authRepo.guestMode = true
        refresh()
    }

    fun switchAccount(mid: Long) {
        authRepo.switchAccount(mid)
        refresh()
    }

    fun removeAccount(mid: Long) {
        authRepo.removeAccount(mid)
        refresh()
    }

    fun logout(credential: LoginCredential) {
        viewModelScope.launch {
            authRepo.logout(credential)
            refresh()
        }
    }
}
