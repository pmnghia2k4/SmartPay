package com.example.smartpay.notifications

import com.example.smartpay.data.ExpenseClassifier
import com.example.smartpay.data.PersonalCategories
import com.example.smartpay.data.MovementType
import com.example.smartpay.data.SpendingCategory
import java.text.Normalizer
import java.util.Locale

data class ParsedBankTransaction(
    val amount: Long,
    val isIncome: Boolean,
    val category: SpendingCategory?,
    val reference: String?
)

/** Conservative VND parser. Never treats a balance alone as a transaction amount. */
object BankNotificationParser {
    // Match the complete numeric field first, then validate the grouping in parseVnd.
    private val number = """\d+(?:[., ]\d+){0,5}"""
    private val money = Regex("""(?<![a-z0-9.,])(?:([+-]?)\s*($number)\s*(?:vnd|dong|d|₫)(?![a-z])|([+-]?)\s*vnd\s*([+-]?)\s*($number))""")
    private val authentication = Regex("""\b(?:otp|smartotp|ma xac thuc|ma xac nhan|ma bao mat|verification|one[ -]time password)\b""")
    private fun phrases(vararg patterns: String) = Regex(patterns.joinToString("|", prefix = """\b(?:""", postfix = """)\b"""))
    private val unsuccessful = phrases(
        "khong thanh cong|chua thanh cong|bat thanh|that bai|tu choi|khong duoc chap nhan",
        "khong du (?:so du|tien)|so du khong (?:du|kha dung)|khong the (?:thuc hien|xu ly|hoan tat|chuyen|thanh toan)",
        "(?:da |bi )huy|huy (?:giao dich|thanh toan)|chua (?:hoan tat|hoan thanh|duoc thuc hien|duoc ghi nhan)",
        "het (?:thoi gian|hieu luc)|(?:giao dich|thanh toan|chuyen khoan) (?:bi loi|loi|huy)|loi (?:giao dich|he thong)",
        "khong (?:thuc hien|thanh toan|xu ly) duoc|(?:khong|chua) (?:duoc )?(?:tru tien|ghi no|ghi co|phe duyet|thuc hien)",
        """(?:trang thai|ket qua|status|result)\s*[:=]\s*(?:loi|huy|error|fail|denied|reversed)""",
        "failed|failure|unsuccessful|declined|denied|rejected|cancelled|canceled|expired|timed? out|timeout",
        "insufficient (?:funds|balance)|not (?:approved|successful|completed|processed)|unable to process")
    private val incomplete = phrases(
        "dang (?:duoc )?(?:xu ly|cho|xac minh)|cho (?:xu ly|xac nhan|duyet|phe duyet|thanh toan)",
        "tam giu|tam hoan|pending|processing|on hold|awaiting approval|yeu cau|de nghi thanh toan|vui long|du kien|han muc|nhac no")
    private val promotion = phrases(
        "quang cao|khuyen mai|uu dai|voucher|coupon|ma giam|giam (?:gia|den|toi da)|hoan tien (?:len den|den|toi da)",
        "co hoi|san (?:deal|qua|thuong)|(?:nhan|tang|dang ky|tham gia|kham pha|vay|mo the) ngay",
        "qua tang|trung thuong|mien phi (?:thuong nien|phat hanh)|lai suat (?:hap dan|chi tu)",
        """tang (?:den|toi|ban|qua)|tang\s+[+]?\d|nhan (?:qua|thuong)|mo (?:the|tai khoan) (?:de|nhan)|chi tieu tu""",
        "khi (?:mo the|mo tai khoan|dang ky|chi tieu|giao dich tu)|sieu sale|vong quay may man",
        "moi ban|kinh moi|dang ky (?:vay|mo the)|quay so|cash ?back (?:len den|toi|up to)|reward points",
        "promotion|promotional|special offer|discount|cashback offer|apply now")
    private val memo = Regex("""\b(?:(?:nd|noi dung)(?: gd| giao dich| chuyen khoan)?|dien giai|remark[s]?)\s*[:=]""")
    private val merchant = Regex("""\b(?:merchant|don vi chap nhan the|tai(?!\s+(?:khoan|ngan hang)\b)|at)(?:\s*[:=]\s*|\s+)""")
    private val descriptionEnd = Regex("""[;|\n]|\b(?:so du|sd|balance|available balance|ngay|luc|status|trang thai)\b""")
    private val trailingBalance = Regex("""\b(?:so du|sd|sdtk|sdkd|available balance|balance)\b\s*[:=]""")
    private val transferPreamble = Regex("""\bchuyen (?:khoan|tien)\b\s*[:=-]?\s*""")
    private val statusLabel = Regex("""\b(?:trang thai|ket qua|status|result)\s*[:=]""")
    private val memoEnd = Regex("""[;|]|\.\s+|\b(?:trang thai|ket qua|status|result)\s*[:=]""")
    // A balance field starts at its label. Its qualifiers and their order vary by bank.
    private val balanceLabel = Regex("""\b(?:so du|sdtk|sdkd|sd|balance)(?![a-z])""")
    // "GD" alone can be part of "Số dư sau GD". Require a separator or an account ID.
    private val movementAmountLabel = Regex(
        """(?:\b(?:so tien(?: gd| giao dich)?|ps|phat sinh|transaction amount)|""" +
            """(?:[;|│.:]|\b(?:tk|tai khoan)[: ]*[*x#\d]+)\s*(?:gd|giao dich))\s*[:=]?\s*$""")
    private val vcbMovement = Regex("""\bso du tk vcb [*x\d]+[:=]?\s*$""")
    private val movementTime = Regex("""^\s+luc \d{1,2}[:/-]\d{1,2}""")
    private val movementHeading = Regex("""\b(?:bien dong|thay doi) (?:so du|sd)\s*[:=]?\s*$""")
    private val feePrefix = Regex("""\b(?:phi(?: (?:gd|giao dich|dich vu|chuyen tien))?|fee|vat|thue|ty gia)\s*[:=]?\s*$""")
    private val foreignAmount = Regex("""(?<![a-z])(?:usd|eur|gbp|jpy|cny|krw|aud|sgd|thb|hkd)(?![a-z])""")
    private val credit = phrases("ghi co|bao co|ps co|phat sinh co|da nhan|vua nhan|nhan duoc|nhan tien|duoc cong|da cong|credited|da hoan tien|hoan tien thanh cong|refunded")
    private val refund = phrases("hoan tien|hoan tra giao dich|refund|refunded")
    private val separateFee = phrases("thu phi|tru phi|phi ngan hang|phi thuong nien|phi duy tri|bank fee")
    // "Thẻ ghi nợ" names a debit card and does not itself describe a debit.
    private val debit = phrases("(?<!the )ghi no|bao no|ps no|phat sinh no|bi tru|da tru|da chuyen|vua chuyen",
        "chuyen (?:tien|khoan) thanh cong|thanh toan thanh cong|da thanh toan|rut tien thanh cong|da rut|debited")
    private val direction = Regex(credit.pattern + "|" + debit.pattern)
    private val labelSeparator = Regex("""\s*[:=]?\s*""")
    private val reference = Regex("""\b(?:ma (?:gd|giao dich|tham chieu)\b|so tham chieu\b|rrn\b|transaction (?:id|ref(?:erence)?)\b|ref(?:erence)?\b|ft)(?:\s+(?:number|no\.?))?\s*[:#-]?\s*(\d{6}\.\d{6}\.\d{6}|[a-z0-9]+(?:[-_][a-z0-9]+)*)\b""")
    private val cardNotice = phrases("visa|mastercard|master card|jcb|amex|pos", "giao dich the|thanh toan the|thanh toan bang the|the quoc te|the (?:ghi no|tin dung)", "card (?:purchase|payment|transaction)")
    private val retrievalReference = Regex("""\b(?:rrn|retrieval reference number)\s*[:#-]?\s*(\d{12})\b""")
    private val transactionContext = Regex(
        """\btk(?=[\s:*\d]|x{2,}\d)|\b(?:tai khoan|gd|giao dich|thanh toan|chuyen tien|rut tien|bien dong so du|thay doi so du)\b""" +
            """|\b(?:ps|phat sinh)\s*[:=]|""" + direction.pattern)
    private val balanceField = Regex("""^(?:sd|sdtk|sdkd|so du(?! tk vcb))\b""")
    private val receiptField = Regex(
        """^(?:tk|tai khoan|stk|so tien(?: gd| giao dich)?|ps|phat sinh|gd|so du|sd|sdtk|sdkd|nd|noi dung|dien giai|ma gd|ma giao dich|ma tham chieu|so tham chieu|ref|rrn|thoi gian|ngay gd|trang thai|ket qua)\b""")
    private val integerAmount = Regex("\\d+")
    private val commaAmount = Regex("\\d{1,3}(?:,\\d{3})+(?:\\.00)?")
    private val dotAmount = Regex("\\d{1,3}(?:\\.\\d{3})+(?:,00)?")
    private val spaceAmount = Regex("""\d{1,3}(?: \d{3})+(?:[.,]00)?""")
    private val zeroFraction = Regex("\\d+[.,]00")
    private val marks = Regex("\\p{M}+")
    private val whitespace = Regex("""[\s\p{Zs}]+""")

    private val currencyOrNumber = Regex("""[+\-]\s*\d|\d[\d.,]*\s*(?:₫|(?:vnd|dong|d|usd|eur|jpy|gbp)\b)|\bvnd\s*[+\-]?\s*\d""")
    private val movementNotice = Regex("""\b(?:bien dong so du|balance (?:change|notification)|ma (?:gd|giao dich)|transaction (?:id|ref))\b""")
    private val hidden = Regex("""\b(?:noi dung (?:da |da bi |bi )?an|thong bao (?:da |bi )an|content hidden|hidden content|unlock to (?:view|see))\b""")
    private val standaloneError = Regex("""(?:thong bao |transaction |payment )?(?:loi|error|fail|huy|huy bo)[.!]?""")
    private val channelWrapper = "(?:push|notifications?|channel|fcm)"
    private val promotionalChannel = Regex("""(?:$channelWrapper[ ._-]*)*(?:promo|promotions?|promotional|marketing|ads|advertising|advertisements?|uu[ ._-]?dai|khuyen[ ._-]?mai|quang[ ._-]?cao)(?:[ ._-]*$channelWrapper)*""")

    fun isPromotionalChannel(id: String) = promotionalChannel.matches(normalize(id))

    fun isAuthentication(content: String) = authentication.containsMatchIn(normalize(content))

    // Memo text belongs to the payer. For a posted movement, "ND: mua voucher" is not a bank promotion.
    // Explicit status fields and subsequent lines are still evaluated even after a memo.
    private fun excludedLine(line: String, postedBeforeMemo: Boolean): Boolean {
        val field = memo.find(line)
        val header = if (field != null && (postedBeforeMemo || isMovementLine(line.substring(0, field.range.first)))) {
            val end = memoEnd.find(line, field.range.last + 1)
            line.take(field.range.first) + " " + (end?.let { line.substring(it.range.first) } ?: "")
        } else line
        return incomplete.containsMatchIn(header) || promotion.containsMatchIn(header)
    }

    fun shouldSkip(content: String): Boolean {
        val normalized = normalize(content)
        if (unsuccessful.containsMatchIn(normalized) || standaloneError.matches(normalized)) return true
        if ('\n' !in content && '\r' !in content) return excludedLine(normalized, false)
        var posted = false
        return content.lineSequence().any { raw ->
            val line = normalize(raw)
            val skip = excludedLine(line, posted)
            if (!posted) posted = isMovementLine(line)
            skip
        }
    }

    private fun isMovementLine(line: String) = transactionContext.containsMatchIn(line) && currencyOrNumber.containsMatchIn(line)

    fun hasMovementAmount(content: String) = isMovementLine(normalize(content))
    // A bank may expose one receipt as InboxStyle fields. Keep its final status with the amount
    // even when the transfer was rejected. Do not combine independent transactions.
    internal fun isSingleReceipt(lines: List<String>): Boolean {
        if (lines.size < 2) return false
        var amounts = 0
        for (raw in lines) {
            val line = normalize(raw)
            if (!receiptField.containsMatchIn(line)) return false
            // Dates and references can contain "-12" without representing a second amount.
            if (!balanceField.containsMatchIn(line) && (money.containsMatchIn(line) || foreignAmount.containsMatchIn(line))) amounts++
            if (amounts > 1) return false
        }
        return amounts == 1
    }
    fun isCardNotice(content: String) = cardNotice.containsMatchIn(normalize(content))
    fun hasCardAmount(content: String): Boolean {
        val text = normalize(content)
        return cardNotice.containsMatchIn(text) && currencyOrNumber.containsMatchIn(text)
    }
    fun transactionReference(content: String): String? = reference.findAll(normalize(content))
        .map { it.groupValues[1] }.firstOrNull { it.length in 6..40 && it.any(Char::isDigit) }
    fun cardReference(content: String): String? = retrievalReference.find(normalize(content))?.groupValues?.get(1)
    fun isDetachedStatus(content: String, requireLabel: Boolean = false): Boolean {
        val line = normalize(content)
        if (currencyOrNumber.containsMatchIn(line)) return false
        if (statusLabel.find(line)?.range?.first == 0) return shouldSkip(line)
        if (requireLabel) return false
        val status = line.removePrefix("giao dich ").removePrefix("transaction ").trimEnd('.', '!')
        return standaloneError.matches(status) || unsuccessful.matches(status) || incomplete.matches(status)
    }

    fun mayContainTransaction(content: String): Boolean {
        val line = normalize(content)
        return isMovementLine(line) || direction.containsMatchIn(line) || movementNotice.containsMatchIn(line) || hidden.containsMatchIn(line)
    }

    fun isExcluded(content: String) = isAuthentication(content) || shouldSkip(content)

    // Only use the bank's own heading and fields before the amount, never a sender-supplied memo.
    internal fun movementType(content: String, income: Boolean): MovementType {
        val text = normalize(content)
        val header = text.take(minOf(memo.find(text)?.range?.first ?: text.length,
            money.find(text)?.range?.first ?: text.length))
        return when {
            income && refund.containsMatchIn(header) -> MovementType.REFUND
            !income && separateFee.containsMatchIn(header) && !foreignAmount.containsMatchIn(header) -> MovementType.FEE
            else -> MovementType.NORMAL
        }
    }

    // A complete, referenced receipt can be followed by a separate advertising footer.
    // Preserve status and authentication lines even if they also mention an offer.
    fun withoutOfferFooter(content: String): String {
        if ('\n' !in content) return content
        val lines = content.trimEnd().lines()
        val receiptLines = lines.dropLastWhile { raw ->
            val line = normalize(raw)
            promotion.containsMatchIn(line) && !isMovementLine(line) && !memo.containsMatchIn(line) && !unsuccessful.containsMatchIn(line) &&
                !incomplete.containsMatchIn(line) && !authentication.containsMatchIn(line)
        }
        if (receiptLines.isEmpty() || receiptLines.size == lines.size) return content
        val receipt = receiptLines.joinToString("\n")
        return if (parse(receipt, classifyExpense = false)?.reference != null) receipt else content
    }

    fun parse(content: String, classifyExpense: Boolean = true,
        budgets: Collection<SpendingCategory>? = null): ParsedBankTransaction? {
        if (content.isBlank() || content.length > 12_000) return null
        val text = normalize(content)
        if (isExcluded(content)) return null
        if (!transactionContext.containsMatchIn(text) && !cardNotice.containsMatchIn(text)) return null
        // The sender controls the transfer description. Never book a number quoted inside it.
        val paymentFields = text.take(memo.find(text)?.range?.first ?: text.length)
        var candidate: Pair<Long, Boolean>? = null
        var fieldStart = 0
        for (match in money.findAll(paymentFields)) {
            // A previous amount ends its field.
            val field = paymentFields.substring(fieldStart, match.range.first)
            fieldStart = match.range.last + 1
            val prefix = field.takeLast(100)
            val sign = match.groups[1]?.value ?: (match.groupValues[3] + match.groupValues[4])
            if (sign.length > 1) continue
            if (feePrefix.containsMatchIn(prefix) && !(sign == "-" && candidate == null &&
                    separateFee.containsMatchIn(prefix) && !foreignAmount.containsMatchIn(prefix))) continue
            // A masked amount has no numeric match. Reset the direction at the balance
            // label too, so "ghi nợ *** VND. Số dư ..." never spends the balance.
            val balance = balanceLabel.findAll(field).lastOrNull()
            val directionContext = if (balance == null) prefix else field.substring(balance.range.last + 1).takeLast(100)
            val last = direction.findAll(directionContext).lastOrNull()
            if (balance != null && last == null) {
                // A VCB change can start with "Số dư TK VCB", but a balance alone is not a payment.
                val timedChange = vcbMovement.containsMatchIn(prefix) &&
                    movementTime.containsMatchIn(text.substring(match.range.last + 1))
                if (sign.isEmpty() || !(timedChange || movementHeading.containsMatchIn(prefix) ||
                        movementAmountLabel.containsMatchIn(prefix))) continue
            }
            val amount = parseVnd(match.groups[2]?.value ?: match.groupValues[5]) ?: continue
            val afterLabel = last?.let { directionContext.substring(it.range.last + 1) }.orEmpty()
            val income = if (sign.isNotEmpty()) {
                // A signed field that contradicts its own debit/credit label is ambiguous.
                if (last != null && labelSeparator.matches(afterLabel) && credit.matches(last.value) != (sign == "+")) return null
                sign == "+"
            } else {
                // A foreign-currency payment must not lend its direction to a later VND field.
                if (last == null || foreignAmount.containsMatchIn(afterLabel)) continue
                credit.matches(last.value)
            }
            if (candidate != null) return null
            candidate = amount to income
        }
        val (amount, income) = candidate ?: return null
        val category = if (income || !classifyExpense) null else categoryFromDescription(text, budgets)
        return ParsedBankTransaction(amount, income, category,
            transactionReference(text))
    }

    // Never learn from a bank name, a balance, a bare debit notice or a group heading.
    internal fun learningKey(content: String): String? {
        // Preserve line boundaries so that unrelated fields cannot become part of a merchant name.
        val text = content.lineSequence().joinToString("\n") { normalize(it) }
        val marker = memo.find(text) ?: merchant.find(text) ?: return null
        val tail = text.substring(marker.range.last + 1).trim()
        val description = tail.take(descriptionEnd.find(tail)?.range?.first ?: tail.length)
        return PersonalCategories.keyFor(description.replace(reference, " "))
    }

    internal fun categoryFromDescription(content: String, budgets: Collection<SpendingCategory>? = null): SpendingCategory? {
        val text = normalize(content)
        val marker = memo.find(text)
        val description = (marker?.let { text.substring(it.range.last + 1) } ?: text).replace(reference, " ")
        if (marker == null) return ExpenseClassifier.suggest(description, budgets = budgets)
        // Isolate the purpose in "ND: <sender> chuyen tien <purpose>; SD: ...".
        // Keep this separate from amount extraction, deduplication and the user's saved learning key.
        val memoText = description.take(trailingBalance.find(description)?.range?.first ?: description.length)
        val purpose = transferPreamble.find(memoText)?.let { memoText.substring(it.range.last + 1) }
        return ExpenseClassifier.suggest(purpose?.takeIf { it.isNotBlank() } ?: memoText, budgets = budgets)
    }

    internal fun parseVnd(raw: String): Long? {
        val integer = when {
            raw.matches(integerAmount) -> raw
            raw.matches(commaAmount) -> raw.removeSuffix(".00").replace(",", "")
            raw.matches(dotAmount) -> raw.removeSuffix(",00").replace(".", "")
            raw.matches(spaceAmount) -> raw.removeSuffix(".00").removeSuffix(",00").replace(" ", "")
            raw.matches(zeroFraction) -> raw.dropLast(3)
            else -> return null
        }
        return integer.toLongOrNull()?.takeIf { it in 1..999_999_999_999L }
    }

    private fun normalize(text: String) = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(marks, "").replace('đ', 'd').replace(whitespace, " ").trim()
        .replace('−', '-').replace('–', '-').replace('－', '-').replace('＋', '+').replace('：', ':')

    private fun digest(text: String) = notificationHash(text)

    /** Stable transaction reference wins; otherwise scope dedupe to the same posted event. */
    fun dedupeKey(packageName: String, eventKey: String, eventTime: Long, parsed: ParsedBankTransaction): String {
        val identity = parsed.reference?.let { "ref:$it:${parsed.amount}:${parsed.isIncome}" }
            ?: "event:$eventKey:$eventTime:${parsed.amount}:${parsed.isIncome}"
        return digest("$packageName:$identity")
    }
}
