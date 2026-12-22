const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write workouts or daily_stats", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/workouts`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/workouts`).doc("w1").set({
      userId: ALICE_UID,
      title: "Morning Run",
      category: "Running",
      durationMinutes: 30,
      caloriesBurned: 300,
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/daily_stats`).doc("2026-12-22").get());
});

test("Authenticated owner can create, list, and delete workouts matching Kotlin payload", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/workouts`).doc("w1").set({
      userId: ALICE_UID,
      title: "Morning Run",
      category: "Running",
      durationMinutes: 30,
      caloriesBurned: 300,
      createdAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/workouts`).orderBy("createdAt", "desc").get());
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/workouts`).doc("w1").delete());
});

test("Workouts reject extra fields like @DocumentId id or invalid categories", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 1000);

  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/workouts`).doc("w2").set({
      id: "w2",
      userId: ALICE_UID,
      title: "Morning Run",
      category: "Running",
      durationMinutes: 30,
      caloriesBurned: 300,
      createdAt: created,
    })
  );

  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/workouts`).doc("w3").set({
      userId: ALICE_UID,
      title: "Unknown",
      category: "InvalidCat",
      durationMinutes: 30,
      caloriesBurned: 300,
      createdAt: created,
    })
  );
});

test("Authenticated owner can create and update daily_stats without date field", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/daily_stats`).doc("2026-12-22").set({
      userId: ALICE_UID,
      steps: 1500,
      stepGoal: 10000,
      caloriesBurned: 60,
      activeMinutes: 0,
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/daily_stats`).doc("2026-12-22").set({
      userId: ALICE_UID,
      steps: 2500,
      stepGoal: 10000,
      caloriesBurned: 100,
      activeMinutes: 0,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/daily_stats`).doc("2026-12-22").get());
});

test("Cross-user access is denied", async () => {
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection(`users/${ALICE_UID}/workouts`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/daily_stats`).doc("2026-12-22").get());
});
