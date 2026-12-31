package com.example.smartpay.cloud

import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale

internal enum class AvatarColor(val key: String, val label: String) {
    PURPLE("purple", "Tím"), TEAL("teal", "Xanh ngọc"), BLUE("blue", "Xanh dương"), ROSE("rose", "Hồng");

    companion object {
        fun from(key: String) = entries.firstOrNull { it.key == key } ?: PURPLE
    }
}

internal data class UserProfile(
    val name: String = "",
    val color: AvatarColor = AvatarColor.PURPLE,
    val joined: LocalDate? = null
) {
    fun label(email: String) = name.ifBlank { email.substringBefore('@') }.ifBlank { "Người dùng SmartPay" }

    fun initials(email: String): String {
        val words = label(email).split(Regex("[\\s._-]+")).filter { it.isNotEmpty() }
        val parts = if (words.size > 1) listOf(words.first(), words.last()) else words
        return parts.joinToString("") { String(Character.toChars(it.codePointAt(0))) }
            .uppercase(Locale.ROOT).ifBlank { "S" }
    }

    fun metadata() = JSONObject().put("display_name", name).put("avatar_color", color.key)

    companion object {
        fun validName(value: String) = value.trim().length in 1..60 && value.none { it.isISOControl() }

        fun from(metadata: JSONObject?, created: String): UserProfile {
            val name = listOf("display_name", "full_name", "name").firstNotNullOfOrNull { key ->
                (metadata?.opt(key) as? String)?.trim()?.takeIf(::validName)
            }.orEmpty()
            return UserProfile(name, AvatarColor.from(metadata?.optString("avatar_color").orEmpty()),
                runCatching { LocalDate.parse(created.take(10)) }.getOrNull())
        }

        fun fromUser(user: JSONObject) = from(user.optJSONObject("user_metadata"), user.optString("created_at"))
    }
}
