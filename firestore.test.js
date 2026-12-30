const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_01";
const BOB_UID = "bob_uid_02";
const EVE_UID = "eve_uid_03";
const SPACE_ID = "BH4K9M2R7Q";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function nowPast() {
  return new Date(Date.now() - 2000);
}

function makeUserPayload(uid, overrides = {}) {
  const ts = nowPast();
  return {
    userId: uid,
    displayName: "Alice",
    email: "alice@example.com",
    appLockEnabled: false,
    screenshotProtection: true,
    readReceiptsEnabled: true,
    hidePreviews: false,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function makeSpacePayload(ownerUid, overrides = {}) {
  const ts = nowPast();
  return {
    spaceCode: SPACE_ID,
    ownerUid,
    ownerName: "Alice",
    partnerUid: "",
    partnerName: "",
    memberUids: [ownerUid],
    ownerPhotoAccessApproved: false,
    partnerPhotoAccessApproved: false,
    ownerAutoSyncEnabled: false,
    partnerAutoSyncEnabled: false,
    ownerAutoDeleteDays: 0,
    partnerAutoDeleteDays: 0,
    status: "waiting",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function makeMessagePayload(senderUid, memberUids, overrides = {}) {
  const ts = nowPast();
  return {
    spaceId: SPACE_ID,
    senderUid,
    senderName: senderUid === ALICE_UID ? "Alice" : "Bob",
    memberUids,
    type: "text",
    text: "Thinking of you!",
    mediaId: "",
    syncedToGallery: false,
    readByPartner: false,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function makeGalleryPayload(uploaderUid, memberUids, overrides = {}) {
  const ts = nowPast();
  return {
    spaceId: SPACE_ID,
    uploaderUid,
    uploaderName: uploaderUid === ALICE_UID ? "Alice" : "Bob",
    memberUids,
    mediaType: "photo",
    title: "Beach sunset",
    previewBase64: "AAAA",
    widthPx: 640,
    heightPx: 480,
    durationSec: 0,
    sizeBytes: 120000,
    mimeType: "image/jpeg",
    source: "manual",
    favorite: false,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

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

test("Unauthenticated users are denied all access", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).set(makeUserPayload(ALICE_UID)));
  await assertFails(unauth.collection("spaces").doc(SPACE_ID).get());
  await assertFails(unauth.collection("spaces").where("memberUids", "array-contains", ALICE_UID).get());
});

test("User profile enforces strict owner-only PII isolation and blocks ghost fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(makeUserPayload(ALICE_UID)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked", updatedAt: nowPast() }));

  // Update valid privacy flags
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      appLockEnabled: true,
      pinHash: "salt123:abcdef0123456789",
      screenshotProtection: true,
      updatedAt: nowPast(),
    })
  );

  // Reject ghost field & future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: nowPast(),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Future",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Two-user pairing flow enforces invite code privacy, mutual consent separation, and blocks third party", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();

  // Alice creates private space
  await assertSucceeds(aliceDb.collection("spaces").doc(SPACE_ID).set(makeSpacePayload(ALICE_UID)));

  // Unfiltered list must fail
  await assertFails(aliceDb.collection("spaces").get());
  // Member-filtered list succeeds
  await assertSucceeds(aliceDb.collection("spaces").where("memberUids", "array-contains", ALICE_UID).get());

  // Bob joins waiting room atomically
  await assertSucceeds(bobDb.collection("spaces").doc(SPACE_ID).get());
  await assertSucceeds(
    bobDb.collection("spaces").doc(SPACE_ID).update({
      partnerUid: BOB_UID,
      partnerName: "Bob",
      memberUids: [ALICE_UID, BOB_UID],
      status: "active",
      updatedAt: nowPast(),
    })
  );

  // Third party Eve cannot read, list, or join now-active room
  await assertFails(eveDb.collection("spaces").doc(SPACE_ID).get());
  await assertFails(
    eveDb.collection("spaces").doc(SPACE_ID).update({
      partnerUid: EVE_UID,
      partnerName: "Eve",
      memberUids: [ALICE_UID, EVE_UID],
      status: "active",
      updatedAt: nowPast(),
    })
  );

  // Alice can approve ONLY her own photo access & auto-sync flags
  await assertSucceeds(
    aliceDb.collection("spaces").doc(SPACE_ID).update({
      ownerPhotoAccessApproved: true,
      ownerAutoSyncEnabled: true,
      updatedAt: nowPast(),
    })
  );
  await assertFails(
    aliceDb.collection("spaces").doc(SPACE_ID).update({
      partnerPhotoAccessApproved: true,
      updatedAt: nowPast(),
    })
  );

  // Bob can approve ONLY his own photo access & auto-sync flags
  await assertSucceeds(
    bobDb.collection("spaces").doc(SPACE_ID).update({
      partnerPhotoAccessApproved: true,
      partnerAutoSyncEnabled: true,
      updatedAt: nowPast(),
    })
  );
  await assertFails(
    bobDb.collection("spaces").doc(SPACE_ID).update({
      ownerAutoSyncEnabled: false,
      updatedAt: nowPast(),
    })
  );
});

test("Private chat messages and shared gallery enforce member-only access and Kotlin query parity", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("spaces").doc(SPACE_ID).set(
      makeSpacePayload(ALICE_UID, {
        partnerUid: BOB_UID,
        partnerName: "Bob",
        memberUids: [ALICE_UID, BOB_UID],
        status: "active",
      })
    );
  });

  // Alice creates a message and gallery photo
  await assertSucceeds(
    aliceDb.collection("spaces").doc(SPACE_ID).collection("messages").doc("msg_1").set(
      makeMessagePayload(ALICE_UID, [ALICE_UID, BOB_UID])
    )
  );
  await assertSucceeds(
    aliceDb.collection("spaces").doc(SPACE_ID).collection("gallery").doc("media_1").set(
      makeGalleryPayload(ALICE_UID, [ALICE_UID, BOB_UID])
    )
  );

  // Bob queries with memberUids filter (matches Kotlin)
  await assertSucceeds(
    bobDb.collection("spaces").doc(SPACE_ID).collection("messages")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );
  await assertSucceeds(
    bobDb.collection("spaces").doc(SPACE_ID).collection("gallery")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Bob marks Alice's message read and favorites gallery item
  await assertSucceeds(
    bobDb.collection("spaces").doc(SPACE_ID).collection("messages").doc("msg_1").update({
      readByPartner: true,
      updatedAt: nowPast(),
    })
  );
  await assertSucceeds(
    bobDb.collection("spaces").doc(SPACE_ID).collection("gallery").doc("media_1").update({
      favorite: true,
      updatedAt: nowPast(),
    })
  );

  // Bob cannot delete Alice's message or spoof Alice's senderUid
  await assertFails(bobDb.collection("spaces").doc(SPACE_ID).collection("messages").doc("msg_1").delete());
  await assertFails(
    bobDb.collection("spaces").doc(SPACE_ID).collection("messages").doc("msg_spoof").set(
      makeMessagePayload(ALICE_UID, [ALICE_UID, BOB_UID])
    )
  );

  // Eve cannot read messages or gallery directly, unfiltered, or by querying Alice's UID
  await assertFails(eveDb.collection("spaces").doc(SPACE_ID).collection("messages").doc("msg_1").get());
  await assertFails(eveDb.collection("spaces").doc(SPACE_ID).collection("messages").get());
  await assertFails(
    eveDb.collection("spaces").doc(SPACE_ID).collection("messages")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );
  await assertFails(eveDb.collection("spaces").doc(SPACE_ID).collection("gallery").doc("media_1").get());
  await assertFails(eveDb.collection("spaces").doc(SPACE_ID).collection("gallery").get());
});
