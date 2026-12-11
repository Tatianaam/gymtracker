/**
 * One-time export of the exercises you imported from Telegram, for the Android app.
 *
 * Usage (from the repository root, with serviceAccountKey.json next to package.json):
 *   npm install firebase-admin        # already in package.json
 *   node scripts/export-firestore.cjs YOUR_FIREBASE_USER_ID
 *
 * Writes gymtracker-export.json. Copy it to the phone and open
 * Profile → "Import exercises file" in the app. Sets and workout history are not exported.
 */
const admin = require("firebase-admin");
const { getFirestore } = require("firebase-admin/firestore");
const fs = require("fs");
const path = require("path");

const userId = process.argv[2];
if (!userId) {
  console.log("Usage: node scripts/export-firestore.cjs YOUR_FIREBASE_USER_ID");
  console.log("Your user ID is in the Firebase console → Authentication → Users (User UID).");
  process.exit(1);
}

const keyPath = path.join(__dirname, "..", "serviceAccountKey.json");
if (!fs.existsSync(keyPath)) {
  console.log(`Missing ${keyPath}. Download it from Firebase console → Project settings → Service accounts.`);
  process.exit(1);
}

admin.initializeApp({ credential: admin.credential.cert(require(keyPath)) });
const db = getFirestore();

const toMillis = (value) => {
  if (!value) return Date.now();
  if (typeof value.toMillis === "function") return value.toMillis();
  const parsed = new Date(value).getTime();
  return Number.isNaN(parsed) ? Date.now() : parsed;
};

async function main() {
  const mine = await db.collection("exercises").where("userId", "==", userId).get();
  const shared = await db.collection("exercises").where("userId", "==", null).get();

  const telegram = mine.docs
    .map((doc) => ({ id: doc.id, ...doc.data() }))
    .filter((exercise) => exercise.isCustom === true && (exercise.name || "").trim())
    .map((exercise) => ({
      id: exercise.id,
      name: exercise.name.trim(),
      url: exercise.url || "",
      createdAt: toMillis(exercise.createdAt),
    }))
    .sort((a, b) => a.createdAt - b.createdAt);

  // Keep the first copy of each name (same rule as remove-duplicates.cjs).
  const seen = new Set();
  const exercises = telegram.filter((exercise) => {
    const key = exercise.name.toLowerCase();
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });

  const output = { version: 1, exportedAt: new Date().toISOString(), exercises };
  const outPath = path.join(process.cwd(), "gymtracker-export.json");
  fs.writeFileSync(outPath, JSON.stringify(output, null, 2));

  console.log(`Exported ${exercises.length} Telegram exercises to ${outPath}`);
  if (telegram.length > exercises.length) {
    console.log(`Skipped ${telegram.length - exercises.length} duplicate names.`);
  }
  const otherMine = mine.size - telegram.length;
  if (otherMine > 0) console.log(`Not exported: ${otherMine} of your exercises without the Telegram-import flag.`);
  if (shared.size > 0) console.log(`Not exported: ${shared.size} shared exercises (not from your Telegram import).`);
  process.exit(0);
}

main().catch((error) => {
  console.error("Export failed:", error.message);
  process.exit(1);
});
