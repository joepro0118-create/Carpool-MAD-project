const { test } = require("node:test");
const assert = require("node:assert/strict");
const { initializeApp, deleteApp } = require("firebase-admin/app");
const { FieldValue, getFirestore } = require("firebase-admin/firestore");
const { creditCompletedRide } = require("./carbon");

test("Firestore commits competing carbon credits once and preserves the summed totals", {
  skip: !/^127\.0\.0\.1:\d+$/.test(process.env.FIRESTORE_EMULATOR_HOST ?? ""),
}, async () => {
  const app = initializeApp({ projectId: `demo-umride-test-${process.pid}` });
  const database = getFirestore(app);
  const batch = database.batch();
  const driver = database.doc("users/emulator-driver");
  const rider = database.doc("users/emulator-rider");
  const ride = database.doc("rides/emulator-trip");
  const completed = database.doc("completedRideEvents/emulator-trip");
  const engineering = database.doc("carbonFacultyTotals/Engineering");
  const law = database.doc("carbonFacultyTotals/Law");
  const receipt = database.doc("carbonRideReceipts/emulator-trip");
  try {
    batch.delete(receipt);
    batch.set(driver, { faculty: "Engineering", totalCo2SavedKg: 10 });
    batch.set(rider, { faculty: "Law" });
    batch.set(engineering, { faculty: "Engineering", totalCo2SavedKg: 20 });
    batch.set(law, { faculty: "Law", totalCo2SavedKg: 0 });
    batch.set(ride, { status: "COMPLETED", driverId: driver.id });
    batch.set(completed, { distanceKm: 10, passengerIds: [rider.id] });
    await batch.commit();
    const results = await Promise.all([
      creditCompletedRide(database, ride.id, FieldValue),
      creditCompletedRide(database, ride.id, FieldValue),
    ]);
    assert.deepEqual(results.sort(), ["already-credited", "credited"]);
    const [driverData, riderData, facultyData, receiptData] = await database.getAll(driver, rider, engineering, receipt);
    assert.equal(driverData.get("totalCo2SavedKg"), 10.96);
    assert.equal(riderData.get("totalCo2SavedKg"), 0.96);
    assert.equal(facultyData.get("totalCo2SavedKg"), 20.96);
    assert.equal(receiptData.get("totalGrams"), 1920);
  } finally {
    await deleteApp(app);
  }
});
