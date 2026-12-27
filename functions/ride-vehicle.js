const { HttpsError } = require("firebase-functions/v2/https");

async function readRideVehicle(database, uid, { rideId } = {}) {
  if (typeof rideId !== "string" || !rideId || rideId.includes("/") ||
      rideId === "." || rideId === ".." || Buffer.byteLength(rideId) > 1500) {
    throw new HttpsError("invalid-argument", "Choose a valid ride.");
  }

  const ride = database.collection("rides").doc(rideId);
  return database.runTransaction(async (transaction) => {
    const trip = await transaction.get(ride);
    if (!trip.exists) throw new HttpsError("not-found", "This ride is no longer available.");
    const driverId = trip.get("driverId");
    if (trip.get("status") === "CANCELLED" ||
        (driverId !== uid && !(await transaction.get(ride.collection("bookings").doc(uid))).exists)) {
      throw new HttpsError("permission-denied", "Vehicle details are available to the driver and booked passengers.");
    }

    if (typeof driverId !== "string" || !driverId || driverId.includes("/")) return null;
    const profile = await transaction.get(database.collection("users").doc(driverId));
    const vehicle = profile.get("vehicleInfo");
    const model = typeof vehicle?.model === "string" ? vehicle.model.trim() : "";
    const plate = typeof vehicle?.licensePlate === "string" ? vehicle.licensePlate.trim() : "";
    const licensePlate = plate || (typeof vehicle?.plate === "string" ? vehicle.plate.trim() : "");
    return model || licensePlate ? { model, licensePlate } : null;
  });
}

module.exports = { readRideVehicle };
