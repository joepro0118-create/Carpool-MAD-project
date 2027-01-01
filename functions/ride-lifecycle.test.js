const { test } = require("node:test");
const assert = require("node:assert/strict");
const { initializeApp, deleteApp } = require("firebase-admin/app");
const { FieldValue, getFirestore } = require("firebase-admin/firestore");
const { creditCompletedRide } = require("./carbon");
const { pickupAction } = require("./pickup");
const { changeRideStatus } = require("./ride-lifecycle");
const { changeRidePayment } = require("./ride-payments");

test("only the checked-in passenger of a full ride shares the final fare and earns credit", {
  skip: !/^127\.0\.0\.1:\d+$/.test(process.env.FIRESTORE_EMULATOR_HOST ?? ""),
}, async (t) => {
  const app = initializeApp({ projectId: `demo-umride-lifecycle-${process.pid}` });
  t.after(() => deleteApp(app));
  const database = getFirestore(app);
  const ride = database.collection("rides").doc("full-ride");
  const driver = database.doc("users/driver");
  const passenger = database.doc("users/passenger");
  const noShow = database.doc("users/no-show");
  const event = database.collection("completedRideEvents").doc(ride.id);
  const receipt = database.collection("carbonRideReceipts").doc(ride.id);
  const impact = database.doc("carbonFacultyTotals/Engineering");
  const booking = ride.collection("bookings").doc(passenger.id);
  const missedBooking = ride.collection("bookings").doc(noShow.id);
  await database.batch()
    .set(ride, { driverId: driver.id, status: "FULL", availableSeats: 0, totalSeats: 2, tollsRm: 2 })
    .set(booking, { riderId: passenger.id })
    .set(missedBooking, { riderId: noShow.id, calculatedShareRm: 1.5, paymentStatus: "PENDING" })
    .set(driver, { faculty: "Engineering", totalCo2SavedKg: 0 })
    .set(passenger, { faculty: "Engineering", totalCo2SavedKg: 0 })
    .set(noShow, { faculty: "Science", totalCo2SavedKg: 0 })
    .commit();

  const change = (uid, action, distanceKm) =>
    changeRideStatus(database, FieldValue, uid, { rideId: ride.id, action, distanceKm });
  const payment = (uid, action, riderId = passenger.id) =>
    changeRidePayment(database, uid, { rideId: ride.id, action, riderId });
  const checkIn = (passengerId) =>
    pickupAction(database, FieldValue, driver.id, { rideId: ride.id, action: "CHECK_IN", passengerId });

  await assert.rejects(change(passenger.id, "START"), { code: "permission-denied" });
  await assert.rejects(payment(passenger.id, "REPORT"), { code: "failed-precondition" });
  await assert.rejects(change(driver.id, "COMPLETE", 10), { code: "failed-precondition" });
  await assert.rejects(change(driver.id, "START"), { code: "failed-precondition", message: /Check in at least one/ });
  assert.equal((await ride.get()).get("status"), "FULL");
  await checkIn(passenger.id);
  assert.deepEqual(await change(driver.id, "START"), { status: "IN_PROGRESS" });
  assert.deepEqual(await change(driver.id, "START"), { status: "IN_PROGRESS" });
  await assert.rejects(checkIn(noShow.id), { code: "failed-precondition" });
  assert.equal((await ride.get()).get("availableSeats"), 0);
  assert.equal((await ride.get()).get("checkedInPassengerCount"), 1);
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
  assert.equal((await ride.get()).get("finalShareRm"), 2.25);
  assert.equal((await booking.get()).get("calculatedShareRm"), 2.25);
  assert.equal((await missedBooking.get()).get("calculatedShareRm"), 0);
  assert.equal((await missedBooking.get()).get("paymentStatus"), "NO_SHOW");
  assert.deepEqual((await event.get()).data(), { distanceKm: 10, passengerIds: [passenger.id] });
  assert.deepEqual(await change(driver.id, "COMPLETE", 99), { status: "COMPLETED" });
  assert.equal((await event.get()).get("distanceKm"), 10);
  assert.equal((await ride.get()).get("finalShareRm"), 2.25);

  await assert.rejects(payment("another-passenger", "REPORT"), { code: "permission-denied" });
  await assert.rejects(payment(noShow.id, "REPORT", noShow.id), { code: "failed-precondition" });
  await assert.rejects(payment(driver.id, "CONFIRM", noShow.id), { code: "failed-precondition" });
  await assert.rejects(payment(driver.id, "CONFIRM"), { code: "failed-precondition" });
  await assert.rejects(payment(passenger.id, "CONFIRM"), { code: "permission-denied" });
  assert.deepEqual(await payment(passenger.id, "REPORT"), { status: "REPORTED" });
  assert.deepEqual(await payment(driver.id, "CONFIRM"), { status: "CONFIRMED" });
  assert.deepEqual(await payment(passenger.id, "REPORT"), { status: "CONFIRMED" });
  assert.equal((await booking.get()).get("paymentStatus"), "CONFIRMED");
  assert.equal(await creditCompletedRide(database, ride.id, FieldValue), "credited");
  assert.equal(await creditCompletedRide(database, ride.id, FieldValue), "already-credited");

  const [driverResult, passengerResult, facultyResult, savedReceipt] =
    await database.getAll(driver, passenger, impact, receipt);
  assert.equal(driverResult.get("totalCo2SavedKg"), 0.96);
  assert.equal(passengerResult.get("totalCo2SavedKg"), 0.96);
  assert.equal((await noShow.get()).get("totalCo2SavedKg"), 0);
  assert.equal((await database.doc("carbonFacultyTotals/Science").get()).exists, false);
  assert.equal(facultyResult.get("totalCo2SavedKg"), 1.92);
  assert.equal(savedReceipt.get("totalGrams"), 1920);
});

test("an already-started ride with no check-ins has no passenger payments or Impact credit", {
  skip: !/^127\.0\.0\.1:\d+$/.test(process.env.FIRESTORE_EMULATOR_HOST ?? ""),
}, async (t) => {
  const app = initializeApp({ projectId: `demo-umride-no-show-${process.pid}` }, "no-show");
  t.after(() => deleteApp(app));
  const database = getFirestore(app);
  const ride = database.doc("rides/no-check-ins");
  const booking = ride.collection("bookings").doc("passenger");
  await database.batch()
    .set(ride, { driverId: "driver", status: "IN_PROGRESS", totalSeats: 1, availableSeats: 0, tollsRm: 3 })
    .set(booking, { riderId: "passenger", calculatedShareRm: 3, paymentStatus: "PENDING" })
    .set(database.doc("users/driver"), { faculty: "Engineering", totalCo2SavedKg: 0 })
    .set(database.doc("users/passenger"), { faculty: "Engineering", totalCo2SavedKg: 0 })
    .commit();

  await changeRideStatus(database, FieldValue, "driver", { rideId: ride.id, action: "COMPLETE", distanceKm: 12 });
  const completed = await ride.get();
  assert.equal(completed.get("checkedInPassengerCount"), 0);
  assert.equal(completed.get("finalShareRm"), 6);
  assert.deepEqual((await booking.get()).data(), { riderId: "passenger", calculatedShareRm: 0, paymentStatus: "NO_SHOW" });
  const event = await database.doc(`completedRideEvents/${ride.id}`).get();
  assert.deepEqual(event.get("passengerIds"), []);
  assert.equal(await creditCompletedRide(database, ride.id, FieldValue), "no-credit");
  assert.equal((await database.doc("users/driver").get()).get("totalCo2SavedKg"), 0);
  assert.equal((await database.doc("users/passenger").get()).get("totalCo2SavedKg"), 0);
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
  await ride.set({ driverId: "driver", status: "FULL", availableSeats: 0, totalSeats: 1 });
  await ride.collection("bookings").doc("passenger").set({ riderId: "passenger", checkedInAt: FieldValue.serverTimestamp() });

  const [start, cancel] = await Promise.allSettled(["START", "CANCEL_RIDE"].map((action) =>
    changeRideStatus(database, FieldValue, "driver", { rideId: ride.id, action })));
  const [winner, loser] = start.status === "fulfilled" ? [start, cancel] : [cancel, start];
  assert.equal(winner.status, "fulfilled");
  assert.equal(loser.status, "rejected");
  assert.equal(loser.reason.code, "failed-precondition");
  assert.equal((await ride.get()).get("status"), winner.value.status);
});
