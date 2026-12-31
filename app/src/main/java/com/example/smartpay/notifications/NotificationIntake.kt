package com.example.smartpay.notifications

import com.example.smartpay.data.SpendingCategory
import com.example.smartpay.data.MovementType

enum class ImportState { PENDING, SAVED, REVIEW, DUPLICATE, IGNORED }

data class NotificationEnvelope(
    val packageName: String,
    val key: String,
    val postTime: Long,
    val eventTime: Long,
    val title: String = "",
    val text: String = "",
    val bigText: String = "",
    val lines: List<String> = emptyList(),
    val isGroupSummary: Boolean = false,
    val isPromotion: Boolean = false,
    val additionalHeaders: List<String> = emptyList()
)

/** Structured, privacy-minimized journal record. Never contains raw bank text or account numbers. */
data class ImportEntry(
    val id: String,
    val receiptId: String,
    val packageName: String,
    val source: String,
    val postTime: Long,
    val notificationKey: String,
    val fingerprint: String,
    val dedupeKey: String?,
    val hasReference: Boolean,
    val amount: Long?,
    val isIncome: Boolean,
    val category: SpendingCategory?,
    val state: ImportState,
    val reason: String,
    val recovered: Boolean = false,
    val referenceKey: String? = null,
    val cardNotice: Boolean = false,
    val relatedEntry: String? = null,
    val bookedAmount: Long? = null,
    val bookedIncome: Boolean = false,
    val bookedTransactionId: Long? = null,
    internal val learningKey: String? = null,
    internal val personalMatches: Int = 0,
    val type: MovementType = MovementType.NORMAL
)

data class ImportHealth(
    val received: Int = 0,
    val saved: Int = 0,
    val pending: Int = 0,
    val review: Int = 0,
    val duplicate: Int = 0,
    val ignored: Int = 0,
    val recovered: Int = 0,
    val attention: List<ImportEntry> = emptyList(),
    val recentSaved: List<ImportEntry> = emptyList()
)

object NotificationIntake {
    private val whitespace = Regex("\\s+")
    fun hash(value: String): String = notificationHash(value)

    fun prepare(envelope: NotificationEnvelope, source: String, recovered: Boolean = false,
        budgets: Collection<SpendingCategory>? = null): List<ImportEntry> {
        if (envelope.isPromotion || BankNotificationParser.shouldSkip(envelope.title)) return emptyList()
        val collapsed = BankNotificationParser.withoutOfferFooter(envelope.text)
        val body = if (envelope.bigText.isBlank() || envelope.bigText == envelope.text) collapsed
            else BankNotificationParser.withoutOfferFooter(envelope.bigText)
        val structured = envelope.lines.filter { it.isNotBlank() }
        val lines = body.lines().filter { it.isNotBlank() }
        val parts = when {
            !envelope.isGroupSummary && BankNotificationParser.isSingleReceipt(structured) ->
                listOf(IndexedValue(0, structured.joinToString("\n")))
            structured.isNotEmpty() -> attachStatusLines(structured, envelope.isGroupSummary)
            lines.size > 1 && (envelope.isGroupSummary || lines.count { line ->
                BankNotificationParser.hasMovementAmount(line) &&
                    (BankNotificationParser.parse(line, classifyExpense = false) != null || BankNotificationParser.shouldSkip(line))
            } > 1) ->
                attachStatusLines(lines, envelope.isGroupSummary)
            else -> listOf(IndexedValue(0, body))
        }
        // Collapsed text can carry the final status while bigText shows only the amount.
        // A collapsed preview of a batch can also just repeat one child.
        val otherViews = (listOf(collapsed, body) + envelope.additionalHeaders).filter { it.isNotBlank() }.distinct()
        val independentItems = parts.count { (_, line) ->
            BankNotificationParser.hasMovementAmount(line) || BankNotificationParser.shouldSkip(line)
        }
        val sharedViews = if (parts.size == 1 || (!envelope.isGroupSummary && independentItems < 2)) {
            otherViews.filter { view -> parts.none { it.value == view } }
        } else otherViews.filter { view ->
            view.lineSequence().count() == 1 && BankNotificationParser.isDetachedStatus(view) &&
                parts.none { it.value.contains(view.trim(), ignoreCase = true) }
        }
        if (sharedViews.any(BankNotificationParser::shouldSkip)) return emptyList()
        val sensitive = BankNotificationParser.isAuthentication(envelope.title) || sharedViews.any(BankNotificationParser::isAuthentication)
        val receipt = hash("${envelope.packageName}|${envelope.key}|${envelope.postTime}")
        return parts.mapNotNull { (index, part) ->
            val titled = if (envelope.title.isBlank()) part else "${envelope.title}\n$part"
            if (BankNotificationParser.shouldSkip(titled)) return@mapNotNull null
            val ignored = sensitive || BankNotificationParser.isAuthentication(part)
            val parsedPart = if (ignored) null else BankNotificationParser.parse(part, budgets = budgets)
            val content = if (parsedPart != null) part else titled
            val grouped = envelope.isGroupSummary || parts.size > 1
            val parsed = if (ignored) null else parsedPart ?: BankNotificationParser.parse(titled, classifyExpense = !grouped, budgets = budgets)
                ?: if (!grouped && !BankNotificationParser.hasMovementAmount(part)) BankNotificationParser.parse(collapsed, budgets = budgets) else null
            val identityText = if (grouped) part else titled
            val cardReference = if (ignored) null else BankNotificationParser.cardReference(identityText)
            val reference = if (ignored) null else parsed?.reference ?: cardReference ?: BankNotificationParser.transactionReference(identityText)
            val identified = parsed?.copy(reference = reference)
            val type = if (parsed == null) MovementType.NORMAL else BankNotificationParser.movementType(identityText, parsed.isIncome)
            // Only a single receipt may use a merchant named in the shared notification title.
            val category = when {
                parsed == null || parsed.isIncome || type != MovementType.NORMAL -> null
                parsed.category != null -> parsed.category
                grouped && parsedPart == null -> BankNotificationParser.categoryFromDescription(part, budgets)
                !grouped && envelope.title.isNotBlank() -> BankNotificationParser.categoryFromDescription(envelope.title, budgets)
                else -> null
            }
            // Even a hash of a short OTP can be guessed; excluded content is never fingerprinted.
            val fingerprint = if (ignored) hash("$receipt|excluded") else hash(content.trim().replace(whitespace, " "))
            val state = when {
                ignored -> ImportState.IGNORED
                parsed != null && (!grouped || reference != null) -> ImportState.PENDING
                parsed != null -> ImportState.REVIEW
                // Keep a reference for a later VND receipt. It becomes visible only once a wallet amount is available.
                reference != null && (BankNotificationParser.mayContainTransaction(content) || BankNotificationParser.hasCardAmount(identityText)) -> ImportState.REVIEW
                else -> return@mapNotNull null
            }
            val reason = when {
                ignored -> "Thông báo xác thực."
                parsed != null && grouped && reference == null -> "Thông báo gộp thiếu mã giao dịch. Kiểm tra lịch sử trước khi ghi để tránh tính hai lần."
                parsed != null -> "Đang chờ lưu giao dịch."
                else -> "Hãy đối chiếu với giao dịch cùng mã tham chiếu trong ví."
            }
            ImportEntry(hash("$receipt|$index|$fingerprint"), receipt, envelope.packageName, source.take(80),
                envelope.postTime, hash("${envelope.packageName}|${envelope.key}"), fingerprint,
                identified?.let { BankNotificationParser.dedupeKey(envelope.packageName, envelope.key, envelope.eventTime, it) },
                identified?.reference != null, parsed?.amount, parsed?.isIncome ?: false, category, state, reason, recovered,
                (cardReference ?: reference)?.let { hash("${envelope.packageName}|$it") }, !ignored && BankNotificationParser.isCardNotice(titled),
                learningKey = if (parsed != null && !parsed.isIncome && !ignored && type == MovementType.NORMAL)
                    BankNotificationParser.learningKey(identityText) else null, type = type)
        }
    }

    /** Inbox-style notifications sometimes put a transaction and its status on adjacent lines. */
    private fun attachStatusLines(lines: List<String>, isSummary: Boolean): List<IndexedValue<String>> {
        val parts = mutableListOf<IndexedValue<String>>()
        var leadingStatus = ""
        lines.forEachIndexed { index, line ->
            if (BankNotificationParser.isDetachedStatus(line, requireLabel = isSummary)) {
                val previous = parts.lastOrNull()
                if (previous == null) leadingStatus += "$line\n"
                else parts[parts.lastIndex] = IndexedValue(previous.index, previous.value + "\n" + line)
            } else {
                parts += IndexedValue(index, leadingStatus + line)
                leadingStatus = ""
            }
        }
        return parts
    }
}
