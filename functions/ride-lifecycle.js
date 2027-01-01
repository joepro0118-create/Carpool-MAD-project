const { HttpsError } = require("firebase-functions/v2/https");
const { pickupLocations, hasCheckedIn } = require("./pickup");

const ACTIONS = new Set(["START", "COMPLETE", "CANCEL_RIDE", "CANCEL_BOOKING"]);

async function changeRideStatus(database, fields, uid, data) {
  const { rideId, action, distanceKm } = data ?? {};
  if (typeof rideId !== "string" || !rideId || rideId.includes("/") ||
      rideId === "." || rideId === ".." || Buffer.byteLength(rideId) > 1500 ||
      !ACTIONS.has(action)) {
    throw new HttpsError("invalid-argument", "Choose a valid ride and action.");
  }

  const ride = database.collection("rides").doc(rideId);
  return database.runTransaction(async (transaction) => {
    const currentRide = await transaction.get(ride);
    if (!currentRide.exists) throw new HttpsError("not-found", "This ride is no longer available.");
    const driverId = currentRide.get("driverId");
    const status = currentRide.get("status") ?? "OPEN";
    const beforeStart = status === "OPEN" || status === "FULL";

    if (action === "CANCEL_BOOKING") {
      if (driverId === uid) throw new HttpsError("permission-denied", "Choose Cancel ride for your own offer.");
      if (!beforeStart) {
        throw new HttpsError("failed-precondition", status === "CANCELLED"
          ? "The driver has already cancelled this ride."
          : "Bookings can only be cancelled before the ride starts.");
      }
      return cancelBooking(transaction, currentRide, uid, status);
    }

    if (driverId !== uid) {
      throw new HttpsError("permission-denied", "Only this ride’s driver can update its status.");
    }

    if (action === "CANCEL_RIDE") {
      if (status === "CANCELLED") return { status };
      if (!beforeStart) {
        throw new HttpsError("failed-precondition", "You can only cancel a ride before it starts.");
      }
      // Retain bookings so passengers can still see the cancelled ride in My Rides.
      await clearPickup(transaction, ride);
      transaction.update(ride, { status: "CANCELLED", availableSeats: 0, cancelledAt: fields.serverTimestamp() });
      return { status: "CANCELLED" };
    }

    if (action === "START") {
      if (status === "IN_PROGRESS") return { status };
      if (!beforeStart) {
        throw new HttpsError("failed-precondition", "This ride can no longer be started.");
      }
      const bookings = await readRideBookings(transaction, ride, driverId);
      const checkedInPassengerCount = bookings.filter(hasCheckedIn).length;
      if (checkedInPassengerCount === 0) {
        throw new HttpsError("failed-precondition", "Check in at least one passenger before starting the ride.");
      }
      await clearPickup(transaction, ride);
      transaction.update(ride, {
        status: "IN_PROGRESS",
        startedAt: fields.serverTimestamp(),
        checkedInPassengerCount,
      });
      return { status: "IN_PROGRESS" };
    }

    if (status === "COMPLETED") return { status };
    if (status !== "IN_PROGRESS") {
      throw new HttpsError("failed-precondition", "Start the ride before completing it.");
    }
    if (!Number.isFinite(distanceKm) || Math.round(distanceKm * 192) <= 0 ||
        !Number.isSafeInteger(Math.round(distanceKm * 192 * 6))) {
      throw new HttpsError("invalid-argument", "Enter a valid positive road distance in kilometres.");
    }

    // Check-ins close at start. Use the same participants for settlement and Impact.
    const bookings = await readRideBookings(transaction, ride, driverId);
    const passengerIds = bookings.filter(hasCheckedIn).map((booking) => booking.id);
    const tollsRm = currentRide.get("tollsRm") ?? 0;
    if (!Number.isFinite(tollsRm) || tollsRm < 0 || tollsRm > 9999999.99) {
      throw new HttpsError("failed-precondition", "The saved toll amount is invalid.");
    }
    // At RM 0.25/km, one cent covers 40 metres. Round fuel and tolls before splitting.
    const fuelCents = Math.round(Math.round(distanceKm * 1000) / 40);
    const totalCents = fuelCents + Math.round(tollsRm * 100);
    const finalShareRm = Math.round(totalCents / (passengerIds.length + 1)) / 100;
    transaction.update(ride, {
      status: "COMPLETED", completedAt: fields.serverTimestamp(), finalShareRm,
      checkedInPassengerCount: passengerIds.length,
    });
    for (const booking of bookings) {
      transaction.update(booking.ref, hasCheckedIn(booking)
        ? { calculatedShareRm: finalShareRm }
        : { calculatedShareRm: 0, paymentStatus: "NO_SHOW" });
    }
    transaction.create(database.collection("completedRideEvents").doc(rideId), { distanceKm, passengerIds });
    return { status: "COMPLETED" };
  });
}

async function readRideBookings(transaction, ride, driverId) {
  const { docs } = await transaction.get(ride.collection("bookings").limit(7));
  if (docs.length > 6 || docs.some((booking) => booking.id === driverId)) {
    throw new HttpsError("failed-precondition", "This ride has invalid booking records.");
  }
  return docs;
}

async function cancelBooking(transaction, ride, uid, status) {
  const booking = ride.ref.collection("bookings").doc(uid);
  const existingBooking = await transaction.get(booking);
  if (!existingBooking.exists) return { status };

  const availableSeats = ride.get("availableSeats");
  const totalSeats = ride.get("totalSeats");
  if (!Number.isInteger(availableSeats) || !Number.isInteger(totalSeats) ||
      availableSeats < 0 || availableSeats >= totalSeats) {
    throw new HttpsError("failed-precondition", "This ride has an invalid seat count.");
  }
  const others = await transaction.get(ride.ref.collection("bookings").limit(6));
  const locations = pickupLocations(ride.ref);
  if (!others.docs.some((record) => record.id !== uid && !hasCheckedIn(record))) {
    transaction.delete(locations.doc(ride.get("driverId")));
  }
  transaction.delete(locations.doc(uid));
  transaction.delete(booking);
  transaction.update(ride.ref, { availableSeats: availableSeats + 1, status: "OPEN" });
  return { status: "OPEN" };
}

async function clearPickup(transaction, ride) {
  const positions = await transaction.get(pickupLocations(ride).limit(7));
  for (const record of positions.docs) transaction.delete(record.ref);
}

module.exports = { changeRideStatus };
