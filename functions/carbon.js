const FACULTIES = new Set(["FSKTM", "Engineering", "Law", "Science", "Business"]);

const isUserId = (value) => typeof value === "string" && value.length > 0 &&
  value.length <= 128 && !value.includes("/");

function rideCredits(ride) {
  if (ride?.status !== "COMPLETED" || !isUserId(ride.driverId)) return null;
  const passengers = ride.completedPassengerIds;
  if (!Array.isArray(passengers) || passengers.length < 1 || passengers.length > 6 ||
      !passengers.every(isUserId) || passengers.includes(ride.driverId) ||
      new Set(passengers).size !== passengers.length) return null;

  const km = ride.estimatedDistanceKm;
  if (typeof km !== "number" || !Number.isFinite(km) || km <= 0) return null;
  const totalGrams = Math.round(km * 192 * passengers.length);
  if (!Number.isSafeInteger(totalGrams) || totalGrams <= 0) return null;

  const participants = [ride.driverId, ...passengers].sort();
  const share = Math.floor(totalGrams / participants.length);
  const remainder = totalGrams % participants.length;
  return participants.map((uid, index) => ({
    uid, grams: share + (index < remainder ? 1 : 0),
  }));
}

async function creditCompletedRide(database, rideId, fields) {
  const receipt = database.collection("carbonRideReceipts").doc(rideId);
  const ride = database.collection("rides").doc(rideId);
  const completion = database.collection("completedRideEvents").doc(rideId);
  return database.runTransaction(async (transaction) => {
    const [saved, currentRide, completed] = await transaction.getAll(receipt, ride, completion);
    if (saved.exists) return "already-credited";
    const privateDetails = completed.data();
    const credits = privateDetails && rideCredits({
      ...currentRide.data(),
      completedPassengerIds: privateDetails.passengerIds,
      estimatedDistanceKm: privateDetails.distanceKm,
    });
    if (!credits) return "no-credit";

    const userRefs = credits.map(({ uid }) => database.collection("users").doc(uid));
    const users = await transaction.getAll(...userRefs);
    if (users.some(user => !user.exists || !FACULTIES.has(user.data().faculty))) {
      return "missing-profile";
    }

    const facultyTotals = new Map();
    for (const [index, { grams }] of credits.entries()) {
      const faculty = users[index].data().faculty;
      facultyTotals.set(faculty, (facultyTotals.get(faculty) ?? 0) + grams);
      transaction.update(userRefs[index], { totalCo2SavedKg: fields.increment(grams / 1000) });
    }
    for (const [faculty, grams] of facultyTotals) {
      transaction.set(database.collection("carbonFacultyTotals").doc(faculty), {
        faculty, totalCo2SavedKg: fields.increment(grams / 1000),
      }, { merge: true });
    }
    transaction.create(receipt, {
      totalGrams: credits.reduce((total, credit) => total + credit.grams, 0),
      recordedAt: fields.serverTimestamp(),
    });
    return "credited";
  });
}

module.exports = { creditCompletedRide, rideCredits };
