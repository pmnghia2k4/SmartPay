package com.example.smartpay

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.smartpay.cloud.AvatarColor
import com.example.smartpay.cloud.UserProfile
import com.example.smartpay.ui.ProfileEditState
import com.example.smartpay.ui.SmartPayApp
import com.example.smartpay.ui.theme.SmartPayTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ProfileScreenTest {
    @get:Rule val ui = createComposeRule()
    private val profile = mutableStateOf(UserProfile())
    private val edit = mutableStateOf(ProfileEditState())
    private var saveFails = false
    private var passwordUpdates = 0
    private var logouts = 0
    private var syncs = 0

    private fun open() {
        ui.setContent { SmartPayTheme {
            SmartPayApp(emptyList(), {}, { _, _ -> }, accountEmail = "qa@example.test", profile = profile.value,
                profileEdit = edit.value, onSaveProfile = { name, color ->
                    if (saveFails) edit.value = ProfileEditState(error = "Chưa có mạng")
                    else { profile.value = profile.value.copy(name = name, color = color); edit.value = ProfileEditState(success = "Đã lưu") }
                }, onChangePassword = { _, _ -> passwordUpdates++; edit.value = ProfileEditState(success = "Đã đổi mật khẩu.") },
                onResetProfileEdit = { edit.value = ProfileEditState() },
                onSync = { syncs++ }, onLogout = { logouts++ })
        } }
        ui.onNodeWithContentDescription("Mở hồ sơ cá nhân").performClick()
    }

    @Test fun editProfileRejectsBlankPreservesDraftOnErrorAndUpdatesIdentity() {
        open()
        ui.onNodeWithText("Chỉnh sửa hồ sơ").performClick()
        ui.onNodeWithText("Tên hiển thị").performTextClearance()
        ui.onNodeWithText("Lưu thay đổi").performClick()
        ui.onNodeWithText("Nhập tên từ 1 đến 60 ký tự.").assertIsDisplayed()
        ui.onNodeWithText("Tên hiển thị").performTextReplacement("Minh Nghĩa")
        ui.onNodeWithContentDescription("Xanh ngọc").performClick().assertIsSelected()
        saveFails = true
        ui.onNodeWithText("Lưu thay đổi").performClick()
        ui.onNodeWithText("Chưa có mạng").assertIsDisplayed()
        ui.onNodeWithText("Minh Nghĩa").assertExists()
        saveFails = false
        ui.onNodeWithText("Lưu thay đổi").performClick()
        ui.onNodeWithText("Lưu thay đổi").assertDoesNotExist()
        ui.onNodeWithText("Minh Nghĩa").assertExists()
        ui.runOnIdle { assertEquals(AvatarColor.TEAL, profile.value.color) }
    }

    @Test fun passwordConfirmationAndLogoutRequireExplicitAction() {
        open()
        ui.onNodeWithText("Đồng bộ tài khoản").performScrollTo().performClick()
        ui.onNodeWithText("Đổi mật khẩu").performScrollTo().performClick()
        ui.onNodeWithText("Mật khẩu hiện tại").performTextInput("Current234")
        ui.onNodeWithText("Mật khẩu mới").performTextInput("Different456")
        ui.onNodeWithText("Cập nhật mật khẩu").performClick()
        ui.onNodeWithText("Hai mật khẩu mới chưa trùng khớp.").assertExists()
        ui.onNodeWithText("Nhập lại mật khẩu mới").performTextInput("Different456")
        ui.onNodeWithText("Cập nhật mật khẩu").performClick()
        ui.onNodeWithText("Cập nhật mật khẩu").assertDoesNotExist()
        ui.onNodeWithText("Đăng xuất").performScrollTo().performClick()
        ui.onNodeWithText("Ở lại").performClick()
        ui.runOnIdle { assertEquals(0, logouts); assertEquals(1, passwordUpdates); assertEquals(1, syncs) }
    }
}
