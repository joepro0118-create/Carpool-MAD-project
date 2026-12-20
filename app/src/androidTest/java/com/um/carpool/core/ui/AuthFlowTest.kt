package com.um.carpool.core.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.um.carpool.feature.auth.domain.model.UserProfile
import com.um.carpool.feature.auth.domain.model.VehicleInfo
import com.um.carpool.feature.auth.domain.repository.AuthRepository
import com.um.carpool.feature.auth.ui.AuthFlowHost
import com.um.carpool.feature.auth.ui.AuthViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AuthFlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun loginRejectsAnOutsideAddressAndAcceptsTheStudentDomain() {
        val auth = RecordingAuthRepository()
        val model = AuthViewModel(auth)
        render(model, dark = false)

        val email = compose.onNodeWithTag("login_email_input")
        email.performScrollTo().performTextInput("student@gmail.com")
        compose.onNodeWithTag("login_email_error", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { model.onPasswordChanged("example-password") }
        compose.onNodeWithTag("login_submit_button").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(0, auth.logins) }

        email.performScrollTo().performTextReplacement("student@siswa.um.edu.my")
        compose.onNodeWithTag("login_email_error", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("login_submit_button").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, auth.logins) }
    }

    @Test
    fun darkModeRegistrationRejectsALookalikeDomain() {
        val auth = RecordingAuthRepository()
        val model = AuthViewModel(auth)
        render(model, dark = true)

        compose.onNodeWithText("New to UM-Ride?", substring = true).performScrollTo().performClick()
        compose.onNodeWithTag("register_email_input").performScrollTo()
            .performTextInput("student@siswa.um.edu.my.example.com")
        compose.onNodeWithTag("register_email_error", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle {
            model.onPasswordChanged("example-password")
            model.onConfirmPasswordChanged("example-password")
        }
        compose.onNodeWithTag("register_submit_button").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(0, auth.registrations) }
    }

    private fun render(model: AuthViewModel, dark: Boolean) {
        compose.setContent {
            UmRideTheme(darkTheme = dark) {
                AuthFlowHost(viewModel = viewModel { model })
            }
        }
    }

    private class RecordingAuthRepository : AuthRepository {
        var logins = 0
        var registrations = 0

        override fun getCurrentUserId(): String? = null
        override fun getCurrentUserEmail(): String? = null
        override suspend fun login(email: String, password: String): Result<UserProfile?> {
            logins++
            return Result.failure(IllegalStateException("Test login recorded"))
        }
        override suspend fun register(email: String, password: String): Result<String> {
            registrations++
            return Result.failure(IllegalStateException("Test registration recorded"))
        }
        override suspend fun getUserProfile(userId: String): Result<UserProfile?> = Result.success(null)
        override suspend fun saveUserProfile(profile: UserProfile): Result<UserProfile> = Result.success(profile)
        override suspend fun saveDriverVehicle(userId: String, vehicleInfo: VehicleInfo): Result<UserProfile> =
            Result.success(UserProfile(uid = userId, vehicleInfo = vehicleInfo))
        override fun logout() = Unit
    }
}
