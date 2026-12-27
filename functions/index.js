const { initializeApp } = require("firebase-admin/app");
const { FieldValue, getFirestore } = require("firebase-admin/firestore");
const { defineSecret } = require("firebase-functions/params");
const { onDocumentWritten } = require("firebase-functions/v2/firestore");
const { HttpsError, onCall } = require("firebase-functions/v2/https");
const logger = require("firebase-functions/logger");
const { creditCompletedRide } = require("./carbon");
const { parseWithGemini } = require("./commute");
const { changeRideStatus } = require("./ride-lifecycle");
const { changeRidePayment } = require("./ride-payments");
const { readRideVehicle } = require("./ride-vehicle");
const { pickupAction } = require("./pickup");

initializeApp();

const geminiKey = defineSecret("GEMINI_API_KEY");

function verifiedStudentUid(event) {
  const email = event.auth?.token.email;
  if (!event.auth?.uid || !event.auth.token.email_verified || typeof email !== "string" ||
      !/^[^@]+@siswa\.um\.edu\.my$/i.test(email)) {
    throw new HttpsError("permission-denied", "Sign in with a verified UM student account.");
  }
  return event.auth.uid;
}

exports.parseCommute = onCall({ secrets: [geminiKey], maxInstances: 3, timeoutSeconds: 10 }, async (event) => {
  verifiedStudentUid(event);
  const prompt = typeof event.data?.prompt === "string" ? event.data.prompt.trim() : "";
  if (!prompt || prompt.length > 300) {
    throw new HttpsError("invalid-argument", "Enter a commute request of at most 300 characters.");
  }
  try {
    return await parseWithGemini(prompt, geminiKey.value());
  } catch {
    throw new HttpsError("unavailable", "Online commute parsing is temporarily unavailable.");
  }
});

exports.updateRideLifecycle = onCall(async (event) => {
  const uid = verifiedStudentUid(event);
  return changeRideStatus(getFirestore(), FieldValue, uid, event.data);
});

exports.updateRidePayment = onCall((event) =>
  changeRidePayment(getFirestore(), verifiedStudentUid(event), event.data));

exports.getRideVehicle = onCall((event) =>
  readRideVehicle(getFirestore(), verifiedStudentUid(event), event.data ?? {}));

exports.updatePickup = onCall(async (event) =>
  pickupAction(getFirestore(), FieldValue, verifiedStudentUid(event), event.data));

exports.creditRideCarbon = onDocumentWritten({ document: "completedRideEvents/{rideId}", retry: true }, async (event) => {
  if (!event.data?.after.exists) return;
  const result = await creditCompletedRide(getFirestore(), event.params.rideId, FieldValue);
  if (result === "missing-profile") {
    logger.warn("Carbon credit awaits valid participant profiles.", { rideId: event.params.rideId });
    throw new Error("Participant profiles are not ready.");
  }
});
