package com.example.smartpay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.BorderStroke
import com.example.smartpay.ui.components.SmartPayIcons
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.smartpay.data.*
import com.example.smartpay.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

@Composable
fun SpendingLoopCard(step: LoopStep, currentMonth: YearMonth, onNext: () -> Unit, onAdd: () -> Unit, onBank: () -> Unit, onSummary: () -> Unit,
    modifier: Modifier = Modifier) {
    if (step.action == LoopAction.REVIEW_MONTH && step.month == currentMonth) {
        OutlinedButton(onClick = onNext, modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = SmartPayPurpleSoft, contentColor = SmartPayPurpleInk),
            border = BorderStroke(1.dp, SmartPayPurple.copy(alpha = .32f)), shape = RoundedCornerShape(16.dp)) {
            Text(step.button, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(6.dp))
            Icon(SmartPayIcons.Chevron, null, Modifier.size(19.dp))
        }
        return
    }
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = SmartPayPurpleSoft) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(step.title, style = MaterialTheme.typography.titleLarge)
            Text(step.detail, style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onNext, modifier = Modifier.fillMaxWidth()) { Text(step.button) }
            val reviewingCategories = step.action == LoopAction.REVIEW_CATEGORIES
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!reviewingCategories && step.action != LoopAction.ADD_TRANSACTION) {
                    TextButton(onClick = onAdd, modifier = Modifier.weight(1f)) { Text("Ghi thu / chi") }
                }
                TextButton(onClick = onSummary, modifier = Modifier.weight(1f)) { Text("Tổng kết") }
            }
            if (!reviewingCategories) {
                TextButton(onClick = onBank, modifier = Modifier.fillMaxWidth()) { Text("Ghi từ thông báo ngân hàng (tùy chọn)") }
            }
        }
    }
}

@Composable
fun MonthReviewScreen(month: YearMonth, today: LocalDate, transactions: List<Transaction>,
    budgets: Map<SpendingCategory, Long>, hasImportGaps: Boolean, onMonthChange: (YearMonth) -> Unit,
    onCheckImports: () -> Unit, onReviewCategories: () -> Unit, onViewCategory: (SpendingCategory) -> Unit,
    onPlan: (YearMonth) -> Unit, onRecord: () -> Unit, onBack: () -> Unit,
    provisionalTransactions: List<ProvisionalTransaction> = emptyList(),
    onViewMovements: (TransactionFilter) -> Unit) {
    BackHandler(onBack = onBack)
    val summary = summarizeMonth(transactionsForTotals(transactions, provisionalTransactions), month, budgets)
    val provisionalCount = provisionalTransactions.count { YearMonth.from(it.date) == month }
    val current = YearMonth.from(today)
    val target = if (month < current) current else current.plusMonths(1)
    Scaffold(topBar = {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp)) {
            TextButton(onClick = onBack) { Text("Quay lại") }
            Text("Tổng kết tháng", Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge)
        }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { onMonthChange(month.minusMonths(1)) }, enabled = month > YearMonth.of(1900, 1)) { Text("‹ Tháng trước") }
                    TextButton(onClick = { onMonthChange(month.plusMonths(1)) }, enabled = month < current) { Text("Tháng sau ›") }
                }
                Text("Tháng ${month.monthValue}/${month.year}", style = MaterialTheme.typography.headlineSmall)
            }
            item {
                Surface(color = SmartPaySurface, shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${summary.count} giao dịch", style = MaterialTheme.typography.titleMedium)
                        Text("Thu nhập: ${formatMoney(summary.income)}", color = SmartPayIncome)
                        Text("Chi tiêu: ${formatMoney(summary.expense)}", color = SmartPayExpense)
                        Text("Thu trừ chi: ${formatMoney(summary.income - summary.expense)}", style = MaterialTheme.typography.titleLarge)
                        if (provisionalCount > 0) TextButton(onClick = onCheckImports) { Text("Đã gồm $provisionalCount khoản tạm tính") }
                        Text("Chênh lệch thu chi không phải số dư tài khoản ngân hàng.", style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
                    }
                }
            }
            if (hasImportGaps) item {
                Text("Có thông báo chờ xử lý hoặc khoảng gián đoạn. Số liệu này có thể còn thiếu.", color = SmartPayExpense)
                TextButton(onClick = onCheckImports) { Text("Kiểm tra ghi nhận") }
            }
            if (summary.fees > 0 || summary.refunds > 0) item {
                Surface(shape = RoundedCornerShape(18.dp), color = SmartPaySurface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("Đã tính vào tổng chi", style = MaterialTheme.typography.titleMedium)
                        if (summary.fees > 0) TextButton(onClick = { onViewMovements(TransactionFilter.FEE) },
                            modifier = Modifier.fillMaxWidth()) {
                            Text("Phí ngân hàng", Modifier.weight(1f))
                            Text(formatMoney(summary.fees), color = SmartPayExpense)
                        }
                        if (summary.refunds > 0) TextButton(onClick = { onViewMovements(TransactionFilter.REFUND) },
                            modifier = Modifier.fillMaxWidth()) {
                            Text("Hoàn tiền", Modifier.weight(1f))
                            Text("−" + formatMoney(summary.refunds), color = SmartPayIncome)
                        }
                        if (summary.unassignedRefunds > 0) Text(
                            "${formatMoney(summary.unassignedRefunds)} tiền hoàn chưa trừ vào danh mục.",
                            style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
                    }
                }
            }
            if (summary.review > 0) item {
                Text("${summary.review} giao dịch cần kiểm tra danh mục", color = SmartPayExpense)
                TextButton(onClick = onReviewCategories) { Text("Kiểm tra danh mục của tháng") }
            }
            if (summary.uncategorized != 0L) item { Text("Chưa phân loại: ${formatMoney(summary.uncategorized)}", color = SmartPayMuted) }
            if (summary.otherExpense > 0) item {
                TextButton(onClick = { onViewCategory(SpendingCategory.OTHER) }) {
                    Text("Xem khoản chi khác · ${formatMoney(summary.otherExpense)}")
                }
            }
            items(summary.categories, key = { it.category }) { row ->
                val status = budgetStatus(row.spent, row.limit)
                Surface(shape = RoundedCornerShape(16.dp), color = SmartPaySurface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(row.category.label, style = MaterialTheme.typography.titleMedium)
                        Text("Đã chi ${formatMoney(row.spent)}")
                        Text(when (status) {
                            BudgetStatus.UNSET -> "Chưa đặt hạn mức"
                            BudgetStatus.EXCEEDED -> "Vượt ${formatMoney(row.spent - row.limit)} · Hạn mức ${formatMoney(row.limit)}"
                            BudgetStatus.EXHAUSTED -> "Đã dùng hết ${formatMoney(row.limit)}"
                            else -> "Còn ${formatMoney(row.limit - row.spent)} · Hạn mức ${formatMoney(row.limit)}"
                        }, color = if (status in listOf(BudgetStatus.NEAR_LIMIT, BudgetStatus.EXHAUSTED, BudgetStatus.EXCEEDED)) SmartPayExpense else SmartPayMuted)
                        if (row.spent != 0L) TextButton(onClick = { onViewCategory(row.category) }) { Text("Xem khoản chi ${row.category.label.lowercase()}") }
                    }
                }
            }
            item {
                Surface(shape = RoundedCornerShape(20.dp), color = SmartPayPurpleSoft) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Ngân sách", style = MaterialTheme.typography.titleLarge)
                        Button(onClick = { onPlan(target) }, modifier = Modifier.fillMaxWidth()) { Text("Lập ngân sách tháng ${target.monthValue}/${target.year}") }
                        if (month == current) OutlinedButton(onClick = { onPlan(current) }, modifier = Modifier.fillMaxWidth()) { Text("Điều chỉnh ngân sách tháng này") }
                        TextButton(onClick = onRecord, modifier = Modifier.fillMaxWidth()) { Text("Tiếp tục ghi thu / chi") }
                    }
                }
            }
        }
    }
}

@Composable
fun TransactionEntryDialog(today: LocalDate, state: WalletSaveState, onDismiss: () -> Unit, onSave: (TransactionDraft) -> Unit,
    history: List<Transaction> = emptyList(),
    original: Transaction? = null,
    categoriesOn: (LocalDate) -> List<SpendingCategory> = { emptyList() }) {
    val requestId = rememberSaveable { UUID.randomUUID().toString() }
    var title by rememberSaveable { mutableStateOf(original?.title.orEmpty()) }
    var rawAmount by rememberSaveable { mutableStateOf(original?.amount?.toString().orEmpty()) }
    var rawDate by rememberSaveable { mutableStateOf(entryDate(original?.date ?: today)) }
    var income by rememberSaveable { mutableStateOf(original?.isIncome ?: false) }
    var type by rememberSaveable { mutableStateOf(original?.type ?: MovementType.NORMAL) }
    var category by rememberSaveable { mutableStateOf(original?.category) }
    var choseCategory by rememberSaveable { mutableStateOf(false) }
    var usedSuggestion by rememberSaveable { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var typeMenu by remember { mutableStateOf(false) }
    val date = parseEntryDate(rawDate)
    val categories = date?.let(categoriesOn).orEmpty()
    val personal = remember(history) { lazy { PersonalCategories(history) } }
    val canCategorize = type == MovementType.REFUND || (!income && type != MovementType.INTERNAL)
    val selected = category?.takeIf { canCategorize && it in categories }
    val suggestion = if (original == null && type == MovementType.NORMAL && !income && selected == null && categories.isNotEmpty() && title.isNotBlank()) key(title, categories, personal) {
        produceState<ExpenseSuggestion?>(null) {
            value = withContext(Dispatchers.Default) {
                personal.value.suggest(title, categories)?.let {
                    ExpenseSuggestion(it.category, SuggestionBasis.HISTORY, it.examples)
                } ?: ExpenseClassifier.explain(title, budgets = categories)
            }
        }.value
    } else null
    val expenseCategory = selected ?: suggestion?.category
    val dateError = when {
        date == null -> "Nhập ngày hợp lệ theo dd/MM/yyyy."
        date.isAfter(today) -> "Ngày giao dịch không được ở tương lai."
        date.year < 1900 -> "Chọn ngày từ năm 1900."
        else -> null
    }
    val choice = when {
        selected == null -> CategoryChoice.SUGGESTION
        choseCategory -> CategoryChoice.USER
        else -> CategoryChoice.RETAINED
    }
    val draft = date?.let { TransactionDraft(requestId, title, rawAmount.toLongOrNull() ?: 0, it, expenseCategory, income, type, choice) }
    val pendingSuggestion = expenseCategory != null && draft?.requiresReview(expenseCategory, original) == true
    AlertDialog(onDismissRequest = { if (!state.saving) onDismiss() }, title = { Text(if (original == null) "Ghi thu / chi" else "Sửa giao dịch") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = !income && type == MovementType.NORMAL, enabled = !state.saving,
                    onClick = { income = false; type = MovementType.NORMAL }, label = { Text("Khoản chi") })
                FilterChip(selected = income && type == MovementType.NORMAL, enabled = !state.saving,
                    onClick = { income = true; type = MovementType.NORMAL }, label = { Text("Khoản thu") })
                Box {
                    FilterChip(selected = type != MovementType.NORMAL, enabled = !state.saving, onClick = { typeMenu = true },
                        label = { Text(when (type) {
                            MovementType.NORMAL -> "Khác"
                            MovementType.INTERNAL -> if (income) "Nhận nội bộ" else "Chuyển nội bộ"
                            MovementType.REFUND -> "Hoàn tiền"
                            MovementType.FEE -> "Phí ngân hàng"
                        }) })
                    DropdownMenu(typeMenu, onDismissRequest = { typeMenu = false }) {
                        fun setType(value: MovementType, incoming: Boolean) {
                            type = value; income = incoming; typeMenu = false
                        }
                        DropdownMenuItem(text = { Text("Hoàn tiền") }, onClick = { setType(MovementType.REFUND, true) })
                        DropdownMenuItem(text = { Text("Phí ngân hàng") }, onClick = { setType(MovementType.FEE, false) })
                        DropdownMenuItem(text = { Text("Chuyển nội bộ") }, onClick = { setType(MovementType.INTERNAL, false) })
                        DropdownMenuItem(text = { Text("Nhận nội bộ") }, onClick = { setType(MovementType.INTERNAL, true) })
                    }
                }
            }
            if (type != MovementType.NORMAL) {
                Text(when (type) {
                    MovementType.REFUND -> "Giảm chi trong tháng nhận hoàn. Chọn danh mục của khoản đã mua nếu có."
                    MovementType.FEE -> "Phí tính vào chi tiêu. Chỉ ghi riêng khi chưa tính phí lúc ghép chuyển nội bộ."
                    else -> "Chỉ lưu lịch sử, không tính vào thu chi. Nếu đã có cả hai giao dịch, hãy ghép từ trang chi tiết."
                }, color = SmartPayMuted, style = MaterialTheme.typography.bodySmall)
            }
            AmountField(rawAmount, { rawAmount = it }, "Số tiền (VND)", enabled = !state.saving)
            OutlinedTextField(title, {
                // An accepted suggestion is valid only for the description the user saw.
                if (usedSuggestion && title != it.take(60)) {
                    category = null
                    choseCategory = false
                    usedSuggestion = false
                }
                title = it.take(60)
            }, label = { Text("Nội dung") }, enabled = !state.saving,
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(rawDate, { rawDate = it.take(10) }, label = { Text("Ngày (dd/MM/yyyy)") }, enabled = !state.saving,
                singleLine = true, isError = dateError != null, modifier = Modifier.fillMaxWidth(),
                supportingText = if (dateError != null) { { Text(dateError) } } else null)
            if (canCategorize && date != null && categories.isEmpty()) EmptyBudgetCategories(date, canRecord = type == MovementType.NORMAL)
            if (canCategorize && categories.isNotEmpty()) Box {
                OutlinedButton(onClick = { expanded = true }, enabled = !state.saving && categories.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                    Text(when {
                        expenseCategory == null -> "Chọn danh mục"
                        pendingSuggestion -> "Gợi ý: ${expenseCategory.label}"
                        else -> "Danh mục: ${expenseCategory.label}"
                    })
                }
                DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                    if (original != null || type != MovementType.NORMAL) DropdownMenuItem(text = { Text("Bỏ chọn danh mục") },
                        onClick = { category = null; choseCategory = false; usedSuggestion = false; expanded = false })
                    categories.forEach { value -> DropdownMenuItem(text = { Text(value.label) }, onClick = {
                        category = value; choseCategory = true; usedSuggestion = false; expanded = false
                    }) }
                }
            }
            if (suggestion != null) {
                Text(suggestion.explanation(),
                    color = SmartPayPurpleInk, style = MaterialTheme.typography.bodySmall)
            }
            if (pendingSuggestion) {
                TextButton(enabled = !state.saving, onClick = { category = expenseCategory; choseCategory = true; usedSuggestion = true }) {
                    Text("Dùng gợi ý này")
                }
                Text("Nếu lưu để kiểm tra, SmartPay chỉ học sau khi bạn xác nhận danh mục.",
                    style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
            }
            state.error?.let { Text(it, color = SmartPayExpense) }
        }
    }, confirmButton = { Button(enabled = !state.saving && draft?.valid(today, allowUncategorized = categories.isEmpty() || original != null) == true,
        onClick = { draft?.let(onSave) }) {
            Text(when {
                state.saving -> "Đang lưu…"
                pendingSuggestion -> "Lưu để kiểm tra"
                original == null -> "Lưu giao dịch"
                else -> "Lưu thay đổi"
            })
        } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !state.saving) { Text("Hủy") } })
}

@Composable
internal fun CreateBudgetDialog(month: YearMonth, existing: Collection<SpendingCategory>, state: WalletSaveState,
    onDismiss: () -> Unit, onSave: (SpendingCategory, Long) -> Unit, inPlan: Boolean = false) {
    var name by rememberSaveable(month.toString()) { mutableStateOf("") }
    var rawAmount by rememberSaveable(month.toString()) { mutableStateOf("") }
    val category = SpendingCategory.custom(name)
    val duplicate = (existing + SpendingCategory.entries).any { it.label.equals(category?.label ?: name.trim(), true) }
    val nameError = when {
        name.isEmpty() -> null
        duplicate -> "Tên này đã có trong tháng. Hãy chọn tên khác."
        category == null -> "Nhập tên ngân sách từ 1 đến 40 ký tự."
        else -> null
    }
    val amount = rawAmount.toLongOrNull()?.takeIf { it in 1..MAX_BUDGET_VND }
    AlertDialog(onDismissRequest = { if (!state.saving) onDismiss() }, containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Thêm ngân sách", style = MaterialTheme.typography.titleLarge) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Tháng ${month.monthValue}/${month.year}")
            OutlinedTextField(name, { name = it }, label = { Text("Tên ngân sách") }, placeholder = { Text("Ví dụ: Du lịch Đà Nẵng") },
                singleLine = true, enabled = !state.saving, isError = nameError != null,
                supportingText = nameError?.let { { Text(it) } }, modifier = Modifier.fillMaxWidth())
            AmountField(rawAmount, { rawAmount = it }, "Hạn mức (VND)", enabled = !state.saving,
                isError = rawAmount.isNotEmpty() && amount == null,
                supportingText = if (rawAmount.isNotEmpty() && amount == null) "Nhập hạn mức lớn hơn 0." else null)
            Text(if (inPlan) "Chọn “Lưu kế hoạch” để cập nhật trang Ngân sách."
                else "Khi ghi hoặc phân loại khoản chi, chọn tên ngân sách này ở mục Danh mục.",
                style = MaterialTheme.typography.bodySmall)
            state.error?.let { Text(it, color = SmartPayExpense) }
        }
    }, confirmButton = {
        Button(enabled = !state.saving && category != null && !duplicate && amount != null,
            onClick = { if (category != null && amount != null) onSave(category, amount) }) {
            Text(when {
                state.saving -> "Đang lưu…"
                inPlan -> "Thêm vào kế hoạch"
                else -> "Tạo ngân sách"
            })
        }
    }, dismissButton = { TextButton(onClick = onDismiss, enabled = !state.saving) { Text("Hủy") } })
}

@Composable
fun BudgetPlanDialog(month: YearMonth, defaults: Map<SpendingCategory, Long>, state: WalletSaveState,
    onDismiss: () -> Unit, onSave: (Map<SpendingCategory, Long>) -> Unit, forReview: Boolean = false) {
    var adding by rememberSaveable(month.toString()) { mutableStateOf(false) }
    var edits by rememberSaveable(month.toString()) { mutableStateOf<Map<String, String>>(emptyMap()) }
    val existing = SpendingCategory.budgetCategories(defaults.keys)
    // Keep new categories in the same draft as other edits until the whole plan is saved.
    val added = edits.keys.map { SpendingCategory.valueOf(it) }.filterNot { it in existing }.asReversed()
    val categories = added + existing
    fun edit(category: SpendingCategory, value: String) {
        edits = edits + (category.name to value)
    }
    if (adding) {
        CreateBudgetDialog(month, categories, WalletSaveState(), inPlan = true,
            onDismiss = { adding = false },
            onSave = { category, amount ->
                edit(category, amount.toString())
                adding = false
            })
        return
    }
    val values = categories.associateWith { edits[it.name] ?: defaults[it]?.takeIf { amount -> amount > 0 }?.toString().orEmpty() }
    val amounts = values.mapValues { (_, value) -> if (value.isBlank()) 0L else value.toLongOrNull() }
    val valid = amounts.values.all { it != null && it in 0..MAX_BUDGET_VND } &&
        (!forReview || amounts.values.any { it != null && it > 0 })
    AlertDialog(onDismissRequest = { if (!state.saving) onDismiss() }, containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Ngân sách tháng ${month.monthValue}/${month.year}", style = MaterialTheme.typography.titleLarge) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Tổng hạn mức: ${formatMoney(amounts.values.filterNotNull().sum())}",
                style = MaterialTheme.typography.titleMedium, color = SmartPayPurpleInk)
            OutlinedButton(onClick = { adding = true }, enabled = !state.saving,
                colors = ButtonDefaults.outlinedButtonColors(containerColor = SmartPayPurpleSoft, contentColor = SmartPayPurpleInk),
                border = BorderStroke(1.dp, SmartPayPurple.copy(alpha = .32f)),
                shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(SmartPayIcons.Plus, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Thêm ngân sách")
            }
            state.error?.let { Text(it, color = SmartPayExpense) }
            Text(if (forReview) "Đặt ít nhất một hạn mức lớn hơn 0 để phân loại giao dịch của tháng này."
                else "Để trống hoặc nhập 0 để không đặt hạn mức.", style = MaterialTheme.typography.bodySmall)
            categories.forEach { category ->
                key(category.name) {
                    AmountField(values.getValue(category), { edit(category, it) },
                        "${category.label} (VND)", enabled = !state.saving)
                }
            }
        }
    }, confirmButton = {
        Button(enabled = valid && !state.saving, onClick = { onSave(amounts.mapValues { requireNotNull(it.value) }) }) {
            Text(if (state.saving) "Đang lưu…" else "Lưu kế hoạch")
        }
    },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !state.saving) { Text("Hủy") } })
}
