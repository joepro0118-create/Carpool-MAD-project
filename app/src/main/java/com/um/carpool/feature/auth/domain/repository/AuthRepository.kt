package com.um.carpool.feature.auth.domain.repository

import com.um.carpool.feature.auth.domain.model.RiderGender
import com.um.carpool.feature.auth.domain.model.UserProfile
import com.um.carpool.feature.auth.domain.model.VehicleInfo

interface AuthRepository {
    fun getCurrentUserId(): String?
    fun getCurrentUserEmail(): String?
    suspend fun requireVerifiedCampusSession(userId: String): Result<Unit>
    suspend fun login(email: String, password: String): Result<UserProfile?>
    suspend fun register(email: String, password: String): Result<String>
    suspend fun sendPasswordResetEmail(email: String): Result<Unit>
    suspend fun getUserProfile(userId: String): Result<UserProfile?>
    suspend fun saveUserProfile(profile: UserProfile): Result<UserProfile>
    suspend fun updateProfileDetails(
        userId: String,
        fullName: String,
        matricId: String,
        faculty: String,
        residentialZone: String,
        genderPreference: String
    ): Result<Unit>
    suspend fun saveRiderGender(userId: String, gender: RiderGender): Result<Unit>
    suspend fun saveDriverVehicle(userId: String, vehicleInfo: VehicleInfo): Result<UserProfile>
    fun logout()
}
