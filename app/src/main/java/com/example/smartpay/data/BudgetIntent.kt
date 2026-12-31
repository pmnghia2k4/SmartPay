package com.example.smartpay.data

/** Model labels are concepts, never budget ids. Only the wallet supplies actual categories. */
internal enum class BudgetIntent(names: String, signal: String) {
    EDUCATION("hoc tap|hoc phi|giao duc|hoc hanh|di hoc|dao tao",
        "khoa hoc|hoc phi|tien hoc|hoc them|lop hoc|gia su|luyen thi|le phi thi|hoc lai xe|hoc ngoai ngu"),
    HEALTH("y te|suc khoe|kham chua benh|kham benh|cham soc suc khoe",
        "kham benh|nha thuoc|vien phi|mua thuoc|tien thuoc|nha khoa|xet nghiem|tiem chung|tiem ngua|benh vien|phong kham"),
    LEISURE("giai tri|di choi|vui choi",
        "ve (?:xem )?(?:phim|ca nhac|concert)|rap (?:chieu )?phim|cgv|netflix|spotify|karaoke|khu vui choi"),
    TRAVEL("du lich|di du lich|nghi duong|di phuot",
        "du lich|khach san|homestay|resort|tour|tham quan|nghi duong|airbnb"),
    FITNESS("the thao|tap luyen|the duc|the duc the thao",
        "gym|tap yoga|san (?:bong|tennis|cau long|pickleball)|be boi|ho boi|tap the hinh"),
    PHONE("dien thoai|vien thong|cuoc dien thoai|sim|di dong|nap the",
        "(?:nap|tien|cuoc|the) dien thoai|nap (?:tien )?sim|cuoc (?:thue bao|di dong)|mang di dong|(?:goi|nap) data|(?:goi|cuoc) (?:cuoc )?[345]g"),
    PET("thu cung|cho meo|pet|vat nuoi|nuoi meo|nuoi cho",
        "thu cung|thu y|(?:hat|pate|thuoc|thuc an|do choi|tam|sua) (?:cho )?(?:cho|meo|cun)|cat ve sinh (?:cho )?meo"),
    GIFT("qua tang|qua cap|hieu hi|hieu hy|qua bieu|qua",
        "qua (?:tang|sinh nhat|tan gia|bieu|tet|cuoi)|mung cuoi|dam cuoi|li xi|mung tuoi");

    private val aliases = names.split('|')
    private val signalPattern = Regex("""\b(?:$signal)\b""")

    fun matches(text: String) = signalPattern.containsMatchIn(text)

    fun covers(label: String) = aliases.any { alias ->
        label == alias || (alias.contains(' ') && " $label ".contains(" $alias "))
    }
}

/** Match uncommon personal labels literally, or resolve a concept to a single compatible budget. */
internal class BudgetChoices(allowed: Collection<SpendingCategory>) {
    private val custom = allowed.filterNot { it in SpendingCategory.entries }
        .associateWith { ExpenseClassifier.normalize(it.label) }

    fun resolve(intent: BudgetIntent, text: String): SpendingCategory? {
        // A budget for one activity should not absorb all expenses for its parent topic.
        val narrow = custom.filterValues { label ->
            when (label) {
                "gym", "tap gym" -> intent == BudgetIntent.FITNESS && " gym " in " $text "
                "xem phim", "phim anh" -> intent == BudgetIntent.LEISURE && cinema.containsMatchIn(text)
                "thuoc men" -> intent == BudgetIntent.HEALTH && " thuoc " in " $text "
                "mung cuoi" -> intent == BudgetIntent.GIFT && " cuoi " in " $text "
                else -> false
            }
        }
        if (narrow.isNotEmpty()) return narrow.keys.singleOrNull()
        return custom.filterValues(intent::covers).keys.singleOrNull()
    }

    fun namedIn(text: String, intent: BudgetIntent?): List<SpendingCategory> {
        val padded = " $text "
        return custom.filterValues { label ->
            label.length >= 4 && label.any { it in 'a'..'z' } && label !in generic &&
                padded.contains(" $label ") &&
                // "Mua điện thoại" is a purchase. A phone plan is a different purpose.
                (label != "dien thoai" || intent == BudgetIntent.PHONE) &&
                (intent == null || intent.covers(label) || intent.matches(label))
        }.keys.toList()
    }

    private companion object {
        val cinema = Regex("""\b(?:phim|cgv|cinema)\b""")
        val generic = setOf("tien", "khoan chi", "thang", "thanh toan", "chuyen khoan", "chuyen tien",
            "ngan hang", "vietqr", "giao dich", "mua", "chi tieu", "sinh hoat", "khac", "phi dich vu")
    }
}
