const { test } = require("node:test");
const assert = require("node:assert/strict");
const { creditCompletedRide, rideCredits } = require("./carbon");
const { parseWithGemini } = require("./commute");

const completedRide = {
  status: "COMPLETED",
  driverId: "driver",
  completedPassengerIds: ["rider-a", "rider-b"],
  estimatedDistanceKm: 12,
};

test("trip savings are split without counting an avoided trip more than once", () => {
  const credits = rideCredits(completedRide);
  assert.deepEqual(credits, [
    { uid: "driver", grams: 1536 },
    { uid: "rider-a", grams: 1536 },
    { uid: "rider-b", grams: 1536 },
  ]);
  const uneven = rideCredits({ ...completedRide, estimatedDistanceKm: 0.01 });
  assert.equal(uneven.reduce((total, entry) => total + entry.grams, 0), 4);
  assert.equal(rideCredits({ ...completedRide, status: "OPEN" }), null);
  assert.equal(rideCredits({ ...completedRide, completedPassengerIds: ["driver"] }), null);
  assert.equal(rideCredits({ ...completedRide, completedPassengerIds: ["rider-a", "rider-a"] }), null);
  assert.equal(rideCredits({ ...completedRide, estimatedDistanceKm: 0 }), null);
});

function databaseFixture() {
  const saved = new Map([
    ["rides/ride", { status: "COMPLETED", driverId: completedRide.driverId }],
    ["completedRideEvents/ride", {
      passengerIds: completedRide.completedPassengerIds, distanceKm: completedRide.estimatedDistanceKm,
    }],
    ["users/driver", { faculty: "Engineering", totalCo2SavedKg: 2 }],
    ["users/rider-a", { faculty: "Engineering" }],
  ]);
  const database = {
    collection: (path) => ({ doc: (id) => `${path}/${id}` }),
    async runTransaction(run) {
      const changes = new Map();
      function write(ref, fields) {
        const data = { ...saved.get(ref) };
        for (const [key, value] of Object.entries(fields)) {
          data[key] = value?.increment === undefined ? value : (data[key] ?? 0) + value.increment;
        }
        changes.set(ref, data);
      }
      const result = await run({
        getAll: (...refs) => refs.map((ref) => ({ exists: saved.has(ref), data: () => saved.get(ref) })),
        update: write,
        set: write,
        create: (ref, fields) => {
          assert.equal(saved.has(ref), false);
          write(ref, fields);
        },
      });
      for (const [ref, data] of changes) saved.set(ref, data);
      return result;
    },
  };
  return { database, saved };
}

test("settlement is all-or-nothing and a replay does not add credit", async () => {
  const { database, saved } = databaseFixture();
  const fields = { increment: (increment) => ({ increment }), serverTimestamp: () => "server" };
  assert.equal(await creditCompletedRide(database, "ride", fields), "missing-profile");
  assert.equal(saved.get("users/driver").totalCo2SavedKg, 2);
  assert.equal(saved.has("carbonRideReceipts/ride"), false);

  saved.set("users/rider-b", { faculty: "Law" });
  assert.equal(await creditCompletedRide(database, "ride", fields), "credited");
  assert.equal(await creditCompletedRide(database, "ride", fields), "already-credited");
  assert.equal(saved.get("users/driver").totalCo2SavedKg, 3.536);
  assert.equal(saved.get("carbonFacultyTotals/Engineering").totalCo2SavedKg, 3.072);
  assert.equal(saved.get("carbonFacultyTotals/Law").totalCo2SavedKg, 1.536);
  assert.equal(saved.get("carbonRideReceipts/ride").totalGrams, 4608);
});

test("Gemini web call requires structured output and reads only the answer part", async () => {
  const expected = { origin: "FSKTM", destination: "Section 17", time: "17:00" };
  const result = await parseWithGemini("FSKTM to Section 17 at 5pm", "test-only", async (url, request) => {
    assert.match(url, /gemini-3\.5-flash-lite:generateContent$/);
    assert.equal(request.headers["x-goog-api-key"], "test-only");
    const json = JSON.parse(request.body);
    assert.equal(json.generationConfig.responseMimeType, "application/json");
    return {
      ok: true,
      json: async () => ({ candidates: [{ finishReason: "STOP", content: {
        parts: [{ thought: true, text: "internal" }, { text: JSON.stringify(expected) }],
      } }] }),
    };
  });
  assert.deepEqual(result, expected);
  await assert.rejects(parseWithGemini("request", "test-only", async () => ({ ok: false, status: 429 })), /429/);
});
