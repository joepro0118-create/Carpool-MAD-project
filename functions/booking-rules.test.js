const { test } = require("node:test");
const assert = require("node:assert/strict");
const { readFileSync } = require("node:fs");
const { join } = require("node:path");
const { assertFails, assertSucceeds, initializeTestEnvironment } = require("@firebase/rules-unit-testing");
const {
  collectionGroup, deleteDoc, doc, getDoc, getDocs, increment, query, runTransaction, serverTimestamp, setDoc, updateDoc, where,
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
    await assertSucceeds(getDoc(doc(driver, "rides", "campus-ride", "bookings", "rider")));
    const outsider = student("outsider");
    await assertFails(getDoc(doc(outsider, "rides", "campus-ride", "bookings", "rider")));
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

  await t.test("Spark-plan direct Firestore fallbacks enforce lifecycle, pickup, vehicle, payment, and carbon rules", async () => {
    const driver = student("spark-driver");
    const rider1 = student("spark-rider-1");
    const rider2 = student("spark-rider-2");
    const outsider = student("spark-outsider");

    await assertSucceeds(setDoc(doc(driver, "users", "spark-driver"), {
      faculty: "FSKTM",
      vehicleInfo: { model: "Perodua Myvi", licensePlate: "WXY 1234", seatCapacity: 3 },
    }));
    await assertSucceeds(setDoc(doc(rider1, "users", "spark-rider-1"), { faculty: "Engineering" }));
    await assertSucceeds(setDoc(doc(rider2, "users", "spark-rider-2"), { faculty: "Law" }));

    const rideId = "spark-ride";
    await assertSucceeds(runTransaction(driver, async (tx) => {
      tx.set(doc(driver, "rides", rideId), {
        driverId: "spark-driver",
        driverName: "Spark Driver",
        driverVerified: true,
        originFaculty: "FSKTM",
        destinationZone: "Section 17",
        departureTimestamp: new Date(Date.now() + 3_600_000),
        totalSeats: 2,
        availableSeats: 2,
        estimatedDistanceKm: 10,
        tollsRm: 2,
        baseFuelCostRm: 4.5,
        genderPreference: "No Preference",
        status: "OPEN",
        createdAt: serverTimestamp(),
      });
      tx.set(doc(driver, "rides", rideId, "vehicle", "details"), {
        model: "Perodua Myvi",
        licensePlate: "WXY 1234",
      });
    }));

    // Unbooked outsider cannot read vehicle details; driver can.
    await assertFails(getDoc(doc(outsider, "rides", rideId, "vehicle", "details")));
    await assertSucceeds(getDoc(doc(driver, "rides", rideId, "vehicle", "details")));

    // Rider 1 and Rider 2 reserve seats atomically.
    const reserveFor = (client, uid, faculty) => runTransaction(client, async (tx) => {
      const rRef = doc(client, "rides", rideId);
      const bRef = doc(client, "rides", rideId, "bookings", uid);
      const snap = await tx.get(rRef);
      const nextSeats = snap.get("availableSeats") - 1;
      tx.update(rRef, { availableSeats: nextSeats, status: nextSeats === 0 ? "FULL" : "OPEN" });
      tx.set(bRef, {
        rideId,
        riderId: uid,
        riderName: uid,
        riderFaculty: faculty,
        pickupNote: "",
        calculatedShareRm: 1.5,
        paymentStatus: "PENDING",
        sosTriggered: false,
        createdAt: serverTimestamp(),
      });
    });
    await assertSucceeds(reserveFor(rider1, "spark-rider-1", "Engineering"));
    await assertSucceeds(reserveFor(rider2, "spark-rider-2", "Law"));
    await assertSucceeds(getDoc(doc(rider1, "rides", rideId, "vehicle", "details")));

    // Rider 2 cancels booking atomically, then re-books so we can test NO_SHOW on completion.
    await assertSucceeds(runTransaction(rider2, async (tx) => {
      tx.delete(doc(rider2, "rides", rideId, "bookings", "spark-rider-2"));
      tx.update(doc(rider2, "rides", rideId), { availableSeats: 1, status: "OPEN" });
    }));
    await assertFails(getDoc(doc(rider2, "rides", rideId, "vehicle", "details")));
    await assertSucceeds(reserveFor(rider2, "spark-rider-2", "Law"));

    // Driver sets pickup pin; rider1 and driver share live location; cross-passenger read is blocked.
    const pin = { latitude: 3.128, longitude: 101.65 };
    const pinFor = (database) => doc(database, "rides", rideId, "pickup", "details");
    const stranger = student("spark-stranger");
    await assertFails(updateDoc(doc(driver, "rides", rideId), { pickupLocation: pin }));
    await assertFails(setDoc(pinFor(rider1), pin));
    await assertSucceeds(setDoc(pinFor(driver), pin));
    await assertSucceeds(getDoc(pinFor(driver)));
    await assertSucceeds(getDoc(pinFor(rider1)));
    await assertFails(getDoc(pinFor(stranger)));

    // A passenger loses access to the pin as soon as they cancel.
    await assertSucceeds(getDoc(pinFor(rider2)));
    await assertSucceeds(runTransaction(rider2, async (tx) => {
      tx.delete(doc(rider2, "rides", rideId, "bookings", "spark-rider-2"));
      tx.update(doc(rider2, "rides", rideId), { availableSeats: 1, status: "OPEN" });
    }));
    await assertFails(getDoc(pinFor(rider2)));
    await assertSucceeds(reserveFor(rider2, "spark-rider-2", "Law"));

    // Starting needs at least one checked-in passenger.
    await assertFails(updateDoc(doc(driver, "rides", rideId), {
      status: "IN_PROGRESS", startedAt: serverTimestamp(), checkedInPassengerCount: 0,
    }));
    const session = "11111111-2222-3333-4444-555555555555";
    const expiresAt = new Date(Date.now() + 25_000);
    await assertSucceeds(setDoc(doc(driver, "rides", rideId, "pickupLocations", "spark-driver"), {
      session, point: { latitude: 3.128, longitude: 101.65 }, updatedAt: serverTimestamp(), expiresAt,
    }));
    await assertSucceeds(setDoc(doc(rider1, "rides", rideId, "pickupLocations", "spark-rider-1"), {
      session, point: { latitude: 3.129, longitude: 101.651 }, updatedAt: serverTimestamp(), expiresAt,
    }));
    await assertSucceeds(getDoc(doc(driver, "rides", rideId, "pickupLocations", "spark-rider-1")));
    await assertSucceeds(getDoc(doc(rider1, "rides", rideId, "pickupLocations", "spark-driver")));
    await assertFails(getDoc(doc(rider2, "rides", rideId, "pickupLocations", "spark-rider-1")));

    // Driver checks in rider1 (leaving rider2 unchecked-in), clears rider1 pickup location, starts ride.
    await assertSucceeds(updateDoc(doc(driver, "rides", rideId, "bookings", "spark-rider-1"), {
      checkedInAt: serverTimestamp(),
    }));
    await assertSucceeds(deleteDoc(doc(driver, "rides", rideId, "pickupLocations", "spark-rider-1")));
    await assertSucceeds(deleteDoc(doc(driver, "rides", rideId, "pickupLocations", "spark-driver")));
    await assertSucceeds(updateDoc(doc(driver, "rides", rideId), {
      status: "IN_PROGRESS",
      startedAt: serverTimestamp(),
      checkedInPassengerCount: 1,
    }));

    // Driver completes ride and settles checked-in rider1 vs no-show rider2 in one transaction.
    await assertSucceeds(runTransaction(driver, async (tx) => {
      tx.update(doc(driver, "rides", rideId), {
        status: "COMPLETED",
        completedAt: serverTimestamp(),
        finalShareRm: 2.25,
        checkedInPassengerCount: 1,
      });
      tx.update(doc(driver, "rides", rideId, "bookings", "spark-rider-1"), {
        calculatedShareRm: 2.25,
      });
      tx.update(doc(driver, "rides", rideId, "bookings", "spark-rider-2"), {
        calculatedShareRm: 0,
        paymentStatus: "NO_SHOW",
      });
    }));

    // Payment settlement: rider1 reports payment, driver confirms; no-show rider2 cannot report.
    await assertFails(updateDoc(doc(rider2, "rides", rideId, "bookings", "spark-rider-2"), {
      paymentStatus: "REPORTED",
    }));
    await assertSucceeds(updateDoc(doc(rider1, "rides", rideId, "bookings", "spark-rider-1"), {
      paymentStatus: "REPORTED",
    }));
    await assertSucceeds(updateDoc(doc(driver, "rides", rideId, "bookings", "spark-rider-1"), {
      paymentStatus: "CONFIRMED",
    }));

    // Carbon crediting transaction succeeds once (using merge + increment like Android client) and rejects replay.
    await assertSucceeds(runTransaction(driver, async (tx) => {
      tx.set(doc(driver, "carbonRideReceipts", rideId), {
        totalGrams: 1920,
        recordedAt: serverTimestamp(),
      });
      tx.set(doc(driver, "carbonUserTotals", "spark-driver"), {
        uid: "spark-driver",
        totalCo2SavedKg: increment(0.96),
        lastCreditedRideId: rideId,
      }, { merge: true });
      tx.set(doc(driver, "carbonUserTotals", "spark-rider-1"), {
        uid: "spark-rider-1",
        totalCo2SavedKg: increment(0.96),
        lastCreditedRideId: rideId,
      }, { merge: true });
      tx.set(doc(driver, "carbonFacultyTotals", "FSKTM"), {
        faculty: "FSKTM",
        totalCo2SavedKg: increment(0.96),
        lastCreditedRideId: rideId,
      }, { merge: true });
      tx.set(doc(driver, "carbonFacultyTotals", "Engineering"), {
        faculty: "Engineering",
        totalCo2SavedKg: increment(0.96),
        lastCreditedRideId: rideId,
      }, { merge: true });
    }));
    assert.equal((await getDoc(doc(rider1, "carbonUserTotals", "spark-rider-1"))).get("totalCo2SavedKg"), 0.96);
    assert.equal((await getDoc(doc(driver, "carbonFacultyTotals", "Engineering"))).get("totalCo2SavedKg"), 3.96);
    await assertFails(getDoc(doc(outsider, "carbonUserTotals", "spark-rider-1")));
    await assertFails(setDoc(doc(driver, "carbonUserTotals", "spark-driver"), {
      uid: "spark-driver",
      totalCo2SavedKg: 50,
      lastCreditedRideId: rideId,
    }));

    // Driver direct cancel fallback works before start on an open ride.
    await assertSucceeds(setDoc(doc(driver, "rides", "cancel-ride"), {
      driverId: "spark-driver",
      driverName: "Spark Driver",
      driverVerified: true,
      originFaculty: "FSKTM",
      destinationZone: "KK12",
      departureTimestamp: new Date(Date.now() + 3_600_000),
      totalSeats: 1,
      availableSeats: 1,
      estimatedDistanceKm: 4,
      baseFuelCostRm: 1,
      genderPreference: "No Preference",
      status: "OPEN",
      createdAt: serverTimestamp(),
    }));
    await assertSucceeds(updateDoc(doc(driver, "rides", "cancel-ride"), {
      status: "CANCELLED",
      availableSeats: 0,
      cancelledAt: serverTimestamp(),
    }));
  });
});
