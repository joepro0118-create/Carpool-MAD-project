package com.um.carpool.feature.auth

import com.um.carpool.feature.auth.domain.model.RiderGender
import com.um.carpool.feature.auth.domain.model.UserProfile
import com.um.carpool.feature.auth.domain.model.VehicleInfo
import com.um.carpool.feature.auth.domain.repository.AuthRepository
import com.um.carpool.feature.auth.ui.AuthScreenStep
import com.um.carpool.feature.auth.ui.AuthViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `typing non-siswa email sets inline emailError immediately`() = runTest {
        val fakeRepo = FakeAuthRepository()
        val viewModel = AuthViewModel(fakeRepo)

        viewModel.onEmailChanged("user@yahoo.com")
        assertNotNull(viewModel.uiState.value.emailError)

        viewModel.onEmailChanged("u2100001@siswa.um.edu.my")
        assertNull(viewModel.uiState.value.emailError)
    }

    @Test
    fun `registration flow transitions through profile setup and driver registration`() = runTest {
        val fakeRepo = FakeAuthRepository()
        val viewModel = AuthViewModel(fakeRepo)

        viewModel.navigateToRegister()
        viewModel.onEmailChanged("u2105541@siswa.um.edu.my")
        viewModel.onPasswordChanged("securePass123")
        viewModel.onConfirmPasswordChanged("securePass123")
        assertNull(viewModel.uiState.value.selectedRiderGender)
        viewModel.submitRegistration()
        assertEquals(AuthScreenStep.REGISTER, viewModel.uiState.value.currentStep)
        assertNotNull(viewModel.uiState.value.riderGenderError)
        assertNull(fakeRepo.getCurrentUserId())

        viewModel.onRiderGenderSelected(RiderGender.MALE)
        assertNull(viewModel.uiState.value.riderGenderError)
        viewModel.submitRegistration()

        assertEquals(AuthScreenStep.PROFILE_SETUP, viewModel.uiState.value.currentStep)

        viewModel.onFullNameChanged("Joe Tan")
        viewModel.onMatricIdChanged("u2105541")
        viewModel.onFacultySelected("FSKTM")
        viewModel.onResidentialZoneSelected("Section 17")
        viewModel.submitProfileSetup(wantToRegisterVehicle = true)

        assertEquals(AuthScreenStep.DRIVER_REGISTRATION, viewModel.uiState.value.currentStep)
        val savedGender = checkNotNull(fakeRepo.getUserProfile("uid-123").getOrThrow()).riderGender
        assertEquals(RiderGender.MALE, savedGender)
        assertEquals(true, savedGender.canJoin("Male Only"))
        assertEquals(false, savedGender.canJoin("Female Only"))

        viewModel.onVehicleModelChanged("Perodua Myvi")
        viewModel.onLicensePlateChanged("vab 4321")
        viewModel.onSeatCapacitySelected(4)
        viewModel.submitDriverRegistration()

        assertEquals(AuthScreenStep.AUTHENTICATED, viewModel.uiState.value.currentStep)
        assertEquals(UserProfile.ROLE_DRIVER, viewModel.uiState.value.userProfile?.role)
        assertEquals("VAB 4321", viewModel.uiState.value.userProfile?.vehicleInfo?.licensePlate)
        assertEquals(4, viewModel.uiState.value.userProfile?.vehicleInfo?.seatCapacity)

        viewModel.updateRiderGender(RiderGender.FEMALE)
        assertEquals(RiderGender.FEMALE, viewModel.uiState.value.userProfile?.riderGender)
        assertEquals(RiderGender.FEMALE, fakeRepo.getUserProfile("uid-123").getOrThrow()?.riderGender)
        assertEquals("VAB 4321", viewModel.uiState.value.userProfile?.vehicleInfo?.licensePlate)
    }

    @Test
    fun `profile setup asks for gender when the app was closed after registering`() = runTest {
        val fakeRepo = FakeAuthRepository(UserProfile(uid = "uid-123", siswaEmail = "u2105541@siswa.um.edu.my"))
        val viewModel = AuthViewModel(fakeRepo)
        assertEquals(AuthScreenStep.PROFILE_SETUP, viewModel.uiState.value.currentStep)

        viewModel.onFullNameChanged("Aisyah Rahman")
        viewModel.onFacultySelected("FSKTM")
        viewModel.onResidentialZoneSelected("KK1")
        viewModel.submitProfileSetup(wantToRegisterVehicle = false)
        assertEquals(AuthScreenStep.PROFILE_SETUP, viewModel.uiState.value.currentStep)
        assertNotNull(viewModel.uiState.value.riderGenderError)

        viewModel.onRiderGenderSelected(RiderGender.FEMALE)
        viewModel.submitProfileSetup(wantToRegisterVehicle = false)
        assertEquals(AuthScreenStep.AUTHENTICATED, viewModel.uiState.value.currentStep)
        assertEquals(RiderGender.FEMALE, viewModel.uiState.value.userProfile?.riderGender)
    }

    @Test
    fun `profile edit saves only the editable details`() = runTest {
        val driver = UserProfile(
            uid = "uid-123",
            fullName = "Joe Tan",
            siswaEmail = "u2105541@siswa.um.edu.my",
            matricId = "U2105541",
            faculty = "FSKTM",
            residentialZone = "KK1",
            role = UserProfile.ROLE_DRIVER,
            totalCo2SavedKg = 1.5,
            vehicleInfo = VehicleInfo(model = "Perodua Myvi", licensePlate = "VAB 4321"),
            riderGender = RiderGender.MALE
        )
        val fakeRepo = FakeAuthRepository(driver)
        val viewModel = AuthViewModel(fakeRepo)

        viewModel.openProfileEditor()
        assertEquals(AuthScreenStep.EDIT_PROFILE, viewModel.uiState.value.currentStep)
        viewModel.onFullNameChanged(" ")
        viewModel.saveProfileEdit()
        assertNotNull(viewModel.uiState.value.fullNameError)
        assertEquals(driver, fakeRepo.getUserProfile(driver.uid).getOrThrow())
        viewModel.cancelProfileEdit()

        viewModel.openProfileEditor()
        assertEquals(driver.fullName, viewModel.uiState.value.fullName)
        assertEquals(driver.faculty, viewModel.uiState.value.selectedFaculty)
        assertEquals(driver.residentialZone, viewModel.uiState.value.selectedResidentialZone)
        assertEquals(driver.matricId, viewModel.uiState.value.matricId)
        assertEquals(driver.genderPreference, viewModel.uiState.value.selectedGenderPreference)
        viewModel.onFullNameChanged("  Joseph Tan  ")
        viewModel.onMatricIdChanged(" u2200001 ")
        viewModel.onGenderPreferenceSelected("Male Only")
        viewModel.onFacultySelected("Science")
        viewModel.onResidentialZoneSelected("KK7")
        viewModel.saveProfileEdit()

        val expected = driver.copy(
            fullName = "Joseph Tan",
            matricId = "U2200001",
            faculty = "Science",
            residentialZone = "KK7",
            genderPreference = "Male Only"
        )
        assertEquals(AuthScreenStep.AUTHENTICATED, viewModel.uiState.value.currentStep)
        assertEquals(expected, viewModel.uiState.value.userProfile)
        assertEquals(expected, fakeRepo.getUserProfile(driver.uid).getOrThrow())
    }

    @Test
    fun `password reset validates siswa email and shows generic confirmation`() = runTest {
        val fakeRepo = FakeAuthRepository()
        val viewModel = AuthViewModel(fakeRepo)

        viewModel.onEmailChanged("student@gmail.com")
        viewModel.navigateToForgotPassword()

        assertEquals(AuthScreenStep.FORGOT_PASSWORD, viewModel.uiState.value.currentStep)
        assertEquals("student@gmail.com", viewModel.uiState.value.email)
        assertNotNull(viewModel.uiState.value.emailError)

        viewModel.submitPasswordReset()
        assertEquals(emptyList<String>(), fakeRepo.passwordResetRequests)
        assertNull(viewModel.uiState.value.statusBanner)

        viewModel.onEmailChanged("u2105541@siswa.um.edu.my")
        assertNull(viewModel.uiState.value.emailError)
        viewModel.submitPasswordReset()

        assertEquals(listOf("u2105541@siswa.um.edu.my"), fakeRepo.passwordResetRequests)
        assertEquals(AuthViewModel.PASSWORD_RESET_CONFIRMATION, viewModel.uiState.value.statusBanner)
        assertNull(viewModel.uiState.value.generalError)

        viewModel.onEmailChanged("other@siswa.um.edu.my")
        assertNull(viewModel.uiState.value.statusBanner)
    }

    @Test
    fun `password reset surfaces repository errors and clears banner on back to login`() = runTest {
        val fakeRepo = FakeAuthRepository().apply {
            passwordResetResult = Result.failure(IllegalStateException("Network error"))
        }
        val viewModel = AuthViewModel(fakeRepo)

        viewModel.navigateToForgotPassword()
        viewModel.onEmailChanged("u2105541@siswa.um.edu.my")
        viewModel.submitPasswordReset()

        assertEquals("Network error", viewModel.uiState.value.generalError)
        assertNull(viewModel.uiState.value.statusBanner)

        fakeRepo.passwordResetResult = Result.success(Unit)
        viewModel.submitPasswordReset()
        assertEquals(AuthViewModel.PASSWORD_RESET_CONFIRMATION, viewModel.uiState.value.statusBanner)
        assertNull(viewModel.uiState.value.generalError)

        viewModel.navigateToLogin()
        assertEquals(AuthScreenStep.LOGIN, viewModel.uiState.value.currentStep)
        assertNull(viewModel.uiState.value.statusBanner)
        assertNull(viewModel.uiState.value.generalError)
    }

    private class FakeAuthRepository(initialProfile: UserProfile? = null) : AuthRepository {
        private var currentUid = initialProfile?.uid
        private var currentEmail = initialProfile?.siswaEmail
        val passwordResetRequests = mutableListOf<String>()
        var passwordResetResult: Result<Unit> = Result.success(Unit)
        private val profiles = mutableMapOf<String, UserProfile>().apply {
            initialProfile?.let { put(it.uid, it) }
        }

        override fun getCurrentUserId(): String? = currentUid
        override fun getCurrentUserEmail(): String? = currentEmail
        override suspend fun requireVerifiedCampusSession(userId: String) = Result.success(Unit)

        override suspend fun login(email: String, password: String): Result<UserProfile?> {
            currentUid = "uid-123"
            currentEmail = email
            return Result.success(profiles["uid-123"])
        }

        override suspend fun register(email: String, password: String): Result<String> {
            currentUid = "uid-123"
            currentEmail = email
            return Result.success("uid-123")
        }

        override suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
            passwordResetRequests += email
            return passwordResetResult
        }

        override suspend fun getUserProfile(userId: String): Result<UserProfile?> =
            Result.success(profiles[userId])

        override suspend fun saveUserProfile(profile: UserProfile): Result<UserProfile> {
            profiles[profile.uid] = profile
            return Result.success(profile)
        }

        override suspend fun updateProfileDetails(
            userId: String,
            fullName: String,
            matricId: String,
            faculty: String,
            residentialZone: String,
            genderPreference: String
        ): Result<Unit> {
            profiles[userId] = profiles.getValue(userId).copy(
                fullName = fullName,
                matricId = matricId,
                faculty = faculty,
                residentialZone = residentialZone,
                genderPreference = genderPreference
            )
            return Result.success(Unit)
        }

        override suspend fun saveRiderGender(userId: String, gender: RiderGender): Result<Unit> {
            profiles[userId] = profiles.getValue(userId).copy(riderGender = gender)
            return Result.success(Unit)
        }

        override suspend fun saveDriverVehicle(
            userId: String,
            vehicleInfo: VehicleInfo
        ): Result<UserProfile> {
            val existing = profiles[userId] ?: UserProfile(uid = userId)
            val updated = existing.copy(
                role = UserProfile.ROLE_DRIVER,
                vehicleInfo = vehicleInfo
            )
            profiles[userId] = updated
            return Result.success(updated)
        }

        override fun logout() {
            currentUid = null
            currentEmail = null
        }
    }
}
