package com.um.carpool.core.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.firebase.FirebaseApp
import com.um.carpool.core.navigation.UmRideApp
import com.um.carpool.feature.auth.domain.model.RiderGender
import com.um.carpool.feature.auth.domain.model.UserProfile
import com.um.carpool.feature.auth.domain.model.VehicleInfo
import com.um.carpool.feature.auth.domain.repository.AuthRepository
import com.um.carpool.feature.auth.ui.AuthFlowHost
import com.um.carpool.feature.auth.ui.AuthViewModel
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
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

    @Test
    fun forgotPasswordRejectsInvalidDomainAndShowsConfirmationForSiswaEmail() {
        val auth = RecordingAuthRepository()
        val model = AuthViewModel(auth)
        render(model, dark = false)

        compose.onNodeWithTag("login_forgot_password_button").performScrollTo().performClick()
        val email = compose.onNodeWithTag("forgot_password_email_input")
        email.performScrollTo().performTextInput("student@gmail.com")
        compose.onNodeWithTag("forgot_password_email_error", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("forgot_password_submit_button").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(0, auth.passwordResets) }

        email.performScrollTo().performTextReplacement("student@siswa.um.edu.my")
        compose.onNodeWithTag("forgot_password_email_error", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("forgot_password_submit_button").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, auth.passwordResets)
            assertEquals("student@siswa.um.edu.my", auth.lastPasswordResetEmail)
        }
        compose.onNodeWithTag("forgot_password_confirmation").assertIsDisplayed()
        compose.onNodeWithText(AuthViewModel.PASSWORD_RESET_CONFIRMATION).assertIsDisplayed()

        compose.onNodeWithText("Back to sign in").performScrollTo().performClick()
        compose.onNodeWithTag("login_submit_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun signedInShellOpensCommuteSearchImpactAndRideTools() {
        assumeTrue(
            "Use a debug build without the team's Firebase configuration for this navigation check.",
            FirebaseApp.getApps(compose.activity).none { it.name == FirebaseApp.DEFAULT_APP_NAME }
        )
        val profile = UserProfile(
            uid = "qa-student",
            fullName = "QA student",
            siswaEmail = "qa-student@siswa.um.edu.my",
            faculty = "Engineering",
            residentialZone = "Section 17"
        )
        compose.setContent {
            UmRideTheme {
                UmRideApp(authViewModel = viewModel { AuthViewModel(RecordingAuthRepository(profile)) })
            }
        }

        compose.onNodeWithText("Commute search").performClick()
        compose.onNodeWithText("Commute assistant").assertIsDisplayed()
        compose.onNodeWithText("Describe your commute").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Offer Ride").performClick()
        compose.onNodeWithText("Offer a Ride").assertIsDisplayed()
        compose.onNodeWithText("Impact").performClick()
        compose.onNodeWithText("My SDG 13 Impact").assertIsDisplayed()
        compose.onNodeWithText("Road distance (km)").assertIsDisplayed()
        compose.onNodeWithText("Profile").performClick()
        compose.onNodeWithText("Ride tools").performScrollTo().performClick()
        compose.onNodeWithText("Pickup point").assertIsDisplayed()
    }

    private fun render(model: AuthViewModel, dark: Boolean) {
        compose.setContent {
            UmRideTheme(darkTheme = dark) {
                AuthFlowHost(viewModel = viewModel { model })
            }
        }
    }

    private class RecordingAuthRepository(private val restoredProfile: UserProfile? = null) : AuthRepository {
        var logins = 0
        var registrations = 0
        var passwordResets = 0
        var lastPasswordResetEmail: String? = null

        override fun getCurrentUserId(): String? = restoredProfile?.uid
        override fun getCurrentUserEmail(): String? = restoredProfile?.siswaEmail
        override suspend fun requireVerifiedCampusSession(userId: String) = Result.success(Unit)
        override suspend fun login(email: String, password: String): Result<UserProfile?> {
            logins++
            return Result.failure(IllegalStateException("Test login recorded"))
        }
        override suspend fun register(email: String, password: String): Result<String> {
            registrations++
            return Result.failure(IllegalStateException("Test registration recorded"))
        }
        override suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
            passwordResets++
            lastPasswordResetEmail = email
            return Result.success(Unit)
        }
        override suspend fun getUserProfile(userId: String): Result<UserProfile?> =
            Result.success(restoredProfile?.takeIf { it.uid == userId })
        override suspend fun saveUserProfile(profile: UserProfile): Result<UserProfile> = Result.success(profile)
        override suspend fun updateProfileDetails(
            userId: String,
            fullName: String,
            matricId: String,
            faculty: String,
            residentialZone: String,
            genderPreference: String
        ) = Result.success(Unit)
        override suspend fun saveRiderGender(userId: String, gender: RiderGender): Result<Unit> = Result.success(Unit)
        override suspend fun saveDriverVehicle(userId: String, vehicleInfo: VehicleInfo): Result<UserProfile> =
            Result.success(UserProfile(uid = userId, vehicleInfo = vehicleInfo))
        override fun logout() = Unit
    }
}
