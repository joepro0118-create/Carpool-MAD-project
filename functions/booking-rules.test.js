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
      estimatedDistanceKm: 12.02,
      tollsRm: 3,
      baseFuelCostRm: 6.01,
      genderPreference: "No Preference",
      status: "OPEN",
      createdAt: serverTimestamp(),
    };
    const vehicleInfo = { model: "Demo Myvi", licensePlate: "QA 1234", seatCapacity: 2 };
    await assertSucceeds(setDoc(doc(unverified, "users", "unverified"), { vehicleInfo }));
    await assertFails(setDoc(doc(unverified, "rides", "unverified"), { ...ride, driverId: "unverified" }));
    await assertSucceeds(setDoc(doc(driver, "users", "driver"), { vehicleInfo }));
    await assertFails(setDoc(doc(driver, "rides", "wrong-fare"), { ...ride, baseFuelCostRm: 7 }));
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
    await assertFails(updateDoc(bookingRef, { checkedInAt: serverTimestamp() }));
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

    await environment.withSecurityRulesDisabled(async (context) => {
      await updateDoc(doc(context.firestore(), "rides", "campus-ride"), {
        status: "COMPLETED", finalShareRm: 3.01,
      });
    });
    const driverBooking = doc(driver, "rides", "campus-ride", "bookings", "rider");
    await assertSucceeds(getDoc(driverBooking));
    await assertFails(updateDoc(driverBooking, { paymentStatus: "CONFIRMED" }));
    await assertFails(updateDoc(bookingRef, { paymentStatus: "REPORTED" }));
  });

  await t.test("registered vehicle capacity and Who can join apply to reservations", async () => {
    const driverId = "eligibility-driver";
    const driver = student(driverId);
    const female = student("female-rider");
    const male = student("male-rider");
    const unspecified = student("legacy-rider");
    const driverProfile = doc(driver, "users", driverId);
    const femaleProfile = doc(female, "users", "female-rider");
    const vehicle = { model: "Demo Myvi", licensePlate: "QA 1234", seatCapacity: 2 };

    const post = (rideId, seats, genderPreference) => setDoc(doc(driver, "rides", rideId), {
      driverId,
      driverName: "QA Driver",
      driverVerified: true,
      originFaculty: "FSKTM",
      destinationZone: "Section 17",
      departureTimestamp: new Date(Date.now() + 3_600_000),
      availableSeats: seats,
      totalSeats: seats,
      estimatedDistanceKm: 12,
      baseFuelCostRm: 3,
      genderPreference,
      status: "OPEN",
      createdAt: serverTimestamp(),
    });
    const reserve = (rider, rideId, riderId) => runTransaction(rider, async (transaction) => {
      const rideRef = doc(rider, "rides", rideId);
      const bookingRef = doc(rider, "rides", rideId, "bookings", riderId);
      const ride = await transaction.get(rideRef);
      const availableSeats = ride.get("availableSeats") - 1;
      transaction.update(rideRef, { availableSeats, status: availableSeats === 0 ? "FULL" : "OPEN" });
      transaction.set(bookingRef, {
        rideId, riderId, riderName: "QA Passenger", pickupNote: "",
        calculatedShareRm: 0, paymentStatus: "PENDING", sosTriggered: false,
        createdAt: serverTimestamp(),
      });
    });

    await assertFails(post("missing-vehicle", 1, "No Preference"));
    await assertSucceeds(setDoc(driverProfile, { vehicleInfo: { ...vehicle, licensePlate: "" } }));
    await assertFails(post("invalid-vehicle", 1, "No Preference"));
    await assertSucceeds(updateDoc(driverProfile, { vehicleInfo: vehicle }));
    await assertFails(post("exceeds-capacity", 3, "No Preference"));
    await assertFails(post("unknown-restriction", 1, "Everyone except QA"));

    await assertSucceeds(setDoc(femaleProfile, { riderGender: "FEMALE" }));
    await assertFails(updateDoc(femaleProfile, { riderGender: "Female Only" }));
    await assertFails(getDoc(doc(driver, "users", "female-rider")));
    await assertSucceeds(setDoc(doc(male, "users", "male-rider"), { riderGender: "MALE" }));
    await assertSucceeds(setDoc(doc(unspecified, "users", "legacy-rider"), {
      gender: "Female Only", genderPreference: "Female Only",
    }));

    await assertSucceeds(post("female-trip", 2, "Female Only"));
    await assertFails(reserve(male, "female-trip", "male-rider"));
    await assertFails(reserve(unspecified, "female-trip", "legacy-rider"));
    assert.equal((await getDoc(doc(driver, "rides", "female-trip"))).get("availableSeats"), 2);
    assert.equal((await getDoc(doc(male, "rides", "female-trip", "bookings", "male-rider"))).exists(), false);
    await assertSucceeds(reserve(female, "female-trip", "female-rider"));
    assert.equal((await getDoc(doc(driver, "rides", "female-trip"))).get("availableSeats"), 1);

    await assertSucceeds(post("male-trip", 1, "Male Only"));
    await assertFails(reserve(female, "male-trip", "female-rider"));
    await assertSucceeds(reserve(male, "male-trip", "male-rider"));
    assert.equal((await getDoc(doc(driver, "rides", "male-trip"))).get("status"), "FULL");

    await assertSucceeds(post("open-trip", 2, "No Preference"));
    await assertSucceeds(updateDoc(driverProfile, { "vehicleInfo.seatCapacity": 1 }));
    await assertFails(reserve(unspecified, "open-trip", "legacy-rider"));
    assert.equal((await getDoc(doc(driver, "rides", "open-trip"))).get("availableSeats"), 2);
    await assertSucceeds(updateDoc(driverProfile, {
      vehicleInfo: { model: vehicle.model, plate: vehicle.licensePlate, seats: vehicle.seatCapacity },
    }));
    await assertSucceeds(reserve(unspecified, "open-trip", "legacy-rider"));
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
