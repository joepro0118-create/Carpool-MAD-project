package com.um.carpool.core.common

/**
 * Universal state wrapper shared by every feature's repository and ViewModel.
 *
 * Repositories emit it from Flows; screens switch on it to render the
 * Loading / Success / Error UI, so every module handles the three states the same way.
 */
sealed class Resource<out T> {
    data object Loading : Resource<Nothing>()

    data class Success<out T>(val data: T) : Resource<T>()

    data class Error(
        val message: String,
        val cause: Throwable? = null
    ) : Resource<Nothing>()

    /** Transforms Success data while passing Loading and Error through unchanged. */
    inline fun <R> map(transform: (T) -> R): Resource<R> = when (this) {
        is Success -> Success(transform(data))
        is Error -> this
        Loading -> Loading
    }

    fun dataOrNull(): T? = (this as? Success)?.data
}
