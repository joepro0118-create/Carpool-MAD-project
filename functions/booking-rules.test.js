const { test } = require("node:test");
const assert = require("node:assert/strict");
const { readFileSync } = require("node:fs");
const { join } = require("node:path");
const { assertFails, assertSucceeds, initializeTestEnvironment } = require("@firebase/rules-unit-testing");
const {
  collectionGroup, deleteDoc, doc, getDoc, getDocs, query, runTransaction, serverTimestamp, setDoc, updateDoc, where,
} = require("firebase/firestore");

const emulatorAddress = /^127\.0\.0\.1:(\d+)$/.exec(process.env.FIRESTORE_EMULATOR_HOST ?? "");

test("dev Firestore rules keep ride reservations atomic and carbon credits server-owned", {
  skip: !emulatorAddress,
}, async (t) => {
  const environment = await initializeTestEnvironment({
    projectId: `demo-umride-rules-${process.pid}`,
    firestore: {
      host: "127.0.0.1",
      port: Number(emulatorAddress[1]),
      rules: readFileSync(join(__dirname, "..", "firestore.rules"), "utf8"),
    },
  });
  t.after(() => environment.cleanup());

  function student(uid, verified = true) {
    return environment.authenticatedContext(uid, {
      email: `${uid}@siswa.um.edu.my`,
      email_verified: verified,
    }).firestore();
  }

  await t.test("verified driver and rider can post and reserve through the same rules", async () => {
    const driver = student("driver");
    const rider = student("rider");
    const unverified = student("unverified", false);
    const ride = {
      driverId: "driver",
      driverName: "QA driver",
      driverVerified: true,
      originFaculty: "Engineering",
      destinationZone: "Section 17",
      departureTimestamp: new Date(Date.now() + 3_600_000),
      totalSeats: 1,
      availableSeats: 1,
      estimatedDistanceKm: 0,
      baseFuelCostRm: 0,
      genderPreference: "No Preference",
      status: "OPEN",
      createdAt: serverTimestamp(),
    };
    await assertFails(setDoc(doc(unverified, "rides", "unverified"), { ...ride, driverId: "unverified" }));
    await assertSucceeds(setDoc(doc(driver, "rides", "campus-ride"), ride));
    await assertFails(updateDoc(doc(driver, "rides", "campus-ride"), { status: "IN_PROGRESS" }));
    await assertFails(updateDoc(doc(driver, "rides", "campus-ride"), { status: "CANCELLED" }));

    const rideRef = doc(rider, "rides", "campus-ride");
    const bookingRef = doc(rider, "rides", "campus-ride", "bookings", "rider");
    const seatUpdate = { availableSeats: 0, status: "FULL" };
    const booking = {
      rideId: "campus-ride",
      riderId: "rider",
      riderName: "QA rider",
      pickupNote: "",
      calculatedShareRm: 0,
      paymentStatus: "PENDING",
      sosTriggered: false,
      createdAt: serverTimestamp(),
    };

    await assertFails(updateDoc(rideRef, seatUpdate));
    await assertFails(setDoc(bookingRef, booking));
    await assertSucceeds(runTransaction(rider, async (transaction) => {
      const openRide = await transaction.get(rideRef);
      const existingBooking = await transaction.get(bookingRef);
      assert.equal(openRide.get("availableSeats"), 1);
      assert.equal(existingBooking.exists(), false);
      transaction.update(rideRef, seatUpdate);
      transaction.set(bookingRef, booking);
    }));
    assert.equal((await getDoc(rideRef)).get("availableSeats"), 0);
    assert.equal((await getDoc(rideRef)).get("status"), "FULL");
    assert.equal((await getDoc(bookingRef)).get("riderId"), "rider");
    await assertFails(deleteDoc(bookingRef));
    await assertFails(updateDoc(rideRef, { availableSeats: 1, status: "OPEN" }));
    await assertFails(getDoc(doc(driver, "rides", "campus-ride", "bookings", "rider")));
    const privateLocation = doc(rider, "rides", "campus-ride", "pickupLocations", "rider");
    await assertFails(setDoc(privateLocation, { point: { latitude: 3.12, longitude: 101.65 } }));
    await assertFails(getDoc(privateLocation));
    await assertFails(getDoc(doc(driver, "rides", "campus-ride", "pickupLocations", "rider")));

    const bookingsForRider = (database) =>
      query(collectionGroup(database, "bookings"), where("riderId", "==", "rider"));
    const ownBookings = await assertSucceeds(getDocs(bookingsForRider(rider)));
    assert.deepEqual(ownBookings.docs.map((booking) => booking.ref.path), [bookingRef.path]);
    await assertFails(getDocs(bookingsForRider(driver)));
    await assertFails(getDocs(collectionGroup(rider, "bookings")));
    await assertFails(getDocs(bookingsForRider(environment.unauthenticatedContext().firestore())));
  });

  await t.test("profile edits retain server carbon totals and completion events stay private", async () => {
    const driver = student("driver");
    await environment.withSecurityRulesDisabled(async (context) => {
      const database = context.firestore();
      await setDoc(doc(database, "users", "driver"), { faculty: "Engineering", totalCo2SavedKg: 3 });
      await setDoc(doc(database, "carbonFacultyTotals", "Engineering"), { totalCo2SavedKg: 3 });
      await setDoc(doc(database, "completedRideEvents", "campus-ride"), { distanceKm: 10, passengerIds: ["rider"] });
    });

    const profile = doc(driver, "users", "driver");
    const faculty = doc(driver, "carbonFacultyTotals", "Engineering");
    const completion = doc(driver, "completedRideEvents", "campus-ride");
    await assertSucceeds(updateDoc(profile, { fullName: "Updated QA driver" }));
    await assertFails(updateDoc(profile, { totalCo2SavedKg: 100 }));
    assert.equal((await getDoc(profile)).get("totalCo2SavedKg"), 3);
    assert.equal((await getDoc(faculty)).get("totalCo2SavedKg"), 3);
    await assertFails(getDoc(completion));
    await assertFails(setDoc(completion, { distanceKm: 10, passengerIds: ["rider"] }));
  });
});
