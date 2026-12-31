package com.example.smartpay

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.AndroidJUnitRunner
import com.example.smartpay.cloud.*
import com.example.smartpay.data.WalletDatabase
import com.example.smartpay.data.WalletSyncStore
import com.example.smartpay.data.WalletBalance
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SmartPayTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader, className: String, context: Context): Application =
        super.newApplication(cl, SmartPayTestApplication::class.java.name, context)
}

class SmartPayTestApplication : SmartPayApplication() {
    @Volatile internal var fixture: AccountController? = null
    override val accounts get() = fixture ?: super.accounts
}

class AccountLockDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation()
        .targetContext.applicationContext as SmartPayTestApplication

    @Test fun lockWhileViewingWalletClearsSessionAndReturnsToLogin() = verifyLock(false)

    @Test fun lockWhileEnteringOpeningBalanceClearsSessionAndReturnsToLogin() = verifyLock(true)

    private fun verifyLock(newWallet: Boolean) {
        val user = UUID.randomUUID().toString()
        val session = AccountSession(user, "fixture@example.test", "test-access", "test-refresh",
            System.currentTimeMillis() + 600_000)
        val vault = SessionVault(app, "test-lock-$user")
        val event = CompletableDeferred<Boolean>()
        val revoked = CountDownLatch(1)
        val controller = AccountController(app, vault = vault, newMonitor = {
            AccountMonitor(check = { true }, listen = { _, ready -> ready(); event.await() })
        }, remoteLogout = { revoked.countDown() }, scheduleSync = { _, _ -> })
        app.fixture = controller
        try {
            if (!newWallet) {
                WalletDatabase(app, "wallet-$user.db").use { db ->
                    db.setBalance(WalletBalance(0), 120000, true)
                    val store = WalletSyncStore(db)
                    store.acknowledge(WalletSyncStore.BALANCES, store.pending(WalletSyncStore.BALANCES, user))
                }
            }
            controller.enter(session, false)
            val wallet = checkNotNull(controller.wallet.value)
            // The account fixture has no network worker. Complete its initial empty download.
            wallet.repository.afterSync()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val title = if (newWallet) "Nhập số dư ban đầu" else "Thu nhập"
                compose.waitUntil(10_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(title).assertIsDisplayed()
                if (newWallet) {
                    compose.onNodeWithText("Thu nhập").assertDoesNotExist()
                    compose.onNodeWithText("Số dư ban đầu (VND)").performTextInput("230000")
                } else compose.onNodeWithContentDescription("Số dư trong ví 120.000 đ").assertIsDisplayed()
                assertNotNull(vault.load())
                event.complete(true)
                compose.waitUntil(5_000) { compose.onAllNodesWithText(ACCOUNT_LOCKED).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(ACCOUNT_LOCKED).assertIsDisplayed()
                compose.onNodeWithText("Thu nhập").assertDoesNotExist()
                compose.onNodeWithText("Nhập số dư ban đầu").assertDoesNotExist()
                // Android may finish the outgoing activity only after the login transition.
                compose.waitUntil(5_000) { scenario.state == Lifecycle.State.DESTROYED }
                assertNull(controller.wallet.value)
                assertNull(vault.load())
                assertTrue(vault.wasLocked())
                assertTrue(revoked.await(4, TimeUnit.SECONDS))
                assertTrue(app.getDatabasePath(wallet.databaseName).exists())
            }
        } finally {
            controller.leave()
            revoked.await(5, TimeUnit.SECONDS)
            app.fixture = null
            app.deleteSharedPreferences("test-lock-$user")
            app.deleteDatabase("wallet-$user.db")
        }
    }

    @Test fun delayedLockCannotLogOutALaterSessionForTheSameUser() {
        val user = UUID.randomUUID().toString()
        val account = AccountSession(user, "fixture@example.test", "test-access", "test-refresh",
            System.currentTimeMillis() + 600_000)
        val vault = SessionVault(app, "test-lock-$user")
        val closed = CountDownLatch(2)
        val controller = AccountController(app, vault = vault, newMonitor = {
            AccountMonitor(check = { true }, listen = { _, _ -> awaitCancellation() })
        }, remoteLogout = { closed.countDown() }, scheduleSync = { _, _ -> })
        try {
            controller.enter(account, false)
            val first = checkNotNull(controller.wallet.value)
            controller.leave()
            controller.enter(account.copy(access = "second"), false)
            val second = checkNotNull(controller.wallet.value)
            controller.locked(first)
            assertSame(second, controller.wallet.value)
            assertEquals("second", vault.load()!!.access)
            controller.locked(second)
            assertNull(vault.load())
        } finally {
            controller.leave()
            closed.await(5, TimeUnit.SECONDS)
            app.deleteSharedPreferences("test-lock-$user")
            app.deleteDatabase("wallet-$user.db")
        }
    }
}
