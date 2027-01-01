const { test } = require("node:test");
const assert = require("node:assert/strict");
const { initializeApp, deleteApp } = require("firebase-admin/app");
const { FieldValue, getFirestore } = require("firebase-admin/firestore");
const { pickupAction, pickupLocations, pickupPin } = require("./pickup");
const { changeRideStatus } = require("./ride-lifecycle");

test("pickup shares only with current participants and fences closed sessions", {
  skip: !/^127\.0\.0\.1:\d+$/.test(process.env.FIRESTORE_EMULATOR_HOST ?? ""),
}, async (t) => {
  const app = initializeApp({ projectId: `demo-pickup-${process.pid}` }, "pickup");
  t.after(() => deleteApp(app));
  const db = getFirestore(app);
  const ride = db.doc("rides/pickup");
  const locations = pickupLocations(ride);
  const booking = ride.collection("bookings");
  await db.batch()
    .set(ride, { driverId: "driver", status: "FULL", totalSeats: 2, availableSeats: 0 })
    .set(booking.doc("first"), { riderName: "First passenger" })
    .set(booking.doc("second"), { riderName: "Second passenger" })
    .commit();

  const session = "00000000-0000-4000-8000-000000000001";
  const point = { latitude: 3.12, longitude: 101.65 };
  const call = (uid, action, extra = {}) => pickupAction(db, FieldValue, uid, {
    rideId: ride.id, action, session, ...extra,
  });
  const change = (uid, action) => changeRideStatus(db, FieldValue, uid, { rideId: ride.id, action });
  const positions = (response) => response.people.filter((person) => person.point)
    .map((person) => person.id);
  await assert.rejects(call("stranger", "READ"), { code: "permission-denied" });
  await assert.rejects(call("first", "SET_PIN", { point }), { code: "permission-denied" });
  await assert.rejects(call("first", "BEGIN"), { code: "failed-precondition" });
  assert.equal((await call("driver", "READ")).canShare, false);
  await ride.update({ pickupLocation: point });
  await call("driver", "SET_PIN", { point });
  assert.equal((await ride.get()).get("pickupLocation"), undefined);

  for (const uid of ["driver", "first", "second"]) {
    assert.equal((await call(uid, "UPDATE", { point })).sharing, false);
    await call(uid, "BEGIN");
    assert.equal((await call(uid, "UPDATE", { point })).sharing, true);
  }
  assert.deepEqual(positions(await call("driver", "READ")), ["driver", "first", "second"]);
  assert.deepEqual(positions(await call("first", "READ")), ["driver", "first"]);
  assert.deepEqual(positions(await call("second", "READ")), ["driver", "second"]);
  const moved = { latitude: 3.121, longitude: 101.651 };
  await call("first", "UPDATE", { point: moved });
  assert.deepEqual((await call("driver", "READ")).people.find((p) => p.id === "first").point, moved);
  await call("first", "STOP");
  assert.equal((await call("first", "UPDATE", { point })).sharing, false);
  await call("first", "BEGIN");
  await call("first", "UPDATE", { point });
  await assert.rejects(call("second", "CHECK_IN", { passengerId: "first" }), { code: "permission-denied" });
  await call("driver", "CHECK_IN", { passengerId: "first" });
  assert.deepEqual(positions(await call("first", "READ")), []);
  assert.deepEqual(positions(await call("driver", "READ")), ["driver", "second"]);
  assert.equal((await locations.doc("first").get()).exists, false);
  await assert.rejects(call("first", "BEGIN"), { code: "failed-precondition" });

  await locations.doc("second").update({ expiresAt: new Date(0) });
  assert.deepEqual(positions(await call("driver", "READ")), ["driver"]);
  await change("second", "CANCEL_BOOKING");
  await assert.rejects(call("second", "READ"), { code: "permission-denied" });
  assert.equal((await locations.get()).empty, true);
  assert.deepEqual((await pickupPin(ride).get()).data(), point);

  for (const action of ["START", "CANCEL_RIDE"]) {
    await ride.update({ status: "FULL" });
    await booking.doc("second").set({ riderName: "Second passenger" });
    await call("second", "BEGIN");
    await call("second", "UPDATE", { point });
    await change("driver", action);
    assert.equal((await call("second", "READ")).canShare, false);
    assert.equal((await locations.get()).empty, true);
    assert.deepEqual((await pickupPin(ride).get()).data(), point);
  }
});
