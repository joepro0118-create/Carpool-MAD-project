package com.um.carpool.feature.auth.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.um.carpool.feature.auth.domain.model.CampusCatalog
import com.um.carpool.feature.auth.domain.model.RiderGender
import com.um.carpool.feature.auth.domain.model.UserProfile
import com.um.carpool.feature.auth.domain.model.VehicleInfo
import com.um.carpool.feature.auth.domain.repository.AuthRepository
import com.um.carpool.feature.auth.domain.validation.AuthValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthScreenStep {
    LOGIN,
    REGISTER,
    FORGOT_PASSWORD,
    PROFILE_SETUP,
    DRIVER_REGISTRATION,
    EDIT_PROFILE,
    AUTHENTICATED
}

data class AuthUiState(
    val currentStep: AuthScreenStep = AuthScreenStep.LOGIN,
    val isLoading: Boolean = false,
    val generalError: String? = null,
    val statusBanner: String? = null,

    // Credentials form
    val email: String = "",
    val emailError: String? = null,
    val password: String = "",
    val passwordError: String? = null,
    val confirmPassword: String = "",
    val confirmPasswordError: String? = null,

    /** Null until the user picks Male or Female. Saved as the profile's rider gender. */
    val selectedRiderGender: RiderGender? = null,

    // Profile form
    val authenticatedUid: String = "",
    val fullName: String = "",
    val fullNameError: String? = null,
    val matricId: String = "",
    val selectedFaculty: String = "",
    val facultyError: String? = null,
    val selectedResidentialZone: String = "",
    val residentialZoneError: String? = null,
    val selectedGenderPreference: String = CampusCatalog.GENDER_PREFERENCES.first(),

    // Driver vehicle registration form
    val vehicleModel: String = "",
    val vehicleModelError: String? = null,
    val vehicleColor: String = "",
    val licensePlate: String = "",
    val licensePlateError: String? = null,
    val seatCapacity: Int = 4,
    val seatCapacityError: String? = null,

    // Loaded / saved profile
    val userProfile: UserProfile? = null,
    val isSavingRiderGender: Boolean = false,
    val riderGenderError: String? = null
)

class AuthViewModel(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        restoreSessionIfAvailable()
    }

    private fun restoreSessionIfAvailable() {
        val currentUid = authRepository.getCurrentUserId() ?: return
        val currentEmail = authRepository.getCurrentUserEmail().orEmpty()
        _uiState.update {
            it.copy(
                isLoading = true,
                authenticatedUid = currentUid,
                email = currentEmail
            )
        }
        viewModelScope.launch {
            authRepository.getUserProfile(currentUid)
                .onSuccess { existingProfile ->
                    if (existingProfile != null && existingProfile.isProfileComplete) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                userProfile = existingProfile,
                                fullName = existingProfile.fullName,
                                matricId = existingProfile.matricId,
                                selectedFaculty = existingProfile.faculty,
                                selectedResidentialZone = existingProfile.residentialZone,
                                selectedGenderPreference = existingProfile.genderPreference,
                                currentStep = AuthScreenStep.AUTHENTICATED
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                selectedRiderGender = existingProfile.chosenRiderGender(),
                                currentStep = AuthScreenStep.PROFILE_SETUP
                            )
                        }
                    }
                }
                .onFailure {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            currentStep = AuthScreenStep.PROFILE_SETUP
                        )
                    }
                }
        }
    }

    fun onEmailChanged(newEmail: String) {
        val inlineError = if (newEmail.isBlank()) {
            null
        } else {
            AuthValidator.validateSiswaEmail(newEmail).errorMessageOrNull
        }
        _uiState.update {
            it.copy(
                email = newEmail,
                emailError = inlineError,
                generalError = null,
                statusBanner = if (it.currentStep == AuthScreenStep.FORGOT_PASSWORD) null else it.statusBanner
            )
        }
    }

    fun onPasswordChanged(newPassword: String) {
        _uiState.update {
            it.copy(
                password = newPassword,
                passwordError = null,
                generalError = null
            )
        }
    }

    fun onConfirmPasswordChanged(newConfirmPassword: String) {
        _uiState.update {
            it.copy(
                confirmPassword = newConfirmPassword,
                confirmPasswordError = null,
                generalError = null
            )
        }
    }

    fun navigateToRegister() {
        _uiState.update {
            it.copy(
                currentStep = AuthScreenStep.REGISTER,
                generalError = null,
                statusBanner = null,
                passwordError = null,
                confirmPasswordError = null
            )
        }
    }

    fun navigateToForgotPassword() {
        _uiState.update {
            val emailErr = if (it.email.isBlank()) {
                null
            } else {
                AuthValidator.validateSiswaEmail(it.email).errorMessageOrNull
            }
            it.copy(
                currentStep = AuthScreenStep.FORGOT_PASSWORD,
                emailError = emailErr,
                generalError = null,
                statusBanner = null,
                passwordError = null,
                confirmPasswordError = null
            )
        }
    }

    fun navigateToLogin() {
        val snapshot = _uiState.value
        if (snapshot.isLoading && snapshot.currentStep == AuthScreenStep.FORGOT_PASSWORD) return
        _uiState.update {
            it.copy(
                currentStep = AuthScreenStep.LOGIN,
                generalError = null,
                statusBanner = null,
                passwordError = null,
                confirmPasswordError = null
            )
        }
    }

    fun submitPasswordReset() {
        val snapshot = _uiState.value
        if (snapshot.currentStep != AuthScreenStep.FORGOT_PASSWORD || snapshot.isLoading) return

        val emailErr = AuthValidator.validateSiswaEmail(snapshot.email).errorMessageOrNull
        if (emailErr != null) {
            _uiState.update { it.copy(emailError = emailErr) }
            return
        }

        _uiState.update {
            it.copy(
                isLoading = true,
                emailError = null,
                generalError = null,
                statusBanner = null
            )
        }
        viewModelScope.launch {
            val result = authRepository.sendPasswordResetEmail(snapshot.email)
            _uiState.update { current ->
                if (current.currentStep != AuthScreenStep.FORGOT_PASSWORD) {
                    current
                } else {
                    result.fold(
                        onSuccess = {
                            current.copy(
                                isLoading = false,
                                statusBanner = PASSWORD_RESET_CONFIRMATION,
                                generalError = null
                            )
                        },
                        onFailure = { throwable ->
                            current.copy(
                                isLoading = false,
                                generalError = throwable.message ?: "Unable to send reset link. Please try again."
                            )
                        }
                    )
                }
            }
        }
    }

    fun submitLogin() {
        val snapshot = _uiState.value
        val emailCheck = AuthValidator.validateSiswaEmail(snapshot.email)
        val passwordCheck = AuthValidator.validatePassword(snapshot.password)

        val emailErr = emailCheck.errorMessageOrNull
        val passwordErr = passwordCheck.errorMessageOrNull

        if (emailErr != null || passwordErr != null) {
            _uiState.update {
                it.copy(
                    emailError = emailErr,
                    passwordError = passwordErr
                )
            }
            return
        }

        _uiState.update { it.copy(isLoading = true, generalError = null, statusBanner = null) }
        viewModelScope.launch {
            authRepository.login(snapshot.email, snapshot.password)
                .onSuccess { profile ->
                    val uid = profile?.uid ?: authRepository.getCurrentUserId().orEmpty()
                    if (profile != null && profile.isProfileComplete) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                authenticatedUid = uid,
                                userProfile = profile,
                                fullName = profile.fullName,
                                matricId = profile.matricId,
                                selectedFaculty = profile.faculty,
                                selectedResidentialZone = profile.residentialZone,
                                selectedGenderPreference = profile.genderPreference,
                                currentStep = AuthScreenStep.AUTHENTICATED
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                authenticatedUid = uid,
                                selectedRiderGender = profile.chosenRiderGender(),
                                currentStep = AuthScreenStep.PROFILE_SETUP
                            )
                        }
                    }
                }
                .onFailure { throwable ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            generalError = throwable.message ?: "Unable to sign in. Please verify your credentials."
                        )
                    }
                }
        }
    }

    fun onRiderGenderSelected(gender: RiderGender) {
        _uiState.update { it.copy(selectedRiderGender = gender, riderGenderError = null, generalError = null) }
    }

    fun submitRegistration() {
        val snapshot = _uiState.value
        val emailErr = AuthValidator.validateSiswaEmail(snapshot.email).errorMessageOrNull
        val passwordErr = AuthValidator.validatePassword(snapshot.password).errorMessageOrNull
        val confirmErr = AuthValidator.validateConfirmPassword(
            snapshot.password,
            snapshot.confirmPassword
        ).errorMessageOrNull
        val genderErr = missingGenderError(snapshot)

        if (emailErr != null || passwordErr != null || confirmErr != null || genderErr != null) {
            _uiState.update {
                it.copy(
                    emailError = emailErr,
                    passwordError = passwordErr,
                    confirmPasswordError = confirmErr,
                    riderGenderError = genderErr
                )
            }
            return
        }

        _uiState.update { it.copy(isLoading = true, generalError = null, statusBanner = null) }
        viewModelScope.launch {
            authRepository.register(snapshot.email, snapshot.password)
                .onSuccess { uid ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            authenticatedUid = uid,
                            statusBanner = "Verification link sent to ${AuthValidator.normalizeEmail(snapshot.email)}. Complete your UM profile below.",
                            currentStep = AuthScreenStep.PROFILE_SETUP
                        )
                    }
                }
                .onFailure { throwable ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            generalError = throwable.message ?: "Registration failed. Please try again."
                        )
                    }
                }
        }
    }

    fun onFullNameChanged(value: String) {
        _uiState.update { it.copy(fullName = value, fullNameError = null, generalError = null) }
    }

    fun onMatricIdChanged(value: String) {
        _uiState.update { it.copy(matricId = value, generalError = null) }
    }

    fun onFacultySelected(faculty: String) {
        _uiState.update { it.copy(selectedFaculty = faculty, facultyError = null, generalError = null) }
    }

    fun onResidentialZoneSelected(zone: String) {
        _uiState.update {
            it.copy(
                selectedResidentialZone = zone,
                residentialZoneError = null,
                generalError = null
            )
        }
    }

    fun onGenderPreferenceSelected(preference: String) {
        _uiState.update { it.copy(selectedGenderPreference = preference, generalError = null) }
    }

    fun submitProfileSetup(wantToRegisterVehicle: Boolean) {
        val snapshot = _uiState.value
        // Closing the app after registering loses the choice, so ask again here if it is missing.
        val genderErr = missingGenderError(snapshot)
        _uiState.update { it.copy(riderGenderError = genderErr) }
        if (!validateProfileDetails(snapshot) || genderErr != null) return

        val uid = snapshot.authenticatedUid.ifBlank {
            authRepository.getCurrentUserId().orEmpty()
        }
        val profile = UserProfile(
            uid = uid,
            fullName = snapshot.fullName.trim(),
            siswaEmail = AuthValidator.normalizeEmail(snapshot.email),
            matricId = snapshot.matricId.trim().uppercase(),
            faculty = snapshot.selectedFaculty,
            residentialZone = snapshot.selectedResidentialZone,
            genderPreference = snapshot.selectedGenderPreference,
            role = if (wantToRegisterVehicle) UserProfile.ROLE_DRIVER else UserProfile.ROLE_RIDER,
            vehicleInfo = snapshot.userProfile?.vehicleInfo,
            riderGender = snapshot.selectedRiderGender ?: RiderGender.UNSPECIFIED
        )

        _uiState.update { it.copy(isLoading = true, generalError = null) }
        viewModelScope.launch {
            authRepository.saveUserProfile(profile)
                .onSuccess { savedProfile ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            userProfile = savedProfile,
                            statusBanner = null,
                            currentStep = if (wantToRegisterVehicle) {
                                AuthScreenStep.DRIVER_REGISTRATION
                            } else {
                                AuthScreenStep.AUTHENTICATED
                            }
                        )
                    }
                }
                .onFailure { throwable ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            generalError = throwable.message ?: "Failed to save profile to Firestore."
                        )
                    }
                }
        }
    }

    fun openProfileEditor() {
        val snapshot = _uiState.value
        val profile = snapshot.userProfile ?: return
        if (snapshot.currentStep != AuthScreenStep.AUTHENTICATED) return

        _uiState.update {
            it.copy(
                currentStep = AuthScreenStep.EDIT_PROFILE,
                fullName = profile.fullName,
                matricId = profile.matricId,
                selectedFaculty = profile.faculty,
                selectedResidentialZone = profile.residentialZone,
                selectedGenderPreference = profile.genderPreference,
                fullNameError = null,
                facultyError = null,
                residentialZoneError = null,
                generalError = null
            )
        }
    }

    fun cancelProfileEdit() {
        val snapshot = _uiState.value
        if (snapshot.currentStep != AuthScreenStep.EDIT_PROFILE || snapshot.isLoading) return

        _uiState.update { it.copy(currentStep = AuthScreenStep.AUTHENTICATED, generalError = null) }
    }

    fun saveProfileEdit() {
        val snapshot = _uiState.value
        val profile = snapshot.userProfile ?: return
        if (snapshot.currentStep != AuthScreenStep.EDIT_PROFILE || snapshot.isLoading) return
        if (!validateProfileDetails(snapshot, profile)) return

        val fullName = snapshot.fullName.trim()
        val matricId = snapshot.matricId.trim().uppercase()
        val genderPreference = snapshot.selectedGenderPreference
        val faculty = snapshot.selectedFaculty
        val residentialZone = snapshot.selectedResidentialZone
        _uiState.update { it.copy(isLoading = true, generalError = null) }
        viewModelScope.launch {
            val result = authRepository.updateProfileDetails(
                profile.uid, fullName, matricId, faculty, residentialZone, genderPreference
            )
            _uiState.update { current ->
                val currentProfile = current.userProfile
                when {
                    current.currentStep != AuthScreenStep.EDIT_PROFILE || currentProfile?.uid != profile.uid -> current
                    result.isFailure -> current.copy(
                        isLoading = false,
                        generalError = "Couldn't save your profile. Try again."
                    )
                    else -> current.copy(
                        currentStep = AuthScreenStep.AUTHENTICATED,
                        isLoading = false,
                        fullName = fullName,
                        userProfile = currentProfile.copy(
                            fullName = fullName,
                            matricId = matricId,
                            faculty = faculty,
                            residentialZone = residentialZone,
                            genderPreference = genderPreference
                        )
                    )
                }
            }
        }
    }

    private fun UserProfile?.chosenRiderGender(): RiderGender? =
        this?.riderGender?.takeIf { it != RiderGender.UNSPECIFIED }

    private fun missingGenderError(state: AuthUiState): String? =
        if (state.selectedRiderGender == null) "Please select Male or Female." else null

    private fun validateProfileDetails(state: AuthUiState, existing: UserProfile? = null): Boolean {
        val nameError = if (state.fullName == existing?.fullName) null else {
            AuthValidator.validateFullName(state.fullName).errorMessageOrNull
        }
        val facultyError = if (state.selectedFaculty == existing?.faculty) null else {
            AuthValidator.validateFaculty(state.selectedFaculty, CampusCatalog.FACULTIES).errorMessageOrNull
        }
        val zoneError = if (state.selectedResidentialZone == existing?.residentialZone) null else {
            AuthValidator.validateResidentialZone(
                state.selectedResidentialZone,
                CampusCatalog.RESIDENTIAL_ZONES
            ).errorMessageOrNull
        }
        if (nameError == null && facultyError == null && zoneError == null) return true

        _uiState.update {
            it.copy(fullNameError = nameError, facultyError = facultyError, residentialZoneError = zoneError)
        }
        return false
    }

    fun openDriverRegistration() {
        val existingVehicle = _uiState.value.userProfile?.vehicleInfo
        _uiState.update {
            it.copy(
                vehicleModel = existingVehicle?.model ?: it.vehicleModel,
                vehicleColor = existingVehicle?.color ?: it.vehicleColor,
                licensePlate = existingVehicle?.licensePlate ?: it.licensePlate,
                seatCapacity = existingVehicle?.seatCapacity ?: it.seatCapacity,
                generalError = null,
                currentStep = AuthScreenStep.DRIVER_REGISTRATION
            )
        }
    }

    fun skipDriverRegistration() {
        _uiState.update {
            it.copy(
                generalError = null,
                currentStep = AuthScreenStep.AUTHENTICATED
            )
        }
    }

    fun onVehicleModelChanged(model: String) {
        _uiState.update { it.copy(vehicleModel = model, vehicleModelError = null, generalError = null) }
    }

    fun onVehicleColorChanged(color: String) {
        _uiState.update { it.copy(vehicleColor = color, generalError = null) }
    }

    fun onLicensePlateChanged(plate: String) {
        _uiState.update {
            it.copy(
                licensePlate = plate.uppercase(),
                licensePlateError = null,
                generalError = null
            )
        }
    }

    fun onSeatCapacitySelected(seats: Int) {
        _uiState.update { it.copy(seatCapacity = seats, seatCapacityError = null, generalError = null) }
    }

    fun submitDriverRegistration() {
        val snapshot = _uiState.value
        val modelErr = AuthValidator.validateVehicleModel(snapshot.vehicleModel).errorMessageOrNull
        val plateErr = AuthValidator.validateLicensePlate(snapshot.licensePlate).errorMessageOrNull
        val seatErr = AuthValidator.validateSeatCapacity(snapshot.seatCapacity).errorMessageOrNull

        if (modelErr != null || plateErr != null || seatErr != null) {
            _uiState.update {
                it.copy(
                    vehicleModelError = modelErr,
                    licensePlateError = plateErr,
                    seatCapacityError = seatErr
                )
            }
            return
        }

        val uid = snapshot.authenticatedUid.ifBlank {
            authRepository.getCurrentUserId().orEmpty()
        }
        val vehicleInfo = VehicleInfo(
            model = snapshot.vehicleModel.trim(),
            licensePlate = snapshot.licensePlate.trim().uppercase(),
            color = snapshot.vehicleColor.trim(),
            seatCapacity = snapshot.seatCapacity
        )

        _uiState.update { it.copy(isLoading = true, generalError = null) }
        viewModelScope.launch {
            authRepository.saveDriverVehicle(uid, vehicleInfo)
                .onSuccess { updatedProfile ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            userProfile = it.userProfile?.copy(
                                role = UserProfile.ROLE_DRIVER,
                                vehicleInfo = vehicleInfo
                            ) ?: updatedProfile,
                            currentStep = AuthScreenStep.AUTHENTICATED
                        )
                    }
                }
                .onFailure { throwable ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            generalError = throwable.message ?: "Failed to save vehicle registration."
                        )
                    }
                }
        }
    }

    fun updateRiderGender(gender: RiderGender) {
        val snapshot = _uiState.value
        val profile = snapshot.userProfile ?: return
        if (snapshot.currentStep != AuthScreenStep.AUTHENTICATED || snapshot.isSavingRiderGender ||
            profile.riderGender == gender
        ) return

        _uiState.update { it.copy(isSavingRiderGender = true, riderGenderError = null) }
        viewModelScope.launch {
            val result = authRepository.saveRiderGender(profile.uid, gender)
            _uiState.update { current ->
                val updatedProfile = current.userProfile
                if (updatedProfile?.uid != profile.uid) {
                    current
                } else if (result.isSuccess) {
                    current.copy(userProfile = updatedProfile.copy(riderGender = gender), isSavingRiderGender = false)
                } else {
                    current.copy(isSavingRiderGender = false, riderGenderError = "Could not save rider gender. Try again.")
                }
            }
        }
    }

    fun logout() {
        authRepository.logout()
        _uiState.value = AuthUiState(currentStep = AuthScreenStep.LOGIN)
    }

    companion object {
        const val PASSWORD_RESET_CONFIRMATION =
            "If an account exists for this email, you’ll receive a reset link."
    }
}
