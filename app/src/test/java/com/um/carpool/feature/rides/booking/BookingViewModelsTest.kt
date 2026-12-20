package com.um.carpool.feature.rides.booking

import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.feature.auth.domain.model.UserProfile
import com.um.carpool.feature.auth.domain.model.VehicleInfo
import com.um.carpool.feature.auth.domain.repository.AuthRepository
import com.um.carpool.feature.rides.booking.domain.BookingException
import com.um.carpool.feature.rides.booking.domain.BookingRepository
import com.um.carpool.feature.rides.booking.domain.RideDraft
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
        override fun getCurrentUserId(): String? = uid
        override fun getCurrentUserEmail(): String? = profile?.siswaEmail
        override suspend fun login(email: String, password: String) = Result.success(profile)
        override suspend fun register(email: String, password: String) = Result.success(uid.orEmpty())
        override suspend fun getUserProfile(userId: String) = Result.success(profile)
        override suspend fun saveUserProfile(profile: UserProfile) = Result.success(profile)
        override suspend fun saveDriverVehicle(userId: String, vehicleInfo: VehicleInfo) =
            Result.success(checkNotNull(profile))
        override fun logout() = Unit
    }

    private class FakeBookingRepository : BookingRepository {
        val ride = MutableStateFlow<Resource<Ride>>(Resource.Loading)
        val booked = MutableStateFlow(false)
        var postedDraft: RideDraft? = null
        var reserveResult: CompletableDeferred<Result<String>> = CompletableDeferred()

        override suspend fun postRide(draft: RideDraft): Result<String> {
            postedDraft = draft
            return Result.success("newRide")
        }

        override fun observeRide(rideId: String): Flow<Resource<Ride>> = ride
        override fun observeIsBooked(rideId: String, passengerId: String): Flow<Boolean> = booked
        override suspend fun reserveSeat(rideId: String, passengerId: String, passengerName: String) =
            reserveResult.await()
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
        vm.submit()

        val draft = checkNotNull(repo.postedDraft)
        assertEquals("driver", draft.driverId)
        assertEquals("Aisyah Rahman", draft.driverName)
        assertTrue(draft.driverVerified)
        assertEquals("Section 17", draft.destinationZone)
        assertEquals(3, draft.totalSeats)
        assertEquals("newRide", vm.uiState.value.postedRideId)
    }

    @Test
    fun `driver without a vehicle cannot post`() = runTest {
        val noCar = driverProfile.copy(vehicleInfo = null)
        val vm = PostRideViewModel(FakeAuthRepository("driver", noCar), FakeBookingRepository()) { now }
        assertEquals(false, vm.uiState.value.hasVehicle)
    }

    // ---------- BookingViewModel ----------

    private val openRide = Ride(id = "r1", driverId = "driver", availableSeats = 2, totalSeats = 3)

    @Test
    fun `booking shows progress, then success`() = runTest {
        val repo = FakeBookingRepository()
        val vm = BookingViewModel("r1", repo, FakeAuthRepository("rider", driverProfile.copy(uid = "rider")))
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
        val vm = BookingViewModel("r1", repo, FakeAuthRepository("rider", null))
        repo.ride.value = Resource.Success(openRide)

        vm.onBookSeatClicked()
        vm.onConfirmBooking()
        repo.reserveResult.complete(Result.failure(BookingException.RideFull()))

        val dialog = vm.uiState.value.dialog as BookingDialogState.Failed
        assertTrue(dialog.rideFull)
    }

    @Test
    fun `booking button reflects who is looking at the ride`() = runTest {
        val repo = FakeBookingRepository()
        repo.ride.value = Resource.Success(openRide)

        val driverVm = BookingViewModel("r1", repo, FakeAuthRepository("driver", driverProfile))
        assertEquals(BookingAction.OwnRide, bookingActionFor(openRide, driverVm.uiState.value))

        val riderVm = BookingViewModel("r1", repo, FakeAuthRepository("rider", null))
        assertEquals(BookingAction.Book, bookingActionFor(openRide, riderVm.uiState.value))

        repo.booked.value = true
        assertEquals(BookingAction.AlreadyBooked, bookingActionFor(openRide, riderVm.uiState.value))

        val fullRide = openRide.copy(availableSeats = 0)
        val otherVm = BookingViewModel("r1", FakeBookingRepository(), FakeAuthRepository("other", null))
        assertEquals(BookingAction.Full, bookingActionFor(fullRide, otherVm.uiState.value))
    }
}
