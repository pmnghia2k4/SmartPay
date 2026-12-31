package com.example.smartpay

import com.example.smartpay.cloud.AccountSession
import com.example.smartpay.cloud.AvatarColor
import com.example.smartpay.cloud.UserProfile
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class UserProfileTest {
    @Test fun authMetadataIsRestoredWithTheSameEncryptedSessionPayload() {
        val input = JSONObject("""{"user":{"id":"e936a3e3-2d12-49ea-afbd-acd91e9a1b18","email":"qa@example.test",
            "created_at":"2026-11-01T09:12:00Z","user_metadata":{"display_name":"  Hải Yến  ","avatar_color":"teal"}},
            "access_token":"test","refresh_token":"refresh","expires_in":3600}""")
        val account = AccountSession.response(input)
        assertEquals(UserProfile("Hải Yến", AvatarColor.TEAL, LocalDate.parse("2026-11-01")), account.profile)
        assertEquals("HY", account.profile.initials(account.email))
        assertEquals(account, AccountSession.stored(JSONObject(account.serialize())))
    }

    @Test fun oldSessionsAndUnknownAvatarValuesHaveUsableDefaults() {
        val input = JSONObject("""{"id":"old","email":"an.nguyen@example.test","access":"test","refresh":"refresh","expires":0}""")
        val session = AccountSession.stored(input)
        assertEquals("AN", session.profile.initials(session.email))
        val imported = UserProfile.from(JSONObject().put("display_name",JSONObject.NULL).put("full_name","Ngọc Anh")
            .put("avatar_color","unrecognized"), "bad-date")
        assertEquals(UserProfile("Ngọc Anh"), imported)
        assertFalse(UserProfile.validName("   "))
        assertFalse(UserProfile.validName("x".repeat(61)))
        assertFalse(UserProfile.validName("A\nB"))
    }
}
