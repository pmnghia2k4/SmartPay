package com.example.smartpay

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.smartpay.cloud.SessionVault
import com.example.smartpay.ui.RecoveryScreen
import com.example.smartpay.ui.RecoveryViewModel
import com.example.smartpay.ui.theme.SmartPayTheme

class PasswordRecoveryActivity : ComponentActivity() {
    private val model by viewModels<RecoveryViewModel> {
        viewModelFactory {
            initializer { RecoveryViewModel(SessionVault(application), getString(R.string.recovery_scheme)) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (signedIn()) return
        if (savedInstanceState == null) receive(intent)
        setContent {
            val form by model.state.collectAsState()
            BackHandler { if (!form.busy) returnToLogin() }
            SmartPayTheme {
                RecoveryScreen(form, model::editEmail, model::send, model::save, ::returnToLogin)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!signedIn()) receive(intent)
    }

    private fun signedIn(): Boolean {
        if ((application as SmartPayApplication).accounts.wallet.value == null) return false
        Toast.makeText(this, "Bạn đang đăng nhập. Để đổi mật khẩu, hãy vào mục Cá nhân.", Toast.LENGTH_LONG).show()
        finish()
        return true
    }

    private fun receive(intent: Intent) {
        if (intent.action == Intent.ACTION_VIEW) model.verify(intent.dataString)
        else model.editEmail(intent.getStringExtra(EMAIL).orEmpty())
        // Keep the one-time code out of the activity's saved intent.
        setIntent(Intent(this, PasswordRecoveryActivity::class.java))
    }

    private fun returnToLogin() {
        startActivity(Intent(this, AccountActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    companion object { internal const val EMAIL = "prefill_email" }
}
