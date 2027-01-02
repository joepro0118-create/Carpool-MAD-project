package com.um.carpool.feature.auth.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.EventSeat
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.um.carpool.core.ui.CampusBanner
import com.um.carpool.core.ui.MemberAvatar
import com.um.carpool.core.ui.ChoiceChip
import com.um.carpool.core.ui.FacultyBadge
import com.um.carpool.core.ui.BrandCard
import com.um.carpool.core.ui.PrimaryButton
import com.um.carpool.core.ui.RideTopBar
import com.um.carpool.core.ui.SectionCard
import com.um.carpool.core.ui.UmRideTheme
import com.um.carpool.feature.auth.domain.model.CampusCatalog
import com.um.carpool.feature.auth.domain.model.RiderGender
import com.um.carpool.feature.auth.domain.model.UserProfile
import com.um.carpool.feature.auth.domain.model.VehicleInfo
import org.koin.androidx.compose.koinViewModel

@Composable
fun AuthFlowHost(
    viewModel: AuthViewModel = koinViewModel(),
    onAuthCompleted: ((UserProfile?) -> Unit)? = null,
    authenticatedContent: (@Composable (UserProfile?, String, () -> Unit, () -> Unit) -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.currentStep, uiState.userProfile) {
        if (uiState.currentStep == AuthScreenStep.AUTHENTICATED && onAuthCompleted != null) {
            onAuthCompleted(uiState.userProfile)
        }
    }

    when (uiState.currentStep) {
        AuthScreenStep.LOGIN -> LoginScreen(
            state = uiState,
            onEmailChanged = viewModel::onEmailChanged,
            onPasswordChanged = viewModel::onPasswordChanged,
            onLoginClicked = viewModel::submitLogin,
            onNavigateToRegister = viewModel::navigateToRegister,
            onNavigateToForgotPassword = viewModel::navigateToForgotPassword
        )

        AuthScreenStep.REGISTER -> RegisterScreen(
            state = uiState,
            onEmailChanged = viewModel::onEmailChanged,
            onPasswordChanged = viewModel::onPasswordChanged,
            onConfirmPasswordChanged = viewModel::onConfirmPasswordChanged,
            onRiderGenderSelected = viewModel::onRiderGenderSelected,
            onRegisterClicked = viewModel::submitRegistration,
            onNavigateToLogin = viewModel::navigateToLogin
        )

        AuthScreenStep.FORGOT_PASSWORD -> ForgotPasswordScreen(
            state = uiState,
            onEmailChanged = viewModel::onEmailChanged,
            onSendResetLink = viewModel::submitPasswordReset,
            onNavigateToLogin = viewModel::navigateToLogin
        )

        AuthScreenStep.PROFILE_SETUP -> ProfileSetupScreen(
            state = uiState,
            onFullNameChanged = viewModel::onFullNameChanged,
            onMatricIdChanged = viewModel::onMatricIdChanged,
            onFacultySelected = viewModel::onFacultySelected,
            onResidentialZoneSelected = viewModel::onResidentialZoneSelected,
            onGenderPreferenceSelected = viewModel::onGenderPreferenceSelected,
            onRiderGenderSelected = viewModel::onRiderGenderSelected,
            onContinueAsRider = { viewModel.submitProfileSetup(wantToRegisterVehicle = false) },
            onContinueToDriverRegistration = { viewModel.submitProfileSetup(wantToRegisterVehicle = true) },
            onSignOut = viewModel::logout
        )

        AuthScreenStep.DRIVER_REGISTRATION -> DriverRegistrationScreen(
            state = uiState,
            onVehicleModelChanged = viewModel::onVehicleModelChanged,
            onVehicleColorChanged = viewModel::onVehicleColorChanged,
            onLicensePlateChanged = viewModel::onLicensePlateChanged,
            onSeatCapacitySelected = viewModel::onSeatCapacitySelected,
            onSubmitVehicle = viewModel::submitDriverRegistration,
            onSkipForNow = viewModel::skipDriverRegistration
        )

        AuthScreenStep.EDIT_PROFILE -> EditProfileScreen(
            state = uiState,
            onFullNameChanged = viewModel::onFullNameChanged,
            onMatricIdChanged = viewModel::onMatricIdChanged,
            onFacultySelected = viewModel::onFacultySelected,
            onResidentialZoneSelected = viewModel::onResidentialZoneSelected,
            onGenderPreferenceSelected = viewModel::onGenderPreferenceSelected,
            onSave = viewModel::saveProfileEdit,
            onCancel = viewModel::cancelProfileEdit
        )

        AuthScreenStep.AUTHENTICATED -> {
            if (authenticatedContent == null) {
                AuthenticatedProfileSummaryScreen(
                    profile = uiState.userProfile,
                    emailFallback = uiState.email,
                    onRegisterOrUpdateVehicle = viewModel::openDriverRegistration,
                    onLogout = viewModel::logout,
                    onEditProfile = viewModel::openProfileEditor,
                    onRiderGenderChanged = viewModel::updateRiderGender,
                    isSavingRiderGender = uiState.isSavingRiderGender,
                    riderGenderError = uiState.riderGenderError
                )
            } else {
                authenticatedContent(
                    uiState.userProfile, uiState.email, viewModel::openDriverRegistration, viewModel::logout
                )
            }
        }
    }
}

@Composable
fun LoginScreen(
    state: AuthUiState,
    onEmailChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onLoginClicked: () -> Unit,
    onNavigateToRegister: () -> Unit,
    onNavigateToForgotPassword: () -> Unit,
    modifier: Modifier = Modifier
) {
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CampusBanner(title = "UM-Ride") {
            Text(
                text = "Carpooling for Universiti Malaya",
                style = MaterialTheme.typography.titleMedium,
                color = Color(0xFF234673)
            )
        }
        SectionCard(title = "Sign in") {
            state.generalError?.let { errorMsg ->
                InlineAlertBanner(message = errorMsg, isError = true)
            }

            OutlinedTextField(
                value = state.email,
                onValueChange = onEmailChanged,
                label = { Text("UM Siswa Email") },
                placeholder = { Text("matric@siswa.um.edu.my") },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Email, contentDescription = null)
                },
                singleLine = true,
                isError = state.emailError != null,
                supportingText = {
                    val errorText = state.emailError
                    if (errorText != null) {
                        Text(
                            text = errorText,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("login_email_error")
                        )
                    } else {
                        Text("Must end with @siswa.um.edu.my")
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("login_email_input")
            )

            OutlinedTextField(
                value = state.password,
                onValueChange = onPasswordChanged,
                label = { Text("Password") },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Lock, contentDescription = null)
                },
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (passwordVisible) "Hide password" else "Show password"
                        )
                    }
                },
                visualTransformation = if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                singleLine = true,
                isError = state.passwordError != null,
                supportingText = state.passwordError?.let { err ->
                    { Text(text = err, color = MaterialTheme.colorScheme.error) }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("login_password_input")
            )

            TextButton(
                onClick = onNavigateToForgotPassword,
                enabled = !state.isLoading,
                modifier = Modifier
                    .align(Alignment.End)
                    .testTag("login_forgot_password_button")
            ) {
                Text("Forgot password?")
            }

            PrimaryButton(
                onClick = onLoginClicked,
                enabled = !state.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("login_submit_button")
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text("Sign In")
                }
            }
        }
        TextButton(
            onClick = onNavigateToRegister,
            enabled = !state.isLoading,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("New to UM-Ride? Create an account")
        }
    }
}

@Composable
fun RegisterScreen(
    state: AuthUiState,
    onEmailChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onConfirmPasswordChanged: (String) -> Unit,
    onRiderGenderSelected: (RiderGender) -> Unit,
    onRegisterClicked: () -> Unit,
    onNavigateToLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            RideTopBar(
                title = "Create UM-Ride account",
                onBack = onNavigateToLogin,
                backLabel = "Back to sign in"
            )
        },
        modifier = modifier
    ) { innerPadding ->
        SectionCard(
            modifier = Modifier
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            title = "Student email verification"
        ) {
            Text(
                text = "Check your Siswa inbox for the verification link after registering.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            state.generalError?.let { errorMsg ->
                InlineAlertBanner(message = errorMsg, isError = true)
            }

            OutlinedTextField(
                value = state.email,
                onValueChange = onEmailChanged,
                label = { Text("UM Siswa Email") },
                placeholder = { Text("u2100000@siswa.um.edu.my") },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Email, contentDescription = null)
                },
                singleLine = true,
                isError = state.emailError != null,
                supportingText = {
                    val errorText = state.emailError
                    if (errorText != null) {
                        Text(
                            text = errorText,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("register_email_error")
                        )
                    } else {
                        Text("Must end with @siswa.um.edu.my")
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("register_email_input")
            )

            OutlinedTextField(
                value = state.password,
                onValueChange = onPasswordChanged,
                label = { Text("Password") },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Lock, contentDescription = null)
                },
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (passwordVisible) "Hide password" else "Show password"
                        )
                    }
                },
                visualTransformation = if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                singleLine = true,
                isError = state.passwordError != null,
                supportingText = {
                    val err = state.passwordError
                    if (err != null) {
                        Text(text = err, color = MaterialTheme.colorScheme.error)
                    } else {
                        Text("Minimum 6 characters")
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = state.confirmPassword,
                onValueChange = onConfirmPasswordChanged,
                label = { Text("Confirm Password") },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Lock, contentDescription = null)
                },
                visualTransformation = if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                singleLine = true,
                isError = state.confirmPasswordError != null,
                supportingText = state.confirmPasswordError?.let { err ->
                    { Text(text = err, color = MaterialTheme.colorScheme.error) }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.fillMaxWidth()
            )

            RiderGenderChoice(state, onRiderGenderSelected)

            PrimaryButton(
                onClick = onRegisterClicked,
                enabled = !state.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("register_submit_button")
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text("Create Account")
                }
            }

            TextButton(
                onClick = onNavigateToLogin,
                enabled = !state.isLoading,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("Already have an account? Sign In")
            }
        }
    }
}

@Composable
fun ForgotPasswordScreen(
    state: AuthUiState,
    onEmailChanged: (String) -> Unit,
    onSendResetLink: () -> Unit,
    onNavigateToLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = !state.isLoading, onBack = onNavigateToLogin)

    Scaffold(
        topBar = {
            RideTopBar(
                title = "Reset password",
                onBack = if (!state.isLoading) onNavigateToLogin else null,
                backLabel = "Back to sign in"
            )
        },
        modifier = modifier
    ) { innerPadding ->
        SectionCard(
            modifier = Modifier
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            title = "Forgot your password?"
        ) {
            Text(
                text = "Enter your UM Siswa email and we’ll send you a link to reset your password.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            state.statusBanner?.let { info ->
                InlineAlertBanner(
                    message = info,
                    isError = false,
                    modifier = Modifier.testTag("forgot_password_confirmation")
                )
            }

            state.generalError?.let { errorMsg ->
                InlineAlertBanner(
                    message = errorMsg,
                    isError = true,
                    modifier = Modifier.testTag("forgot_password_error")
                )
            }

            OutlinedTextField(
                value = state.email,
                onValueChange = onEmailChanged,
                enabled = !state.isLoading,
                label = { Text("UM Siswa Email") },
                placeholder = { Text("matric@siswa.um.edu.my") },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Email, contentDescription = null)
                },
                singleLine = true,
                isError = state.emailError != null,
                supportingText = {
                    val errorText = state.emailError
                    if (errorText != null) {
                        Text(
                            text = errorText,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("forgot_password_email_error")
                        )
                    } else {
                        Text("Must end with @siswa.um.edu.my")
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (!state.isLoading) onSendResetLink()
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("forgot_password_email_input")
            )

            PrimaryButton(
                onClick = onSendResetLink,
                enabled = !state.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("forgot_password_submit_button")
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text("Send Reset Link")
                }
            }

            TextButton(
                onClick = onNavigateToLogin,
                enabled = !state.isLoading,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("Back to sign in")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileSetupScreen(
    state: AuthUiState,
    onFullNameChanged: (String) -> Unit,
    onMatricIdChanged: (String) -> Unit,
    onFacultySelected: (String) -> Unit,
    onResidentialZoneSelected: (String) -> Unit,
    onGenderPreferenceSelected: (String) -> Unit,
    onRiderGenderSelected: (RiderGender) -> Unit,
    onContinueAsRider: () -> Unit,
    onContinueToDriverRegistration: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Normally chosen at registration. Decided once so the choice stays visible after it is made.
    val askForGender = rememberSaveable { state.selectedRiderGender == null }
    Scaffold(
        topBar = {
            RideTopBar(
                title = "Campus Commute Profile",
                actions = {
                    IconButton(onClick = onSignOut) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "Sign out"
                        )
                    }
                }
            )
        },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState())
                .imePadding()
        ) {
            state.statusBanner?.let { info ->
                InlineAlertBanner(message = info, isError = false)
                Spacer(modifier = Modifier.height(12.dp))
            }

            state.generalError?.let { err ->
                InlineAlertBanner(message = err, isError = true)
                Spacer(modifier = Modifier.height(12.dp))
            }

            Text(
                text = "Complete your UM commuter profile so we can match rides along your faculty schedule and residential corridor.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(20.dp))

            if (askForGender) {
                RiderGenderChoice(state, onRiderGenderSelected)
                Spacer(modifier = Modifier.height(16.dp))
            }

            ProfileNameField(state, onFullNameChanged)

            Spacer(modifier = Modifier.height(12.dp))

            ProfileMatricField(state, onMatricIdChanged)

            Spacer(modifier = Modifier.height(12.dp))

            ProfileCampusFields(state, onFacultySelected, onResidentialZoneSelected)

            Spacer(modifier = Modifier.height(16.dp))

            ProfileGenderPreference(state, onGenderPreferenceSelected)

            Spacer(modifier = Modifier.height(28.dp))

            PrimaryButton(
                onClick = onContinueToDriverRegistration,
                enabled = !state.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(imageVector = Icons.Default.DirectionsCar, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save & Register Vehicle (Driver)")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = onContinueAsRider,
                enabled = !state.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Continue as Passenger Only")
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DriverRegistrationScreen(
    state: AuthUiState,
    onVehicleModelChanged: (String) -> Unit,
    onVehicleColorChanged: (String) -> Unit,
    onLicensePlateChanged: (String) -> Unit,
    onSeatCapacitySelected: (Int) -> Unit,
    onSubmitVehicle: () -> Unit,
    onSkipForNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        topBar = {
            RideTopBar(
                title = "Driver Vehicle Setup",
                onBack = onSkipForNow,
                backLabel = "Skip vehicle registration"
            )
        },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState())
                .imePadding()
        ) {
            state.generalError?.let { err ->
                InlineAlertBanner(message = err, isError = true)
                Spacer(modifier = Modifier.height(12.dp))
            }

            Text(
                text = "Register your vehicle details so matched UM passengers can verify your car at faculty pickup points.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(20.dp))

            OutlinedTextField(
                value = state.vehicleModel,
                onValueChange = onVehicleModelChanged,
                label = { Text("Vehicle Model") },
                placeholder = { Text("Perodua Myvi 1.5 AV") },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.DirectionsCar, contentDescription = null)
                },
                singleLine = true,
                isError = state.vehicleModelError != null,
                supportingText = state.vehicleModelError?.let { err ->
                    { Text(text = err, color = MaterialTheme.colorScheme.error) }
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = state.licensePlate,
                onValueChange = onLicensePlateChanged,
                label = { Text("License Plate Number") },
                placeholder = { Text("VAB 1234") },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Pin, contentDescription = null)
                },
                singleLine = true,
                isError = state.licensePlateError != null,
                supportingText = state.licensePlateError?.let { err ->
                    { Text(text = err, color = MaterialTheme.colorScheme.error) }
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = state.vehicleColor,
                onValueChange = onVehicleColorChanged,
                label = { Text("Vehicle Color (Optional)") },
                placeholder = { Text("Granite Grey") },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Palette, contentDescription = null)
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.EventSeat,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Available Passenger Seat Capacity (1 - 6)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CampusCatalog.SEAT_CAPACITIES.forEach { count ->
                    ChoiceChip(
                        label = "$count ${if (count == 1) "Seat" else "Seats"}",
                        selected = state.seatCapacity == count,
                        onClick = { onSeatCapacitySelected(count) }
                    )
                }
            }
            state.seatCapacityError?.let { seatErr ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = seatErr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            PrimaryButton(
                onClick = onSubmitVehicle,
                enabled = !state.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text("Complete Driver Registration")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            TextButton(
                onClick = onSkipForNow,
                enabled = !state.isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Skip for now (remain Passenger)")
            }
        }
    }
}

@Composable
private fun EditProfileScreen(
    state: AuthUiState,
    onFullNameChanged: (String) -> Unit,
    onMatricIdChanged: (String) -> Unit,
    onFacultySelected: (String) -> Unit,
    onResidentialZoneSelected: (String) -> Unit,
    onGenderPreferenceSelected: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit
) {
    BackHandler(onBack = onCancel)
    val canEdit = !state.isLoading
    Scaffold(
        topBar = { RideTopBar(title = "Edit Profile", onBack = if (canEdit) onCancel else null) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProfileNameField(state, onFullNameChanged, enabled = canEdit)
            ProfileMatricField(state, onMatricIdChanged, enabled = canEdit)
            ProfileCampusFields(state, onFacultySelected, onResidentialZoneSelected, enabled = canEdit)
            ProfileGenderPreference(state, onGenderPreferenceSelected, enabled = canEdit)
            state.generalError?.let { InlineAlertBanner(message = it, isError = true) }
            PrimaryButton(onClick = onSave, enabled = canEdit, modifier = Modifier.fillMaxWidth()) {
                Text(if (canEdit) "Save changes" else "Saving…")
            }
            TextButton(onClick = onCancel, enabled = canEdit, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel")
            }
        }
    }
}

@Composable
private fun RiderGenderChoice(state: AuthUiState, onRiderGenderSelected: (RiderGender) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Gender", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
        Text(
            "Used for rides limited to one gender.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(RiderGender.MALE, RiderGender.FEMALE).forEach { gender ->
                ChoiceChip(
                    label = gender.label,
                    selected = state.selectedRiderGender == gender,
                    onClick = { if (!state.isLoading) onRiderGenderSelected(gender) }
                )
            }
        }
        state.riderGenderError?.let { error ->
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("rider_gender_error")
            )
        }
    }
}

@Composable
private fun ProfileNameField(state: AuthUiState, onFullNameChanged: (String) -> Unit, enabled: Boolean = true) {
    OutlinedTextField(
        value = state.fullName,
        onValueChange = onFullNameChanged,
        enabled = enabled,
        label = { Text("Full Name") },
        placeholder = { Text("Ahmad Daniel") },
        leadingIcon = { Icon(imageVector = Icons.Default.Person, contentDescription = null) },
        singleLine = true,
        isError = state.fullNameError != null,
        supportingText = state.fullNameError?.let { error -> { Text(error) } },
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Words,
            imeAction = ImeAction.Next
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ProfileMatricField(state: AuthUiState, onMatricIdChanged: (String) -> Unit, enabled: Boolean = true) {
    OutlinedTextField(
        value = state.matricId,
        onValueChange = onMatricIdChanged,
        enabled = enabled,
        label = { Text("Matric ID (Optional)") },
        placeholder = { Text("U2101234") },
        leadingIcon = {
            Icon(imageVector = Icons.Default.Badge, contentDescription = null)
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            imeAction = ImeAction.Next
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileGenderPreference(
    state: AuthUiState,
    onGenderPreferenceSelected: (String) -> Unit,
    enabled: Boolean = true
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Ride Gender Preference",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CampusCatalog.GENDER_PREFERENCES.forEach { option ->
                ChoiceChip(
                    label = option,
                    selected = state.selectedGenderPreference == option,
                    onClick = { onGenderPreferenceSelected(option) },
                    enabled = enabled
                )
            }
        }
    }
}

@Composable
private fun ProfileCampusFields(
    state: AuthUiState,
    onFacultySelected: (String) -> Unit,
    onResidentialZoneSelected: (String) -> Unit,
    enabled: Boolean = true
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SelectionDropdownField(
            label = "Primary Faculty",
            selectedValue = state.selectedFaculty,
            options = CampusCatalog.FACULTIES,
            leadingIcon = { Icon(imageVector = Icons.Default.School, contentDescription = null) },
            errorMessage = state.facultyError,
            onOptionSelected = onFacultySelected,
            enabled = enabled
        )
        SelectionDropdownField(
            label = "Residential Zone",
            selectedValue = state.selectedResidentialZone,
            options = CampusCatalog.RESIDENTIAL_ZONES,
            leadingIcon = { Icon(imageVector = Icons.Default.Home, contentDescription = null) },
            errorMessage = state.residentialZoneError,
            onOptionSelected = onResidentialZoneSelected,
            enabled = enabled
        )
    }
}

@Composable
fun AuthenticatedProfileSummaryScreen(
    profile: UserProfile?,
    emailFallback: String,
    onRegisterOrUpdateVehicle: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenTripTools: (() -> Unit)? = null,
    onRiderGenderChanged: ((RiderGender) -> Unit)? = null,
    isSavingRiderGender: Boolean = false,
    riderGenderError: String? = null,
    onEditProfile: (() -> Unit)? = null
) {
    var choosingGender by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            RideTopBar(
                title = "Your profile",
                actions = {
                    IconButton(onClick = onLogout) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "Sign out"
                        )
                    }
                }
            )
        },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            BrandCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MemberAvatar(profile?.fullName.orEmpty(), Modifier.size(52.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = profile?.fullName?.ifBlank { "UM Student" } ?: "UM Student",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = profile?.siswaEmail?.ifBlank { emailFallback } ?: emailFallback,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.94f)
                        )
                    }
                }
                if (profile != null && onEditProfile != null) {
                    TextButton(
                        onClick = onEditProfile,
                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF1048B0)
                        )
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Edit Profile")
                    }
                }
            }

            if (onOpenTripTools != null) {
                OutlinedButton(onClick = onOpenTripTools, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Route, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Ride tools")
                }
            }

            SectionCard(title = "Commute profile") {
                ProfileField("Role", (profile?.role ?: UserProfile.ROLE_RIDER).lowercase().replaceFirstChar(Char::titlecase))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Faculty",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FacultyBadge(profile?.faculty?.ifBlank { "—" } ?: "—")
                }
                ProfileField("Residential zone", profile?.residentialZone?.ifBlank { "—" } ?: "—")
                ProfileField("Gender preference", profile?.genderPreference?.ifBlank { "—" } ?: "—")
            }

            if (profile != null && onRiderGenderChanged != null) {
                SectionCard(title = "Booking eligibility") {
                    ProfileField("Rider gender", profile.riderGender.label)
                    Text("Used for rides with a Who can join rule.")
                    OutlinedButton(onClick = { choosingGender = true }, enabled = !isSavingRiderGender) {
                        Text(if (isSavingRiderGender) "Saving…" else "Change rider gender")
                    }
                    riderGenderError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }

            SectionCard(title = "Vehicle") {
                val vehicle = profile?.vehicleInfo
                if (vehicle == null) {
                    Text(
                        "Register a vehicle to offer rides.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    ProfileField("Model", vehicle.model)
                    ProfileField("Plate", vehicle.licensePlate)
                    if (vehicle.color.isNotBlank()) {
                        ProfileField("Color", vehicle.color)
                    }
                    val capacity = vehicle.seatCapacity.takeIf { it in CampusCatalog.SEAT_CAPACITIES }
                    ProfileField("Passenger seats", capacity?.toString() ?: "Not set")
                }
                OutlinedButton(onClick = onRegisterOrUpdateVehicle, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (vehicle == null) "Register as Driver" else "Update Vehicle Details")
                }
            }
        }
    }
    if (choosingGender && onRiderGenderChanged != null) {
        AlertDialog(
            onDismissRequest = { choosingGender = false },
            title = { Text("Rider gender") },
            text = {
                Column {
                    RiderGender.entries.forEach { gender ->
                        TextButton(
                            onClick = {
                                choosingGender = false
                                onRiderGenderChanged(gender)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(gender.label) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { choosingGender = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ProfileField(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.End
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionDropdownField(
    label: String,
    selectedValue: String,
    options: List<String>,
    leadingIcon: @Composable () -> Unit,
    errorMessage: String?,
    onOptionSelected: (String) -> Unit,
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded }
    ) {
        OutlinedTextField(
            value = selectedValue,
            onValueChange = {},
            enabled = enabled,
            readOnly = true,
            label = { Text(label) },
            leadingIcon = leadingIcon,
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            isError = errorMessage != null,
            supportingText = errorMessage?.let { err ->
                { Text(text = err, color = MaterialTheme.colorScheme.error) }
            },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { item ->
                DropdownMenuItem(
                    text = { Text(item) },
                    onClick = {
                        onOptionSelected(item)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun InlineAlertBanner(
    message: String,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                contentDescription = null,
                tint = contentColor
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenPreview() {
    UmRideTheme {
        LoginScreen(
            state = AuthUiState(
                email = "student@gmail.com",
                emailError = "Only verified @siswa.um.edu.my emails are accepted."
            ),
            onEmailChanged = {},
            onPasswordChanged = {},
            onLoginClicked = {},
            onNavigateToRegister = {},
            onNavigateToForgotPassword = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ForgotPasswordScreenPreview() {
    UmRideTheme {
        ForgotPasswordScreen(
            state = AuthUiState(
                email = "u2105541@siswa.um.edu.my",
                statusBanner = AuthViewModel.PASSWORD_RESET_CONFIRMATION
            ),
            onEmailChanged = {},
            onSendResetLink = {},
            onNavigateToLogin = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ProfileSetupScreenPreview() {
    UmRideTheme {
        ProfileSetupScreen(
            state = AuthUiState(
                fullName = "Joe Tan",
                matricId = "U2105541",
                selectedFaculty = "FSKTM",
                selectedResidentialZone = "KK12"
            ),
            onFullNameChanged = {},
            onMatricIdChanged = {},
            onFacultySelected = {},
            onResidentialZoneSelected = {},
            onGenderPreferenceSelected = {},
            onRiderGenderSelected = {},
            onContinueAsRider = {},
            onContinueToDriverRegistration = {},
            onSignOut = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DriverRegistrationScreenPreview() {
    UmRideTheme {
        DriverRegistrationScreen(
            state = AuthUiState(
                vehicleModel = "Perodua Myvi 1.5",
                licensePlate = "VAB 1234",
                vehicleColor = "Silver",
                seatCapacity = 4
            ),
            onVehicleModelChanged = {},
            onVehicleColorChanged = {},
            onLicensePlateChanged = {},
            onSeatCapacitySelected = {},
            onSubmitVehicle = {},
            onSkipForNow = {}
        )
    }
}
