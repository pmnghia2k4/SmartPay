package com.example.smartpay.data

import java.util.UUID

/** Most recent checkpoint wins. Never add up competing adjustments from different devices. */
data class BalanceChange(
    val key: String,
    val amount: Long,
    val netAtSave: Long,
    val previousBalance: Long?
) {
    val timestamp: Long get() = key.substringBefore('-').toLong()
    init {
        require(keyPattern.matches(key) && timestamp > 0)
        require(amount in 0..999_999_999_999L)
        require(netAtSave in -99_999_999_999_999_999L..99_999_999_999_999_999L)
        require(previousBalance == null || previousBalance in -299_999_999_999_999_999L..299_999_999_999_999_999L)
    }
    companion object {
        private val keyPattern = Regex("[0-9]{15}-[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
    }
}

data class WalletBalance(val net: Long, val history: List<BalanceChange> = emptyList()) {
    val latest = history.maxByOrNull { it.key }
    val amount = latest?.let { it.amount + (net - it.netAtSave) } ?: net

    fun checkpoint(target: Long, opening: Boolean, now: Long = System.currentTimeMillis()): BalanceChange {
        require(latest == null || (!opening && target != amount))
        val time = maxOf(now, (latest?.timestamp ?: 0L) + 1)
        return BalanceChange(time.toString().padStart(15, '0') + "-" + UUID.randomUUID(),
            target, net, if (opening) null else amount)
    }
}

internal class StaleBalance : IllegalStateException()
