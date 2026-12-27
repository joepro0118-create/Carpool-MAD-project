const { test } = require("node:test");
const assert = require("node:assert/strict");
const { initializeApp, deleteApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { readRideVehicle } = require("./ride-vehicle");

test("vehicle details are limited to the driver and booked passengers", {
  skip: !/^127\.0\.0\.1:\d+$/.test(process.env.FIRESTORE_EMULATOR_HOST ?? ""),
}, async (t) => {
  const app = initializeApp({ projectId: `demo-ride-vehicle-${process.pid}` });
  t.after(() => deleteApp(app));
  const database = getFirestore(app);
  const trip = database.doc("rides/vehicle-test");
  const booking = trip.collection("bookings").doc("passenger");
  const vehicle = { model: "Demo Myvi", licensePlate: "QA 1234" };
  await database.batch()
    .set(trip, { driverId: "driver", status: "OPEN" })
    .set(database.doc("users/driver"), {
      email: "synthetic", matricId: "private", vehicleInfo: { ...vehicle, color: "Blue", seatCapacity: 4 },
    })
    .commit();

  const read = (uid) => readRideVehicle(database, uid, { rideId: trip.id });
  assert.deepEqual(await read("driver"), vehicle);
  await assert.rejects(read("passenger"), { code: "permission-denied" });
  await booking.set({ riderId: "passenger" });
  assert.deepEqual(await read("passenger"), vehicle);
  await assert.rejects(read("other-passenger"), { code: "permission-denied" });
  await booking.delete();
  await assert.rejects(read("passenger"), { code: "permission-denied" });

  await booking.set({ riderId: "passenger" });
  await trip.update({ status: "IN_PROGRESS" });
  assert.deepEqual(await read("passenger"), vehicle);
  await trip.update({ status: "CANCELLED" });
  await assert.rejects(read("passenger"), { code: "permission-denied" });
});
