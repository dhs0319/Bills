package com.dhs0319.bills.feature.auth.navigation

import androidx.navigation.NavGraphBuilder
import com.dhs0319.bills.core.navigation.billsPage
import com.dhs0319.bills.feature.auth.account.AccountScreen
import com.dhs0319.bills.feature.auth.login.LoginScreen

const val LOGIN_ROUTE = "login"
const val ACCOUNT_ROUTE = "account"

fun NavGraphBuilder.loginScreen(
    onLoginSuccess: () -> Unit,
    onBack: () -> Unit
) {
    billsPage(route = LOGIN_ROUTE) {
        LoginScreen(onLoginSuccess = onLoginSuccess, onBack = onBack)
    }
}

fun NavGraphBuilder.accountScreen(
    onBack: () -> Unit,
    onAddAccount: () -> Unit,
    onSwitched: () -> Unit = {}
) {
    billsPage(route = ACCOUNT_ROUTE) {
        AccountScreen(onBack = onBack, onAddAccount = onAddAccount, onSwitched = onSwitched)
    }
}
