const { HttpsError } = require("firebase-functions/v2/https");
const { Timestamp } = require("firebase-admin/firestore");

const ACTIONS = new Set(["READ", "BEGIN", "UPDATE", "STOP", "SET_PIN", "CHECK_IN"]);
const LOCATION_LIFETIME_MS = 25_000;

function validPoint(point) {
  return point && Number.isFinite(point.latitude) && Number.isFinite(point.longitude) &&
    Math.abs(point.latitude) <= 90 && Math.abs(point.longitude) <= 180;
}

function validId(value) {
  return typeof value === "string" && value.length > 0 && Buffer.byteLength(value) <= 1500 &&
    !value.includes("/") && value !== "." && value !== "..";
}

function pickupLocations(ride) {
  return ride.collection("pickupLocations");
}

// The exact pin lives outside the ride because any campus account can read ride documents.
function pickupPin(ride) {
  return ride.collection("pickup").doc("details");
}

function hasCheckedIn(booking) {
  return booking.get("checkedInAt") instanceof Timestamp;
}

async function pickupAction(database, fields, uid, data) {
  const { rideId, action, session, point, passengerId } = data ?? {};
  if (!validId(rideId) || !ACTIONS.has(action) ||
      (["BEGIN", "UPDATE", "STOP"].includes(action) &&
        (typeof session !== "string" || !/^[a-f0-9-]{36}$/.test(session))) ||
      ((action === "SET_PIN" || (action === "UPDATE" && point != null)) && !validPoint(point)) ||
      (action === "CHECK_IN" && !validId(passengerId))) {
    throw new HttpsError("invalid-argument", "Choose a valid pickup action.");
  }

  const ride = database.collection("rides").doc(rideId);
  const locations = pickupLocations(ride);
  const ownLocation = locations.doc(uid);
  return database.runTransaction(async (transaction) => {
    if (action === "STOP") {
      if ((await transaction.get(ownLocation)).get("session") === session) transaction.delete(ownLocation);
      return {};
    }
    const trip = await transaction.get(ride);
    if (!trip.exists) throw new HttpsError("not-found", "This ride is no longer available.");
    const driverId = trip.get("driverId");
    const isDriver = uid === driverId;
    const bookingsRef = ride.collection("bookings");
    const beforeStart = ["OPEN", "FULL"].includes(trip.get("status") ?? "OPEN");
    if (!isDriver && ["SET_PIN", "CHECK_IN"].includes(action)) {
      throw new HttpsError("permission-denied", "Only the driver can do that.");
    }
    const bookings = isDriver
      ? (await transaction.get(bookingsRef.limit(6))).docs
      : [await transaction.get(bookingsRef.doc(uid))].filter((record) => record.exists);
    if (!isDriver && bookings.length === 0) {
      throw new HttpsError("permission-denied", "Your booking is no longer active.");
    }
    const pending = bookings.filter((record) => !hasCheckedIn(record));
    const pin = (await transaction.get(pickupPin(ride))).data();
    const eligible = beforeStart && pending.length > 0;
    const canShare = eligible && Boolean(validPoint(pin));

    if (action === "SET_PIN") {
      if (!beforeStart) throw new HttpsError("failed-precondition", "Pickup has ended for this ride.");
      transaction.set(pickupPin(ride), { latitude: point.latitude, longitude: point.longitude });
      // Remove the public copy that older app versions saved on the ride.
      if (trip.get("pickupLocation") !== undefined) transaction.update(ride, { pickupLocation: fields.delete() });
      return {};
    }
    if (action === "CHECK_IN") {
      const passenger = pending.find((record) => record.id === passengerId);
      if (!beforeStart || !passenger) {
        throw new HttpsError("failed-precondition", "This passenger can no longer be checked in.");
      }
      transaction.update(passenger.ref, { checkedInAt: fields.serverTimestamp() });
      transaction.delete(locations.doc(passenger.id));
      if (pending.length === 1) transaction.delete(ownLocation);
      return {};
    }

    if (action === "BEGIN" && !canShare) {
      throw new HttpsError("failed-precondition", "Location sharing is unavailable for this pickup.");
    }
    const participants = !beforeStart ? [] : [
      { id: driverId, name: trip.get("driverName") || "Driver", checkedIn: false },
      ...bookings.map((record) => ({
        id: record.id,
        name: record.get("riderName") || "Passenger",
        checkedIn: hasCheckedIn(record),
      })),
    ];
    const readable = canShare ? participants.filter((person) => !person.checkedIn) : [];
    const positions = readable.length
      ? await transaction.getAll(...readable.map((person) => locations.doc(person.id)))
      : [];
    const own = positions.find((record) => record.id === uid);
    const now = Date.now();
    const activeSession = Boolean(own?.exists && own.get("session") === session &&
      own.get("expiresAt")?.toMillis() > now);
    const freshPoint = validPoint(point) ? { latitude: point.latitude, longitude: point.longitude } : null;
    if (action === "BEGIN" || (action === "UPDATE" && activeSession)) {
      transaction.set(ownLocation, {
        session,
        point: action === "UPDATE" ? freshPoint : null,
        updatedAt: fields.serverTimestamp(),
        expiresAt: new Date(now + LOCATION_LIFETIME_MS),
      });
    }

    return {
      canShare,
      sharing: action === "BEGIN" || (action === "UPDATE" && activeSession),
      people: participants.map((person) => {
        const record = positions.find((entry) => entry.id === person.id);
        const savedPoint = record?.get("expiresAt")?.toMillis() > now ? record.get("point") : null;
        const changed = person.id === uid && (action === "BEGIN" || (action === "UPDATE" && activeSession));
        return {
          ...person,
          point: changed ? (action === "UPDATE" ? freshPoint : null) : (savedPoint ?? null),
          updatedAt: changed ? now : (record?.get("updatedAt")?.toMillis() ?? null),
        };
      }),
    };
  });
}

module.exports = { pickupAction, pickupLocations, pickupPin, hasCheckedIn };
