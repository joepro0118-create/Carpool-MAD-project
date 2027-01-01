package com.um.carpool.feature.rides.booking

import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.PickupPoint
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.core.model.RideVehicle
import com.um.carpool.feature.auth.domain.model.RiderGender
import com.um.carpool.feature.auth.domain.model.UserProfile
import com.um.carpool.feature.auth.domain.model.VehicleInfo
import com.um.carpool.feature.auth.domain.repository.AuthRepository
import com.um.carpool.feature.rides.booking.domain.BookingException
import com.um.carpool.feature.rides.booking.domain.BookingRepository
import com.um.carpool.feature.rides.booking.domain.RideDraft
import com.um.carpool.feature.rides.booking.domain.RideLifecycleAction
import com.um.carpool.feature.rides.booking.domain.RideLifecycleRepository
import com.um.carpool.feature.rides.booking.ui.BookingAction
import com.um.carpool.feature.rides.booking.ui.BookingDialogState
import com.um.carpool.feature.rides.booking.ui.BookingViewModel
import com.um.carpool.feature.rides.booking.ui.PostRideViewModel
import com.um.carpool.feature.rides.booking.ui.bookingActionFor
import com.um.carpool.feature.rides.feed.domain.CAMPUS_ZONE
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class BookingViewModelsTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val driverProfile = UserProfile(
        uid = "driver",
        fullName = "Aisyah Rahman",
        siswaEmail = "u2100001@siswa.um.edu.my",
        faculty = "FSKTM",
        residentialZone = "KK12",
        vehicleInfo = VehicleInfo(model = "Myvi", licensePlate = "WXY 1234", seatCapacity = 4)
    )

    private class FakeAuthRepository(
        private val uid: String?,
        private val profile: UserProfile?
    ) : AuthRepository {
        var sessionError: IllegalStateException? = null

        override fun getCurrentUserId(): String? = uid
        override fun getCurrentUserEmail(): String? = profile?.siswaEmail
        override suspend fun requireVerifiedCampusSession(userId: String): Result<Unit> =
            sessionError?.let { Result.failure(it) } ?: Result.success(Unit)
        override suspend fun login(email: String, password: String) = Result.success(profile)
        override suspend fun register(email: String, password: String) = Result.success(uid.orEmpty())
        override suspend fun sendPasswordResetEmail(email: String) = Result.success(Unit)
        override suspend fun getUserProfile(userId: String) = Result.success(profile)
        override suspend fun saveUserProfile(profile: UserProfile) = Result.success(profile)
        override suspend fun updateProfileDetails(
            userId: String,
            fullName: String,
            matricId: String,
            faculty: String,
            residentialZone: String,
            genderPreference: String
        ) = Result.success(Unit)
        override suspend fun saveRiderGender(userId: String, gender: RiderGender) = Result.success(Unit)
        override suspend fun saveDriverVehicle(userId: String, vehicleInfo: VehicleInfo) =
            Result.success(checkNotNull(profile))
        override fun logout() = Unit
    }

    private class FakeBookingRepository : BookingRepository, RideLifecycleRepository {
        override suspend fun getRideVehicle(rideId: String): Result<RideVehicle?> = Result.success(null)

        val ride = MutableStateFlow<Resource<Ride>>(Resource.Loading)
        val booked = MutableStateFlow(false)
        val pin = MutableStateFlow<PickupPoint?>(null)
        val checkedInCount = MutableStateFlow<Int?>(null)
        var postedDraft: RideDraft? = null
        var lastPassengerName: String? = null
        var reserveResult: CompletableDeferred<Result<String>> = CompletableDeferred()
        val lifecycleResult = CompletableDeferred<Result<Unit>>()
        var lifecycleRequest: Triple<String, RideLifecycleAction, Double?>? = null

        override suspend fun postRide(draft: RideDraft): Result<String> {
            postedDraft = draft
            return Result.success("newRide")
        }

        override fun observeRide(rideId: String): Flow<Resource<Ride>> = ride
        override fun observeIsBooked(rideId: String, passengerId: String): Flow<Boolean> = booked
        override fun observePickupPin(rideId: String): Flow<PickupPoint?> = pin
        override fun observeCheckedInCount(rideId: String): Flow<Int?> = checkedInCount
        override suspend fun reserveSeat(rideId: String, passengerId: String, passengerName: String): Result<String> {
            lastPassengerName = passengerName
            return reserveResult.await()
        }

        override suspend fun updateRideLifecycle(
            rideId: String,
            action: RideLifecycleAction,
            distanceKm: Double?
        ): Result<Unit> {
            lifecycleRequest = Triple(rideId, action, distanceKm)
            return lifecycleResult.await()
        }
    }

    // ---------- PostRideViewModel ----------

    private val now = LocalDateTime.of(2026, 12, 22, 9, 0).atZone(CAMPUS_ZONE).toInstant().toEpochMilli()

    @Test
    fun `post ride pre-fills faculty and seat count from the driver profile`() = runTest {
        val vm = PostRideViewModel(FakeAuthRepository("driver", driverProfile), FakeBookingRepository()) { now }
        val state = vm.uiState.value
        assertEquals("FSKTM", state.pickupFaculty)
        assertEquals(4, state.seats)
        assertEquals(4, state.maxSeats)
    }

    @Test
    fun `submitting an incomplete form shows errors and does not save`() = runTest {
        val repo = FakeBookingRepository()
        val vm = PostRideViewModel(FakeAuthRepository("driver", driverProfile), repo) { now }

        vm.submit()

        assertNotNull(vm.uiState.value.errors.destination)
        assertNotNull(vm.uiState.value.errors.departure)
        assertNotNull(vm.uiState.value.errors.distance)
        assertNull(repo.postedDraft)
    }

    @Test
    fun `valid form saves a ride with the driver's details`() = runTest {
        val repo = FakeBookingRepository()
        val vm = PostRideViewModel(FakeAuthRepository("driver", driverProfile), repo) { now }

        vm.onDestinationSelected("Section 17")
        vm.onDateSelected(LocalDate.of(2026, 12, 22))
        vm.onTimeSelected(LocalTime.of(17, 0))
        vm.onSeatsSelected(3)
        vm.onDistanceChanged("10.5")
        vm.onTollsChanged("2,50")
        vm.submit()

        val draft = checkNotNull(repo.postedDraft)
        assertEquals("driver", draft.driverId)
        assertEquals("Aisyah Rahman", draft.driverName)
        assertTrue(draft.driverVerified)
        assertEquals("Section 17", draft.destinationZone)
        assertEquals(3, draft.totalSeats)
        assertEquals("10.5", draft.estimatedDistanceKm.toPlainString())
        assertEquals("2.50", draft.tollsRm.toPlainString())
        assertEquals("newRide", vm.uiState.value.postedRideId)
    }

    @Test
    fun `driver without a vehicle cannot post`() = runTest {
        val noCar = driverProfile.copy(vehicleInfo = null)
        val vm = PostRideViewModel(FakeAuthRepository("driver", noCar), FakeBookingRepository()) { now }
        assertEquals(false, vm.uiState.value.hasVehicle)
    }

    @Test
    fun `posting waits for a verified Firebase session and preserves the form for retry`() = runTest {
        val repo = FakeBookingRepository()
        val auth = FakeAuthRepository("driver", driverProfile.copy(siswaEmail = ""))
        val vm = PostRideViewModel(auth, repo) { now }
        auth.sessionError = IllegalStateException("Verify your UM student email before offering a ride.")

        vm.onDestinationSelected("KK9")
        vm.onDateSelected(LocalDate.of(2026, 12, 22))
        vm.onTimeSelected(LocalTime.of(17, 0))
        vm.onDistanceChanged("10.5")
        vm.submit()

        assertNull(repo.postedDraft)
        assertEquals(auth.sessionError?.message, vm.uiState.value.submitError)
        assertEquals(false, vm.uiState.value.isSubmitting)

        auth.sessionError = null
        vm.submit()

        assertNull(vm.uiState.value.submitError)
        val draft = checkNotNull(repo.postedDraft)
        assertEquals("KK9", draft.destinationZone)
        assertTrue(draft.driverVerified)
    }

    @Test
    fun `a saved vehicle without seat capacity cannot offer seats`() = runTest {
        val vehicle = checkNotNull(driverProfile.vehicleInfo).copy(seatCapacity = 0)
        val profile = driverProfile.copy(vehicleInfo = vehicle)
        val vm = PostRideViewModel(FakeAuthRepository("driver", profile), FakeBookingRepository()) { now }

        assertEquals(false, vm.uiState.value.hasVehicle)
        assertEquals(0, vm.uiState.value.maxSeats)
    }

    // ---------- BookingViewModel ----------

    private val openRide = Ride(id = "r1", driverId = "driver", availableSeats = 2, totalSeats = 3)

    @Test
    fun `booking shows progress, then success`() = runTest {
        val repo = FakeBookingRepository()
        val vm = BookingViewModel("r1", repo, FakeAuthRepository("rider", driverProfile.copy(uid = "rider")), repo)
        repo.ride.value = Resource.Success(openRide)

        vm.onBookSeatClicked()
        assertEquals(BookingDialogState.Confirming, vm.uiState.value.dialog)

        vm.onConfirmBooking()
        assertEquals(BookingDialogState.Processing, vm.uiState.value.dialog)

        // Dismissing mid-transaction is ignored so the rider always sees the outcome.
        vm.onDismissDialog()
        assertEquals(BookingDialogState.Processing, vm.uiState.value.dialog)

        repo.reserveResult.complete(Result.success("rider"))
        assertEquals(BookingDialogState.Success, vm.uiState.value.dialog)
    }

    @Test
    fun `losing the race for the last seat shows Ride full`() = runTest {
        val repo = FakeBookingRepository()
        val vm = BookingViewModel("r1", repo, FakeAuthRepository("rider", null), repo)
        repo.ride.value = Resource.Success(openRide)

        vm.onBookSeatClicked()
        vm.onConfirmBooking()
        repo.reserveResult.complete(Result.failure(BookingException.RideFull()))

        val dialog = vm.uiState.value.dialog as BookingDialogState.Failed
        assertTrue(dialog.rideFull)
        assertEquals("Passenger", repo.lastPassengerName)
    }

    @Test
    fun `blank or overlong passenger name is normalized before reserving`() = runTest {
        val blankRepo = FakeBookingRepository()
        val blankProfile = UserProfile(uid = "rider", fullName = "   ")
        val blankVm = BookingViewModel("r1", blankRepo, FakeAuthRepository("rider", blankProfile), blankRepo)
        blankRepo.ride.value = Resource.Success(openRide)
        blankVm.onConfirmBooking()
        assertEquals("Passenger", blankRepo.lastPassengerName)

        val longRepo = FakeBookingRepository()
        val longName = "A".repeat(100)
        val longProfile = UserProfile(uid = "rider", fullName = longName)
        val longVm = BookingViewModel("r1", longRepo, FakeAuthRepository("rider", longProfile), longRepo)
        longRepo.ride.value = Resource.Success(openRide)
        longVm.onConfirmBooking()
        assertEquals(80, longRepo.lastPassengerName?.length)
    }

    @Test
    fun `restricted ride explains which profile field is required before booking`() = runTest {
        val repo = FakeBookingRepository()
        val profile = UserProfile(uid = "rider", genderPreference = "Female Only", riderGender = RiderGender.MALE)
        val vm = BookingViewModel("r1", repo, FakeAuthRepository("rider", profile), repo)
        repo.ride.value = Resource.Success(openRide.copy(genderPreference = "Female Only"))

        vm.onBookSeatClicked()
        vm.onConfirmBooking()

        val dialog = vm.uiState.value.dialog as BookingDialogState.Failed
        assertEquals(BookingException.RiderNotEligible().message, dialog.message)
    }

    @Test
    fun `booking button reflects who is looking at the ride`() = runTest {
        val repo = FakeBookingRepository()
        repo.ride.value = Resource.Success(openRide)

        val driverVm = BookingViewModel("r1", repo, FakeAuthRepository("driver", driverProfile), repo)
        assertEquals(BookingAction.OwnRide, bookingActionFor(openRide, driverVm.uiState.value))

        val riderVm = BookingViewModel("r1", repo, FakeAuthRepository("rider", null), repo)
        assertEquals(BookingAction.Book, bookingActionFor(openRide, riderVm.uiState.value))

        repo.booked.value = true
        assertEquals(BookingAction.AlreadyBooked, bookingActionFor(openRide, riderVm.uiState.value))

        val fullRide = openRide.copy(availableSeats = 0)
        val otherRepo = FakeBookingRepository()
        val otherVm = BookingViewModel("r1", otherRepo, FakeAuthRepository("other", null), otherRepo)
        assertEquals(BookingAction.Full, bookingActionFor(fullRide, otherVm.uiState.value))
    }

    @Test
    fun `full rides can be started and in-progress rides can be completed by their driver`() = runTest {
        val repo = FakeBookingRepository()
        val driver = BookingViewModel("r1", repo, FakeAuthRepository("driver", driverProfile), repo)
        val passenger = BookingViewModel("r1", repo, FakeAuthRepository("passenger", null), repo)
        repo.ride.value = Resource.Success(openRide.copy(status = RideStatus.FULL, availableSeats = 0))
        assertEquals(RideLifecycleAction.START, driver.uiState.value.driverAction)
        passenger.onLifecycleActionClicked(RideLifecycleAction.START)
        assertNull(passenger.uiState.value.lifecycleDialog)

        repo.ride.value = Resource.Success(openRide.copy(status = RideStatus.IN_PROGRESS))
        driver.onLifecycleActionClicked(RideLifecycleAction.COMPLETE)
        driver.onConfirmLifecycleAction(12.0)
        assertEquals(Triple("r1", RideLifecycleAction.COMPLETE, 12.0), repo.lifecycleRequest)
        assertTrue(checkNotNull(driver.uiState.value.lifecycleDialog).isSubmitting)
        driver.onDismissLifecycleDialog()
        assertTrue(checkNotNull(driver.uiState.value.lifecycleDialog).isSubmitting)

        repo.ride.value = Resource.Success(openRide.copy(status = RideStatus.COMPLETED))
        repo.lifecycleResult.complete(Result.success(Unit))
        assertNull(driver.uiState.value.driverAction)
        assertNull(driver.uiState.value.lifecycleDialog)
        assertEquals(RideStatus.COMPLETED, passenger.uiState.value.ride.dataOrNull()?.status)
    }

    @Test
    fun `driver sees why starting is blocked until a passenger is checked in`() = runTest {
        val repo = FakeBookingRepository()
        val driver = BookingViewModel("r1", repo, FakeAuthRepository("driver", driverProfile), repo)
        repo.ride.value = Resource.Success(openRide.copy(status = RideStatus.FULL, availableSeats = 0))
        repo.checkedInCount.value = 0

        driver.onLifecycleActionClicked(RideLifecycleAction.START)
        assertNotNull(driver.uiState.value.startBlockedReason)
        driver.onConfirmLifecycleAction(null)
        assertNull(repo.lifecycleRequest)

        repo.checkedInCount.value = 1
        assertNull(driver.uiState.value.startBlockedReason)
        driver.onConfirmLifecycleAction(null)
        assertEquals(Triple("r1", RideLifecycleAction.START, null), repo.lifecycleRequest)
    }

    @Test
    fun `pickup pin is only loaded for the driver and active passengers`() = runTest {
        val repo = FakeBookingRepository()
        val point = checkNotNull(PickupPoint.from(3.128, 101.65))
        repo.pin.value = point
        val rider = BookingViewModel("r1", repo, FakeAuthRepository("rider", null), repo)
        repo.ride.value = Resource.Success(openRide)
        assertNull(rider.uiState.value.ride.dataOrNull()?.pickupLocation)

        repo.booked.value = true
        assertEquals(point, rider.uiState.value.ride.dataOrNull()?.pickupLocation)

        repo.booked.value = false
        assertNull(rider.uiState.value.ride.dataOrNull()?.pickupLocation)
    }

    @Test
    fun `only the driver or booked passenger can cancel before the ride starts`() = runTest {
        val repo = FakeBookingRepository()
        val driver = BookingViewModel("r1", repo, FakeAuthRepository("driver", driverProfile), repo)
        val passenger = BookingViewModel("r1", repo, FakeAuthRepository("passenger", null), repo)
        repo.ride.value = Resource.Success(openRide.copy(status = RideStatus.FULL, availableSeats = 0))

        assertEquals(RideLifecycleAction.CANCEL_RIDE, driver.uiState.value.cancellationAction)
        assertNull(passenger.uiState.value.cancellationAction)
        repo.booked.value = true
        assertEquals(RideLifecycleAction.CANCEL_BOOKING, passenger.uiState.value.cancellationAction)
        passenger.onLifecycleActionClicked(RideLifecycleAction.CANCEL_RIDE)
        assertNull(passenger.uiState.value.lifecycleDialog)

        passenger.onLifecycleActionClicked(RideLifecycleAction.CANCEL_BOOKING)
        passenger.onConfirmLifecycleAction(null)
        assertEquals(Triple("r1", RideLifecycleAction.CANCEL_BOOKING, null), repo.lifecycleRequest)
        repo.ride.value = Resource.Success(openRide.copy(status = RideStatus.IN_PROGRESS))
        assertNull(driver.uiState.value.cancellationAction)
        assertNull(passenger.uiState.value.cancellationAction)
        repo.lifecycleResult.complete(Result.failure(IllegalStateException("The ride has started.")))
        assertEquals("The ride has started.", passenger.uiState.value.lifecycleDialog?.errorMessage)
        passenger.onDismissLifecycleDialog()

        val cancelled = openRide.copy(status = RideStatus.CANCELLED)
        repo.ride.value = Resource.Success(cancelled)
        assertEquals(BookingAction.Cancelled, bookingActionFor(cancelled, passenger.uiState.value))
        assertNull(driver.uiState.value.driverAction)
    }
}
