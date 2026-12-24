package com.um.carpool.feature.rides.booking.di

import com.um.carpool.feature.rides.booking.data.BookingRepositoryImpl
import com.um.carpool.feature.rides.booking.domain.BookingRepository
import com.um.carpool.feature.rides.booking.domain.MyRidesRepository
import com.um.carpool.feature.rides.booking.domain.RideLifecycleRepository
import com.um.carpool.feature.rides.booking.domain.RidePaymentRepository
import com.um.carpool.feature.rides.booking.ui.BookingViewModel
import com.um.carpool.feature.rides.booking.ui.MyRidesViewModel
import com.um.carpool.feature.rides.booking.ui.PostRideViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val bookingModule = module {
    single { BookingRepositoryImpl(androidContext()) }
    single<BookingRepository> { get<BookingRepositoryImpl>() }
    single<MyRidesRepository> { get<BookingRepositoryImpl>() }
    single<RideLifecycleRepository> { get<BookingRepositoryImpl>() }
    single<RidePaymentRepository> { get<BookingRepositoryImpl>() }
    viewModel { params -> MyRidesViewModel(userId = params.get(), isDriver = params.get(), repository = get()) }
    viewModel { PostRideViewModel(authRepository = get(), bookingRepository = get()) }
    // The ride ID comes from the navigation route, passed in with parametersOf(rideId).
    viewModel { params ->
        BookingViewModel(
            rideId = params.get(),
            bookingRepository = get(),
            authRepository = get(),
            lifecycleRepository = get()
        )
    }
}
