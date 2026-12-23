const { test } = require("node:test");
const assert = require("node:assert/strict");
const { initializeApp, deleteApp } = require("firebase-admin/app");
const { FieldValue, getFirestore } = require("firebase-admin/firestore");
const { creditCompletedRide } = require("./carbon");
const { changeRideStatus } = require("./ride-lifecycle");

test("the driver can start and complete a full ride, and its booked passenger is credited once", {
  skip: !/^127\.0\.0\.1:\d+$/.test(process.env.FIRESTORE_EMULATOR_HOST ?? ""),
}, async (t) => {
  const app = initializeApp({ projectId: `demo-umride-lifecycle-${process.pid}` });
  t.after(() => deleteApp(app));
  const database = getFirestore(app);
  const ride = database.collection("rides").doc("full-ride");
  const driver = database.doc("users/driver");
  const passenger = database.doc("users/passenger");
  const event = database.collection("completedRideEvents").doc(ride.id);
  const receipt = database.collection("carbonRideReceipts").doc(ride.id);
  const impact = database.doc("carbonFacultyTotals/Engineering");
  const booking = ride.collection("bookings").doc(passenger.id);
  await database.batch()
    .set(ride, { driverId: driver.id, status: "FULL", availableSeats: 0, totalSeats: 1 })
    .set(booking, { riderId: passenger.id })
    .set(driver, { faculty: "Engineering", totalCo2SavedKg: 0 })
    .set(passenger, { faculty: "Engineering", totalCo2SavedKg: 0 })
    .commit();

  const change = (uid, action, distanceKm) =>
    changeRideStatus(database, FieldValue, uid, { rideId: ride.id, action, distanceKm });

  await assert.rejects(change(passenger.id, "START"), { code: "permission-denied" });
  await assert.rejects(change(driver.id, "COMPLETE", 10), { code: "failed-precondition" });
  assert.deepEqual(await change(driver.id, "START"), { status: "IN_PROGRESS" });
  assert.deepEqual(await change(driver.id, "START"), { status: "IN_PROGRESS" });
  assert.equal((await ride.get()).get("availableSeats"), 0);
  assert.equal((await event.get()).exists, false);
  await assert.rejects(change(passenger.id, "COMPLETE", 10), { code: "permission-denied" });
  await assert.rejects(change(passenger.id, "CANCEL_BOOKING"), { code: "failed-precondition" });
  await assert.rejects(change(driver.id, "CANCEL_RIDE"), { code: "failed-precondition" });
  await assert.rejects(change(driver.id, "COMPLETE", 0), { code: "invalid-argument" });

  assert.deepEqual(await Promise.all([
    change(driver.id, "COMPLETE", 10),
    change(driver.id, "COMPLETE", 10),
  ]), [{ status: "COMPLETED" }, { status: "COMPLETED" }]);
  assert.equal((await ride.get()).get("status"), "COMPLETED");
  assert.deepEqual((await event.get()).data(), { distanceKm: 10, passengerIds: [passenger.id] });
  assert.deepEqual(await change(driver.id, "COMPLETE", 99), { status: "COMPLETED" });
  assert.equal((await event.get()).get("distanceKm"), 10);
  assert.equal(await creditCompletedRide(database, ride.id, FieldValue), "credited");
  assert.equal(await creditCompletedRide(database, ride.id, FieldValue), "already-credited");

  const [driverResult, passengerResult, facultyResult, savedReceipt] =
    await database.getAll(driver, passenger, impact, receipt);
  assert.equal(driverResult.get("totalCo2SavedKg"), 0.96);
  assert.equal(passengerResult.get("totalCo2SavedKg"), 0.96);
  assert.equal(facultyResult.get("totalCo2SavedKg"), 1.92);
  assert.equal(savedReceipt.get("totalGrams"), 1920);
});

test("passenger cancellation reopens a full ride once and the driver can withdraw the offer", {
  skip: !/^127\.0\.0\.1:\d+$/.test(process.env.FIRESTORE_EMULATOR_HOST ?? ""),
}, async (t) => {
  const app = initializeApp({ projectId: `demo-umride-cancel-${process.pid}` }, "cancellation");
  t.after(() => deleteApp(app));
  const database = getFirestore(app);
  const ride = database.doc("rides/offered-ride");
  const booking = ride.collection("bookings").doc("passenger");
  const otherBooking = ride.collection("bookings").doc("other-passenger");
  await database.batch()
    .set(ride, { driverId: "driver", status: "FULL", availableSeats: 0, totalSeats: 2 })
    .set(booking, { riderId: "passenger" })
    .set(otherBooking, { riderId: "other-passenger" })
    .commit();

  const change = (uid, action) => changeRideStatus(database, FieldValue, uid, { rideId: ride.id, action });

  await assert.rejects(change("passenger", "CANCEL_RIDE"), { code: "permission-denied" });
  await change("unbooked", "CANCEL_BOOKING");
  assert.equal((await ride.get()).get("availableSeats"), 0);
  assert.deepEqual(await Promise.all([
    change("passenger", "CANCEL_BOOKING"),
    change("passenger", "CANCEL_BOOKING"),
  ]), [{ status: "OPEN" }, { status: "OPEN" }]);
  const reopened = await ride.get();
  assert.equal(reopened.get("status"), "OPEN");
  assert.equal(reopened.get("availableSeats"), 1);
  assert.equal((await booking.get()).exists, false);

  assert.deepEqual(await change("driver", "CANCEL_RIDE"), { status: "CANCELLED" });
  assert.deepEqual(await change("driver", "CANCEL_RIDE"), { status: "CANCELLED" });
  const cancelled = await ride.get();
  assert.equal(cancelled.get("status"), "CANCELLED");
  assert.equal(cancelled.get("availableSeats"), 0);
  assert.equal((await otherBooking.get()).exists, true);
  await assert.rejects(change("driver", "START"), { code: "failed-precondition" });
  await assert.rejects(change("other-passenger", "CANCEL_BOOKING"), { code: "failed-precondition" });
  assert.equal((await database.doc("completedRideEvents/offered-ride").get()).exists, false);
});

test("starting and cancelling the same ride cannot both succeed", {
  skip: !/^127\.0\.0\.1:\d+$/.test(process.env.FIRESTORE_EMULATOR_HOST ?? ""),
}, async (t) => {
  const app = initializeApp({ projectId: `demo-umride-race-${process.pid}` }, "lifecycle-race");
  t.after(() => deleteApp(app));
  const database = getFirestore(app);
  const ride = database.doc("rides/concurrent-ride");
  await ride.set({ driverId: "driver", status: "OPEN", availableSeats: 1, totalSeats: 1 });

  const [start, cancel] = await Promise.allSettled(["START", "CANCEL_RIDE"].map((action) =>
    changeRideStatus(database, FieldValue, "driver", { rideId: ride.id, action })));
  const [winner, loser] = start.status === "fulfilled" ? [start, cancel] : [cancel, start];
  assert.equal(winner.status, "fulfilled");
  assert.equal(loser.status, "rejected");
  assert.equal(loser.reason.code, "failed-precondition");
  assert.equal((await ride.get()).get("status"), winner.value.status);
});
