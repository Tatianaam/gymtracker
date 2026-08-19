const admin = require("firebase-admin");
const { getFirestore } = require("firebase-admin/firestore");
const fs = require("fs");

// Load service account
const serviceAccount = require("./serviceAccountKey.json");

console.log("🔧 Initializing Firebase Admin...");
admin.initializeApp({
  credential: admin.cert(serviceAccount),
});

const db = getFirestore();

async function removeDuplicates(userId) {
  console.log(`🔍 Finding duplicates for user: ${userId}`);

  try {
    const snapshot = await db
      .collection("exercises")
      .where("userId", "==", userId)
      .get();

    console.log(`📊 Found ${snapshot.size} total exercises`);

    // Group by name
    const exercisesByName = {};
    snapshot.forEach((doc) => {
      const name = doc.data().name;
      if (!exercisesByName[name]) {
        exercisesByName[name] = [];
      }
      exercisesByName[name].push(doc.id);
    });

    // Find and delete duplicates
    let deletedCount = 0;
    for (const [name, ids] of Object.entries(exercisesByName)) {
      if (ids.length > 1) {
        console.log(`⚠️  Found ${ids.length} copies of: "${name}"`);
        for (let i = 1; i < ids.length; i++) {
          await db.collection("exercises").doc(ids[i]).delete();
          console.log(`   ✅ Deleted: ${ids[i]}`);
          deletedCount++;
        }
      }
    }

    console.log(`\n✅ Done! Deleted ${deletedCount} duplicates`);
  } catch (error) {
    console.error("❌ Error:", error.message);
  }

  process.exit(0);
}

const userId = process.argv[2];

if (!userId) {
  console.log("❌ Error: Please provide your user ID");
  console.log("\nUsage: node remove-duplicates.cjs YOUR_USER_ID");
  process.exit(1);
}

removeDuplicates(userId);