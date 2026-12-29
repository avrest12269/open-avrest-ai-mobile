const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_123";
const BOB_UID = "bob_user_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

test("Unauthenticated users cannot read or write profiles, conversations, or messages", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .set({
        userId: ALICE_UID,
        title: "Hack",
        lastMessagePreview: "Hack",
        languageCode: "en",
        messageCount: 1,
        pinned: false,
        createdAt: now,
        updatedAt: now,
      })
  );
});

test("Owner can create and partially update UserProfile; cross-user and ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Avrest User",
      email: "avrest@example.com",
      preferredLanguage: "ckb",
      themeMode: "oled_black",
      saveHistoryEnabled: true,
      voiceAutoReadEnabled: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "ar",
      themeMode: "neon_midnight",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user read/write blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "en",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "kmr",
      themeMode: "electric_dark",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  for (const dialect of ["hac", "diq", "lki"]) {
    await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).update({
        preferredLanguage: dialect,
        updatedAt: new Date(Date.now() - 500),
      })
    );
  }

  // Ghost field & invalid enum rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "fr",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can manage conversations and messages; orphans, @DocumentId id key, and cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const t0 = new Date(Date.now() - 10000);
  const t1 = new Date(Date.now() - 5000);

  const convRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("conversations")
    .doc("conv_1");

  // Orphan message without parent conversation must fail
  await assertFails(
    convRef.collection("messages").doc("msg_orphan").set({
      userId: ALICE_UID,
      conversationId: "conv_1",
      role: "user",
      text: "سڵاو",
      hasImage: false,
      languageHint: "ckb",
      createdAt: t0,
    })
  );

  // Create conversation
  await assertSucceeds(
    convRef.set({
      userId: ALICE_UID,
      title: "سڵاو چۆنیت",
      lastMessagePreview: "سڵاو",
      languageCode: "ckb",
      messageCount: 1,
      pinned: false,
      createdAt: t0,
      updatedAt: t0,
    })
  );

  // Create user message & model message (with null optional imageLabel omitted)
  await assertSucceeds(
    convRef.collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      conversationId: "conv_1",
      role: "user",
      text: "سڵاو چۆنیت؟",
      hasImage: false,
      languageHint: "ckb",
      createdAt: t0,
    })
  );

  await assertSucceeds(
    convRef.collection("messages").doc("msg_2").set({
      userId: ALICE_UID,
      conversationId: "conv_1",
      role: "model",
      text: "سڵاو! زۆر باشم، سوپاس. چۆن دەتوانم یارمەتیت بدەم؟",
      hasImage: false,
      languageHint: "ckb",
      createdAt: t1,
    })
  );

  // Update conversation metadata (preserving createdAt and userId)
  await assertSucceeds(
    convRef.update({
      lastMessagePreview: "سڵاو! زۆر باشم، سوپاس.",
      messageCount: 2,
      pinned: true,
      updatedAt: t1,
    })
  );

  // List queries matching Kotlin repository
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .orderBy("updatedAt", "desc")
      .get()
  );
  await assertSucceeds(
    convRef.collection("messages").orderBy("createdAt", "asc").get()
  );

  // Reject @DocumentId "id" inside document body
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_bad_id")
      .set({
        id: "conv_bad_id",
        userId: ALICE_UID,
        title: "Bad",
        lastMessagePreview: "Bad",
        languageCode: "en",
        messageCount: 0,
        pinned: false,
        createdAt: t0,
        updatedAt: t0,
      })
  );

  // Reject future timestamp
  await assertFails(
    convRef.collection("messages").doc("msg_future").set({
      userId: ALICE_UID,
      conversationId: "conv_1",
      role: "user",
      text: "Future",
      hasImage: false,
      languageHint: "en",
      createdAt: new Date(Date.now() + 60000),
    })
  );

  // Reject message update (immutable)
  await assertFails(
    convRef.collection("messages").doc("msg_1").update({
      text: "Tampered",
    })
  );

  // Reject cross-user list/read/delete
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .delete()
  );

  // Kurmanji (Badini) conversation and message succeed
  const kmrConvRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("conversations")
    .doc("conv_kmr");
  await assertSucceeds(
    kmrConvRef.set({
      userId: ALICE_UID,
      title: "Silav, tu çawa yî?",
      lastMessagePreview: "Baş im, spas!",
      languageCode: "kmr",
      messageCount: 1,
      pinned: false,
      createdAt: t0,
      updatedAt: t0,
    })
  );
  await assertSucceeds(
    kmrConvRef.collection("messages").doc("msg_kmr_1").set({
      userId: ALICE_UID,
      conversationId: "conv_kmr",
      role: "user",
      text: "Silav, tu çawa yî?",
      hasImage: false,
      languageHint: "kmr",
      createdAt: t0,
    })
  );

  // Owner delete succeeds
  await assertSucceeds(convRef.collection("messages").doc("msg_1").delete());
  await assertSucceeds(convRef.delete());
});
