package com.um.carpool.feature.rides.booking.domain

/**
 * Expected reasons a seat reservation is refused. Thrown inside the Firestore
 * transaction to abort it, then shown to the rider as a plain message.
 */
sealed class BookingException(message: String) : Exception(message) {
    class RideFull : BookingException("Ride Full. Someone booked the last seat just before you.")
    class AlreadyBooked : BookingException("You already have a seat on this ride.")
    class OwnRide : BookingException("You cannot book a seat on your own ride.")
    class RideNotFound : BookingException("This ride no longer exists.")
    class RideNotOpen : BookingException("This ride has already departed or been closed.")
    class NotSignedIn : BookingException("Please sign in again to book a seat.")
    class RiderNotEligible : BookingException("Your rider gender in Profile must match this ride’s Who can join setting.")
    class ReservationDenied : BookingException("This ride could not be booked. Check your verification and the ride’s eligibility.")
}
