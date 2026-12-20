package com.um.carpool.feature.rides.feed.di

import com.um.carpool.feature.rides.feed.data.RideFeedRepositoryImpl
import com.um.carpool.feature.rides.feed.domain.RideFeedRepository
import com.um.carpool.feature.rides.feed.ui.RideFeedViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val rideFeedModule = module {
    single<RideFeedRepository> { RideFeedRepositoryImpl(androidContext()) }
    viewModelOf(::RideFeedViewModel)
}
