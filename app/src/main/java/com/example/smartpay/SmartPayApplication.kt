package com.example.smartpay

import android.app.Application
import com.example.smartpay.cloud.AccountController
import com.example.smartpay.data.WalletRepository

open class SmartPayApplication : Application() {
    internal open val accounts by lazy { AccountController(this) }
    val repository: WalletRepository get() = checkNotNull(accounts.wallet.value).repository
}
