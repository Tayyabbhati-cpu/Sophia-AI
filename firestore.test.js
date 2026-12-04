const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_sophia_123";
const BOB_UID = "bob_other_456";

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

function buildValidTaskPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    taskId: "task_101",
    command: "YouTube par AI automation search karo",
    category: "YOUTUBE_AUTOMATION",
    status: "RUNNING",
    progressPercent: 40,
    stepsCompleted: 3,
    totalSteps: 8,
    startTimeMs: Date.now() - 5000,
    targetUrl: "https://www.youtube.com/results?search_query=AI+automation",
    sourceUrls: ["https://www.youtube.com/watch?v=dQw4w9WgXcQ"],
    stepTitles: ["Listen", "Understand", "Plan", "Execute"],
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Unauthenticated user cannot read or write automation_tasks or research_notes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("automation_tasks").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("automation_tasks")
      .doc("task_101")
      .set(buildValidTaskPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("research_notes").get()
  );
});

test("Owner can create, list, update non-terminal task, and complete it", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection("users").doc(ALICE_UID).collection("automation_tasks").doc("task_101");

  await assertSucceeds(ref.set(buildValidTaskPayload(ALICE_UID)));
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("automation_tasks").get()
  );

  // Valid partial progress update
  await assertSucceeds(
    ref.update({
      status: "COMPLETED",
      progressPercent: 100,
      stepsCompleted: 8,
      completionTimeMs: Date.now(),
      finalResultSummary: "YouTube search completed with 5 top AI automation videos.",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state lock: once COMPLETED, owner cannot mutate state again
  await assertFails(
    ref.update({
      status: "RUNNING",
      progressPercent: 50,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Rejects Ghost fields, @DocumentId id field, passwords/secrets, future timestamps, and invalid progress", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("automation_tasks");

  // Extra "id" field forbidden
  await assertFails(
    col.doc("task_bad_id").set(buildValidTaskPayload(ALICE_UID, { id: "task_bad_id" }))
  );

  // Sensitive form password/token fields strictly rejected
  await assertFails(
    col.doc("task_secret").set(buildValidTaskPayload(ALICE_UID, { password: "secret" }))
  );

  // Future timestamp rejected
  await assertFails(
    col.doc("task_future").set(
      buildValidTaskPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) })
    )
  );

  // Progress out of bounds (>100) rejected
  await assertFails(
    col.doc("task_pct").set(buildValidTaskPayload(ALICE_UID, { progressPercent: 150 }))
  );
});

test("Cross-user isolation blocks Bob from reading, creating, updating, or deleting Alice's records", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(ALICE_UID)
      .collection("automation_tasks")
      .doc("alice_task_1")
      .set(buildValidTaskPayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("automation_tasks").doc("alice_task_1").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("automation_tasks").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("automation_tasks")
      .doc("bob_spoof")
      .set(buildValidTaskPayload(BOB_UID))
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("automation_tasks").doc("alice_task_1").delete()
  );
});

test("Owner can create, update, list, and delete research_notes; Bob is blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const noteRef = aliceDb.collection("users").doc(ALICE_UID).collection("research_notes").doc("note_1");
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    noteRef.set({
      userId: ALICE_UID,
      query: "AI automation agents 2026",
      languageCode: "hi",
      summary: "मुख्य निष्कर्ष: 2026 में मल्टी-स्टेप ब्राउज़र और टूल एजेंट तेजी से बढ़ रहे हैं।",
      comparisonSummary: "दो स्रोतों की तुलना में दोनों ने सुरक्षा पुष्टि पर ज़ोर दिया।",
      sourceUrls: ["https://example.com/a", "https://example.com/b"],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    noteRef.update({
      summary: "अपडेटेड सारांश।",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("research_notes").doc("note_1").get()
  );

  await assertSucceeds(noteRef.delete());
});
