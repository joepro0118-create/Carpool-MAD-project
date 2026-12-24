const { HttpsError } = require("firebase-functions/v2/https");

function validId(id) {
  return typeof id === "string" && !!id && !id.includes("/") &&
    id !== "." && id !== ".." && Buffer.byteLength(id) <= 1500;
}

async function changeRidePayment(database, uid, data) {
  const { rideId, riderId, action } = data ?? {};
  if (!validId(rideId) || !validId(riderId) || (action !== "REPORT" && action !== "CONFIRM")) {
    throw new HttpsError("invalid-argument", "Choose a valid ride, booking and payment action.");
  }

  const ride = database.collection("rides").doc(rideId);
  const booking = ride.collection("bookings").doc(riderId);
  return database.runTransaction(async (transaction) => {
    const currentRide = await transaction.get(ride);
    if (!currentRide.exists) throw new HttpsError("not-found", "This ride is no longer available.");
    const isDriver = currentRide.get("driverId") === uid;
    if (action === "REPORT" ? isDriver || riderId !== uid : !isDriver) {
      throw new HttpsError("permission-denied", "You cannot change this payment status.");
    }
    const share = currentRide.get("finalShareRm");
    if (currentRide.get("status") !== "COMPLETED" || !Number.isFinite(share) || share <= 0) {
      throw new HttpsError("failed-precondition", "This ride does not have a payable final fare.");
    }
    const currentBooking = await transaction.get(booking);
    if (!currentBooking.exists) throw new HttpsError("not-found", "This booking is no longer available.");

    const status = currentBooking.get("paymentStatus") ?? "PENDING";
    if (status === "NO_SHOW") {
      throw new HttpsError("failed-precondition", "This passenger did not check in and has no fare to settle.");
    }
    if (status === "CONFIRMED" || (status === "REPORTED" && action === "REPORT")) return { status };
    if (action === "CONFIRM" && status !== "REPORTED") {
      throw new HttpsError("failed-precondition", "Wait for the passenger to mark the payment as paid.");
    }
    const next = action === "REPORT" ? "REPORTED" : "CONFIRMED";
    transaction.update(booking, { paymentStatus: next });
    return { status: next };
  });
}

module.exports = { changeRidePayment };
