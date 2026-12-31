package com.example.smartpay

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModelProvider
import com.example.smartpay.ui.AccountScreen
import com.example.smartpay.ui.AccountViewModel
import com.example.smartpay.ui.theme.SmartPayTheme

class AccountActivity : ComponentActivity() {
    companion object { internal const val REGISTER = "start_registration" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val accounts = (application as SmartPayApplication).accounts
        val model = ViewModelProvider(this)[AccountViewModel::class.java]
        setContent {
            val wallet by accounts.wallet.collectAsState()
            val form by model.state.collectAsState()
            LaunchedEffect(wallet?.id) {
                if (wallet != null) {
                    // Replace the preview. Back must never reveal another session or a stale guest screen.
                    startActivity(Intent(this@AccountActivity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
                    finish()
                }
            }
            SmartPayTheme {
                AccountScreen(form, model::submit, model::clear, model::chooseLegacy,
                    startRegistration = intent.getBooleanExtra(REGISTER, false),
                    onForgot = { email ->
                        startActivity(Intent(this@AccountActivity, PasswordRecoveryActivity::class.java)
                            .putExtra(PasswordRecoveryActivity.EMAIL, email))
                    })
            }
        }
    }
}
