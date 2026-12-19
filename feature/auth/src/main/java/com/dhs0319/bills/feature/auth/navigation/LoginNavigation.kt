package com.dhs0319.bills.feature.auth.navigation

import androidx.navigation.NavGraphBuilder
import com.dhs0319.bills.core.navigation.billsPage
import com.dhs0319.bills.feature.auth.account.AccountScreen
import com.dhs0319.bills.feature.auth.login.LoginScreen
import com.dhs0319.bills.feature.auth.sms.SmsLoginScreen

const val LOGIN_ROUTE = "login"
const val SMS_LOGIN_ROUTE = "sms_login"
const val ACCOUNT_ROUTE = "account"

fun NavGraphBuilder.loginScreen(
    onLoginSuccess: () -> Unit,
    onBack: () -> Unit,
    onSwitchToSms: () -> Unit = {}
) {
    billsPage(route = LOGIN_ROUTE) {
        LoginScreen(
            onLoginSuccess = onLoginSuccess,
            onBack = onBack,
            onSwitchToSms = onSwitchToSms
        )
    }
}

fun NavGraphBuilder.smsLoginScreen(
    onLoginSuccess: () -> Unit,
    onBack: () -> Unit,
    onSwitchToQr: () -> Unit = {}
) {
    billsPage(route = SMS_LOGIN_ROUTE) {
        SmsLoginScreen(
            onLoginSuccess = onLoginSuccess,
            onBack = onBack,
            onSwitchToQr = onSwitchToQr
        )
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
